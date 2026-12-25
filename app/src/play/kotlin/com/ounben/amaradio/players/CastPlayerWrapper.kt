package com.ounben.amaradio.players

import android.content.Context
import android.util.Log
import androidx.core.net.toUri
import androidx.media3.cast.CastPlayer
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Metadata
import androidx.media3.common.Player
import com.ounben.amaradio.R
import com.ounben.amaradio.cast.CastManager
import com.ounben.amaradio.players.exoplayer.Media3Utils
import com.ounben.amaradio.players.exoplayer.MetadataHandler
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

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class CastPlayerWrapper(private val castPlayer: CastPlayer) : PlayerWrapper {

    private val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
        Log.e(TAG, "Uncaught exception in CastPlayerWrapper coroutine", throwable)
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + exceptionHandler)

    private var listener: PlayerWrapper.PlayListener? = null
    private var stationName: String? = null
    private var resolveJob: Job? = null

    @Volatile
    private var released: Boolean = false

    private val playerListener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            if (released) return
            try {
                val playWhenReady = castPlayer.playWhenReady
                val state = when (playbackState) {
                    Player.STATE_READY -> if (playWhenReady) PlayState.Playing else PlayState.Paused
                    Player.STATE_BUFFERING -> PlayState.PrePlaying
                    Player.STATE_ENDED -> PlayState.Idle
                    Player.STATE_IDLE -> if (playWhenReady) PlayState.PrePlaying else PlayState.Idle
                    else -> PlayState.Idle
                }
                Log.d(TAG, "onPlaybackStateChanged: rawState=$playbackState, mappedState=$state, playWhenReady=$playWhenReady")
                listener?.onStateChanged(state)
            } catch (e: Exception) {
                Log.e(TAG, "Error in onPlaybackStateChanged", e)
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (released) return
            try {
                Log.d(TAG, "onIsPlayingChanged: isPlaying=$isPlaying")
                if (isPlaying) {
                    listener?.onStateChanged(PlayState.Playing)
                } else if (castPlayer.playbackState == Player.STATE_READY && !castPlayer.playWhenReady) {
                    listener?.onStateChanged(PlayState.Paused)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error in onIsPlayingChanged", e)
            }
        }

        override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
            if (released) return
            try {
                Log.e(TAG, "onPlayerError: ${error.message}", error)
                listener?.onPlayerError(R.string.error_station_load)
            } catch (e: Exception) {
                Log.e(TAG, "Error handling onPlayerError", e)
            }
        }

        override fun onMetadata(metadata: Metadata) {
            if (released) return
            try {
                MetadataHandler.handleMetadata(
                    metadata,
                    onStreamLiveInfo = { listener?.onDataSourceStreamLiveInfo(it) },
                    onShoutcastInfo = { listener?.onDataSourceShoutcastInfo(it, false) }
                )
            } catch (e: Exception) {
                Log.w(TAG, "Error handling Cast metadata", e)
            }
        }

        override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) {
            if (released) return
            try {
                MetadataHandler.handleMediaMetadata(
                    mediaMetadata,
                    stationName,
                    onStreamLiveInfo = { listener?.onDataSourceStreamLiveInfo(it) }
                )
            } catch (e: Exception) {
                Log.w(TAG, "Error handling Cast mediaMetadata", e)
            }
        }
    }

    init {
        try {
            castPlayer.addListener(playerListener)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to attach listener to CastPlayer", e)
        }
    }

    override fun playRemote(httpClient: OkHttpClient, streamUrl: String, context: Context, metadata: MediaMetadata?) {
        if (released) return
        try {
            val metaName = metadata?.station?.toString() ?: metadata?.title?.toString()
            if (!metaName.isNullOrEmpty()) {
                this.stationName = metaName
            }

            resolveJob?.cancel()
            resolveJob = scope.launch {
                try {
                    val resolvedUrl = try {
                        val fastClient = httpClient.newBuilder()
                            .connectTimeout(3, TimeUnit.SECONDS)
                            .readTimeout(3, TimeUnit.SECONDS)
                            .build()
                        val request = Request.Builder()
                            .url(streamUrl)
                            .head()
                            .build()

                        fastClient.newCall(request).execute().use { response ->
                            response.request.url.toString()
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        streamUrl
                    }

                    Log.d(TAG, "URL Resolution: original='$streamUrl' -> resolved='$resolvedUrl'")

                    withContext(Dispatchers.Main) {
                        if (released) return@withContext
                        try {
                            val remoteMediaClient = CastManager.getInstance()?.remoteMediaClient
                            val stationTitle = metadata?.station?.toString()?.takeIf { it.isNotEmpty() }
                                ?: metadata?.title?.toString()?.takeIf { it.isNotEmpty() }
                                ?: this@CastPlayerWrapper.stationName?.takeIf { it.isNotEmpty() }
                                ?: "AMARadio Live"

                            if (remoteMediaClient != null) {
                                val castMetadata = com.google.android.gms.cast.MediaMetadata(
                                    com.google.android.gms.cast.MediaMetadata.MEDIA_TYPE_GENERIC
                                ).apply {
                                    putString(com.google.android.gms.cast.MediaMetadata.KEY_TITLE, stationTitle)
                                    val artist = metadata?.artist?.toString()
                                    if (!artist.isNullOrEmpty()) {
                                        putString(com.google.android.gms.cast.MediaMetadata.KEY_SUBTITLE, artist)
                                    }
                                    val remoteArtworkUrl = extractRemoteArtworkUrl(context, metadata?.artworkUri)
                                    val finalArtworkUrl = if (!remoteArtworkUrl.isNullOrBlank()) {
                                        remoteArtworkUrl
                                    } else {
                                        try {
                                            val uuid = metadata?.extras?.getString("com.ounben.amaradio.STATION_UUID") ?: stationTitle
                                            val bitmap = com.ounben.amaradio.utils.StationPlaceholderUtils.createPlaceholderBitmap(stationTitle, uuid)
                                            com.ounben.amaradio.cast.CastArtworkServer.start(context)
                                            com.ounben.amaradio.cast.CastArtworkServer.setArtworkBitmap(bitmap)
                                            com.ounben.amaradio.cast.CastArtworkServer.getArtworkUrl(context, uuid)
                                        } catch (e: Exception) {
                                            Log.w(TAG, "Failed to render local station artwork for Cast", e)
                                            null
                                        }
                                    }

                                    if (!finalArtworkUrl.isNullOrBlank()) {
                                        try {
                                            addImage(com.google.android.gms.common.images.WebImage(android.net.Uri.parse(finalArtworkUrl)))
                                        } catch (e: Exception) {
                                            Log.w(TAG, "Failed to attach WebImage artwork to Google Cast metadata", e)
                                        }
                                    }
                                }

                                val mediaInfo = com.google.android.gms.cast.MediaInfo.Builder(resolvedUrl)
                                    .setStreamType(com.google.android.gms.cast.MediaInfo.STREAM_TYPE_LIVE)
                                    .setContentType("audio/mpeg")
                                    .setStreamDuration(0L)
                                    .setMetadata(castMetadata)
                                    .build()

                                val requestData = com.google.android.gms.cast.MediaLoadRequestData.Builder()
                                    .setMediaInfo(mediaInfo)
                                    .setAutoplay(true)
                                    .build()

                                Log.d(TAG, "Executing RemoteMediaClient.load for URL: $resolvedUrl, Title: $stationTitle")
                                remoteMediaClient.load(requestData)
                            } else {
                                val mediaItem = Media3Utils.buildLiveMediaItem(resolvedUrl.toUri(), metadata)
                                castPlayer.setMediaItem(mediaItem, /* resetPosition= */ true)
                                castPlayer.playWhenReady = true
                                castPlayer.prepare()
                            }
                        } catch (e: Exception) {
                            Log.e(TAG, "Failed to start Google Cast playback for $resolvedUrl", e)
                            try {
                                listener?.onPlayerError(R.string.error_station_load)
                            } catch (_: Exception) {}
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e(TAG, "Unexpected error resolving/loading Google Cast stream $streamUrl", e)
                    withContext(Dispatchers.Main) {
                        if (!released) {
                            try {
                                listener?.onPlayerError(R.string.error_station_load)
                            } catch (_: Exception) {}
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Unexpected error in playRemote", e)
            try {
                listener?.onPlayerError(R.string.error_station_load)
            } catch (_: Exception) {}
        }
    }

    private fun extractRemoteArtworkUrl(context: Context, uri: android.net.Uri?): String? {
        if (uri == null) return null
        return try {
            val candidate = when (uri.scheme?.lowercase()) {
                "http", "https" -> uri.toString()
                "content" -> if (uri.isHierarchical && com.ounben.amaradio.Utils.shouldLoadIcons(context)) {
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
        Log.d(TAG, "Sending STOP command to CastPlayer for Live Stream")
        try {
            resolveJob?.cancel()
            com.ounben.amaradio.cast.CastArtworkServer.stop()
            castPlayer.stop()
            listener?.onStateChanged(PlayState.Paused)
        } catch (e: Exception) {
            Log.e(TAG, "Error pausing CastPlayer", e)
        }
    }

    override fun stop() {
        Log.d(TAG, "Sending STOP command to CastPlayer")
        try {
            resolveJob?.cancel()
            com.ounben.amaradio.cast.CastArtworkServer.stop()
            castPlayer.stop()
        } catch (e: Exception) {
            Log.e(TAG, "Error stopping CastPlayer", e)
        }
    }

    override fun release() {
        released = true
        try {
            resolveJob?.cancel()
            com.ounben.amaradio.cast.CastArtworkServer.stop()
        } catch (_: Exception) {}
        try {
            scope.cancel()
        } catch (_: Exception) {}
        try {
            castPlayer.removeListener(playerListener)
        } catch (e: Exception) {
            Log.w(TAG, "Error removing listener from CastPlayer", e)
        }
    }

    override fun isPlaying(): Boolean = try {
        castPlayer.isPlaying
    } catch (e: Exception) {
        Log.w(TAG, "Error reading CastPlayer.isPlaying", e)
        false
    }

    override val player: Player get() = castPlayer

    override val bufferedMs: Long
        get() = try {
            castPlayer.bufferedPosition
        } catch (e: Exception) {
            Log.w(TAG, "Error reading CastPlayer.bufferedPosition", e)
            0L
        }

    override val audioSessionId: Int get() = 0

    override val currentPlaybackTransferredBytes: Long get() = 0

    override val isLocal: Boolean get() = false

    override fun setVolume(newVolume: Float) {
        // Handled via Cast session usually
    }

    override fun setStateListener(listener: PlayerWrapper.PlayListener?) {
        this.listener = listener
    }

    companion object {
        private const val TAG = "ama_cast_castwrapper"
    }
}
