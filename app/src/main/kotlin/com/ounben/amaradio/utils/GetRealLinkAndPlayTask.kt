package com.ounben.amaradio.utils

import android.content.Context
import android.util.Log
import com.ounben.amaradio.AMARadioApp
import com.ounben.amaradio.IPlayerService
import com.ounben.amaradio.Utils
import com.ounben.amaradio.station.DataRadioStation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.lang.ref.WeakReference

@Suppress("unused")
class GetRealLinkAndPlayTask(context: Context, private val station: DataRadioStation, playerService: IPlayerService) {
    companion object {
        private const val TAG = "GetRealLinkAndPlayTask"
    }

    private val contextRef = WeakReference(context)
    private val playerServiceRef = WeakReference(playerService)
    private val httpClient = (context.applicationContext as? AMARadioApp)?.httpClient
    private val scope = CoroutineScope(
        Dispatchers.Main + SupervisorJob() + CoroutineExceptionHandler { _, throwable ->
            Log.e(TAG, "Uncaught coroutine exception in GetRealLinkAndPlayTask", throwable)
        }
    )
    private var job: Job? = null

    fun execute() {
        job = scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    try {
                        val context = contextRef.get()
                        if (context != null) {
                            if (station.StreamUrl.isNotEmpty()) {
                                station.StreamUrl
                            } else if (httpClient != null) {
                                val link = Utils.getRealStationLink(httpClient, context.applicationContext, station.StationUuid)
                                link ?: station.StreamUrl
                            } else {
                                Log.e(TAG, "HTTP client unavailable to resolve station link for ${station.StationUuid}")
                                null
                            }
                        } else null
                    } catch (e: CancellationException) {
                        throw e
                    } catch (t: Throwable) {
                        Log.e(TAG, "Failed to resolve real station link for ${station.StationUuid}", t)
                        null
                    }
                }

                val playerService = playerServiceRef.get()
                if (!result.isNullOrEmpty() && playerService != null && job?.isCancelled == false) {
                    try {
                        station.playableUrl = result
                        playerService.SetStation(station)
                    } catch (t: Throwable) {
                        Log.e(TAG, "Failed to pass station ${station.StationUuid} to PlayerService", t)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.e(TAG, "GetRealLinkAndPlayTask execution failed", t)
            }
        }
    }

    fun cancel() {
        try {
            job?.cancel()
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to cancel GetRealLinkAndPlayTask", t)
        }
    }
}
