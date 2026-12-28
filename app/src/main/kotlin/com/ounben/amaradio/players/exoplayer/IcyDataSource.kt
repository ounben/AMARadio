package com.ounben.amaradio.players.exoplayer

import android.net.Uri
import android.util.Log
import androidx.annotation.VisibleForTesting
import androidx.core.net.toUri
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.HttpDataSource.HttpDataSourceException
import androidx.media3.datasource.HttpUtil
import androidx.media3.datasource.TransferListener
import com.ounben.amaradio.station.live.ShoutcastInfo
import com.ounben.amaradio.station.live.StreamLiveInfo
import okhttp3.Call
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.ResponseBody
import okhttp3.internal.closeQuietly
import java.io.BufferedInputStream
import java.io.IOException
import java.io.InputStream
import java.util.HashMap

@UnstableApi
class IcyDataSource(
    private val httpClient: OkHttpClient,
    private val transferListener: TransferListener,
    private val dataSourceListener: IcyDataSourceListener,
    private val isHls: Boolean
) : HttpDataSource {

    interface IcyDataSourceListener {
        fun onDataSourceConnected()
        fun onDataSourceConnectionLost()
        fun onDataSourceConnectionLostIrrecoverably()
        fun onDataSourceShoutcastInfo(shoutcastInfo: ShoutcastInfo?)
        fun onDataSourceStreamLiveInfo(streamLiveInfo: StreamLiveInfo)
        fun onDataSourceBytesRead(buffer: ByteArray, offset: Int, length: Int)
    }

    private var dataSpec: DataSpec? = null
    private var resolvedUri: Uri? = null
    private var responseBody: ResponseBody? = null
    private var byteStream: InputStream? = null
    private var responseHeaders: Map<String, List<String>> = HashMap()
    
    @Volatile
    private var opened = false

    @Volatile
    private var isCancelled = false

    private var activeCall: Call? = null
    private var shoutcastInfo: ShoutcastInfo? = null

    private var lastMetadataString: String? = null
    private var bytesUntilMetadata = Int.MAX_VALUE
    private var metadataBytesToRead = 0
    private var metadataBuffer = ByteArray(4096)
    private var metadataBufferPos = 0
    private var responseCode = 0

    private val requestProperties = HashMap<String, String>()

    override fun open(dataSpec: DataSpec): Long {
        close()
        isCancelled = false
        this.dataSpec = dataSpec
        val url = dataSpec.uri.toString().toHttpUrlOrNull()
            ?: throw HttpDataSourceException("Invalid URL", dataSpec, PlaybackException.ERROR_CODE_IO_UNSPECIFIED, HttpDataSourceException.TYPE_OPEN)
        
        val builder = Request.Builder().url(url)
        
        // 1. Mandatory Headers for Radio Stream Negotiation
        val userAgent = com.ounben.amaradio.Utils.getUserAgent(com.ounben.amaradio.AMARadioApp.instance)
        builder.header("User-Agent", userAgent)
        builder.header("Accept-Encoding", "identity")
        builder.header("Accept", "*/*")
        if (!isHls) {
            builder.header("Icy-MetaData", "1")
        } else {
            try {
                HttpUtil.buildRangeRequestHeader(dataSpec.position, dataSpec.length)?.let { rangeHeader ->
                    builder.header("Range", rangeHeader)
                    Log.d("IcyDataSource", "Applying HLS Range header '$rangeHeader' for ${dataSpec.uri}")
                }
            } catch (t: Throwable) {
                Log.w("IcyDataSource", "Failed to build HLS Range header (pos=${dataSpec.position}, len=${dataSpec.length})", t)
            }
        }

        // 2. Add headers from DataSpec (avoiding overwriting mandatory ones)
        for ((key, value) in dataSpec.httpRequestHeaders) {
            if (!key.equals("User-Agent", ignoreCase = true) && !key.equals("Icy-MetaData", ignoreCase = true)) {
                builder.header(key, value)
            }
        }
        
        // 3. Add custom request properties
        synchronized(requestProperties) {
            for ((key, value) in requestProperties) {
                builder.header(key, value)
            }
        }
        
        val request = builder.build()
        return connect(request, dataSpec)
    }

    private fun connect(request: Request, activeDataSpec: DataSpec): Long {
        val call = httpClient.newCall(request)
        activeCall = call
        
        val response = try {
            call.execute()
        } catch (e: IOException) {
            activeCall = null
            if (isCancelled || call.isCanceled()) {
                throw HttpDataSourceException(
                    "Connection cancelled",
                    activeDataSpec,
                    PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
                    HttpDataSourceException.TYPE_OPEN
                )
            }
            throw HttpDataSourceException.createForIOException(
                e,
                activeDataSpec,
                HttpDataSourceException.TYPE_OPEN
            )
        }

        responseCode = response.code
        if (!response.isSuccessful) {
            val code = response.code
            val headers = response.headers.toMultimap()
            Log.w("IcyDataSource", "HTTP $code for ${request.url} (isHls=$isHls)")
            response.close()
            activeCall = null
            throw HttpDataSource.InvalidResponseCodeException(code, null, null, headers, activeDataSpec, ByteArray(0))
        }

        // Record the final post-redirect URL so HLS relative segment/variant URIs resolve against
        // the redirected host (e.g. CDN) rather than the initial redirector URL.
        val finalUrl = response.request.url.toString()
        val initialUrl = request.url.toString()
        if (finalUrl != initialUrl) {
            Log.i("IcyDataSource", "HTTP redirect resolved (isHls=$isHls): $initialUrl -> $finalUrl")
        }
        resolvedUri = try {
            finalUrl.toUri()
        } catch (t: Throwable) {
            Log.w("IcyDataSource", "Failed to parse resolved redirect URI '$finalUrl', keeping original", t)
            dataSpec?.uri
        }
        responseBody = response.body
        // NO EXTRA BUFFER: Use the direct stream. OkHttp is already efficient.
        // This removes the potential "waiting for buffer to fill" delay at start.
        byteStream = responseBody?.byteStream()
        responseHeaders = response.headers.toMultimap()
        
        opened = true
        dataSourceListener.onDataSourceConnected()
        transferListener.onTransferStart(this, activeDataSpec, true)

        if (!isHls) {
            shoutcastInfo = ShoutcastInfo.Decode(response)
            dataSourceListener.onDataSourceShoutcastInfo(shoutcastInfo)
            
            val metaInt = shoutcastInfo?.metadataOffset ?: 0
            bytesUntilMetadata = if (metaInt > 0) metaInt else Int.MAX_VALUE
        } else {
            bytesUntilMetadata = Int.MAX_VALUE
        }
        
        metadataBytesToRead = 0
        
        // Return UNSET for radio streams to treat them as infinite.
        if (!isHls) {
            return androidx.media3.common.C.LENGTH_UNSET.toLong()
        }
        
        return responseBody?.contentLength() ?: -1L
    }

    override fun close() {
        isCancelled = true
        opened = false
        activeCall?.cancel()
        activeCall = null

        dataSpec?.let { 
             try { transferListener.onTransferEnd(this, it, true) } catch(_: Exception) {}
        }

        byteStream?.closeQuietly()
        byteStream = null
        responseBody?.closeQuietly()
        responseBody = null
        lastMetadataString = null
        resolvedUri = null
        dataSpec = null
    }

    @VisibleForTesting
    internal fun attachTestStream(inputStream: InputStream, metadataInterval: Int) {
        byteStream = inputStream
        isCancelled = false
        opened = true
        lastMetadataString = null
        metadataBytesToRead = 0
        metadataBufferPos = 0
        if (metadataInterval > 0) {
            shoutcastInfo = ShoutcastInfo(metadataOffset = metadataInterval)
            bytesUntilMetadata = metadataInterval
        } else {
            shoutcastInfo = null
            bytesUntilMetadata = Int.MAX_VALUE
        }
    }

    override fun read(buffer: ByteArray, offset: Int, readLength: Int): Int {
        if (!opened || isCancelled) return -1
        if (readLength == 0) return 0
        val currentDataSpec = dataSpec
        
        try {
            val stream = byteStream ?: return -1
            
            // Loop until we have read at least one byte or reached EOF
            while (opened && !isCancelled) {
                // Case 1: Reading metadata payload
                if (metadataBytesToRead > 0) {
                    val toRead = Math.min(metadataBytesToRead - metadataBufferPos, metadataBuffer.size - metadataBufferPos)
                    val read = stream.read(metadataBuffer, metadataBufferPos, toRead)
                    
                    if (!opened || isCancelled) return -1 
                    if (read == -1) return -1
                    
                    metadataBufferPos += read
                    if (metadataBufferPos == metadataBytesToRead) {
                        parseMetadata(metadataBuffer, metadataBytesToRead)
                        metadataBytesToRead = 0
                        bytesUntilMetadata = shoutcastInfo?.metadataOffset ?: Int.MAX_VALUE
                    }
                    continue 
                }

                // Case 2: Encountered metadata length byte
                if (bytesUntilMetadata == 0) {
                    val lengthByte = stream.read()
                    
                    if (!opened || isCancelled) return -1 
                    if (lengthByte == -1) return -1
                    
                    val length = lengthByte * 16
                    if (length > 0) {
                        metadataBytesToRead = length
                        metadataBufferPos = 0
                        if (metadataBytesToRead > metadataBuffer.size) {
                            metadataBuffer = ByteArray(metadataBytesToRead)
                        }
                    } else {
                        bytesUntilMetadata = shoutcastInfo?.metadataOffset ?: Int.MAX_VALUE
                    }
                    continue
                }

                // Case 3: Regular data read
                val toRead = Math.min(readLength, bytesUntilMetadata)
                val bytesRead = stream.read(buffer, offset, toRead)
                
                if (!opened || isCancelled) return -1 
                if (bytesRead == -1) return -1
                
                if (bytesUntilMetadata != Int.MAX_VALUE) {
                    bytesUntilMetadata -= bytesRead
                }
                
                if (bytesRead > 0) {
                    currentDataSpec?.let { transferListener.onBytesTransferred(this, it, true, bytesRead) }
                    dataSourceListener.onDataSourceBytesRead(buffer, offset, bytesRead)
                    return bytesRead
                }
            }
            return -1
        } catch (e: IOException) {
            if (!opened || isCancelled) return -1
            throw HttpDataSourceException.createForIOException(
                e,
                currentDataSpec ?: dataSpec!!,
                HttpDataSourceException.TYPE_READ
            )
        } catch (e: Exception) {
            if (!opened || isCancelled) return -1
            throw HttpDataSourceException(
                e.message ?: "Read error",
                currentDataSpec ?: dataSpec!!,
                PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
                HttpDataSourceException.TYPE_READ
            )
        }
    }

    private fun parseMetadata(buffer: ByteArray, length: Int) {
        try {
            val metadataString = String(buffer, 0, length, Charsets.UTF_8).trimEnd('\u0000').trim()
            if (metadataString.isEmpty() || metadataString == lastMetadataString) return
            lastMetadataString = metadataString
            
            val metadataMap = HashMap<String, String>()
            // ICY fields are delimited by "';" or end-of-string, allowing apostrophes inside titles (e.g. "Don't", "Guns N' Roses")
            val regex = Regex("""(\w+)='(.*?)'(?:;|$)""", RegexOption.DOT_MATCHES_ALL)
            val matches = regex.findAll(metadataString)
            for (match in matches) {
                if (match.groupValues.size == 3) {
                    metadataMap[match.groupValues[1]] = match.groupValues[2]
                }
            }
            
            if (metadataMap.isNotEmpty()) {
                dataSourceListener.onDataSourceStreamLiveInfo(StreamLiveInfo(metadataMap))
            }
        } catch (e: Exception) { 
            Log.e("IcyDataSource", "Metadata parse error: ${e.message}") 
        }
    }

    override fun getUri(): Uri? = resolvedUri ?: dataSpec?.uri

    override fun setRequestProperty(name: String, value: String) {
        synchronized(requestProperties) {
            requestProperties[name] = value
        }
    }

    override fun clearRequestProperty(name: String) {
        synchronized(requestProperties) {
            requestProperties.remove(name)
        }
    }

    override fun clearAllRequestProperties() {
        synchronized(requestProperties) {
            requestProperties.clear()
        }
    }

    override fun getResponseHeaders(): Map<String, List<String>> {
        // Filter out ONLY the metadata interval header from the player. 
        // This prevents the player from trying to strip metadata itself (Double Parsing),
        // but still allows it to recognize the stream as a live ICY radio.
        return responseHeaders.filterKeys { !it.equals("icy-metaint", ignoreCase = true) }
    }

    override fun getResponseCode(): Int = responseCode

    override fun addTransferListener(transferListener: TransferListener) {}
}
