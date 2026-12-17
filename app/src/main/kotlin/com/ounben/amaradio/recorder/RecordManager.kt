package com.ounben.amaradio.recorder

import android.content.Context
import android.util.Log
import com.ounben.amaradio.R
import com.ounben.amaradio.Utils
import com.ounben.amaradio.database.user.AMARadioUserDatabase
import com.ounben.amaradio.database.user.RecordEntity
import com.ounben.amaradio.database.user.RecordTrackEntity
import com.ounben.amaradio.recorder.schedule.RECORDING_SCHEDULE_TAG
import com.ounben.amaradio.recorder.schedule.RecordingScheduleFailureReason
import com.ounben.amaradio.recorder.schedule.RecordingScheduleManager
import com.ounben.amaradio.service.PlayerServiceUtil
import com.ounben.amaradio.station.DataRadioStation
import com.ounben.amaradio.ui.showAppToast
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
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.util.Collections
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/**
 * Singleton RecordManager. Runs an independent background recording stream via OkHttp + RecordIcyStream + MediaWriter.
 * Completely decoupled from player playback (e.g. user can play SRF 1 while recording 1.FM).
 */
class RecordManager private constructor(private val context: Context) {

    data class RecordingState(
        val isRecording: Boolean = false,
        val sessionId: Long = 0L,
        val scheduleId: String? = null,
        val stationName: String = "",
        val stationUuid: String = "",
        val currentTrackTitle: String = "",
        val startTimeMs: Long = 0L,
        val durationMs: Long = 0L,
        val plannedDurationMs: Long = 0L,
        val plannedEndTimeMs: Long = 0L,
        val isScheduled: Boolean = false,
        val fileSizeBytes: Long = 0L,
        val formatExtension: String = "mp3",
        val error: String? = null
    ) {
        val hasPlannedEnd: Boolean
            get() = isRecording && plannedEndTimeMs > 0L

        /**
         * Returns remaining milliseconds until [plannedEndTimeMs], or `null` when recording is
         * unlimited (no planned end time) or inactive. Safely clamps to 0 to never crash or overflow.
         */
        fun remainingMs(nowMs: Long = System.currentTimeMillis()): Long? {
            if (!hasPlannedEnd) return null
            return (plannedEndTimeMs - nowMs).coerceAtLeast(0L)
        }
    }

    private class RecordingSession(
        val id: Long,
        val station: DataRadioStation,
        val startTimeMs: Long,
        val scheduledStartTimeMs: Long = 0L,
        val plannedDurationMs: Long,
        val plannedEndTimeMs: Long,
        val isScheduled: Boolean,
        val scheduleId: String? = null,
        val playAudio: Boolean = false
    ) {
        @Volatile var isActive: Boolean = true
        @Volatile var stoppedByUser: Boolean = false
        @Volatile var failureReason: RecordingScheduleFailureReason? = null
        @Volatile var failureDetail: String = ""
        @Volatile var initialFormatDetected: Boolean = false
        @Volatile var mediaWriter: MediaWriter? = null
        @Volatile var activeDecoupledRecorder: ThreadDecoupledRecorder? = null
        @Volatile var httpClient: okhttp3.OkHttpClient? = null
        @Volatile var recordingThread: Thread? = null
        @Volatile var autoStopJob: Job? = null
        val trackChapters: MutableList<Pair<String, Long>> = Collections.synchronizedList(mutableListOf())

        fun markFailure(reason: RecordingScheduleFailureReason, detail: String = "") {
            if (failureReason == null) {
                failureReason = reason
                failureDetail = detail
            }
        }
    }

    private val _recordingState = MutableStateFlow(RecordingState())
    val recordingState: StateFlow<RecordingState> = _recordingState.asStateFlow()

    private val scopeExceptionHandler = CoroutineExceptionHandler { _, throwable ->
        Log.e(TAG, "Unhandled coroutine exception in RecordManager", throwable)
    }
    private val recordScope = CoroutineScope(Dispatchers.IO + SupervisorJob() + scopeExceptionHandler)

    private val sessionLock = Any()
    private val sessionIdGenerator = AtomicLong(0L)
    @Volatile
    private var activeSession: RecordingSession? = null

    fun startRecording(station: DataRadioStation, timerDurationMs: Long = 0L) {
        synchronized(sessionLock) {
            if (activeSession != null) return
            startSessionLocked(station, timerDurationMs)
        }
    }

    /**
     * Stops and saves any currently active recording (if one is running) and immediately starts
     * recording [station] without tearing down the foreground service in between.
     */
    fun replaceRecording(station: DataRadioStation, timerDurationMs: Long = 0L) {
        val previousSession = synchronized(sessionLock) {
            val detached = detachActiveSessionLocked(stopForegroundService = false)
            startSessionLocked(station, timerDurationMs)
            detached
        }
        if (previousSession != null) {
            finalizeDetachedSessionAsync(previousSession)
        }
    }

    /**
     * Cleanly stops and finalizes any currently running recording (waiting for its file and DB
     * record to be completely written, and cancelling any previous backup stop alarm) before
     * starting a scheduled recording up to [plannedEndTimeMs].
     *
     * Returns the unique [RecordingSession.id] if the recording was started, or `null` otherwise.
     */
    suspend fun stopActiveAndStartScheduledRecording(
        station: DataRadioStation,
        plannedEndTimeMs: Long,
        scheduleId: String,
        scheduledStartTimeMs: Long = 0L,
        playAudio: Boolean = false
    ): Long? = withContext(Dispatchers.IO) {
        try {
            val previousSession = synchronized(sessionLock) {
                detachActiveSessionLocked(stopForegroundService = false)
            }
            if (previousSession != null) {
                Log.i(
                    RECORDING_SCHEDULE_TAG,
                    "Stopping active recording [session=${previousSession.id}] '${previousSession.station.Name}' cleanly before starting '${station.Name}'"
                )
                finalizeDetachedSessionBlocking(previousSession)
                Log.i(
                    RECORDING_SCHEDULE_TAG,
                    "Previous recording [session=${previousSession.id}] '${previousSession.station.Name}' finalized cleanly"
                )
            }

            val now = System.currentTimeMillis()
            val remainingDuration = plannedEndTimeMs - now
            if (remainingDuration <= 5_000L) {
                Log.w(
                    RECORDING_SCHEDULE_TAG,
                    "Scheduled window for '${station.Name}' expired before recording could start"
                )
                return@withContext null
            }

            val startedSession = synchronized(sessionLock) {
                if (activeSession != null) {
                    Log.w(
                        RECORDING_SCHEDULE_TAG,
                        "Another recording started concurrently while preparing '${station.Name}'"
                    )
                    return@withContext null
                }
                startSessionLocked(
                    station = station,
                    timerDurationMs = remainingDuration,
                    scheduledStartTimeMs = scheduledStartTimeMs,
                    explicitEndTimeMs = plannedEndTimeMs,
                    isScheduled = true,
                    scheduleId = scheduleId,
                    playAudio = playAudio,
                    alreadyInForegroundService = true
                )
            }
            startedSession.id
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.e(
                RECORDING_SCHEDULE_TAG,
                "Failed transitioning to scheduled recording '${station.Name}'",
                t
            )
            null
        }
    }

    private fun startSessionLocked(
        station: DataRadioStation,
        timerDurationMs: Long,
        scheduledStartTimeMs: Long = 0L,
        explicitEndTimeMs: Long = 0L,
        isScheduled: Boolean = false,
        scheduleId: String? = null,
        playAudio: Boolean = false,
        alreadyInForegroundService: Boolean = false
    ): RecordingSession {
        val startTimeMs = System.currentTimeMillis()
        val computedEndTimeMs = when {
            explicitEndTimeMs > startTimeMs -> explicitEndTimeMs
            timerDurationMs > 0L && timerDurationMs <= Long.MAX_VALUE - startTimeMs -> startTimeMs + timerDurationMs
            else -> 0L
        }
        val effectiveDurationMs = if (computedEndTimeMs > startTimeMs) {
            computedEndTimeMs - startTimeMs
        } else {
            0L
        }

        val session = RecordingSession(
            id = sessionIdGenerator.incrementAndGet(),
            station = station,
            startTimeMs = startTimeMs,
            scheduledStartTimeMs = scheduledStartTimeMs,
            plannedDurationMs = effectiveDurationMs,
            plannedEndTimeMs = computedEndTimeMs,
            isScheduled = isScheduled,
            scheduleId = scheduleId,
            playAudio = playAudio
        )
        activeSession = session

        _recordingState.value = RecordingState(
            isRecording = true,
            sessionId = session.id,
            scheduleId = scheduleId,
            stationName = station.Name,
            stationUuid = station.StationUuid,
            startTimeMs = session.startTimeMs,
            plannedDurationMs = effectiveDurationMs,
            plannedEndTimeMs = computedEndTimeMs,
            isScheduled = isScheduled
        )

        if (!alreadyInForegroundService) {
            try {
                RecordService.startService(context, station.Name)
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to start RecordService for ${station.Name}", t)
            }
        }

        // Schedule auto-stop timer against wall-clock end time so it stays accurate even in Doze
        if (computedEndTimeMs > startTimeMs) {
            session.autoStopJob = recordScope.launch {
                try {
                    while (session.isActive) {
                        val remaining = computedEndTimeMs - System.currentTimeMillis()
                        if (remaining <= 0L) break
                        kotlinx.coroutines.delay(minOf(remaining, 30_000L))
                    }
                    if (session.isActive) {
                        Log.i(TAG, "Auto-stop recording timer expired for ${station.Name}")
                        stopSession(session)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    Log.e(TAG, "Auto-stop recording timer failed for ${station.Name}", t)
                }
            }
        }

        // Start independent background recording stream on dedicated MAX_PRIORITY thread
        session.recordingThread = Thread({
            try {
                startIndependentRecordingStream(session)
            } catch (t: Throwable) {
                Log.e(TAG, "Fatal error in recording thread for ${station.Name}", t)
                session.markFailure(
                    RecordingScheduleFailureReason.UNEXPECTED_ERROR,
                    t.message ?: t.javaClass.simpleName
                )
                stopSession(session)
            }
        }, "AMARadio-Recorder-Thread-${session.id}").apply {
            priority = Thread.MAX_PRIORITY
            start()
        }

        return session
    }

    private inline fun updateStateIfActive(
        session: RecordingSession,
        transform: (RecordingState) -> RecordingState
    ) {
        synchronized(sessionLock) {
            if (activeSession === session && session.isActive) {
                _recordingState.value = transform(_recordingState.value)
            }
        }
    }

    private fun startIndependentRecordingStream(session: RecordingSession) {
        val station = session.station
        val isolatedClient = try {
            okhttp3.OkHttpClient.Builder()
                .connectionPool(okhttp3.ConnectionPool(2, 5, TimeUnit.MINUTES))
                .dispatcher(okhttp3.Dispatcher().apply { maxRequestsPerHost = 2 })
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(0, TimeUnit.MILLISECONDS)
                .build()
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to create OkHttpClient for ${station.Name}", t)
            session.markFailure(
                RecordingScheduleFailureReason.NETWORK_OR_STREAM_ERROR,
                t.message ?: t.javaClass.simpleName
            )
            stopSession(session)
            return
        }
        session.httpClient = isolatedClient

        val userAgent = try {
            com.ounben.amaradio.Utils.getUserAgent(context)
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to resolve User-Agent, using fallback", t)
            "AMARadio"
        }

        if (station.StreamUrl.lowercase().contains(".m3u8") || station.Hls == 1) {
            recordViaHls(session, isolatedClient, station.StreamUrl, userAgent)
            return
        }

        var currentStreamUrl = station.StreamUrl
        var reconnectAttempts = 0
        val maxReconnectAttempts = if (session.isScheduled) 10 else 5
        val reconnectDelayMs = if (session.isScheduled) 3000L else 2000L

        while (session.isActive) {
            var detectedHlsUrl: String? = null

            try {
                val request = try {
                    okhttp3.Request.Builder()
                        .url(currentStreamUrl)
                        .header("User-Agent", userAgent)
                        .build()
                } catch (e: IllegalArgumentException) {
                    Log.e(TAG, "Invalid stream URL for ${station.Name}: '$currentStreamUrl'", e)
                    session.markFailure(
                        RecordingScheduleFailureReason.INVALID_STREAM_URL,
                        currentStreamUrl
                    )
                    stopSession(session)
                    break
                }
                isolatedClient.newCall(request).execute().use { response ->
                    if (!session.isActive) return
                    if (!response.isSuccessful) {
                        Log.w("RecordManager", "Recording connection attempt returned HTTP ${response.code}")
                        reconnectAttempts++
                        if (reconnectAttempts > maxReconnectAttempts) {
                            session.markFailure(
                                RecordingScheduleFailureReason.NETWORK_OR_STREAM_ERROR,
                                "HTTP ${response.code}"
                            )
                            stopSession(session)
                            return
                        }
                        try { Thread.sleep(reconnectDelayMs) } catch (_: Exception) {}
                        return@use
                    }

                    reconnectAttempts = 0
                    val finalUrl = response.request.url.toString()
                    val contentType = response.header("Content-Type")
                    Log.i("RecordManager", "Connected to ${station.Name}. HTTP ${response.code}, Content-Type: $contentType, URL: $finalUrl")
                    val rawStream: InputStream = response.body.byteStream()

                    if (!session.initialFormatDetected) {
                        val peekBuffer = ByteArray(16384)
                        var bytesRead = 0
                        while (bytesRead < peekBuffer.size && session.isActive) {
                            val r = rawStream.read(peekBuffer, bytesRead, peekBuffer.size - bytesRead)
                            if (r == -1) break
                            bytesRead += r
                        }
                        if (!session.isActive) return@use
                        val sampleBytes = peekBuffer.copyOf(bytesRead)

                        // Dynamic HLS detection: many TV / AAC streams serve an HLS playlist without
                        // `Hls == 1` in the DB or `.m3u8` in the initial URL (e.g. after HTTP redirects).
                        if (HlsResolver.isHlsPlaylistResponse(finalUrl, contentType, sampleBytes)) {
                            Log.i("RecordManager", "Dynamically detected HLS playlist for ${station.Name} at $finalUrl")
                            detectedHlsUrl = finalUrl
                            return@use
                        }

                        // Check if response is a PLS/M3U playlist instead of raw audio
                        val resolvedUrl = resolvePlaylistStreamUrl(isolatedClient, userAgent, finalUrl, contentType, sampleBytes)
                        if (resolvedUrl != null && resolvedUrl != currentStreamUrl) {
                            Log.i("RecordManager", "Resolved playlist for ${station.Name}: $currentStreamUrl -> $resolvedUrl")
                            if (resolvedUrl.lowercase().contains(".m3u8")) {
                                detectedHlsUrl = resolvedUrl
                                return@use
                            }
                            currentStreamUrl = resolvedUrl
                            return@use
                        }

                        val detectedFormat = FormatParser.detectFormat(station.Codec, contentType, sampleBytes)
                        Log.i("RecordManager", "Detected format for ${station.Name}: ${detectedFormat.extension} (${detectedFormat.mimeType})")
                        val writer = MediaWriter(context, station.Name, detectedFormat)

                        if (!writer.openStream(station.StationUuid)) {
                            Log.e("RecordManager", "Failed to open MediaWriter stream for ${station.Name}")
                            session.markFailure(RecordingScheduleFailureReason.STORAGE_WRITE_ERROR)
                            stopSession(session)
                            return
                        }

                        session.mediaWriter = writer
                        session.initialFormatDetected = true
                        val uiExt = when (detectedFormat) {
                            FormatParser.AudioFormat.AAC,
                            FormatParser.AudioFormat.AAC_PLUS,
                            FormatParser.AudioFormat.MPEG_TS -> FormatParser.AudioFormat.M4A.extension
                            else -> detectedFormat.extension
                        }
                        updateStateIfActive(session) { it.copy(formatExtension = uiExt) }

                        if (bytesRead > 0) {
                            writer.write(peekBuffer, bytesRead)
                        }
                    }

                    if (!session.isActive) return@use
                    val writer = session.mediaWriter ?: return@use
                    val decoupledRecorder = ThreadDecoupledRecorder(
                        inputStream = rawStream,
                        mediaWriter = writer,
                        onBytesWritten = { addedBytes ->
                            val elapsed = System.currentTimeMillis() - session.startTimeMs
                            updateStateIfActive(session) {
                                it.copy(
                                    durationMs = elapsed,
                                    fileSizeBytes = it.fileSizeBytes + addedBytes
                                )
                            }
                        },
                        onDiskError = { e ->
                            Log.e(TAG, "Storage full or disk write failed", e)
                            session.markFailure(
                                RecordingScheduleFailureReason.STORAGE_WRITE_ERROR,
                                e.localizedMessage.orEmpty()
                            )
                            val errMsg = try {
                                context.getString(R.string.database_error_no_space)
                            } catch (_: Exception) {
                                e.localizedMessage ?: "Disk write failed"
                            }
                            updateStateIfActive(session) {
                                it.copy(error = errMsg)
                            }
                            stopSession(session)
                        }
                    )

                    session.activeDecoupledRecorder = decoupledRecorder
                    if (session.isActive) {
                        try {
                            decoupledRecorder.start()
                        } finally {
                            session.activeDecoupledRecorder = null
                        }
                    }
                }

                if (!session.isActive) break
                detectedHlsUrl?.let { hlsUrl ->
                    recordViaHls(session, isolatedClient, hlsUrl, userAgent)
                    return
                }
            } catch (t: Throwable) {
                if (!session.isActive) break
                Log.w(TAG, "Recording stream disconnected: ${t.message}. Reconnecting in ${reconnectDelayMs}ms (attempt ${reconnectAttempts + 1}/$maxReconnectAttempts)...", t)
                reconnectAttempts++
                if (reconnectAttempts > maxReconnectAttempts) {
                    Log.e(TAG, "Max reconnect attempts reached for ${station.Name}")
                    session.markFailure(
                        RecordingScheduleFailureReason.NETWORK_OR_STREAM_ERROR,
                        t.message ?: t.javaClass.simpleName
                    )
                    stopSession(session)
                    break
                }
                try { Thread.sleep(reconnectDelayMs) } catch (_: InterruptedException) { break }
            }
        }
    }

    private fun recordViaHls(
        session: RecordingSession,
        httpClient: okhttp3.OkHttpClient,
        hlsUrl: String,
        userAgent: String
    ) {
        val station = session.station
        try {
            HlsResolver.recordHlsStream(
                httpClient = httpClient,
                m3u8Url = hlsUrl,
                userAgent = userAgent,
                isRecording = { session.isActive },
                onAudioData = { data, len ->
                    if (!session.isActive) return@recordHlsStream
                    if (!session.initialFormatDetected) {
                        val detectedFormat = FormatParser.detectFormat(station.Codec, "audio/aac", data.copyOf(minOf(len, 16384)))
                        val writer = MediaWriter(context, station.Name, detectedFormat, isHls = true)
                        if (writer.openStream(station.StationUuid)) {
                            session.mediaWriter = writer
                            session.initialFormatDetected = true
                            updateStateIfActive(session) {
                                it.copy(formatExtension = FormatParser.AudioFormat.M4A.extension)
                            }
                        } else {
                            Log.e(TAG, "Failed to open HLS MediaWriter stream for ${station.Name}")
                            session.markFailure(RecordingScheduleFailureReason.STORAGE_WRITE_ERROR)
                            stopSession(session)
                            return@recordHlsStream
                        }
                    }
                    try {
                        session.mediaWriter?.write(data, len)
                    } catch (t: Throwable) {
                        Log.e(TAG, "HLS disk write failed for ${station.Name}", t)
                        session.markFailure(
                            RecordingScheduleFailureReason.STORAGE_WRITE_ERROR,
                            t.localizedMessage.orEmpty()
                        )
                        val errMsg = try {
                            context.getString(R.string.database_error_no_space)
                        } catch (_: Exception) {
                            t.localizedMessage ?: "Disk write failed"
                        }
                        updateStateIfActive(session) { it.copy(error = errMsg) }
                        stopSession(session)
                        return@recordHlsStream
                    }
                    val elapsed = System.currentTimeMillis() - session.startTimeMs
                    updateStateIfActive(session) {
                        it.copy(
                            durationMs = elapsed,
                            fileSizeBytes = it.fileSizeBytes + len
                        )
                    }
                }
            )
            if (session.isActive) {
                stopSession(session)
            }
        } catch (t: Throwable) {
            Log.e(TAG, "HLS recording loop failed for ${station.Name}", t)
            session.markFailure(
                RecordingScheduleFailureReason.NETWORK_OR_STREAM_ERROR,
                t.message ?: t.javaClass.simpleName
            )
            stopSession(session)
        }
    }

    private fun resolvePlaylistStreamUrl(
        client: okhttp3.OkHttpClient,
        userAgent: String,
        url: String,
        contentType: String?,
        sampleBytes: ByteArray
    ): String? {
        return try {
            val isPlsOrM3u = url.lowercase().endsWith(".pls") ||
                url.lowercase().endsWith(".m3u") ||
                (contentType != null && (contentType.contains("scpls") || contentType.contains("mpegurl") || contentType.contains("playlist")))

            val text = String(sampleBytes, Charsets.UTF_8)
            // Do not treat HLS playlists as simple M3U redirect lists
            if (text.contains("#EXT-X-", ignoreCase = true)) return null

            if (text.contains("[playlist]") || text.contains("File1=", ignoreCase = true)) {
                val fileMatch = Regex("""File1\s*=\s*(https?://[^\s\r\n]+)""", RegexOption.IGNORE_CASE).find(text)
                if (fileMatch != null) return fileMatch.groupValues[1].trim()
            } else if (text.contains("#EXTM3U") || text.lines().any { it.trim().startsWith("http") }) {
                val line = text.lines().firstOrNull { it.trim().startsWith("http") }
                if (line != null) return line.trim()
            }

            if (isPlsOrM3u) {
                try {
                    val req = okhttp3.Request.Builder().url(url).header("User-Agent", userAgent).build()
                    client.newCall(req).execute().use { res ->
                        if (!res.isSuccessful) {
                            Log.w(TAG, "Playlist fetch returned HTTP ${res.code} for $url")
                            return null
                        }
                        val bodyText = res.body?.string() ?: ""
                        val fileMatch = Regex("""File1\s*=\s*(https?://[^\s\r\n]+)""", RegexOption.IGNORE_CASE).find(bodyText)
                        if (fileMatch != null) return fileMatch.groupValues[1].trim()
                        val line = bodyText.lines().firstOrNull { it.trim().startsWith("http") }
                        if (line != null) return line.trim()
                    }
                } catch (t: Throwable) {
                    Log.w(TAG, "Failed to fetch playlist $url: ${t.message}", t)
                }
            }

            null
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to resolve playlist URL $url: ${t.message}", t)
            null
        }
    }

    fun stopRecording() {
        val sessionToStop = synchronized(sessionLock) {
            activeSession?.stoppedByUser = true
            detachActiveSessionLocked(stopForegroundService = true)
        } ?: return
        finalizeDetachedSessionAsync(sessionToStop)
    }

    /**
     * Atomically stops the active recording ONLY if it matches the exact [sessionId] (and, when
     * provided, [scheduleId]). Prevents stale backup stop alarms from ever interrupting a newer
     * recording session.
     */
    fun stopRecordingIfMatches(sessionId: Long, scheduleId: String?): Boolean {
        if (sessionId <= 0L) return false
        val sessionToStop = synchronized(sessionLock) {
            val current = activeSession ?: return false
            if (current.id != sessionId) return false
            if (!scheduleId.isNullOrBlank() && current.scheduleId != scheduleId) return false
            detachActiveSessionLocked(stopForegroundService = true)
        } ?: return false
        finalizeDetachedSessionAsync(sessionToStop)
        return true
    }

    private fun stopSession(session: RecordingSession) {
        val sessionToStop = synchronized(sessionLock) {
            if (activeSession !== session) return
            detachActiveSessionLocked(stopForegroundService = true)
        } ?: return
        finalizeDetachedSessionAsync(sessionToStop)
    }

    private fun detachActiveSessionLocked(stopForegroundService: Boolean): RecordingSession? {
        val session = activeSession ?: return null
        activeSession = null
        session.isActive = false
        try { session.autoStopJob?.cancel() } catch (e: Exception) { Log.w(TAG, "Failed to cancel autoStopJob", e) }
        session.autoStopJob = null

        val detachedScheduleId = session.scheduleId
        if (!detachedScheduleId.isNullOrBlank()) {
            try {
                RecordingScheduleManager
                    .getInstance(context)
                    .cancelStopAlarm(detachedScheduleId)
            } catch (t: Throwable) {
                Log.w(TAG, "Failed to cancel backup stop alarm for schedule [$detachedScheduleId]", t)
            }
        }

        try { session.activeDecoupledRecorder?.stop() } catch (e: Exception) { Log.w(TAG, "Failed to stop decoupledRecorder", e) }
        try { session.httpClient?.dispatcher?.cancelAll() } catch (e: Exception) { Log.w(TAG, "Failed to cancel OkHttp calls", e) }
        try { session.recordingThread?.interrupt() } catch (e: Exception) { Log.w(TAG, "Failed to interrupt recordingThread", e) }

        if (stopForegroundService) {
            _recordingState.value = RecordingState(isRecording = false)
            try {
                RecordService.stopService(context)
            } catch (t: Throwable) {
                Log.w(TAG, "Failed to stop RecordService", t)
            }
            if (session.isScheduled && session.playAudio && !session.stoppedByUser) {
                try {
                    val currentStation = PlayerServiceUtil.getCurrentStation()
                    if (PlayerServiceUtil.isPlaying() && currentStation?.StationUuid == session.station.StationUuid) {
                        Log.i(
                            RECORDING_SCHEDULE_TAG,
                            "Stopping scheduled audio playback for '${session.station.Name}' after recording finished"
                        )
                        PlayerServiceUtil.stop()
                    }
                } catch (t: Throwable) {
                    Log.w(RECORDING_SCHEDULE_TAG, "Failed stopping scheduled audio playback", t)
                }
            }
        }
        return session
    }

    private fun finalizeDetachedSessionAsync(session: RecordingSession) {
        recordScope.launch {
            finalizeDetachedSessionBlocking(session)
        }
    }

    private suspend fun finalizeDetachedSessionBlocking(session: RecordingSession) {
        var savedSuccessfully = false
        try {
            val thread = session.recordingThread
            if (thread != null && thread !== Thread.currentThread()) {
                try {
                    thread.join(5000L)
                } catch (_: InterruptedException) {
                    Log.d(TAG, "Interrupted while waiting for recording thread ${session.id}")
                }
            }
            val writer = session.mediaWriter
            val chapters = synchronized(session.trackChapters) { session.trackChapters.toList() }
            session.mediaWriter = null
            if (writer != null) {
                val hadRecordedAudio = writer.hasRecordedAudio()
                val result = writer.finalizeFile(session.station.StationUuid)
                if (result != null) {
                    savedSuccessfully = saveRecordingToDatabaseBlocking(session.station, session.startTimeMs, result, chapters)
                    if (!savedSuccessfully) {
                        session.markFailure(RecordingScheduleFailureReason.STORAGE_WRITE_ERROR, "Database save failed")
                    }
                } else {
                    Log.w(TAG, "Finalizing recording produced no output for ${session.station.Name} (hadRecordedAudio=$hadRecordedAudio)")
                    session.markFailure(
                        if (hadRecordedAudio) {
                            RecordingScheduleFailureReason.STORAGE_WRITE_ERROR
                        } else {
                            RecordingScheduleFailureReason.EMPTY_RECORDING
                        }
                    )
                }
            } else {
                Log.w(TAG, "Recording session [session=${session.id}] '${session.station.Name}' ended without writing any audio")
                session.markFailure(RecordingScheduleFailureReason.EMPTY_RECORDING)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to finalize recording session for ${session.station.Name}", t)
            session.markFailure(
                RecordingScheduleFailureReason.UNEXPECTED_ERROR,
                t.message ?: t.javaClass.simpleName
            )
        } finally {
            val isStorageError = session.failureReason == RecordingScheduleFailureReason.STORAGE_WRITE_ERROR
            if (!savedSuccessfully && (!session.stoppedByUser || isStorageError)) {
                val reason = session.failureReason ?: RecordingScheduleFailureReason.EMPTY_RECORDING
                val detail = session.failureDetail
                if (session.isScheduled) {
                    Log.e(
                        RECORDING_SCHEDULE_TAG,
                        "Scheduled recording [${session.scheduleId}] [session=${session.id}] '${session.station.Name}' ended without saved file (reason=$reason, detail=$detail)"
                    )
                    try {
                        RecordingScheduleManager.getInstance(context).recordFailure(
                            scheduleId = session.scheduleId.orEmpty(),
                            stationUuid = session.station.StationUuid,
                            stationName = session.station.Name,
                            iconUrl = session.station.IconUrl,
                            scheduledStartTimeMs = if (session.scheduledStartTimeMs > 0L) session.scheduledStartTimeMs else session.startTimeMs,
                            scheduledEndTimeMs = session.plannedEndTimeMs,
                            reason = reason,
                            detail = detail
                        )
                    } catch (t: Throwable) {
                        Log.e(RECORDING_SCHEDULE_TAG, "Failed persisting scheduled recording failure", t)
                    }
                } else {
                    Log.e(
                        TAG,
                        "Recording [session=${session.id}] '${session.station.Name}' failed (reason=$reason, detail=$detail)"
                    )
                    withContext(Dispatchers.Main) {
                        try {
                            val failedLabel = context.getString(R.string.recording_failed)
                            val reasonLabel = context.getString(reason.messageResId())
                            val msg = if (reasonLabel == failedLabel) {
                                failedLabel
                            } else {
                                "$failedLabel: $reasonLabel"
                            }
                            showAppToast(context, msg)
                        } catch (t: Throwable) {
                            Log.w(TAG, "Failed showing recording error toast", t)
                        }
                    }
                }
            } else if (session.isScheduled && savedSuccessfully) {
                Log.i(
                    RECORDING_SCHEDULE_TAG,
                    "Scheduled recording [${session.scheduleId}] [session=${session.id}] '${session.station.Name}' completed and saved"
                )
            }
        }
    }

    private suspend fun saveRecordingToDatabaseBlocking(
        station: DataRadioStation,
        recordingStartTimeMs: Long,
        result: MediaWriter.RecordingResult,
        chapters: List<Pair<String, Long>>
    ): Boolean {
        return try {
            val userDb = AMARadioUserDatabase.getDatabase(context)
            val recordDao = userDb.recordDao()

            val recordId = recordDao.insertRecord(
                RecordEntity(
                    StationUuid = station.StationUuid,
                    Name = station.Name,
                    Url = station.StreamUrl,
                    Homepage = station.HomePageUrl,
                    Favicon = station.IconUrl,
                    Country = station.Country,
                    CountryCode = station.CountryCode,
                    Subcountry = station.State,
                    Tags = station.TagsAll,
                    Language = station.Language,
                    Codec = station.Codec,
                    Bitrate = station.Bitrate,
                    Votes = station.Votes,
                    clickcount = station.ClickCount,
                    ClickTrend = station.ClickTrend,
                    Hls = station.Hls,
                    LastChangeTime = station.LastChangeTime,
                    Creation = station.Creation,
                    ChangeUuid = station.ChangeUuid,
                    LastCheckOkTime = station.LastCheckOkTime,
                    fileUri = result.uri.toString(),
                    timestamp = recordingStartTimeMs,
                    durationMs = result.durationMs,
                    fileSizeBytes = result.fileSizeBytes,
                    format = result.format.extension
                )
            )

            if (recordId > 0) {
                val trackEntities = chapters.map { (title, offset) ->
                    RecordTrackEntity(
                        recordId = recordId,
                        trackTitle = title,
                        offsetMs = offset,
                        timestamp = recordingStartTimeMs + offset
                    )
                }
                if (trackEntities.isNotEmpty()) {
                    recordDao.insertTracks(trackEntities)
                }
                withContext(Dispatchers.Main) {
                    try {
                        val toastRes = if (result.savedToFallback) {
                            R.string.recording_saved_app_storage
                        } else {
                            R.string.notify_recording_saved
                        }
                        Utils.showToast(context, toastRes)
                    } catch (t: Throwable) {
                        Log.w(TAG, "Failed to show recording saved toast", t)
                    }
                    Unit
                }
                true
            } else {
                false
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.e(TAG, "Error saving recording to DB", t)
            false
        }
    }

    companion object {
        private const val TAG = "RecordManager"

        @Volatile
        private var instance: RecordManager? = null

        fun getInstance(context: Context): RecordManager {
            return instance ?: synchronized(this) {
                instance ?: RecordManager(context.applicationContext).also { instance = it }
            }
        }
    }
}
