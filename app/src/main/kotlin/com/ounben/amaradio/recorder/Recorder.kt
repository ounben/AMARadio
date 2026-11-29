package com.ounben.amaradio.recorder

import android.content.Context
import android.util.Log
import com.ounben.amaradio.AMARadioApp
import com.ounben.amaradio.station.DataRadioStation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.Request
import java.io.InputStream
import java.util.concurrent.TimeUnit

/**
 * Main recording engine downloading live radio stream via OkHttp and piping bytes through IcyFilter to MediaWriter.
 */
class Recorder(
    private val context: Context,
    private val station: DataRadioStation
) {
    companion object {
        private const val TAG = "Recorder"
    }

    data class RecorderState(
        val isRecording: Boolean = false,
        val currentTrackTitle: String = "",
        val durationMs: Long = 0L,
        val fileSizeBytes: Long = 0L,
        val error: String? = null
    )

    private val _state = MutableStateFlow(RecorderState())
    val state: StateFlow<RecorderState> = _state.asStateFlow()

    private val scopeExceptionHandler = CoroutineExceptionHandler { _, throwable ->
        Log.e(TAG, "Unhandled coroutine exception in Recorder", throwable)
    }
    private val recorderScope = CoroutineScope(Dispatchers.IO + SupervisorJob() + scopeExceptionHandler)

    private var recordJob: Job? = null
    private var icyFilter: IcyFilter? = null
    private var mediaWriter: MediaWriter? = null
    private var startTimeMs: Long = 0L

    fun startRecording(onFinished: (MediaWriter.RecordingResult?, List<Pair<String, Long>>) -> Unit) {
        if (_state.value.isRecording) return

        startTimeMs = System.currentTimeMillis()
        _state.value = RecorderState(isRecording = true)

        val trackChapters = mutableListOf<Pair<String, Long>>()

        recordJob = recorderScope.launch {
            try {
                val app = context.applicationContext as? AMARadioApp ?: run {
                    Log.e(TAG, "Application context is not AMARadioApp")
                    _state.value = _state.value.copy(isRecording = false, error = "Invalid application context")
                    onFinished(null, emptyList())
                    return@launch
                }
                val httpClient = app.newHttpClientWithoutProxy()
                    .connectTimeout(15, TimeUnit.SECONDS)
                    .readTimeout(0, TimeUnit.MILLISECONDS)
                    .build()

                val userAgent = com.ounben.amaradio.Utils.getUserAgent(context)

                val streamUrl = station.StreamUrl
                val request = Request.Builder()
                    .url(streamUrl)
                    .header("Icy-MetaData", "1")
                    .header("User-Agent", userAgent)
                    .build()

                httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        Log.w(TAG, "Recording HTTP error ${response.code} for ${station.Name}")
                        _state.value = _state.value.copy(isRecording = false, error = "HTTP ${response.code}")
                        onFinished(null, emptyList())
                        return@use
                    }

                    val contentType = response.header("Content-Type")
                    val metaInt = response.header("icy-metaint")?.toIntOrNull() ?: 0

                    val rawStream: InputStream = response.body?.byteStream() ?: run {
                        Log.w(TAG, "Empty stream body for ${station.Name}")
                        _state.value = _state.value.copy(isRecording = false, error = "Empty stream body")
                        onFinished(null, emptyList())
                        return@use
                    }

                    val peekBuffer = ByteArray(16384)
                    var bytesRead = 0
                    while (bytesRead < peekBuffer.size) {
                        val r = rawStream.read(peekBuffer, bytesRead, peekBuffer.size - bytesRead)
                        if (r == -1) break
                        bytesRead += r
                    }

                    val detectedFormat = FormatParser.detectFormat(station.Codec, contentType, peekBuffer.copyOf(bytesRead))
                    mediaWriter = MediaWriter(context, station.Name, detectedFormat)

                    if (mediaWriter?.openStream() != true) {
                        Log.e(TAG, "Failed to create recording file for ${station.Name}")
                        _state.value = _state.value.copy(isRecording = false, error = "Failed to create recording file")
                        onFinished(null, emptyList())
                        return@use
                    }

                    if (bytesRead > 0) {
                        mediaWriter?.write(peekBuffer, bytesRead)
                    }

                    icyFilter = IcyFilter(
                        inputStream = rawStream,
                        metaInt = metaInt,
                        onAudioData = { data, len ->
                            mediaWriter?.write(data, len)
                            val currentDuration = System.currentTimeMillis() - startTimeMs
                            _state.value = _state.value.copy(
                                durationMs = currentDuration,
                                fileSizeBytes = (_state.value.fileSizeBytes + len)
                            )
                        },
                        onMetadata = { trackTitle ->
                            val offsetMs = System.currentTimeMillis() - startTimeMs
                            trackChapters.add(trackTitle to offsetMs)
                            _state.value = _state.value.copy(currentTrackTitle = trackTitle)
                        }
                    )

                    icyFilter?.parseStream()

                    val result = mediaWriter?.finalizeFile(station.StationUuid)
                    _state.value = _state.value.copy(isRecording = false)
                    onFinished(result, trackChapters)
                }
            } catch (e: CancellationException) {
                Log.d(TAG, "Recording cancelled for ${station.Name}")
                val result = try { mediaWriter?.finalizeFile(station.StationUuid) } catch (t: Throwable) {
                    Log.e(TAG, "Error finalizing cancelled recording", t)
                    null
                }
                _state.value = _state.value.copy(isRecording = false)
                try { onFinished(result, trackChapters) } catch (t: Throwable) { Log.e(TAG, "onFinished callback failed", t) }
                throw e
            } catch (t: Throwable) {
                Log.e(TAG, "Recording error for ${station.Name}", t)
                val result = try { mediaWriter?.finalizeFile(station.StationUuid) } catch (ft: Throwable) {
                    Log.e(TAG, "Error finalizing recording after failure", ft)
                    null
                }
                _state.value = _state.value.copy(isRecording = false, error = t.localizedMessage)
                try { onFinished(result, trackChapters) } catch (ct: Throwable) { Log.e(TAG, "onFinished callback failed", ct) }
            }
        }
    }

    fun stopRecording() {
        try { icyFilter?.stop() } catch (e: Exception) { Log.w(TAG, "Failed to stop IcyFilter", e) }
        try { recordJob?.cancel() } catch (e: Exception) { Log.w(TAG, "Failed to cancel recordJob", e) }
    }
}
