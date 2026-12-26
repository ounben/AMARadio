package com.ounben.amaradio.cast

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import androidx.fragment.app.FragmentManager
import androidx.media3.cast.CastPlayer
import androidx.mediarouter.app.MediaRouteChooserDialogFragment
import androidx.mediarouter.media.MediaRouter
import com.google.android.gms.cast.framework.CastContext
import com.google.android.gms.cast.framework.CastSession
import com.google.android.gms.cast.framework.SessionManagerListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.concurrent.Executors

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class LiveCastMediaItemConverter : androidx.media3.cast.MediaItemConverter {
    override fun toMediaQueueItem(mediaItem: androidx.media3.common.MediaItem): com.google.android.gms.cast.MediaQueueItem {
        val uri = mediaItem.localConfiguration?.uri?.toString() ?: ""

        val stationTitle = mediaItem.mediaMetadata.title?.toString()
            .takeIf { !it.isNullOrEmpty() }
            ?: mediaItem.mediaMetadata.station?.toString()
                .takeIf { !it.isNullOrEmpty() }
            ?: "AMARadio Live"

        val castMetadata = com.google.android.gms.cast.MediaMetadata(
            com.google.android.gms.cast.MediaMetadata.MEDIA_TYPE_GENERIC
        ).apply {
            putString(com.google.android.gms.cast.MediaMetadata.KEY_TITLE, stationTitle)
            val artist = mediaItem.mediaMetadata.artist?.toString()
            if (!artist.isNullOrEmpty()) {
                putString(com.google.android.gms.cast.MediaMetadata.KEY_SUBTITLE, artist)
            }
        }

        val mimeType = mediaItem.localConfiguration?.mimeType ?: "audio/mpeg"

        val mediaInfo = com.google.android.gms.cast.MediaInfo.Builder(uri)
            .setStreamType(com.google.android.gms.cast.MediaInfo.STREAM_TYPE_LIVE)
            .setContentType(mimeType)
            .setStreamDuration(0L)
            .setMetadata(castMetadata)
            .build()

        val queueItem = com.google.android.gms.cast.MediaQueueItem.Builder(mediaInfo)
            .setAutoplay(true)
            .build()

        try {
            val rawQueueJson = queueItem.toJson().toString()
            Log.d(TAG, "RAW MediaQueueItem JSON: $rawQueueJson")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to print raw JSON", e)
        }

        return queueItem
    }

    override fun toMediaItem(mediaQueueItem: com.google.android.gms.cast.MediaQueueItem): androidx.media3.common.MediaItem {
        val uriString = try {
            mediaQueueItem.media?.contentId ?: ""
        } catch (e: Exception) {
            Log.w(TAG, "Failed to read MediaQueueItem contentId", e)
            ""
        }
        return androidx.media3.common.MediaItem.Builder()
            .setUri(uriString)
            .build()
    }

    companion object {
        private const val TAG = "ama_cast_castmanager"
    }
}

class CastManager private constructor(context: Context) {

    private val appContext = context.applicationContext
    private val executor = Executors.newSingleThreadExecutor()
    @Volatile private var initializing = false

    private var _castPlayer: CastPlayer? = null
    val castPlayer: CastPlayer? get() = _castPlayer

    private val _isCasting = MutableStateFlow(false)
    val isCasting: StateFlow<Boolean> = _isCasting

    @Volatile
    private var castContext: CastContext? = null

    val remoteMediaClient: com.google.android.gms.cast.framework.media.RemoteMediaClient?
        get() = try {
            castContext?.sessionManager?.currentCastSession?.remoteMediaClient
        } catch (e: Exception) {
            Log.w(TAG, "Failed to read remoteMediaClient", e)
            null
        }

    @Volatile
    private var currentSessionId: String? = null
    val activeSessionId: String?
        get() = currentSessionId ?: try {
            castContext?.sessionManager?.currentCastSession?.sessionId
        } catch (e: Exception) {
            Log.w(TAG, "Failed to read activeSessionId", e)
            null
        }

    @Volatile
    private var discoveryMulticastLock: android.net.wifi.WifiManager.MulticastLock? = null

    fun acquireDiscoveryLock() {
        try {
            val wm = appContext.getSystemService(Context.WIFI_SERVICE) as? android.net.wifi.WifiManager
            if (wm != null) {
                if (discoveryMulticastLock == null) {
                    discoveryMulticastLock = wm.createMulticastLock("amaradio_cast_discovery").apply {
                        setReferenceCounted(true)
                    }
                }
                if (discoveryMulticastLock?.isHeld == false) {
                    discoveryMulticastLock?.acquire()
                    Log.d(TAG, "Discovery MulticastLock acquired")
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to acquire discovery MulticastLock", e)
        }
    }

    fun releaseDiscoveryLock() {
        try {
            if (discoveryMulticastLock?.isHeld == true) {
                discoveryMulticastLock?.release()
                Log.d(TAG, "Discovery MulticastLock released")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to release discovery MulticastLock", e)
        }
    }

    private val sessionManagerListener = object : SessionManagerListener<CastSession> {
        override fun onSessionStarting(session: CastSession) {}

        override fun onSessionStarted(session: CastSession, sessionId: String) {
            try {
                Log.d(TAG, "Cast session started: $sessionId")
                currentSessionId = sessionId
                _isCasting.value = true
                releaseDiscoveryLock()
            } catch (e: Exception) {
                Log.e(TAG, "Error in onSessionStarted", e)
            }
        }

        override fun onSessionStartFailed(session: CastSession, error: Int) {
            try {
                currentSessionId = null
                _isCasting.value = false
                releaseDiscoveryLock()
            } catch (e: Exception) {
                Log.e(TAG, "Error in onSessionStartFailed", e)
            }
        }

        override fun onSessionEnding(session: CastSession) {}

        override fun onSessionEnded(session: CastSession, error: Int) {
            try {
                Log.d(TAG, "Cast session ended")
                currentSessionId = null
                _isCasting.value = false
                releaseDiscoveryLock()
                try {
                    _castPlayer?.stop()
                } catch (e: Exception) {
                    Log.e(TAG, "Error stopping CastPlayer on session ended", e)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error in onSessionEnded", e)
            }
        }

        override fun onSessionResuming(session: CastSession, sessionId: String) {}

        override fun onSessionResumed(session: CastSession, wasSuspended: Boolean) {
            try {
                val sessionId = session.sessionId
                Log.d(TAG, "Cast session resumed: $sessionId")
                currentSessionId = sessionId
                _isCasting.value = true
            } catch (e: Exception) {
                Log.e(TAG, "Error in onSessionResumed", e)
            }
        }

        override fun onSessionResumeFailed(session: CastSession, error: Int) {
            try {
                currentSessionId = null
                _isCasting.value = false
            } catch (e: Exception) {
                Log.e(TAG, "Error in onSessionResumeFailed", e)
            }
        }

        override fun onSessionSuspended(session: CastSession, reason: Int) {
            try {
                _isCasting.value = false
            } catch (e: Exception) {
                Log.e(TAG, "Error in onSessionSuspended", e)
            }
        }
    }

    fun ensureInitializedAsync(context: Context, onInitialized: ((CastContext) -> Unit)? = null) {
        try {
            if (CastBackend.resolve(appContext, isGoogleCastSupported) != CastBackend.GOOGLE_CAST) {
                Log.d(TAG, "Google Cast is disabled in settings; skipping CastContext initialization")
                return
            }
            if (Build.VERSION.SDK_INT >= 37 &&
                ContextCompat.checkSelfPermission(appContext, Manifest.permission.ACCESS_LOCAL_NETWORK) != PackageManager.PERMISSION_GRANTED
            ) {
                Log.d(TAG, "Cast initialization deferred until local network access is granted")
                return
            }
            val existingContext = castContext
            if (existingContext != null) {
                try {
                    onInitialized?.invoke(existingContext)
                } catch (e: Exception) {
                    Log.e(TAG, "Error in onInitialized callback", e)
                }
                return
            }

            if (initializing) return
            initializing = true
            val mainExecutor = ContextCompat.getMainExecutor(context)
            CastContext.getSharedInstance(context, executor)
                .addOnSuccessListener(mainExecutor) { contextInstance ->
                    initializing = false
                    try {
                        castContext = contextInstance
                        _castPlayer = CastPlayer(contextInstance, LiveCastMediaItemConverter())
                        contextInstance.sessionManager.addSessionManagerListener(
                            sessionManagerListener,
                            CastSession::class.java
                        )
                        _isCasting.value = contextInstance.sessionManager.currentCastSession?.isConnected == true
                        onInitialized?.invoke(contextInstance)
                    } catch (e: Exception) {
                        Log.e(TAG, "Failed to setup CastPlayer after sharedInstance success", e)
                    }
                }
                .addOnFailureListener(mainExecutor) { e ->
                    initializing = false
                    Log.e(TAG, "Failed to initialize CastContext asynchronously", e)
                }
        } catch (t: Throwable) {
            initializing = false
            Log.e(TAG, "Failed to start CastContext initialization", t)
        }
    }

    fun stopAndDisconnectCastSession(stopCasting: Boolean = true) {
        Log.d(TAG, "stopAndDisconnectCastSession called, stopCasting=$stopCasting")
        currentSessionId = null
        _isCasting.value = false

        try {
            Log.d(TAG, "Sending STOP / DISCONNECT command to CastSession")
            _castPlayer?.stop()
        } catch (e: Exception) {
            Log.e(TAG, "Error stopping CastPlayer during disconnect", e)
        }

        try {
            castContext?.sessionManager?.endCurrentSession(stopCasting)
        } catch (e: Exception) {
            Log.e(TAG, "Error ending current CastSession", e)
        }
        releaseDiscoveryLock()
    }

    fun openCastDialog(activity: FragmentActivity) {
        if (CastBackend.resolve(appContext, isGoogleCastSupported) != CastBackend.GOOGLE_CAST) {
            Log.d(TAG, "Google Cast is disabled in settings; ignoring openCastDialog")
            return
        }
        acquireDiscoveryLock()
        ensureInitializedAsync(activity) { ctx ->
            try {
                if (activity.isFinishing || activity.isDestroyed || activity.supportFragmentManager.isStateSaved) {
                    releaseDiscoveryLock()
                    return@ensureInitializedAsync
                }
                val selector = ctx.mergedSelector
                if (selector == null) {
                    releaseDiscoveryLock()
                    return@ensureInitializedAsync
                }
                val mediaRouter = MediaRouter.getInstance(activity)
                val callback = object : MediaRouter.Callback() {}
                val activeDiscoveryFlags =
                    MediaRouter.CALLBACK_FLAG_PERFORM_ACTIVE_SCAN or MediaRouter.CALLBACK_FLAG_REQUEST_DISCOVERY
                mediaRouter.addCallback(selector, callback, activeDiscoveryFlags)

                val fragment = MediaRouteChooserDialogFragment().apply {
                    routeSelector = selector
                }
                val fm = activity.supportFragmentManager
                fm.registerFragmentLifecycleCallbacks(
                    object : FragmentManager.FragmentLifecycleCallbacks() {
                        override fun onFragmentStopped(fm: FragmentManager, f: Fragment) {
                            if (f === fragment) {
                                try {
                                    mediaRouter.removeCallback(callback)
                                } catch (_: Exception) {}
                                releaseDiscoveryLock()
                                try {
                                    fm.unregisterFragmentLifecycleCallbacks(this)
                                } catch (_: Exception) {}
                            }
                        }
                    },
                    false
                )
                fragment.show(fm, "MediaRouteChooserDialogFragment")
            } catch (e: Exception) {
                releaseDiscoveryLock()
                Log.e(TAG, "Error opening MediaRouteChooserDialogFragment", e)
            }
        }
    }

    companion object {
        private const val TAG = "ama_cast_castmanager"
        const val isGoogleCastSupported: Boolean = true
        @Volatile
        private var instance: CastManager? = null

        fun init(context: Context): CastManager {
            return instance ?: synchronized(this) {
                instance ?: CastManager(context).also { instance = it }
            }
        }

        fun getInstance(context: Context? = null): CastManager? {
            if (instance == null && context != null) {
                synchronized(this) {
                    if (instance == null) {
                        instance = CastManager(context)
                    }
                }
            }
            return instance
        }
    }
}
