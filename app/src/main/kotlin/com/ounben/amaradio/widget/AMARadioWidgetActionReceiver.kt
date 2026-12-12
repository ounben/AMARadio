package com.ounben.amaradio.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.state.PreferencesGlanceStateDefinition
import com.ounben.amaradio.service.PlayerService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AMARadioWidgetActionReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "WidgetReceiver"

        const val ACTION_PLAY_STATION = "com.ounben.amaradio.widget.PLAY_STATION"
        const val ACTION_TOGGLE_PLAY_PAUSE = "com.ounben.amaradio.widget.TOGGLE_PLAY_PAUSE"
        const val ACTION_SKIP_NEXT = "com.ounben.amaradio.widget.SKIP_NEXT"
        const val ACTION_SKIP_PREV = "com.ounben.amaradio.widget.SKIP_PREV"
        const val ACTION_SWITCH_TAB = "com.ounben.amaradio.widget.SWITCH_TAB"

        const val EXTRA_STATION_UUID = "extra_station_uuid"
        const val EXTRA_PLAYLIST_ID = "extra_playlist_id"
        const val EXTRA_LIST_ID = "extra_list_id"
        const val EXTRA_TAB = "extra_tab"

        private val receiverScope = CoroutineScope(
            Dispatchers.IO + SupervisorJob() + CoroutineExceptionHandler { _, throwable ->
                Log.e(TAG, "Uncaught exception in widget receiver coroutine", throwable)
            }
        )
    }

    override fun onReceive(context: Context, intent: Intent) {
        try {
            val action = intent.action ?: return
            Log.d(TAG, "Action received: $action")

            when (action) {
                ACTION_PLAY_STATION -> {
                    val uuid = intent.getStringExtra(EXTRA_STATION_UUID)
                    if (uuid.isNullOrBlank()) {
                        Log.w(TAG, "Ignoring PLAY_STATION action with missing/blank UUID")
                        return
                    }
                    val playlistId = intent.getStringExtra(EXTRA_PLAYLIST_ID)
                    val listId = intent.getStringExtra(EXTRA_LIST_ID)
                    val serviceIntent = Intent(context, PlayerService::class.java).apply {
                        this.action = PlayerService.ACTION_PLAY_STATION
                        putExtra(PlayerService.EXTRA_STATION_ID, uuid)
                        if (!playlistId.isNullOrEmpty()) {
                            putExtra(PlayerService.EXTRA_PLAYLIST_ID, playlistId)
                        } else if (!listId.isNullOrEmpty()) {
                            putExtra(PlayerService.EXTRA_LIST_ID, listId)
                        }
                    }
                    startPlayerServiceSafely(context, serviceIntent, "PLAY_STATION")
                }
                ACTION_TOGGLE_PLAY_PAUSE -> {
                    val serviceIntent = Intent(context, PlayerService::class.java).apply {
                        this.action = PlayerService.ACTION_TOGGLE_PLAY_PAUSE
                    }
                    startPlayerServiceSafely(context, serviceIntent, "TOGGLE")
                }
                ACTION_SKIP_NEXT -> {
                    val serviceIntent = Intent(context, PlayerService::class.java).apply {
                        this.action = PlayerService.ACTION_SKIP_TO_NEXT
                    }
                    startPlayerServiceSafely(context, serviceIntent, "NEXT")
                }
                ACTION_SKIP_PREV -> {
                    val serviceIntent = Intent(context, PlayerService::class.java).apply {
                        this.action = PlayerService.ACTION_SKIP_TO_PREVIOUS
                    }
                    startPlayerServiceSafely(context, serviceIntent, "PREV")
                }
                ACTION_SWITCH_TAB -> {
                    val tab = intent.getStringExtra(EXTRA_TAB) ?: "favorites"
                    val appContext = context.applicationContext ?: context
                    val pendingResult = goAsync()
                    receiverScope.launch {
                        try {
                            val manager = GlanceAppWidgetManager(appContext)
                            val ids = manager.getGlanceIds(AMARadioFullWidget::class.java)
                            ids.forEach { id ->
                                try {
                                    updateAppWidgetState(appContext, PreferencesGlanceStateDefinition, id) { prefs ->
                                        val m = prefs.toMutablePreferences()
                                        m[WidgetState.activeTabKey] = tab
                                        m[WidgetState.playlistPickerOpenKey] = false
                                        m
                                    }
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (t: Throwable) {
                                    Log.e(TAG, "Failed to update tab state for widget $id", t)
                                }
                            }
                            // This now correctly preserves the player state from the service
                            WidgetUpdateHelper.refreshAllWidgets(appContext)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (t: Throwable) {
                            Log.e(TAG, "Failed to process SWITCH_TAB action", t)
                        } finally {
                            try {
                                pendingResult.finish()
                            } catch (t: Throwable) {
                                Log.w(TAG, "Failed to finish PendingResult", t)
                            }
                        }
                    }
                }
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Unhandled error in onReceive", t)
        }
    }

    private fun startPlayerServiceSafely(context: Context, serviceIntent: Intent, actionLabel: String) {
        try {
            ContextCompat.startForegroundService(context, serviceIntent)
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to start PlayerService for $actionLabel", t)
        }
    }
}
