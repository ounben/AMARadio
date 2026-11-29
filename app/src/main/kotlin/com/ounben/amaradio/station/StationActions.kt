package com.ounben.amaradio.station

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.net.toUri
import com.ounben.amaradio.AMARadioApp
import com.ounben.amaradio.ActivityMain
import com.ounben.amaradio.AppEventManager
import com.ounben.amaradio.R
import com.ounben.amaradio.Utils
import com.ounben.amaradio.players.selector.PlayerType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.lang.ref.WeakReference

object StationActions {
    private const val TAG = "StationActions"
    private val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
        Log.e(TAG, "Unhandled coroutine error in StationActions", throwable)
    }
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob() + exceptionHandler)

    @JvmStatic
    fun openStationHomeUrl(activity: Context, station: DataRadioStation) {
        try {
            val rawUrl = station.HomePageUrl.trim()
            if (rawUrl.isNotEmpty()) {
                val stationUrl = rawUrl.toUri()
                val newIntent = Intent(Intent.ACTION_VIEW, stationUrl)
                Utils.safeStartActivity(activity, newIntent, R.string.error_no_browser)
            } else {
                Utils.showToast(activity, R.string.error_no_homepage)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to open station homepage URL: ${station.HomePageUrl}", t)
            try {
                Utils.showToast(activity, R.string.error_no_browser)
            } catch (_: Throwable) {}
        }
    }

    private fun copyTextToClipboard(context: Context, text: String) {
        try {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            if (clipboard != null) {
                val clip = ClipData.newPlainText("Stream Url", text)
                clipboard.setPrimaryClip(clip)
                Utils.showToast(context, R.string.notify_stream_url_copied)
            } else {
                Log.e(TAG, "Clipboard is NULL!")
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to copy stream URL to clipboard", t)
        }
    }

    private fun retrieveAndCopyStreamUrlToClipboard(context: Context, station: DataRadioStation) {
        if (station.StreamUrl.isNotEmpty()) {
            copyTextToClipboard(context, station.StreamUrl)
            return
        }

        AppEventManager.sendEvent(Intent(ActivityMain.ACTION_SHOW_LOADING))
        val contextRef = WeakReference(context)

        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    val ctx = contextRef.get() ?: return@withContext null
                    val app = ctx.applicationContext as? AMARadioApp ?: return@withContext null
                    Utils.getRealStationLink(app.httpClient, ctx, station.StationUuid) ?: station.StreamUrl
                }

                val ctx = contextRef.get() ?: return@launch
                if (!result.isNullOrEmpty()) {
                    copyTextToClipboard(ctx, result)
                } else {
                    Utils.showToast(ctx, R.string.error_station_load)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to retrieve stream URL for clipboard", t)
                contextRef.get()?.let { Utils.showToast(it, R.string.error_station_load) }
            } finally {
                AppEventManager.sendEvent(Intent(ActivityMain.ACTION_HIDE_LOADING))
            }
        }
    }

    @JvmStatic
    fun markAsFavourite(context: Context, station: DataRadioStation) {
        try {
            val app = context.applicationContext as? AMARadioApp ?: return
            app.favouriteManager.add(station)
            Utils.showToast(context, R.string.notify_starred)
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to mark station as favourite: ${station.StationUuid}", t)
        }
    }

    @JvmStatic
    fun removeFromFavourites(context: Context, station: DataRadioStation) {
        try {
            val app = context.applicationContext as? AMARadioApp ?: return
            app.favouriteManager.remove(station.StationUuid)
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to remove station from favourites: ${station.StationUuid}", t)
        }
    }

    private fun startShareChooser(context: Context, stationName: String, shareText: String) {
        try {
            val share = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, stationName)
                putExtra(Intent.EXTRA_TEXT, shareText)
            }
            val title = context.resources.getString(R.string.share_action)
            val chooser = Intent.createChooser(share, title)
            Utils.safeStartActivity(context, chooser, R.string.error_station_load)
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to start share chooser for station '$stationName'", t)
        }
    }

    @JvmStatic
    fun share(context: Context, station: DataRadioStation) {
        val urlToShare = station.StreamUrl.ifEmpty { station.HomePageUrl }
        if (urlToShare.isNotEmpty()) {
            val shareText = if (station.Name.isNotBlank()) "${station.Name}\n$urlToShare" else urlToShare
            startShareChooser(context, station.Name, shareText)
            return
        }

        AppEventManager.sendEvent(Intent(ActivityMain.ACTION_SHOW_LOADING))
        val contextRef = WeakReference(context)

        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    val ctx = contextRef.get() ?: return@withContext null
                    val app = ctx.applicationContext as? AMARadioApp ?: return@withContext null
                    Utils.getRealStationLink(app.httpClient, ctx, station.StationUuid) ?: station.HomePageUrl
                }

                val ctx = contextRef.get() ?: return@launch
                if (!result.isNullOrEmpty()) {
                    val asyncShareText = if (station.Name.isNotBlank()) "${station.Name}\n$result" else result
                    startShareChooser(ctx, station.Name, asyncShareText)
                } else {
                    Utils.showToast(ctx, R.string.error_station_load)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to share station ${station.StationUuid}", t)
                contextRef.get()?.let { Utils.showToast(it, R.string.error_station_load) }
            } finally {
                AppEventManager.sendEvent(Intent(ActivityMain.ACTION_HIDE_LOADING))
            }
        }
    }

    @JvmStatic
    fun playInAMARadio(context: Context, station: DataRadioStation) {
        try {
            Utils.playAndWarnIfMetered(context, station, PlayerType.AMARadio) {
                Utils.play(station)
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to play station ${station.StationUuid}", t)
        }
    }
}
