package com.ounben.amaradio.players

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.media3.common.DeviceInfo
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.ounben.amaradio.R
import com.ounben.amaradio.Utils
import com.ounben.amaradio.cast.fcast.FCastManager
import com.ounben.amaradio.cast.fcast.FCastPlaybackState
import com.ounben.amaradio.cast.fcast.FCastProtocol
import com.ounben.amaradio.playlist.PlaylistParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class FCastPlayerWrapper(private val fcastManager: FCastManager) : PlayerWrapper {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
        Log.e(TAG, "Uncaught exception in FCastPlayerWrapper coroutine", throwable)
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + exceptionHandler)

    private var listener: PlayerWrapper.PlayListener? = null
    private var resolveJob: Job? = null
    private var stationName: String? = null

    @Volatile
    private var released: Boolean = false

    @Volatile
    private var currentPlaybackState: Int = Player.STATE_IDLE

    @Volatile
    private var currentPlayWhenReady: Boolean = false

    @Volatile
    private var lastNotifiedPlayState: PlayState? = null

    @Volatile
    private var currentDeviceVolume: Int = (
        fcastManager.volume.value.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 1f
        ).let { (it * 100f).roundToInt().coerceIn(0, 100) }

    @Volatile
    private var currentMediaItemData: SimpleBasePlayer.MediaItemData? = null

    private val fallbackMediaItemData = SimpleBasePlayer.MediaItemData.Builder("fcast_live")
        .setIsDynamic(true)
        .build()

    private inner class FCastMedia3Player : SimpleBasePlayer(Looper.getMainLooper()) {
        private val supportedCommands = Player.Commands.Builder()
            .addAll(
                COMMAND_PLAY_PAUSE,
                COMMAND_STOP,
                COMMAND_PREPARE,
                COMMAND_GET_DEVICE_VOLUME,
                COMMAND_SET_DEVICE_VOLUME_WITH_FLAGS,
                COMMAND_ADJUST_DEVICE_VOLUME_WITH_FLAGS,
                COMMAND_GET_CURRENT_MEDIA_ITEM,
                COMMAND_GET_METADATA
            )
            .build()

        private val remoteDeviceInfo = DeviceInfo.Builder(DeviceInfo.PLAYBACK_TYPE_REMOTE)
            .setMaxVolume(100)
            .build()

        fun notifyStateChanged() {
            if (released) return
            try {
                invalidateState()
            } catch (e: Exception) {
                Log.w(TAG, "Failed to invalidate FCastMedia3Player state", e)
            }
        }

        override fun getState(): State {
            val playlist = if (currentPlaybackState == STATE_BUFFERING || currentPlaybackState == STATE_READY) {
                listOf(currentMediaItemData ?: fallbackMediaItemData)
            } else {
                currentMediaItemData?.let { listOf(it) } ?: emptyList()
            }
            val builder = State.Builder()
                .setAvailableCommands(supportedCommands)
                .setPlaylist(playlist)
                .setPlaybackState(currentPlaybackState)
                .setPlayWhenReady(currentPlayWhenReady, PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
                .setDeviceInfo(remoteDeviceInfo)
                .setDeviceVolume(currentDeviceVolume)
            if (playlist.isNotEmpty()) {
                builder.setCurrentMediaItemIndex(0)
            }
            return builder.build()
        }

        override fun handlePrepare(): ListenableFuture<*> {
            return Futures.immediateVoidFuture()
        }

        override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
            try {
                currentPlayWhenReady = playWhenReady
                if (!playWhenReady) {
                    lastNotifiedPlayState = null
                    fcastManager.stop()
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error in handleSetPlayWhenReady($playWhenReady)", e)
            }
            return Futures.immediateVoidFuture()
        }

        override fun handleStop(): ListenableFuture<*> {
            try {
                currentPlayWhenReady = false
                currentPlaybackState = STATE_IDLE
                lastNotifiedPlayState = null
                currentMediaItemData = null
                fcastManager.stop()
            } catch (e: Exception) {
                Log.e(TAG, "Error in handleStop", e)
            }
            return Futures.immediateVoidFuture()
        }

        override fun handleSetDeviceVolume(deviceVolume: Int, flags: Int): ListenableFuture<*> {
            try {
                val clamped = deviceVolume.coerceIn(0, 100)
                currentDeviceVolume = clamped
                fcastManager.setVolume(clamped / 100f)
            } catch (e: Exception) {
                Log.e(TAG, "Error in handleSetDeviceVolume($deviceVolume)", e)
            }
            return Futures.immediateVoidFuture()
        }

        override fun handleIncreaseDeviceVolume(flags: Int): ListenableFuture<*> {
            try {
                val next = (currentDeviceVolume + VOLUME_STEP).coerceIn(0, 100)
                currentDeviceVolume = next
                fcastManager.setVolume(next / 100f)
            } catch (e: Exception) {
                Log.e(TAG, "Error in handleIncreaseDeviceVolume", e)
            }
            return Futures.immediateVoidFuture()
        }

        override fun handleDecreaseDeviceVolume(flags: Int): ListenableFuture<*> {
            try {
                val next = (currentDeviceVolume - VOLUME_STEP).coerceIn(0, 100)
                currentDeviceVolume = next
                fcastManager.setVolume(next / 100f)
            } catch (e: Exception) {
                Log.e(TAG, "Error in handleDecreaseDeviceVolume", e)
            }
            return Futures.immediateVoidFuture()
        }
    }

    private val media3Player = FCastMedia3Player()

    private val fcastCallback = object : FCastManager.PlaybackCallback {
        override fun onPlaybackStateChanged(state: FCastPlaybackState) {
            mainHandler.post {
                if (released) return@post
                try {
                    val (nextPlaybackState, nextPlayWhenReady, mappedState) = when (state) {
                        FCastPlaybackState.PLAYING -> Triple(Player.STATE_READY, true, PlayState.Playing)
                        FCastPlaybackState.PAUSED -> Triple(Player.STATE_READY, false, PlayState.Paused)
                        FCastPlaybackState.IDLE -> Triple(Player.STATE_IDLE, false, PlayState.Idle)
                    }
                    if (currentPlaybackState == nextPlaybackState &&
                        currentPlayWhenReady == nextPlayWhenReady &&
                        lastNotifiedPlayState == mappedState
                    ) {
                        return@post
                    }
                    currentPlaybackState = nextPlaybackState
                    currentPlayWhenReady = nextPlayWhenReady
                    lastNotifiedPlayState = mappedState
                    media3Player.notifyStateChanged()
                    listener?.onStateChanged(mappedState)
                } catch (e: Exception) {
                    Log.e(TAG, "Error handling FCast playback state change", e)
                }
            }
        }

        override fun onVolumeChanged(volume: Float) {
            if (!volume.isFinite()) return
            mainHandler.post {
                if (released) return@post
                try {
                    val mappedVolume = (volume.coerceIn(0f, 1f) * 100f).roundToInt().coerceIn(0, 100)
                    if (currentDeviceVolume == mappedVolume) return@post
                    currentDeviceVolume = mappedVolume
                    media3Player.notifyStateChanged()
                } catch (e: Exception) {
                    Log.e(TAG, "Error handling FCast volume change", e)
                }
            }
        }

        override fun onPlaybackError(message: String) {
            Log.e(TAG, "FCast receiver reported playback error: $message")
            mainHandler.post {
                if (released) return@post
                try {
                    currentPlaybackState = Player.STATE_IDLE
                    currentPlayWhenReady = false
                    lastNotifiedPlayState = PlayState.Idle
                    media3Player.notifyStateChanged()
                    listener?.onPlayerError(R.string.error_station_load)
                } catch (e: Exception) {
                    Log.e(TAG, "Error handling FCast playback error callback", e)
                }
            }
        }
    }

    init {
        fcastManager.setPlaybackCallback(fcastCallback)
    }

    override fun playRemote(
        httpClient: OkHttpClient,
        streamUrl: String,
        context: Context,
        metadata: MediaMetadata?
    ) {
        if (released) return
        try {
            val metaName = metadata?.station?.toString()?.takeIf { it.isNotEmpty() }
                ?: metadata?.title?.toString()?.takeIf { it.isNotEmpty() }
            if (!metaName.isNullOrEmpty()) {
                this.stationName = metaName
            }

            val mediaItem = MediaItem.Builder()
                .setUri(streamUrl)
                .setMediaMetadata(metadata ?: MediaMetadata.EMPTY)
                .build()
            currentMediaItemData = SimpleBasePlayer.MediaItemData.Builder(streamUrl)
                .setMediaItem(mediaItem)
                .setMediaMetadata(metadata ?: MediaMetadata.EMPTY)
                .setIsDynamic(true)
                .build()

            resolveJob?.cancel()
            mainHandler.post {
                if (released) return@post
                try {
                    currentPlaybackState = Player.STATE_BUFFERING
                    currentPlayWhenReady = true
                    lastNotifiedPlayState = PlayState.PrePlaying
                    media3Player.notifyStateChanged()
                    listener?.onStateChanged(PlayState.PrePlaying)
                } catch (e: Exception) {
                    Log.e(TAG, "Error updating PrePlaying state for FCast", e)
                }
            }

            resolveJob = scope.launch {
                try {
                    var resolvedUrl = streamUrl
                    var contentType: String? = null
                    try {
                        val fastClient = httpClient.newBuilder()
                            .connectTimeout(5, TimeUnit.SECONDS)
                            .readTimeout(5, TimeUnit.SECONDS)
                            .followRedirects(true)
                            .followSslRedirects(true)
                            .build()

                        val userAgent = Utils.getUserAgent(context)

                        // 1. If original URL points to a playlist file (.m3u, .pls), parse and extract direct stream URL first
                        if (PlaylistParser.isPlaylist(streamUrl)) {
                            val playlistReq = Request.Builder()
                                .url(streamUrl)
                                .header("User-Agent", userAgent)
                                .get()
                                .build()
                            fastClient.newCall(playlistReq).execute().use { resp ->
                                if (resp.isSuccessful) {
                                    val body = resp.body.string()
                                    val parsed = PlaylistParser.parse(streamUrl, body)
                                    if (!parsed.isNullOrEmpty()) {
                                        resolvedUrl = parsed
                                        Log.d(TAG, "Playlist resolved: '$streamUrl' -> '$resolvedUrl'")
                                    }
                                }
                            }
                        }

                        // 2. Perform GET request (brief stream opening) to follow all HTTP->HTTPS redirects & extract Content-Type
                        val request = Request.Builder()
                            .url(resolvedUrl)
                            .header("User-Agent", userAgent)
                            .get()
                            .build()

                        fastClient.newCall(request).execute().use { response ->
                            if (response.isSuccessful || response.isRedirect) {
                                resolvedUrl = response.request.url.toString()
                                contentType = response.header("Content-Type")
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.d(TAG, "GET redirect resolution skipped/failed for $streamUrl: ${e.message}")
                    }

                    Log.d(TAG, "URL Resolution for FCast: original='$streamUrl' -> resolved='$resolvedUrl', contentType='$contentType'")

                    val mimeType = FCastProtocol.detectMimeType(resolvedUrl, contentType)
                    val title = metadata?.station?.toString()?.takeIf { it.isNotEmpty() }
                        ?: metadata?.title?.toString()?.takeIf { it.isNotEmpty() }
                        ?: this@FCastPlayerWrapper.stationName
                        ?: "AMARadio Live"

                    val remoteArtworkUrl = extractRemoteArtworkUrl(context, metadata?.artworkUri)
                    val finalArtworkUrl = if (!remoteArtworkUrl.isNullOrBlank()) {
                        remoteArtworkUrl
                    } else {
                        try {
                            val uuid = metadata?.extras?.getString("com.ounben.amaradio.STATION_UUID") ?: title
                            val bitmap = com.ounben.amaradio.utils.StationPlaceholderUtils.createPlaceholderBitmap(title, uuid)
                            com.ounben.amaradio.cast.CastArtworkServer.start(context)
                            com.ounben.amaradio.cast.CastArtworkServer.setArtworkBitmap(bitmap)
                            com.ounben.amaradio.cast.CastArtworkServer.getArtworkUrl(context, uuid)
                        } catch (e: Exception) {
                            Log.w(TAG, "Failed to render local station artwork for FCast", e)
                            null
                        }
                    }

                    Log.d(TAG, "Playing via FCast: url='$resolvedUrl', mime='$mimeType', title='$title', thumbnail='$finalArtworkUrl'")

                    withContext(Dispatchers.Main) {
                        if (!released) {
                            fcastManager.play(
                                url = resolvedUrl,
                                container = mimeType,
                                title = title,
                                thumbnailUrl = finalArtworkUrl
                            )
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to start FCast remote playback for $streamUrl", e)
                    mainHandler.post {
                        if (released) return@post
                        try {
                            currentPlaybackState = Player.STATE_IDLE
                            currentPlayWhenReady = false
                            lastNotifiedPlayState = PlayState.Idle
                            media3Player.notifyStateChanged()
                            listener?.onPlayerError(R.string.error_station_load)
                        } catch (inner: Exception) {
                            Log.e(TAG, "Error reporting FCast playback failure", inner)
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Unexpected error in playRemote", e)
            mainHandler.post {
                if (!released) {
                    try {
                        listener?.onPlayerError(R.string.error_station_load)
                    } catch (_: Exception) {}
                }
            }
        }
    }

    private fun extractRemoteArtworkUrl(context: Context, uri: android.net.Uri?): String? {
        if (uri == null) return null
        return try {
            val candidate = when (uri.scheme?.lowercase()) {
                "http", "https" -> uri.toString()
                "content" -> if (uri.isHierarchical && Utils.shouldLoadIcons(context)) {
                    uri.getQueryParameter("url")
                } else {
                    null
                }
                else -> null
            }?.trim()
            candidate?.takeIf {
                it.startsWith("http://", ignoreCase = true) ||
                    it.startsWith("https://", ignoreCase = true)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to extract artwork URL from uri=$uri", e)
            null
        }
    }

    override fun pause() {
        Log.d(TAG, "Pausing live radio on FCast (sending STOP)")
        try {
            resolveJob?.cancel()
            com.ounben.amaradio.cast.CastArtworkServer.stop()
            currentPlaybackState = Player.STATE_READY
            currentPlayWhenReady = false
            lastNotifiedPlayState = PlayState.Paused
            fcastManager.stop()
            mainHandler.post {
                if (released) return@post
                try {
                    media3Player.notifyStateChanged()
                    listener?.onStateChanged(PlayState.Paused)
                } catch (e: Exception) {
                    Log.e(TAG, "Error notifying FCast pause state", e)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error in FCast pause()", e)
        }
    }

    override fun stop() {
        Log.d(TAG, "Stopping playback on FCast")
        try {
            resolveJob?.cancel()
            com.ounben.amaradio.cast.CastArtworkServer.stop()
            currentPlaybackState = Player.STATE_IDLE
            currentPlayWhenReady = false
            lastNotifiedPlayState = null
            currentMediaItemData = null
            fcastManager.stop()
            mainHandler.post {
                if (released) return@post
                media3Player.notifyStateChanged()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error in FCast stop()", e)
        }
    }

    override fun release() {
        released = true
        try {
            resolveJob?.cancel()
        } catch (_: Exception) {}
        try {
            fcastManager.setPlaybackCallback(null)
        } catch (_: Exception) {}
        try {
            scope.cancel()
        } catch (_: Exception) {}
        mainHandler.post {
            try {
                media3Player.release()
            } catch (e: Exception) {
                Log.w(TAG, "Error releasing FCastMedia3Player", e)
            }
        }
    }

    override fun isPlaying(): Boolean = currentPlaybackState == Player.STATE_READY && currentPlayWhenReady

    override val player: Player get() = media3Player

    override val bufferedMs: Long get() = 0L

    override val audioSessionId: Int get() = 0

    override val currentPlaybackTransferredBytes: Long get() = 0L

    override val isLocal: Boolean get() = false

    override fun setVolume(newVolume: Float) {
        // Local audio-focus volume ducking/restores should not overwrite remote FCast receiver volume.
        // User-initiated remote volume adjustments happen via FCastDeviceDialog or device volume keys.
    }

    override fun setStateListener(listener: PlayerWrapper.PlayListener?) {
        this.listener = listener
    }

    companion object {
        private const val TAG = "ama_fcast_wrapper"
        private const val VOLUME_STEP = 5
    }
}
