package com.ounben.amaradio.players

import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.net.toUri
import androidx.preference.PreferenceManager
import com.ounben.amaradio.AMARadioApp
import com.ounben.amaradio.ActivityMain
import com.ounben.amaradio.AppEventManager
import com.ounben.amaradio.R
import com.ounben.amaradio.Utils
import com.ounben.amaradio.ui.showAppToast
import com.ounben.amaradio.playlist.PlaylistParser
import com.ounben.amaradio.station.DataRadioStation
import kotlinx.coroutines.*
import okhttp3.Request
import java.lang.ref.WeakReference

class PlayStationTask(
    private val stationToPlay: DataRadioStation,
    ctx: Context,
    private val playFunc: PlayFunc,
    private val postExecuteTask: PostExecuteTask? = null
) {
    fun interface PlayFunc {
        fun play(url: String, isHls: Boolean)
    }

    enum class ExecutionResult {
        FAILURE, SUCCESS
    }

    fun interface PostExecuteTask {
        fun onPostExecute(executionResult: ExecutionResult)
    }

    private val contextRef = WeakReference(ctx)
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var job: Job? = null

    companion object {
        @JvmStatic
        fun playExternal(stationToPlay: DataRadioStation, ctx: Context): PlayStationTask {
            return PlayStationTask(stationToPlay, ctx, { url, _ ->
                try {
                    val share = Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(url.toUri(), "audio/*")
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    ctx.startActivity(share)
                } catch (_: Exception) {
                    showAppToast(ctx, R.string.error_external_player_not_found)
                }
            }, null)
        }
    }

    fun execute() {
        val ctx = contextRef.get() ?: return
        AppEventManager.sendEvent(Intent(ActivityMain.ACTION_SHOW_LOADING))
        val AMARadioApp = ctx.applicationContext as AMARadioApp
        
        job = scope.launch {
            var streamUrl = stationToPlay.StreamUrl
            
            if (streamUrl.isEmpty()) {
                withContext(Dispatchers.Main) {
                    showAppToast(ctx.applicationContext, R.string.error_station_load)
                    postExecuteTask?.onPostExecute(ExecutionResult.FAILURE)
                    AppEventManager.sendEvent(Intent(ActivityMain.ACTION_HIDE_LOADING))
                }
                return@launch
            }

            var isHls = stationToPlay.Hls == 1 || Utils.urlIndicatesHlsStream(streamUrl)

            // Playlist resolution - Offload to IO dispatcher to avoid ANR on body.string()
            if (PlaylistParser.isPlaylist(streamUrl)) {
                val resolution = withContext(Dispatchers.IO) {
                    try {
                        val userAgent = Utils.getUserAgent(ctx)
                        val request = Request.Builder()
                            .url(streamUrl)
                            .header("User-Agent", userAgent)
                            .build()
                        AMARadioApp.httpClient.newCall(request).execute().use { response ->
                            if (response.isSuccessful) {
                                val contentType = response.header("Content-Type")
                                val finalUrl = response.request.url.toString()
                                val maxBytes = 128 * 1024L
                                val body = response.body?.use { body ->
                                    val source = body.source()
                                    source.request(maxBytes)
                                    val availableBytes = source.buffer.size.coerceAtMost(maxBytes)
                                    source.buffer.readUtf8(availableBytes)
                                }.orEmpty()

                                if (PlaylistParser.isHlsContent(contentType, body)) {
                                    finalUrl to true
                                } else {
                                    PlaylistParser.parse(streamUrl, body)?.let { parsedUrl ->
                                        parsedUrl to Utils.urlIndicatesHlsStream(parsedUrl)
                                    }
                                }
                            } else null
                        }
                    } catch (e: Throwable) {
                        Log.e("PLAY", "Playlist resolution failed for $streamUrl", e)
                        null
                    }
                }
                if (resolution != null) {
                    streamUrl = resolution.first
                    if (resolution.second) {
                        isHls = true
                    }
                }
            }
            if (Utils.urlIndicatesHlsStream(streamUrl)) {
                isHls = true
            }

            withContext(Dispatchers.Main) {
                stationToPlay.playableUrl = streamUrl
                playFunc.play(streamUrl, isHls)
                postExecuteTask?.onPostExecute(ExecutionResult.SUCCESS)
                AppEventManager.sendEvent(Intent(ActivityMain.ACTION_HIDE_LOADING))
            }

            // Parallel: Add to history and auto-favorite
            withContext(Dispatchers.Default) {
                if (stationToPlay.Bitrate > 0 || stationToPlay.TagsAll.isNotEmpty()) {
                    AMARadioApp.historyManager.add(stationToPlay)
                }
                
                val sharedPref = PreferenceManager.getDefaultSharedPreferences(ctx)
                if (sharedPref.getBoolean("auto_favorite", false)) {
                    if (!AMARadioApp.favouriteManager.has(stationToPlay.StationUuid)) {
                        AMARadioApp.favouriteManager.add(stationToPlay)
                        withContext(Dispatchers.Main) {
                            showAppToast(ctx, R.string.notify_autostarred)
                        }
                    }
                }
            }
        }
    }

    fun cancel() {
        job?.cancel()
    }
}
