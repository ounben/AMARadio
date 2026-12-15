package com.ounben.amaradio.players

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.core.net.toUri
import com.ounben.amaradio.AMARadioApp
import com.ounben.amaradio.R
import com.ounben.amaradio.RadioBrowserServerManager
import com.ounben.amaradio.Utils
import com.ounben.amaradio.players.exoplayer.ExoPlayerWrapper
import com.ounben.amaradio.players.exoplayer.Media3Utils
import com.ounben.amaradio.station.DataRadioStation
import com.ounben.amaradio.station.live.ShoutcastInfo
import com.ounben.amaradio.station.live.StreamLiveInfo
import com.ounben.amaradio.cast.CastManager
import com.ounben.amaradio.cast.fcast.FCastManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class RadioPlayer(private val mainContext: Context) : PlayerWrapper.PlayListener {
    private val tag = "RadioPlayer"
    private val castTag = "ama_cast_radioplayer"

    interface PlayerListener {
        fun onStateChanged(status: PlayState, audioSessionId: Int)
        fun onAudioSessionIdChanged(audioSessionId: Int) {}
        fun onStationTransitionStarting()
        fun onPlayerWarning(messageId: Int)
        fun onPlayerError(messageId: Int)
        fun onBufferedTimeUpdate(bufferedMs: Long)
        fun foundShoutcastStream(bitrate: ShoutcastInfo?, isHls: Boolean)
        fun foundLiveStreamInfo(liveInfo: StreamLiveInfo)
        fun onPlayerCreated(player: androidx.media3.common.Player)
    }

    private var localPlayer: PlayerWrapper
    private var castPlayer: PlayerWrapper? = null
    private var fcastPlayer: PlayerWrapper? = null
    private var castObserverJob: kotlinx.coroutines.Job? = null
    private var currentPlayer: PlayerWrapper
    private var currentTargetMediaItem: androidx.media3.common.MediaItem? = null
    
    @Volatile
    private var currentStationUuid: String? = null
    
    private var streamName: String? = null
    private val playerThreadHandler: Handler
    private var playerListener: PlayerListener? = null
    
    private var pendingPlayRunnable: Runnable? = null
    
    @Volatile
    private var cachedAudioSessionId: Int = 0

    @Volatile
    var playState = PlayState.Idle
        private set
    
    @Volatile
    private var userWantPlaying = false

    @Volatile
    private var isPausing = false

    private var lastPlayingStateTime: Long = 0
    private val MIN_PLAYING_DURATION_BEFORE_REBUFFER_MS = 1500L

    private var lastStationURL: String? = null
    private var lastStreamName: String? = null
    private var lastStreamIsHls: Boolean = false
    private var reconnectAttempts = 0
    private val maxReconnectAttempts = 3

    private fun prepareNewStream() {
        if (Utils.isDebug) Log.d(tag, "Preparing fresh stream state (instance remains)")
        lastLiveInfo = null
        if (currentPlayer.isLocal) {
            currentPlayer.stop()
        }
    }

    private var lastLiveInfo: StreamLiveInfo? = null
    private var playStationTask: PlayStationTask? = null
    private var stationLoadAttempts = 0
    private var currentStation: DataRadioStation? = null

    private val bufferCheckRunnable = object : Runnable {
        override fun run() {
            // Pulse logic: Only run while actually playing on a local player.
            if (playState != PlayState.Playing || !currentPlayer.isLocal) return
            
            val bufferTimeMs = currentPlayer.bufferedMs
            playerListener?.onBufferedTimeUpdate(bufferTimeMs)
            if (Utils.isDebug) Log.d(tag, "buffered $bufferTimeMs ms.")
            playerThreadHandler.postDelayed(this, 2000)
        }
    }

    init {
        playerThreadHandler = Handler(Looper.getMainLooper())
        
        localPlayer = ExoPlayerWrapper(mainContext, Looper.getMainLooper())
        currentPlayer = localPlayer
        cachedAudioSessionId = localPlayer.audioSessionId.coerceAtLeast(0)
        currentPlayer.setStateListener(this)

        // Observe Google Cast & FCast states
        val fcastManager = FCastManager.getInstance(mainContext)
        val googleCastFlow = CastManager.getInstance()?.isCasting
        val castObserverExceptionHandler = kotlinx.coroutines.CoroutineExceptionHandler { _, throwable ->
            Log.e(castTag, "Uncaught exception in cast observer coroutine", throwable)
        }
        castObserverJob = CoroutineScope(Dispatchers.Main + castObserverExceptionHandler).launch {
            if (googleCastFlow != null) {
                combine(googleCastFlow, fcastManager.isCasting) { isGoogleCasting, isFCasting ->
                    when {
                        isFCasting -> RemoteTarget.FCAST
                        isGoogleCasting -> RemoteTarget.GOOGLE_CAST
                        else -> RemoteTarget.LOCAL
                    }
                }.distinctUntilChanged().collectLatest { target ->
                    try {
                        when (target) {
                            RemoteTarget.GOOGLE_CAST -> switchToCast()
                            RemoteTarget.FCAST -> switchToFCast()
                            RemoteTarget.LOCAL -> switchToLocal()
                        }
                    } catch (e: Exception) {
                        Log.e(castTag, "Error switching playback target to $target", e)
                    }
                }
            } else {
                fcastManager.isCasting.collectLatest { isFCasting ->
                    try {
                        if (isFCasting) {
                            switchToFCast()
                        } else {
                            switchToLocal()
                        }
                    } catch (e: Exception) {
                        Log.e(castTag, "Error switching FCast state (isFCasting=$isFCasting)", e)
                    }
                }
            }
        }
    }

    private enum class RemoteTarget { LOCAL, GOOGLE_CAST, FCAST }

    private fun switchToCast() {
        Log.d(castTag, "switchToCast: switching playback engine to CastPlayer")
        try {
            val manager = CastManager.getInstance() ?: return
            val player = manager.castPlayer ?: return

            val target = castPlayer ?: CastPlayerWrapper(player).apply {
                setStateListener(this@RadioPlayer)
            }.also { castPlayer = it }
            switchToRemote(target)
        } catch (e: Exception) {
            Log.e(castTag, "switchToCast failed", e)
        }
    }

    private fun switchToFCast() {
        Log.d(castTag, "switchToFCast: switching playback engine to FCastPlayerWrapper")
        try {
            val target = fcastPlayer ?: FCastPlayerWrapper(FCastManager.getInstance(mainContext)).apply {
                setStateListener(this@RadioPlayer)
            }.also { fcastPlayer = it }
            switchToRemote(target)
        } catch (e: Exception) {
            Log.e(castTag, "switchToFCast failed", e)
        }
    }

    private fun switchToRemote(targetPlayer: PlayerWrapper) {
        if (currentPlayer != targetPlayer) {
            val wasPlaying = isPlaying() || playState == PlayState.Playing || playState == PlayState.PrePlaying
            val stationToTransfer = currentStation

            playerThreadHandler.removeCallbacks(bufferCheckRunnable)
            try {
                currentPlayer.stop()
            } catch (e: Exception) {
                Log.w(castTag, "Error stopping current player before switching to remote", e)
            }
            cachedAudioSessionId = 0
            (mainContext.applicationContext as? AMARadioApp)?.let { app ->
                try { app.inAppEqualizerManager.releaseSession() } catch (_: Throwable) {}
                try {
                    app.dynamicRangeCompressorManager.releaseSession()
                } catch (t: Throwable) {
                    Log.w(tag, "Failed to release DRC session when switching to remote player", t)
                }
            }
            currentPlayer = targetPlayer

            // Re-apply state to notify listeners (Service) about the new player instance
            currentPlayer.player?.let { playerListener?.onPlayerCreated(it) }

            if (wasPlaying && stationToTransfer != null) {
                currentStationUuid = null
                play(stationToTransfer)
            }
        }
    }

    private fun switchToLocal() {
        Log.d(castTag, "switchToLocal: switching playback engine back to Local ExoPlayer")
        if (currentPlayer != localPlayer) {
            playerThreadHandler.removeCallbacks(bufferCheckRunnable)
            try {
                currentPlayer.stop()
            } catch (e: Exception) {
                Log.w(castTag, "Error stopping remote player before switching to local", e)
            }
            currentPlayer = localPlayer
            cachedAudioSessionId = localPlayer.audioSessionId.coerceAtLeast(0)

            // Re-apply state to notify listeners (Service) about the new player instance
            currentPlayer.player?.let { playerListener?.onPlayerCreated(it) }

            userWantPlaying = false
            isPausing = false
            setState(PlayState.Idle, 0)
        }
    }

    fun play(stationURL: String?, streamName: String?, metadata: androidx.media3.common.MediaMetadata? = null) {
        userWantPlaying = true
        isPausing = false
        playerThreadHandler.post {
            playInternal(stationURL, streamName, false, metadata, stationURL)
        }
    }

    private fun playInternal(
        stationURL: String?,
        streamName: String?,
        isReconnect: Boolean,
        metadata: androidx.media3.common.MediaMetadata? = null,
        stationUuid: String? = null,
        isHls: Boolean = false
    ) {
        if (stationURL == null) return
        
        // Guard: Check if the user paused while we were resolving or about to play.
        if (!userWantPlaying || isPausing) {
            if (Utils.isDebug) Log.d(tag, "Guard: playInternal suppressed (userWantPlaying=$userWantPlaying, isPausing=$isPausing)")
            return
        }

        if (!isReconnect) {
            // Check if we are already playing or preparing this exact URL to avoid redundant resets
            if (lastStationURL == stationURL && (playState == PlayState.Playing || playState == PlayState.PrePlaying)) {
                if (Utils.isDebug) Log.d(tag, "Already playing/preparing $stationURL, skipping reset.")
                return
            }

            reconnectAttempts = 0
            lastStationURL = stationURL
            lastStreamName = streamName
            lastStreamIsHls = isHls
            currentTargetMediaItem = Media3Utils.buildLiveMediaItem(stationURL.toUri(), metadata, stationUuid)
            
            pendingPlayRunnable?.let { playerThreadHandler.removeCallbacks(it) }
            prepareNewStream()
            
            // Execute immediately instead of posting a delay
            val activeTarget = currentTargetMediaItem?.localConfiguration?.uri.toString()
            if (activeTarget == stationURL && (stationUuid == null || stationUuid == currentStationUuid)) {
                executeActualPlayRemote(stationURL, streamName, metadata, isHls)
            }
        } else {
            executeActualPlayRemote(stationURL, streamName, metadata, isHls)
        }
    }

    private fun executeActualPlayRemote(
        stationURL: String,
        streamName: String?,
        metadata: androidx.media3.common.MediaMetadata?,
        isHls: Boolean = false
    ) {
        if (!userWantPlaying || isPausing) return
        Log.d(castTag, "executeActualPlayRemote: calling playRemote for station '$streamName' ($stationURL)")
        setState(PlayState.PrePlaying, -1)
        this.streamName = streamName
        (currentPlayer as? ExoPlayerWrapper)?.setCurrentStationUuid(currentStationUuid)
        val app = mainContext.applicationContext as AMARadioApp
        if (currentPlayer.isLocal) {
            try { app.inAppEqualizerManager.onStationChanged(currentStationUuid, audioSessionId) } catch (_: Throwable) {}
            try {
                app.dynamicRangeCompressorManager.onStationChanged(currentStationUuid, audioSessionId)
            } catch (t: Throwable) {
                Log.w(tag, "Failed to update DRC on station change (stationUuid=$currentStationUuid, sessionId=$audioSessionId)", t)
            }
        }
        val customizedHttpClient = app.newHttpClient().build()
        currentPlayer.playRemote(customizedHttpClient, stationURL, mainContext, metadata, isHls)
    }

    fun play(station: DataRadioStation, metadata: androidx.media3.common.MediaMetadata? = null) {
        val uuid = station.StationUuid
        userWantPlaying = true
        isPausing = false
        
        if (uuid == currentStationUuid && (playState == PlayState.Playing || playState == PlayState.PrePlaying)) return

        currentStationUuid = uuid
        playerListener?.onStationTransitionStarting()
        
        val validMetadata = metadata ?: Media3Utils.buildMetadata(station)

        playerThreadHandler.post {
            cancelStationLinkRetrieval()
            // CRITICAL: We DON'T call stop() here anymore. 
            // playInternal/prepareNewStream will handle the transition once the URL is ready.
            reconnectAttempts = 0
            stationLoadAttempts = 0
            currentStation = station
            executePlayStationTask(station, validMetadata)
        }
    }

    private fun executePlayStationTask(station: DataRadioStation, metadata: androidx.media3.common.MediaMetadata? = null) {
        CoroutineScope(Dispatchers.Main).launch {
            if (!userWantPlaying || isPausing) return@launch
            // setState(PlayState.PrePlaying, -1) // REMOVED: Redundant, let playInternal handle it
            val task = PlayStationTask(station, mainContext,
                { url, isHls ->
                    playerThreadHandler.post {
                        if (userWantPlaying && !isPausing && currentStationUuid == station.StationUuid) {
                            this@RadioPlayer.playInternal(url, station.Name, false, metadata, station.StationUuid, isHls)
                        }
                    }
                },
                { executionResult ->
                    if (executionResult == PlayStationTask.ExecutionResult.FAILURE) {
                        stationLoadAttempts++
                        if (stationLoadAttempts < 3 && userWantPlaying) {
                            CoroutineScope(Dispatchers.Main).launch {
                                RadioBrowserServerManager.rotateServer()
                                executePlayStationTask(station, metadata)
                            }
                        } else {
                            playStationTask = null
                            this@RadioPlayer.onPlayerError(R.string.error_station_load)
                        }
                    } else {
                        playStationTask = null
                        stationLoadAttempts = 0
                    }
                })
            playStationTask = task
            task.execute()
        }
    }

    private fun cancelStationLinkRetrieval() {
        stationLoadAttempts = 0
        playStationTask?.let {
            it.cancel()
            playStationTask = null
        }
    }

    fun pause() {
        userWantPlaying = false
        isPausing = true
        
        // Immediate clean up on all relevant threads
        playerThreadHandler.removeCallbacks(bufferCheckRunnable)
        pendingPlayRunnable?.let { playerThreadHandler.removeCallbacks(it) }
        
        playerThreadHandler.post {
            cancelStationLinkRetrieval()
            val audioSessionId = audioSessionId
            currentPlayer.pause() // Use wrapper pause which stops the engine but manages state
            // We report Paused state, but the engine is IDLE (stopped).
            setState(PlayState.Paused, audioSessionId)
        }
    }

    fun stop() {
        userWantPlaying = false
        isPausing = false
        playerThreadHandler.removeCallbacks(bufferCheckRunnable)
        pendingPlayRunnable?.let { playerThreadHandler.removeCallbacks(it) }
        
        playerThreadHandler.post {
            currentStationUuid = null
            cancelStationLinkRetrieval()
            currentStation = null
            currentTargetMediaItem = null
            lastLiveInfo = null

            val audioSessionId = audioSessionId
            setState(PlayState.Idle, audioSessionId)
            currentPlayer.stop()
        }
    }

    fun destroy() {
        userWantPlaying = false
        isPausing = false
        castObserverJob?.cancel()
        castObserverJob = null
        playerThreadHandler.removeCallbacks(bufferCheckRunnable)
        playerThreadHandler.post {
            currentStationUuid = null
            pendingPlayRunnable?.let { playerThreadHandler.removeCallbacks(it) }
            cancelStationLinkRetrieval()
            currentStation = null
            currentTargetMediaItem = null
            lastLiveInfo = null
            setState(PlayState.Idle, audioSessionId)
            val allWrappers = listOfNotNull(localPlayer, castPlayer, fcastPlayer).distinct()
            allWrappers.forEach { wrapper ->
                wrapper.setStateListener(null)
                wrapper.stop()
                wrapper.release()
            }
            castPlayer = null
            fcastPlayer = null
        }
    }

    fun isPlaying(): Boolean = playState == PlayState.PrePlaying || playState == PlayState.Playing

    val player: androidx.media3.common.Player?
        get() = currentPlayer.player

    val playerLooper: Looper
        get() = playerThreadHandler.looper

    val audioSessionId: Int
        get() = if (currentPlayer.isLocal) cachedAudioSessionId else 0

    fun setVolume(volume: Float) {
        playerThreadHandler.post {
            currentPlayer.setVolume(volume)
        }
    }

    fun runInPlayerThread(runnable: Runnable) {
        playerThreadHandler.post(runnable)
    }

    fun setPlayerListener(listener: PlayerListener?) {
        playerListener = listener
        playerListener?.onPlayerCreated(currentPlayer.player!!)
    }

    private fun setState(state: PlayState, audioSessionId: Int) {
        if (Utils.isDebug) Log.d(tag, "set state '${state.name}'")
        
        val oldState = playState
        playState = state
        val isLocalPlayer = currentPlayer.isLocal

        val resolvedSessionId = if (state == PlayState.Playing) {
            isPausing = false
            reconnectAttempts = 0
            cachedAudioSessionId = if (isLocalPlayer) currentPlayer.audioSessionId.takeIf { it > 0 } ?: cachedAudioSessionId else 0
            lastPlayingStateTime = System.currentTimeMillis()
            
            playerThreadHandler.removeCallbacks(bufferCheckRunnable)
            if (isLocalPlayer) {
                playerThreadHandler.post(bufferCheckRunnable)
                if (audioSessionId > 0) audioSessionId else cachedAudioSessionId
            } else {
                0
            }
        } else if (state == PlayState.PrePlaying) {
            playerThreadHandler.removeCallbacks(bufferCheckRunnable)
            if (isLocalPlayer) {
                val liveSessionId = currentPlayer.audioSessionId
                if (liveSessionId > 0) {
                    cachedAudioSessionId = liveSessionId
                }
                if (audioSessionId > 0) audioSessionId else cachedAudioSessionId
            } else {
                0
            }
        } else {
            playerThreadHandler.removeCallbacks(bufferCheckRunnable)
            // Critical: Only reset isPausing if we are logically stopping, not during a user-requested pause
            if (state == PlayState.Idle && userWantPlaying) isPausing = false
            if (isLocalPlayer) {
                if (audioSessionId > 0) audioSessionId else cachedAudioSessionId
            } else {
                0
            }
        }

        if (oldState != state) {
            playerListener?.onStateChanged(state, resolvedSessionId)
        }
    }

    val currentPlaybackTransferredBytes: Long
        get() = currentPlayer.currentPlaybackTransferredBytes

    val bufferedSeconds: Long
        get() = currentPlayer.bufferedMs / 1000

    val isLocal: Boolean
        get() = currentPlayer.isLocal

    override fun onStateChanged(state: PlayState) {
        // Aggressive Guard: Block any automated state update that contradicts user intent
        if (!userWantPlaying && (state == PlayState.Playing || state == PlayState.PrePlaying)) {
            if (Utils.isDebug) Log.d(tag, "Blocking unexpected engine state $state while in user-paused mode.")
            return
        }

        // Hysteresis
        if (state == PlayState.PrePlaying && playState == PlayState.Playing) {
            val now = System.currentTimeMillis()
            val timeInPlaying = now - lastPlayingStateTime
            if (timeInPlaying < MIN_PLAYING_DURATION_BEFORE_REBUFFER_MS || currentPlayer.bufferedMs > 800) {
                return
            }
        }

        // Fake Pause Guard: Ignore engine IDLE if we are logically pausing.
        // We want to stay in PlayState.Paused for the UI/Notification/MediaSession.
        if (state == PlayState.Idle && (isPausing || userWantPlaying == false)) {
            if (Utils.isDebug) Log.d(tag, "Suppressing engine IDLE while logically paused.")
            return
        }

        setState(state, audioSessionId)
    }

    override fun onAudioSessionIdChanged(audioSessionId: Int) {
        if (currentPlayer.isLocal && audioSessionId > 0) {
            cachedAudioSessionId = audioSessionId
            playerListener?.onAudioSessionIdChanged(audioSessionId)
        }
    }

    override fun onPlayerWarning(messageId: Int) {
        playerThreadHandler.post { playerListener?.onPlayerWarning(messageId) }
    }

    override fun onPlayerError(messageId: Int) {
        playerThreadHandler.post { 
            currentPlayer.stop()
            playerThreadHandler.removeCallbacks(bufferCheckRunnable)
            
            if (reconnectAttempts < maxReconnectAttempts && userWantPlaying) {
                reconnectAttempts++
                val recoveryUuid = currentStationUuid
                playerThreadHandler.postDelayed({
                    if (currentStationUuid == recoveryUuid && userWantPlaying) {
                        prepareNewStream()
                        currentTargetMediaItem?.let { targetItem ->
                            val app = mainContext.applicationContext as AMARadioApp
                            currentPlayer.playRemote(app.newHttpClient().build(), targetItem.localConfiguration?.uri.toString(), mainContext, targetItem.mediaMetadata, lastStreamIsHls)
                        }
                    }
                }, 2000)
                setState(PlayState.PrePlaying, audioSessionId)
            } else {
                reconnectAttempts = 0
                playState = PlayState.Error
                playerListener?.onStateChanged(PlayState.Error, audioSessionId)
                playerListener?.onPlayerError(messageId) 
            }
        }
    }

    override fun onDataSourceShoutcastInfo(shoutcastInfo: ShoutcastInfo, isHls: Boolean) {
        playerListener?.foundShoutcastStream(shoutcastInfo, isHls)
    }

    override fun onDataSourceStreamLiveInfo(liveInfo: StreamLiveInfo) {
        lastLiveInfo = liveInfo
        playerListener?.foundLiveStreamInfo(liveInfo)
    }
}
