package com.ounben.amaradio.widget

import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.state.PreferencesGlanceStateDefinition
import com.ounben.amaradio.service.PlayerService
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json

private const val TAG = "WidgetActions"

private fun startPlayerServiceSafely(context: Context, intent: Intent, actionName: String) {
    try {
        ContextCompat.startForegroundService(context, intent)
    } catch (t: Throwable) {
        Log.e(TAG, "Failed to start PlayerService for $actionName", t)
    }
}

class PlayPauseActionCallback : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        try {
            val intent = Intent(context, PlayerService::class.java).apply {
                action = PlayerService.ACTION_TOGGLE_PLAY_PAUSE
            }
            startPlayerServiceSafely(context, intent, "PlayPause")
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.e(TAG, "PlayPauseActionCallback failed", t)
        }
    }
}

class NextActionCallback : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        try {
            val intent = Intent(context, PlayerService::class.java).apply {
                action = PlayerService.ACTION_SKIP_TO_NEXT
            }
            startPlayerServiceSafely(context, intent, "Next")
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.e(TAG, "NextActionCallback failed", t)
        }
    }
}

class PreviousActionCallback : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        try {
            val intent = Intent(context, PlayerService::class.java).apply {
                action = PlayerService.ACTION_SKIP_TO_PREVIOUS
            }
            startPlayerServiceSafely(context, intent, "Previous")
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.e(TAG, "PreviousActionCallback failed", t)
        }
    }
}

class PlayStationActionCallback : ActionCallback {
    companion object {
        val stationUuidKey = ActionParameters.Key<String>("extra_station_uuid")
    }

    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        try {
            val uuid = parameters[stationUuidKey]?.toString()
            if (uuid.isNullOrBlank()) {
                Log.w(TAG, "PlayStationActionCallback invoked without station UUID")
                return
            }
            val intent = Intent(context, PlayerService::class.java).apply {
                action = PlayerService.ACTION_PLAY_STATION
                putExtra(PlayerService.EXTRA_STATION_ID, uuid)
            }
            startPlayerServiceSafely(context, intent, "PlayStation")
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.e(TAG, "PlayStationActionCallback failed", t)
        }
    }
}

class SwitchTabActionCallback : ActionCallback {
    companion object {
        val tabKey = ActionParameters.Key<String>("extra_tab")
    }

    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        try {
            val tab = parameters[tabKey] ?: "favorites"
            updateAppWidgetState(context, PreferencesGlanceStateDefinition, glanceId) { prefs ->
                val p = prefs.toMutablePreferences()
                p[WidgetState.activeTabKey] = tab
                p[WidgetState.playlistPickerOpenKey] = false
                p
            }
            WidgetUpdateHelper.updateFullWidget(context, glanceId)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.e(TAG, "SwitchTabActionCallback failed for glanceId=$glanceId", t)
        }
    }
}

class TogglePlaylistPickerActionCallback : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        try {
            updateAppWidgetState(context, PreferencesGlanceStateDefinition, glanceId) { prefs ->
                val p = prefs.toMutablePreferences()
                val isOpen = p[WidgetState.playlistPickerOpenKey] ?: false
                p[WidgetState.playlistPickerOpenKey] = !isOpen
                p[WidgetState.updateCounterKey] = (p[WidgetState.updateCounterKey] ?: 0) + 1
                p
            }
            AMARadioFullWidget().update(context, glanceId)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.e(TAG, "TogglePlaylistPickerActionCallback failed for glanceId=$glanceId", t)
        }
    }
}

class SelectPlaylistActionCallback : ActionCallback {
    companion object {
        val playlistIdKey = ActionParameters.Key<String>("playlist_id")
    }

    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        try {
            val playlistId = parameters[playlistIdKey] ?: ""
            updateAppWidgetState(context, PreferencesGlanceStateDefinition, glanceId) { prefs ->
                val p = prefs.toMutablePreferences()
                p[WidgetState.activeTabKey] = "favorites"
                p[WidgetState.selectedPlaylistIdKey] = playlistId
                p[WidgetState.playlistPickerOpenKey] = false
                p
            }
            WidgetUpdateHelper.updateFullWidget(context, glanceId)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.e(TAG, "SelectPlaylistActionCallback failed for glanceId=$glanceId", t)
        }
    }
}

class CyclePlaylistActionCallback : ActionCallback {
    companion object {
        val deltaKey = ActionParameters.Key<Int>("delta")
        private val json = Json { ignoreUnknownKeys = true }
    }

    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        try {
            val delta = parameters[deltaKey] ?: 1
            updateAppWidgetState(context, PreferencesGlanceStateDefinition, glanceId) { prefs ->
                val p = prefs.toMutablePreferences()
                val playlistsJson = p[WidgetState.playlistsJsonKey] ?: "[]"
                val playlists = try {
                    json.decodeFromString<List<WidgetPlaylistSummary>>(playlistsJson)
                } catch (t: Throwable) {
                    Log.w(TAG, "Failed to decode playlists JSON while cycling", t)
                    emptyList()
                }

                if (playlists.isNotEmpty()) {
                    val options = listOf("") + playlists.map { it.id }
                    val current = p[WidgetState.selectedPlaylistIdKey] ?: ""
                    val currentIdx = options.indexOf(current).let { if (it == -1) 0 else it }
                    val nextIdx = Math.floorMod(currentIdx + delta, options.size)
                    p[WidgetState.selectedPlaylistIdKey] = options[nextIdx]
                } else {
                    p[WidgetState.selectedPlaylistIdKey] = ""
                }
                p[WidgetState.activeTabKey] = "favorites"
                p[WidgetState.playlistPickerOpenKey] = false
                p
            }
            WidgetUpdateHelper.updateFullWidget(context, glanceId)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.e(TAG, "CyclePlaylistActionCallback failed for glanceId=$glanceId", t)
        }
    }
}
