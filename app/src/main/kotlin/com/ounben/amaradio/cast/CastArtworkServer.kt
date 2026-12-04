package com.ounben.amaradio.cast

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Executors

object CastArtworkServer {
    private const val TAG = "ama_cast_artserver"
    private val executor = Executors.newCachedThreadPool()

    @Volatile
    private var serverSocket: ServerSocket? = null

    @Volatile
    private var serverPort: Int = 0

    @Volatile
    private var currentPngBytes: ByteArray? = null

    @Volatile
    private var isRunning = false

    fun start(context: Context): Boolean {
        if (isRunning && serverSocket?.isClosed == false) return true
        return try {
            val server = ServerSocket(0)
            serverSocket = server
            serverPort = server.localPort
            isRunning = true

            executor.execute {
                Log.d(TAG, "CastArtworkServer listening on port $serverPort")
                while (isRunning && !server.isClosed) {
                    try {
                        val clientSocket = server.accept()
                        executor.execute {
                            handleClientSocket(clientSocket)
                        }
                    } catch (e: IOException) {
                        if (!isRunning) break
                        Log.w(TAG, "CastArtworkServer accept loop error: ${e.message}")
                    }
                }
            }
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start CastArtworkServer", e)
            false
        }
    }

    fun stop() {
        isRunning = false
        currentPngBytes = null
        try {
            serverSocket?.close()
        } catch (_: Exception) {}
        serverSocket = null
    }

    fun setArtworkBitmap(bitmap: Bitmap?) {
        if (bitmap == null || bitmap.isRecycled) {
            currentPngBytes = null
            return
        }
        try {
            val baos = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, baos)
            currentPngBytes = baos.toByteArray()
        } catch (e: Exception) {
            Log.w(TAG, "Failed to compress artwork bitmap to PNG", e)
            currentPngBytes = null
        }
    }

    fun getArtworkUrl(context: Context, stationUuid: String? = null): String? {
        val port = serverPort
        if (port == 0 || currentPngBytes == null) return null
        val localIp = getLocalIpAddress() ?: return null
        val safeUuid = stationUuid?.trim()?.takeIf { it.isNotEmpty() } ?: System.currentTimeMillis().toString()
        return "http://$localIp:$port/cast_artwork.png?uuid=$safeUuid"
    }

    private fun handleClientSocket(socket: Socket) {
        socket.use { clientSocket ->
            try {
                clientSocket.tcpNoDelay = true
                val output = BufferedOutputStream(clientSocket.getOutputStream())

                val pngData = currentPngBytes
                if (pngData == null || pngData.isEmpty()) {
                    val notFound = "HTTP/1.1 404 Not Found\r\n\r\n"
                    output.write(notFound.toByteArray(Charsets.UTF_8))
                    output.flush()
                    return
                }

                val header = "HTTP/1.1 200 OK\r\n" +
                    "Content-Type: image/png\r\n" +
                    "Content-Length: ${pngData.size}\r\n" +
                    "Access-Control-Allow-Origin: *\r\n" +
                    "Access-Control-Allow-Methods: GET, OPTIONS\r\n" +
                    "Cache-Control: no-cache\r\n" +
                    "Connection: close\r\n" +
                    "\r\n"

                output.write(header.toByteArray(Charsets.UTF_8))
                output.write(pngData)
                output.flush()
            } catch (e: IOException) {
                Log.d(TAG, "CastArtworkServer client stream finished: ${e.message}")
            } catch (e: Exception) {
                Log.w(TAG, "Error handling CastArtworkServer client", e)
            }
        }
    }

    private fun getLocalIpAddress(): String? {
        try {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return null
            while (interfaces.hasMoreElements()) {
                val iface = interfaces.nextElement()
                if (iface.isLoopback || !iface.isUp) continue
                val addrs = iface.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        return addr.hostAddress
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to determine local IP for CastArtworkServer", e)
        }
        return null
    }
}
