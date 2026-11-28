package com.ounben.amaradio.service

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import android.os.RemoteException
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
    @android.annotation.SuppressLint("StaticFieldLeak")
    private var applicationContext: Context? = null
    private var mBound = false
    private var serviceConnection: ServiceConnection? = null
    private var itsPlayerService: IPlayerService? = null

    @JvmStatic
    fun startService(context: Context) {
        val appCtx = context.applicationContext
        applicationContext = appCtx
        val anIntent = Intent(appCtx, PlayerService::class.java)
        
        // Use regular startService to avoid background-start restrictions during app launch.
        // The service will promote itself to foreground only when playback starts.
        appCtx.startService(anIntent)

        if (!mBound) {
            serviceConnection = getServiceConnection()
            appCtx.bindService(anIntent, serviceConnection!!, Context.BIND_AUTO_CREATE)
            mBound = true
        }
    }

    @JvmStatic
    fun bindService(context: Context) {
        val appCtx = context.applicationContext
        applicationContext = appCtx
        if (mBound) return
        serviceConnection = getServiceConnection()
        val anIntent = Intent(appCtx, PlayerService::class.java)
        appCtx.bindService(anIntent, serviceConnection!!, Context.BIND_AUTO_CREATE)
        mBound = true
    }

    private fun unBind(context: Context) {
        try {
            serviceConnection?.let { context.unbindService(it) }
        } catch (_: Exception) {
        }
        serviceConnection = null
        mBound = false
    }

    @JvmStatic
    fun shutdownService() {
        applicationContext?.let { context ->
            try {
                if (Utils.isDebug) {
                    Log.d("PlayerServiceUtil", "PlayerServiceUtil: shutdownService")
                }
                val anIntent = Intent(context, PlayerService::class.java)
                unBind(context)
                context.stopService(anIntent)
                itsPlayerService = null
                serviceConnection = null
            } catch (e: Exception) {
                if (Utils.isDebug) {
                    Log.d("PlayerServiceUtil", "PlayerServiceUtil: shutdownService E001:${e.message}")
                }
            }
        }
    }

    private fun getServiceConnection(): ServiceConnection {
        return object : ServiceConnection {
            override fun onServiceConnected(className: ComponentName, binder: IBinder) {
                if (Utils.isDebug) {
                    Log.d("PLAYER", "Service came online")
                }
                itsPlayerService = IPlayerService.Stub.asInterface(binder)
                val local = Intent()
                local.action = PlayerService.PLAYER_SERVICE_BOUND
                AppEventManager.sendEvent(local)
            }

            override fun onServiceDisconnected(className: ComponentName) {
                if (Utils.isDebug) {
                    Log.d("PLAYER", "Service offline")
                }
                applicationContext?.let { unBind(it) }
                itsPlayerService = null
            }
        }
    }

    @JvmStatic
    fun isServiceBound(): Boolean = itsPlayerService != null

    @JvmStatic
    fun isPlaying(): Boolean {
        return try {
            itsPlayerService?.isPlaying ?: false
        } catch (_: RemoteException) {
            false
        }
    }

    @JvmStatic
    fun getPlayerState(): PlayState {
        return try {
            itsPlayerService?.playerState ?: PlayState.Idle
        } catch (_: RemoteException) {
            PlayState.Idle
        }
    }

    @JvmStatic
    fun stop() {
        try {
            itsPlayerService?.Stop()
        } catch (e: RemoteException) {
            Log.e("", "$e")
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
        } catch (e: RemoteException) {
            Log.e("PLAYER", "RemoteException during play: $e")
        }
    }

    @JvmStatic
    fun setStation(station: DataRadioStation) {
        try {
            itsPlayerService?.SetStation(station.getLightweightCopy())
        } catch (e: RemoteException) {
            Log.e("PLAYER", "RemoteException during setStation: $e")
        }
    }

    @JvmStatic
    fun skipToNext() {
        try {
            itsPlayerService?.SkipToNext()
        } catch (e: RemoteException) {
            Log.e("", "$e")
        }
    }

    @JvmStatic
    fun skipToPrevious() {
        try {
            itsPlayerService?.SkipToPrevious()
        } catch (e: RemoteException) {
            Log.e("", "$e")
        }
    }

    @JvmStatic
    fun pause(pauseReason: PauseReason) {
        try {
            itsPlayerService?.Pause(pauseReason)
        } catch (e: RemoteException) {
            Log.e("", "$e")
        }
    }

    @JvmStatic
    fun clearTimer() {
        try {
            itsPlayerService?.clearTimer()
        } catch (e: RemoteException) {
            Log.e("", "$e")
        }
    }

    @JvmStatic
    fun addTimer(secondsAdd: Int) {
        try {
            itsPlayerService?.addTimer(secondsAdd)
        } catch (e: RemoteException) {
            Log.e("", "$e")
        }
    }

    @JvmStatic
    fun getTimerSeconds(): Long {
        return try {
            itsPlayerService?.timerSeconds ?: 0
        } catch (e: RemoteException) {
            Log.e("", "$e")
            0
        }
    }

    @JvmStatic
    fun getMetadataLive(): StreamLiveInfo {
        return try {
            itsPlayerService?.metadataLive ?: StreamLiveInfo(null)
        } catch (e: RemoteException) {
            Log.e("", "$e")
            StreamLiveInfo(null)
        }
    }

    @JvmStatic
    fun getStationId(): String? {
        return try {
            itsPlayerService?.currentStationID
        } catch (e: RemoteException) {
            Log.e("", "$e")
            null
        }
    }

    @JvmStatic
    fun getCurrentStation(): DataRadioStation? {
        return try {
            itsPlayerService?.currentStation
        } catch (e: RemoteException) {
            Log.e("", "$e")
            null
        }
    }

    @JvmStatic
    fun getTransferredBytes(): Long {
        return try {
            itsPlayerService?.transferredBytes ?: 0
        } catch (_: RemoteException) {
            0
        }
    }

    @JvmStatic
    fun getStationIcon(holder: ImageView, fromUrl: String?) {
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
    }

    @JvmStatic
    fun getPauseReason(): PauseReason {
        return try {
            itsPlayerService?.getPauseReason() ?: PauseReason.NONE
        } catch (e: RemoteException) {
            Log.e("", "$e")
            PauseReason.NONE
        }
    }

    @JvmStatic
    fun warnAboutMeteredConnection(playerType: PlayerType) {
        try {
            itsPlayerService?.warnAboutMeteredConnection(playerType)
        } catch (e: RemoteException) {
            Log.e("", "$e")
        }
    }

    @JvmStatic
    fun getAudioSessionId(): Int {
        return try {
            itsPlayerService?.audioSessionId ?: 0
        } catch (_: RemoteException) {
            0
        }
    }

    @JvmStatic
    fun getLastErrorMessageId(): Int {
        return try {
            itsPlayerService?.lastErrorMessageId ?: -1
        } catch (_: RemoteException) {
            -1
        }
    }

    @JvmStatic
    fun getLastWarningMessageId(): Int {
        return try {
            itsPlayerService?.lastWarningMessageId ?: -1
        } catch (_: RemoteException) {
            -1
        }
    }
}
