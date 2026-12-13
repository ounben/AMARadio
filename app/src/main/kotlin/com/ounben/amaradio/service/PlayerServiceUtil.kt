package com.ounben.amaradio.service

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import android.util.Log
import android.util.TypedValue
import android.widget.ImageView
import coil.load
import coil.request.CachePolicy
import com.ounben.amaradio.AMARadioApp
import com.ounben.amaradio.AppEventManager
import com.ounben.amaradio.IPlayerService
import com.ounben.amaradio.R
import com.ounben.amaradio.Utils
import com.ounben.amaradio.players.PlayState
import com.ounben.amaradio.players.selector.PlayerType
import com.ounben.amaradio.station.DataRadioStation
import com.ounben.amaradio.station.live.StreamLiveInfo

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
object PlayerServiceUtil {
    private const val TAG = "PlayerServiceUtil"

    @android.annotation.SuppressLint("StaticFieldLeak")
    private var applicationContext: Context? = null
    private var mBound = false
    private var serviceConnection: ServiceConnection? = null
    private var itsPlayerService: IPlayerService? = null

    @JvmStatic
    fun startService(context: Context) {
        val appCtx = context.applicationContext ?: context
        applicationContext = appCtx
        if (mBound && itsPlayerService != null) {
            // Already connected to the singleton PlayerService (e.g., second multi-instance window).
            return
        }
        val anIntent = Intent(appCtx, PlayerService::class.java)

        // Use regular startService to avoid background-start restrictions during app launch.
        // The service will promote itself to foreground only when playback starts.
        try {
            appCtx.startService(anIntent)
        } catch (t: Throwable) {
            Log.w(TAG, "startService failed (falling back to bindService)", t)
        }

        bindService(appCtx)
    }

    @JvmStatic
    fun bindService(context: Context) {
        val appCtx = context.applicationContext ?: context
        applicationContext = appCtx
        if (mBound) return
        try {
            val connection = getServiceConnection()
            val anIntent = Intent(appCtx, PlayerService::class.java)
            val bound = appCtx.bindService(anIntent, connection, Context.BIND_AUTO_CREATE)
            if (bound) {
                serviceConnection = connection
                mBound = true
            } else {
                Log.w(TAG, "bindService returned false for PlayerService")
                serviceConnection = null
                mBound = false
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to bind PlayerService", t)
            serviceConnection = null
            mBound = false
        }
    }

    private fun unBind(context: Context) {
        val connection = serviceConnection
        serviceConnection = null
        mBound = false
        if (connection != null) {
            try {
                context.unbindService(connection)
            } catch (t: Throwable) {
                Log.w(TAG, "Failed to unbind PlayerService", t)
            }
        }
    }

    @JvmStatic
    fun shutdownService() {
        applicationContext?.let { context ->
            try {
                if (Utils.isDebug) {
                    Log.d(TAG, "shutdownService")
                }
                val anIntent = Intent(context, PlayerService::class.java)
                unBind(context)
                context.stopService(anIntent)
            } catch (t: Throwable) {
                Log.w(TAG, "shutdownService failed", t)
            } finally {
                itsPlayerService = null
                serviceConnection = null
                mBound = false
            }
        }
    }

    private fun getServiceConnection(): ServiceConnection {
        return object : ServiceConnection {
            override fun onServiceConnected(className: ComponentName, binder: IBinder) {
                try {
                    if (Utils.isDebug) {
                        Log.d(TAG, "Service came online")
                    }
                    itsPlayerService = IPlayerService.Stub.asInterface(binder)
                    val local = Intent()
                    local.action = PlayerService.PLAYER_SERVICE_BOUND
                    AppEventManager.sendEvent(local)
                } catch (t: Throwable) {
                    Log.e(TAG, "onServiceConnected failed", t)
                }
            }

            override fun onServiceDisconnected(className: ComponentName) {
                try {
                    if (Utils.isDebug) {
                        Log.d(TAG, "Service offline")
                    }
                    applicationContext?.let { unBind(it) }
                    itsPlayerService = null
                } catch (t: Throwable) {
                    Log.w(TAG, "onServiceDisconnected cleanup failed", t)
                }
            }
        }
    }

    @JvmStatic
    fun isServiceBound(): Boolean = itsPlayerService != null

    @JvmStatic
    fun isPlaying(): Boolean {
        return try {
            itsPlayerService?.isPlaying ?: false
        } catch (t: Throwable) {
            Log.w(TAG, "isPlaying failed", t)
            false
        }
    }

    @JvmStatic
    fun getPlayerState(): PlayState {
        return try {
            itsPlayerService?.playerState ?: PlayState.Idle
        } catch (t: Throwable) {
            Log.w(TAG, "getPlayerState failed", t)
            PlayState.Idle
        }
    }

    @JvmStatic
    fun stop() {
        try {
            itsPlayerService?.Stop()
        } catch (t: Throwable) {
            Log.e(TAG, "stop failed", t)
        }
    }

    @JvmStatic
    fun play(station: DataRadioStation) {
        try {
            val app = applicationContext as? AMARadioApp
            app?.historyManager?.add(station)
            app?.reviewManager?.incrementActionCount()

            itsPlayerService?.let {
                // Pre-strip heavy metadata to prevent TransactionTooLargeException.
                // SetStation() already triggers playAndWarnIfMetered() -> playCurrentStation(),
                // so calling it.Play() here would start playback twice and bypass metered warnings.
                it.SetStation(station.getLightweightCopy())
            }
        } catch (t: Throwable) {
            Log.e(TAG, "play failed", t)
        }
    }

    @JvmStatic
    fun setStation(station: DataRadioStation) {
        try {
            itsPlayerService?.SetStation(station.getLightweightCopy())
        } catch (t: Throwable) {
            Log.e(TAG, "setStation failed", t)
        }
    }

    @JvmStatic
    fun skipToNext() {
        try {
            itsPlayerService?.SkipToNext()
        } catch (t: Throwable) {
            Log.e(TAG, "skipToNext failed", t)
        }
    }

    @JvmStatic
    fun skipToPrevious() {
        try {
            itsPlayerService?.SkipToPrevious()
        } catch (t: Throwable) {
            Log.e(TAG, "skipToPrevious failed", t)
        }
    }

    @JvmStatic
    fun pause(pauseReason: PauseReason) {
        try {
            itsPlayerService?.Pause(pauseReason)
        } catch (t: Throwable) {
            Log.e(TAG, "pause failed", t)
        }
    }

    @JvmStatic
    fun clearTimer() {
        try {
            itsPlayerService?.clearTimer()
        } catch (t: Throwable) {
            Log.e(TAG, "clearTimer failed", t)
        }
    }

    @JvmStatic
    fun addTimer(secondsAdd: Int) {
        try {
            itsPlayerService?.addTimer(secondsAdd)
        } catch (t: Throwable) {
            Log.e(TAG, "addTimer failed", t)
        }
    }

    @JvmStatic
    fun getTimerSeconds(): Long {
        return try {
            itsPlayerService?.timerSeconds ?: 0
        } catch (t: Throwable) {
            Log.e(TAG, "getTimerSeconds failed", t)
            0
        }
    }

    @JvmStatic
    fun getMetadataLive(): StreamLiveInfo {
        return try {
            itsPlayerService?.metadataLive ?: StreamLiveInfo(null)
        } catch (t: Throwable) {
            Log.e(TAG, "getMetadataLive failed", t)
            StreamLiveInfo(null)
        }
    }

    @JvmStatic
    fun getStationId(): String? {
        return try {
            itsPlayerService?.currentStationID
        } catch (t: Throwable) {
            Log.e(TAG, "getStationId failed", t)
            null
        }
    }

    @JvmStatic
    fun getCurrentStation(): DataRadioStation? {
        return try {
            itsPlayerService?.currentStation
        } catch (t: Throwable) {
            Log.e(TAG, "getCurrentStation failed", t)
            null
        }
    }

    @JvmStatic
    fun getTransferredBytes(): Long {
        return try {
            itsPlayerService?.transferredBytes ?: 0
        } catch (t: Throwable) {
            Log.w(TAG, "getTransferredBytes failed", t)
            0
        }
    }

    @JvmStatic
    fun getStationIcon(holder: ImageView, fromUrl: String?) {
        try {
            val context = applicationContext ?: holder.context
            val r = context.resources
            val px = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 70f, r.displayMetrics)

            if (fromUrl.isNullOrBlank() || fromUrl == "null") {
                holder.load(R.drawable.ic_radio_white_24dp) {
                    size(px.toInt(), px.toInt())
                    crossfade(true)
                }
                return
            }

            holder.load(fromUrl) {
                placeholder(R.drawable.ic_radio_white_24dp)
                error(R.drawable.ic_radio_white_24dp)
                if (px > 0) {
                    size(px.toInt(), px.toInt())
                }
                crossfade(true)
                diskCachePolicy(CachePolicy.ENABLED)
                networkCachePolicy(CachePolicy.ENABLED)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "getStationIcon failed for url=$fromUrl", t)
        }
    }

    @JvmStatic
    fun getPauseReason(): PauseReason {
        return try {
            itsPlayerService?.getPauseReason() ?: PauseReason.NONE
        } catch (t: Throwable) {
            Log.e(TAG, "getPauseReason failed", t)
            PauseReason.NONE
        }
    }

    @JvmStatic
    fun warnAboutMeteredConnection(playerType: PlayerType) {
        try {
            itsPlayerService?.warnAboutMeteredConnection(playerType)
        } catch (t: Throwable) {
            Log.e(TAG, "warnAboutMeteredConnection failed", t)
        }
    }

    @JvmStatic
    fun getAudioSessionId(): Int {
        return try {
            itsPlayerService?.audioSessionId ?: 0
        } catch (t: Throwable) {
            Log.w(TAG, "getAudioSessionId failed", t)
            0
        }
    }

    @JvmStatic
    fun getLastErrorMessageId(): Int {
        return try {
            itsPlayerService?.lastErrorMessageId ?: -1
        } catch (t: Throwable) {
            Log.w(TAG, "getLastErrorMessageId failed", t)
            -1
        }
    }

    @JvmStatic
    fun getLastWarningMessageId(): Int {
        return try {
            itsPlayerService?.lastWarningMessageId ?: -1
        } catch (t: Throwable) {
            Log.w(TAG, "getLastWarningMessageId failed", t)
            -1
        }
    }
}
