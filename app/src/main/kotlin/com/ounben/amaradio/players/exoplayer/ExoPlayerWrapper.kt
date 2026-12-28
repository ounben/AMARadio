package com.ounben.amaradio.players.exoplayer

import android.content.Context
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.Network
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.core.net.toUri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Metadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.MediaCodecAudioRenderer
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.hls.DefaultHlsExtractorFactory
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory
import androidx.media3.exoplayer.upstream.DefaultBandwidthMeter
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.preference.PreferenceManager
import com.ounben.amaradio.AMARadioApp
import com.ounben.amaradio.R
import com.ounben.amaradio.Utils
import com.ounben.amaradio.audio.StationAudioManager
import com.ounben.amaradio.players.PlayState
import com.ounben.amaradio.players.PlayerWrapper
import com.ounben.amaradio.station.live.ShoutcastInfo
import com.ounben.amaradio.station.live.StreamLiveInfo
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import java.util.Locale
import java.util.concurrent.TimeUnit

@UnstableApi
class ExoPlayerWrapper(private val context: Context, looper: Looper) : PlayerWrapper, TransferListener, IcyDataSource.IcyDataSourceListener {
    private var internalPlayer: ExoPlayer
    private var stateListener: PlayerWrapper.PlayListener? = null
    private var streamUrl: String? = null
    private var bandwidthMeter: DefaultBandwidthMeter? = null
    
    private var bytesTransferred: Long = 0
    override val currentPlaybackTransferredBytes: Long
        get() = bytesTransferred
    
    private var isHls = false
    private var isPlayingFlag = false
    private val playerThreadHandler = Handler(looper)
    private var audioSource: MediaSource? = null
    private var currentVolume = 1.0f
    private var fullStopTask: Runnable? = null
    private val streamConnectionPool = ConnectionPool()

    @Volatile
    private var lastNetwork: Network? = null
    @Volatile
    private var networkLost: Boolean = false
    @Volatile
    private var isNetworkCallbackRegistered: Boolean = false
    @Volatile
    private var isAwaitingNetworkReconnect: Boolean = false
    
    private var playbackStartTime: Long = 0
    private var stationName: String? = null
    private var lastMetadataTrackKey: String? = null
    @Volatile
    private var currentStationUuid: String? = null

    private val stationAudioManager: StationAudioManager =
        (context.applicationContext as AMARadioApp).stationAudioManager

    private val volumeNormalizationProcessor = VolumeNormalizationAudioProcessor { uuid, learnedGainDb ->
        stationAudioManager.saveLearnedGainDb(uuid, learnedGainDb)
    }

    private val stationAudioListener = object : StationAudioManager.Listener {
        override fun onAutoNormalizationChanged(enabled: Boolean) {
            volumeNormalizationProcessor.setAutoNormalizationEnabled(enabled)
        }

        override fun onStationManualGainChanged(stationUuid: String, manualGainDb: Float) {
            if (stationUuid == currentStationUuid) {
                volumeNormalizationProcessor.setManualGainDb(manualGainDb)
            }
        }

        override fun onSettingsLoaded() {
            val uuid = currentStationUuid ?: return
            volumeNormalizationProcessor.setManualGainDb(stationAudioManager.getManualGainDb(uuid))
        }
    }

    fun setCurrentStationUuid(stationUuid: String?) {
        currentStationUuid = stationUuid
        val manualGainDb = stationAudioManager.getManualGainDb(stationUuid)
        val learnedGainDb = stationAudioManager.getLearnedGainDb(stationUuid)
        volumeNormalizationProcessor.setAutoNormalizationEnabled(stationAudioManager.isAutoNormalizationEnabled.value)
        volumeNormalizationProcessor.setStation(stationUuid, manualGainDb, learnedGainDb)
    }

    private fun cancelStopTask() {
        fullStopTask?.let {
            playerThreadHandler.removeCallbacks(it)
            fullStopTask = null
        }
    }

    private fun evictStreamPoolAsync() {
        Thread({
            try {
                streamConnectionPool.evictAll()
            } catch (_: Throwable) {}
        }, "ExoPlayerPoolEvict").start()
    }

    private fun registerNetworkCallbackIfNeeded() {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        val activeNetwork = try { cm.activeNetwork } catch (_: Exception) { null }
        if (isNetworkCallbackRegistered) {
            if (activeNetwork != null) {
                lastNetwork = activeNetwork
                networkLost = false
            }
            return
        }
        lastNetwork = activeNetwork
        networkLost = (activeNetwork == null)
        try {
            cm.registerDefaultNetworkCallback(networkCallback)
            isNetworkCallbackRegistered = true
        } catch (e: Exception) {
            isNetworkCallbackRegistered = false
            if (Utils.isDebug) Log.w("ExoPlayerWrapper", "Failed to register network callback", e)
        }
    }

    private fun unregisterNetworkCallback() {
        if (!isNetworkCallbackRegistered) return
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        try { cm?.unregisterNetworkCallback(networkCallback) } catch (_: Exception) {}
        isNetworkCallbackRegistered = false
        lastNetwork = null
        networkLost = false
    }

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            playerThreadHandler.post {
                val previousNetwork = lastNetwork
                val isRealNetworkChange = (previousNetwork != null && previousNetwork != network) || networkLost
                lastNetwork = network
                networkLost = false

                val awaitingReconnect = fullStopTask != null || isAwaitingNetworkReconnect
                if (isRealNetworkChange || awaitingReconnect) {
                    evictStreamPoolAsync()
                }

                val currentSource = audioSource ?: return@post
                val playbackState = internalPlayer.playbackState
                val isStalledOrIdle = playbackState == Player.STATE_BUFFERING || playbackState == Player.STATE_IDLE
                val shouldReconnectForHandover = isRealNetworkChange && internalPlayer.playWhenReady && isStalledOrIdle

                if (awaitingReconnect || shouldReconnectForHandover) {
                    Log.i(
                        "ExoPlayerWrapper",
                        "Network available (change=$isRealNetworkChange, awaiting=$awaitingReconnect, state=$playbackState). Resuming playback."
                    )
                    isAwaitingNetworkReconnect = false
                    cancelStopTask()
                    internalPlayer.setMediaSource(currentSource, true)
                    internalPlayer.prepare()
                    internalPlayer.playWhenReady = true
                }
            }
        }

        override fun onLost(network: Network) {
            evictStreamPoolAsync()
            playerThreadHandler.post {
                if (lastNetwork == null || lastNetwork == network) {
                    networkLost = true
                    Log.i("ExoPlayerWrapper", "Active network lost ($network). Evicted stream connection pool.")
                }
            }
        }
    }

    init {
        val attributedContext = Utils.getAttributedContext(context)
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                2500,  // minBufferMs (Standard for Radio)
                15000, // maxBufferMs
                1000,  // bufferForPlaybackMs
                1500   // bufferForPlaybackAfterRebufferMs
            )
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()

        val app = attributedContext.applicationContext as AMARadioApp
        val icyFactory = RadioDataSourceFactory(app.httpClient, this, this, false)

        val strictMediaSourceFactory = DefaultMediaSourceFactory(attributedContext, Media3Utils.getRadioExtractorsFactory())
            .setDataSourceFactory(icyFactory)

        volumeNormalizationProcessor.setAutoNormalizationEnabled(stationAudioManager.isAutoNormalizationEnabled.value)
        stationAudioManager.addListener(stationAudioListener)

        val renderersFactory = object : DefaultRenderersFactory(attributedContext) {
            override fun buildAudioRenderers(
                context: Context,
                extensionRendererMode: Int,
                mediaCodecSelector: MediaCodecSelector,
                enableDecoderFallback: Boolean,
                audioSink: AudioSink,
                eventHandler: Handler,
                eventListener: AudioRendererEventListener,
                out: ArrayList<Renderer>
            ) {
                // Avoid Media3 1.11.1 codec release leak on Android 15+ (removeMediaCodec() without
                // try/finally before codec.release()); loudness & DRC are handled in-app.
                out.add(
                    MediaCodecAudioRenderer(
                        context,
                        getCodecAdapterFactory(),
                        mediaCodecSelector,
                        enableDecoderFallback,
                        eventHandler,
                        eventListener,
                        audioSink,
                        /* loudnessCodecController = */ null
                    )
                )
            }

            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean
            ): androidx.media3.exoplayer.audio.AudioSink {
                return DefaultAudioSink.Builder(context)
                    .setAudioProcessors(arrayOf(volumeNormalizationProcessor))
                    .setEnableFloatOutput(false)
                    .build()
            }
        }.apply {
            setEnableDecoderFallback(true)
        }

        internalPlayer = ExoPlayer.Builder(attributedContext, renderersFactory)
            .setLooper(looper)
            .setAudioAttributes(audioAttributes, false)
            .setLoadControl(loadControl)
            .setMediaSourceFactory(strictMediaSourceFactory)
            .build().apply {
                try {
                    trackSelectionParameters = trackSelectionParameters
                        .buildUpon()
                        .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true)
                        .build()
                    Log.d("ExoPlayerWrapper", "Video tracks disabled for audio-only playback")
                } catch (t: Throwable) {
                    Log.w("ExoPlayerWrapper", "Failed to disable video tracks on ExoPlayer", t)
                }
            }

        // Pre-allocate a valid audioSessionId synchronously on init so PlayerService can
        // broadcast ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION during PrePlaying before the
        // very first AudioTrack starts outputting samples on cold start.
        try {
            val am = attributedContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            val preAllocatedId = am?.generateAudioSessionId() ?: C.AUDIO_SESSION_ID_UNSET
            if (preAllocatedId != C.AUDIO_SESSION_ID_UNSET && preAllocatedId > 0) {
                internalPlayer.audioSessionId = preAllocatedId
            }
        } catch (t: Throwable) {
            Log.w("ExoPlayerWrapper", "Failed to pre-allocate audioSessionId", t)
        }
        
        internalPlayer.addListener(PlayerEventListener())
    }

    override fun playRemote(httpClient: OkHttpClient, streamUrl: String, context: Context, metadata: MediaMetadata?) {
        playRemote(httpClient, streamUrl, context, metadata, false)
    }

    override fun playRemote(httpClient: OkHttpClient, streamUrl: String, context: Context, metadata: MediaMetadata?, forceHls: Boolean) {
        val attributedContext = Utils.getAttributedContext(context)
        this.streamUrl = streamUrl
        this.stationName = metadata?.station?.toString() ?: metadata?.title?.toString()
        this.lastMetadataTrackKey = null
        isHls = forceHls || Utils.urlIndicatesHlsStream(streamUrl)
        bytesTransferred = 0
        isAwaitingNetworkReconnect = false
        cancelStopTask()

        playerThreadHandler.post {
            isAwaitingNetworkReconnect = false
            internalPlayer.stop()
            
            if (metadata != null) {
                internalPlayer.playlistMetadata = metadata
            }

            // REMOVED delay. Reset immediately.
            if (streamUrl != this@ExoPlayerWrapper.streamUrl) return@post
            
            internalPlayer.clearMediaItems()

            if (bandwidthMeter == null) {
                bandwidthMeter = DefaultBandwidthMeter.Builder(attributedContext).build()
            }
            
            val sharedPref = PreferenceManager.getDefaultSharedPreferences(attributedContext)
            val connectTimeout = try { sharedPref.getInt("stream_connect_timeout", 5).toLong() } catch (_: Exception) { 5L }
            val readTimeout = try { sharedPref.getInt("stream_read_timeout", 8).toLong() } catch (_: Exception) { 8L }

            val dedicatedClient = httpClient.newBuilder()
                .connectionPool(streamConnectionPool)
                .addInterceptor { chain ->
                    val request = chain.request()
                    if (request.method == "HEAD") {
                        chain.proceed(request.newBuilder().method("GET", null).build())
                    } else {
                        chain.proceed(request)
                    }
                }
                .connectTimeout(connectTimeout, TimeUnit.SECONDS)
                .readTimeout(readTimeout, TimeUnit.SECONDS)
                .build()

            val mediaItem = Media3Utils.buildLiveMediaItem(streamUrl.toUri(), metadata)
            val baseFactory = RadioDataSourceFactory(dedicatedClient, this, this, isHls)
            val errorHandlingPolicy = CustomLoadErrorHandlingPolicy()

            val audioSource = if (isHls) {
                Log.d("ExoPlayerWrapper", "Preparing HLS audio-only source (ignoreH264=true, chunkless=true): $streamUrl")
                HlsMediaSource.Factory(baseFactory)
                    .setLoadErrorHandlingPolicy(errorHandlingPolicy)
                    .setExtractorFactory(
                        DefaultHlsExtractorFactory(
                            DefaultTsPayloadReaderFactory.FLAG_IGNORE_H264_STREAM,
                            /* exposeCea608WhenMissingDeclarations = */ false
                        )
                    )
                    .setAllowChunklessPreparation(true)
                    .createMediaSource(mediaItem)
            } else {
                ProgressiveMediaSource.Factory(baseFactory, Media3Utils.getRadioExtractorsFactory())
                    .setLoadErrorHandlingPolicy(errorHandlingPolicy)
                    .setContinueLoadingCheckIntervalBytes(32 * 1024)
                    .createMediaSource(mediaItem)
            }

            this@ExoPlayerWrapper.audioSource = audioSource
            playbackStartTime = SystemClock.elapsedRealtime()
            internalPlayer.volume = currentVolume
            internalPlayer.setMediaSource(audioSource, true)
            internalPlayer.prepare()
            internalPlayer.playWhenReady = true
            registerNetworkCallbackIfNeeded()
        }
    }

    override fun pause() {
        isAwaitingNetworkReconnect = false
        cancelStopTask()
        lastMetadataTrackKey = null
        playerThreadHandler.post {
            unregisterNetworkCallback()
            internalPlayer.playWhenReady = false
            internalPlayer.stop()
            isPlayingFlag = false
        }
    }

    override fun stop() {
        isAwaitingNetworkReconnect = false
        cancelStopTask()
        isPlayingFlag = false
        stationName = null
        lastMetadataTrackKey = null
        if (playerThreadHandler.looper.thread.isAlive) {
            playerThreadHandler.post {
                unregisterNetworkCallback()
                audioSource = null
                try {
                    internalPlayer.stop()
                    internalPlayer.clearMediaItems()
                } catch (e: Exception) {
                    if (Utils.isDebug) Log.e("ExoPlayerWrapper", "Error stopping player", e)
                }
                playbackStartTime = 0
            }
        }
    }

    override fun release() {
        isAwaitingNetworkReconnect = false
        cancelStopTask()
        isPlayingFlag = false
        stationName = null
        lastMetadataTrackKey = null
        audioSource = null
        stationAudioManager.removeListener(stationAudioListener)
        unregisterNetworkCallback()
        evictStreamPoolAsync()
        if (playerThreadHandler.looper.thread.isAlive) {
            playerThreadHandler.post {
                try {
                    internalPlayer.stop()
                    internalPlayer.release()
                } catch (e: Exception) {
                    if (Utils.isDebug) Log.e("ExoPlayerWrapper", "Error releasing player", e)
                }
            }
        } else {
            try {
                internalPlayer.stop()
                internalPlayer.release()
            } catch (_: Exception) {}
        }
    }

    override fun isPlaying(): Boolean = isPlayingFlag && internalPlayer.playWhenReady

    override val player: Player
        get() = internalPlayer

    override val bufferedMs: Long
        get() {
            val pos = internalPlayer.bufferedPosition
            val current = internalPlayer.currentPosition
            return if (pos > current) pos - current else 0
        }

    override val audioSessionId: Int
        get() = internalPlayer.audioSessionId

    override val isLocal: Boolean = true

    override fun setVolume(newVolume: Float) {
        currentVolume = newVolume / 100f
        playerThreadHandler.post { internalPlayer.volume = currentVolume }
    }

    override fun setStateListener(listener: PlayerWrapper.PlayListener?) {
        stateListener = listener
    }

    override fun onDataSourceConnected() {
        bytesTransferred = 0
    }

    override fun onDataSourceConnectionLost() {
        resumeWhenNetworkConnected()
    }

    override fun onDataSourceConnectionLostIrrecoverably() {
        val messageId = if (!Utils.hasAnyConnection(context)) {
            R.string.error_no_connection
        } else {
            R.string.error_station_load
        }
        stateListener?.onPlayerError(messageId)
    }

    override fun onDataSourceShoutcastInfo(shoutcastInfo: ShoutcastInfo?) {
        stateListener?.onDataSourceShoutcastInfo(shoutcastInfo ?: return, isHls)
    }

    override fun onDataSourceStreamLiveInfo(streamLiveInfo: StreamLiveInfo) {
        stateListener?.onDataSourceStreamLiveInfo(streamLiveInfo)
    }

    override fun onDataSourceBytesRead(buffer: ByteArray, offset: Int, length: Int) {}

    private fun resumeWhenNetworkConnected() {
        val sharedPrefs = PreferenceManager.getDefaultSharedPreferences(context)
        val resumeWithin = try { sharedPrefs.getInt("settings_resume_within", 60) } catch (_: Exception) { 60 }
        if (resumeWithin > 0) {
            if (isAwaitingNetworkReconnect && fullStopTask != null) {
                return
            }
            isAwaitingNetworkReconnect = true
            val armStopTask = Runnable {
                if (!isAwaitingNetworkReconnect) return@Runnable
                cancelStopTask()
                fullStopTask = Runnable {
                    fullStopTask = null
                    isAwaitingNetworkReconnect = false
                    stop()
                    stateListener?.onPlayerError(R.string.giving_up_resume)
                }
                playerThreadHandler.postDelayed(fullStopTask!!, resumeWithin * 1000L)
                stateListener?.onPlayerWarning(R.string.warning_no_network_trying_resume)
            }
            if (Looper.myLooper() == playerThreadHandler.looper) {
                armStopTask.run()
            } else {
                playerThreadHandler.post(armStopTask)
            }
        } else {
            isAwaitingNetworkReconnect = false
            val failTask = Runnable {
                stop()
                stateListener?.onPlayerError(R.string.error_stream_reconnect_timeout)
            }
            if (Looper.myLooper() == playerThreadHandler.looper) {
                failTask.run()
            } else {
                playerThreadHandler.post(failTask)
            }
        }
    }

    override fun onTransferInitializing(source: androidx.media3.datasource.DataSource, dataSpec: DataSpec, isNetwork: Boolean) {}
    override fun onTransferStart(source: androidx.media3.datasource.DataSource, dataSpec: DataSpec, isNetwork: Boolean) {}
    override fun onBytesTransferred(source: androidx.media3.datasource.DataSource, dataSpec: DataSpec, isNetwork: Boolean, bytesTransferred: Int) {
        this.bytesTransferred += bytesTransferred.toLong()
    }
    override fun onTransferEnd(source: androidx.media3.datasource.DataSource, dataSpec: DataSpec, isNetwork: Boolean) {}

    private inner class CustomLoadErrorHandlingPolicy : DefaultLoadErrorHandlingPolicy() {
        private val sharedPrefs = PreferenceManager.getDefaultSharedPreferences(context)

        override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo): Long {
            val exception = loadErrorInfo.exception
            if (exception is HttpDataSource.InvalidContentTypeException) {
                stateListener?.onPlayerError(R.string.error_play_stream)
                return C.TIME_UNSET
            }
            if (!Utils.hasAnyConnection(context)) {
                val resumeWithinS = try { sharedPrefs.getInt("settings_resume_within", 60) } catch (_: Exception) { 60 }
                if (resumeWithinS > 0) {
                    resumeWhenNetworkConnected()
                    return C.TIME_UNSET
                }
            }
            return when (loadErrorInfo.errorCount) {
                1 -> 500L
                2 -> 1000L
                3 -> 2000L
                else -> 3000L
            }
        }

        override fun getMinimumLoadableRetryCount(dataType: Int): Int = 4
    }

    private inner class PlayerEventListener : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            isPlayingFlag = (playbackState == Player.STATE_READY || playbackState == Player.STATE_BUFFERING)
            if (playbackState == Player.STATE_READY && internalPlayer.playWhenReady && playbackStartTime == 0L) {
                playbackStartTime = SystemClock.elapsedRealtime()
            }
            when (playbackState) {
                Player.STATE_READY -> {
                    isAwaitingNetworkReconnect = false
                    cancelStopTask()
                    stateListener?.onStateChanged(if (internalPlayer.playWhenReady) PlayState.Playing else PlayState.Paused)
                }
                Player.STATE_BUFFERING -> stateListener?.onStateChanged(PlayState.PrePlaying)
                Player.STATE_IDLE -> {
                    if (!isAwaitingNetworkReconnect && fullStopTask == null) {
                        stateListener?.onStateChanged(PlayState.Idle)
                    }
                }
                Player.STATE_ENDED -> {
                    if (internalPlayer.playWhenReady && audioSource != null) {
                        Log.w("ExoPlayerWrapper", "Live stream ended unexpectedly (isHls=$isHls, url=$streamUrl)")
                        if (!Utils.hasAnyConnection(context)) {
                            resumeWhenNetworkConnected()
                            if (isAwaitingNetworkReconnect) {
                                stateListener?.onStateChanged(PlayState.PrePlaying)
                            }
                        } else {
                            stateListener?.onPlayerError(R.string.error_station_load)
                        }
                    } else {
                        stop()
                    }
                }
            }
        }

        override fun onAudioSessionIdChanged(audioSessionId: Int) {
            if (audioSessionId > 0) {
                stateListener?.onAudioSessionIdChanged(audioSessionId)
            }
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (!playWhenReady) {
                internalPlayer.stop()
                stateListener?.onStateChanged(PlayState.Paused)
            } else if (internalPlayer.playbackState == Player.STATE_READY) {
                stateListener?.onStateChanged(PlayState.Playing)
            }
        }

        override fun onTracksChanged(tracks: Tracks) {
            try {
                val videoGroups = tracks.groups.count { it.type == C.TRACK_TYPE_VIDEO }
                if (videoGroups > 0) {
                    val hasSelectedAudio = tracks.groups.any { it.type == C.TRACK_TYPE_AUDIO && it.isSelected }
                    val hasSelectedVideo = tracks.groups.any { it.type == C.TRACK_TYPE_VIDEO && it.isSelected }
                    if (hasSelectedVideo || !hasSelectedAudio) {
                        Log.w(
                            "ExoPlayerWrapper",
                            "Video-bearing stream track selection anomaly (videoGroups=$videoGroups, videoSelected=$hasSelectedVideo, audioSelected=$hasSelectedAudio, isHls=$isHls, url=$streamUrl)"
                        )
                    } else {
                        Log.i(
                            "ExoPlayerWrapper",
                            "Ignored $videoGroups video track group(s) in stream; playing audio-only (isHls=$isHls, url=$streamUrl)"
                        )
                    }
                }
            } catch (t: Throwable) {
                Log.w("ExoPlayerWrapper", "onTracksChanged diagnostics failed", t)
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            if (isAwaitingNetworkReconnect || fullStopTask != null) {
                Log.i(
                    "ExoPlayerWrapper",
                    "Deferring player error while awaiting network reconnect (code=${error.errorCodeName}, isHls=$isHls, url=$streamUrl)"
                )
                return
            }
            Log.e("ExoPlayerWrapper", "ExoPlayer error (code=${error.errorCodeName}, isHls=$isHls, url=$streamUrl)", error)
            val messageId = if (!Utils.hasAnyConnection(context)) {
                R.string.error_no_connection
            } else {
                when (error.errorCode) {
                    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT -> R.string.error_stream_reconnect_timeout
                    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                    PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
                    PlaybackException.ERROR_CODE_IO_INVALID_HTTP_CONTENT_TYPE,
                    PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND -> R.string.error_station_load
                    PlaybackException.ERROR_CODE_IO_CLEARTEXT_NOT_PERMITTED,
                    PlaybackException.ERROR_CODE_IO_UNSPECIFIED -> R.string.error_stream_url
                    else -> R.string.error_play_stream
                }
            }
            stateListener?.onPlayerError(messageId)
        }

        override fun onMetadata(metadata: Metadata) {
            // Process Ogg/Vorbis, Icecast headers, and ID3 frames (including HLS TIT1/TIT2/TPE1/TEXT/TXXX).
            // For progressive ICY (MP3/AAC), IcyInfo is ignored in MetadataHandler so IcyDataSource stays authoritative.
            try {
                MetadataHandler.handleMetadata(
                    metadata = metadata,
                    stationName = stationName,
                    onStreamLiveInfo = { liveInfo ->
                        lastMetadataTrackKey = liveInfo.title.trim().lowercase(Locale.ROOT)
                        onDataSourceStreamLiveInfo(liveInfo)
                    },
                    onShoutcastInfo = { onDataSourceShoutcastInfo(it) }
                )
            } catch (t: Throwable) {
                Log.w("ExoPlayerWrapper", "onMetadata dispatch failed", t)
            }
        }

        override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) {
            // Fallback for HLS or streams that surface metadata only via MediaMetadata.
            // Skip duplicate emission if onMetadata already emitted the same track (preserves richer ID3/JSON fields).
            try {
                MetadataHandler.handleMediaMetadata(
                    mediaMetadata = mediaMetadata,
                    stationName = stationName,
                    onStreamLiveInfo = { liveInfo ->
                        val key = liveInfo.title.trim().lowercase(Locale.ROOT)
                        if (key != lastMetadataTrackKey) {
                            lastMetadataTrackKey = key
                            onDataSourceStreamLiveInfo(liveInfo)
                        } else if (Utils.isDebug) {
                            Log.d("ExoPlayerWrapper", "Skipped duplicate MediaMetadata update for '${liveInfo.title}'")
                        }
                    }
                )
            } catch (t: Throwable) {
                Log.w("ExoPlayerWrapper", "onMediaMetadataChanged dispatch failed", t)
            }
        }
    }
}
