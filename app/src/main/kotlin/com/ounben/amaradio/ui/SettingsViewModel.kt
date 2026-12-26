package com.ounben.amaradio.ui

import android.app.Application
import android.content.SharedPreferences
import android.util.Log
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.preference.PreferenceManager
import com.ounben.amaradio.R
import com.ounben.amaradio.utils.LocaleUtils
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

class SettingsViewModel(application: Application) : AndroidViewModel(application) {
    companion object {
        private const val TAG = "SettingsViewModel"
    }

    private val sharedPref = PreferenceManager.getDefaultSharedPreferences(application)

    data class SettingsUiState(
        val themeName: String = "system",
        val uiScaleLevel: String = "standard",
        val language: String = "system",
        val localCountry: String = "SYSTEM",
        val startupAction: String = "",
        val skipQueueAfterRestart: String = com.ounben.amaradio.service.PlaybackSource.MODE_HISTORY,
        val playExternal: Boolean = false,
        val warnNoWifi: Boolean = false,
        val pauseWhenNoisy: Boolean = true,
        val autoResumeHeadset: Boolean = false,
        val autoResumeBluetooth: Boolean = false,
        val connectTimeout: Int = 5,
        val readTimeout: Int = 10,
        val retryTimeout: Int = 10,
        val retryDelay: Int = 100,
        val resumeWithin: Int = 60,
        val autoDbUpdate: Boolean = true,
        val stationClickCounter: Boolean = true,
        val removeNotificationOnStop: Boolean = false,
        val autoResumeAudioFocus: Boolean = true,
        val volumeNormalization: Boolean = false,
        val dynamicRangeCompression: String = com.ounben.amaradio.audio.DynamicRangeCompressionMode.OFF.prefValue,
        val coverArtProvider: String = "off",
        val loadIcons: Boolean = com.ounben.amaradio.Utils.DEFAULT_LOAD_ICONS,
        val castBackend: String = com.ounben.amaradio.cast.CastBackend.defaultBackend(
            com.ounben.amaradio.cast.CastManager.isGoogleCastSupported
        ).prefValue,
        val androidAutoLayout: String = com.ounben.amaradio.service.AMARadioBrowser.ANDROID_AUTO_LAYOUT_GRID,
        val showShuffleButton: Boolean = true,
        val showScrollButtons: Boolean = true,
        val shakeConfig: com.ounben.amaradio.shake.ShakeConfig = com.ounben.amaradio.shake.ShakeConfig(),
        val isReviewCompleted: Boolean = false
    )

    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        loadSettings()
    }

    init {
        loadSettings()
        try {
            sharedPref.registerOnSharedPreferenceChangeListener(prefListener)
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to register SharedPreferences listener", t)
        }
    }

    override fun onCleared() {
        try {
            sharedPref.unregisterOnSharedPreferenceChangeListener(prefListener)
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to unregister SharedPreferences listener", t)
        }
    }

    private fun loadSettings() {
        try {
            val app = getApplication<Application>()
            val defaultStartupAction = "last"

            // Migration of old localized startup actions to technical keys
            val rawValue = sharedPref.getString("startup_action", null)
            if ((rawValue != null && rawValue.contains("@string")) || (rawValue != null && !listOf("history", "favorites", "stations", "last").contains(rawValue))) {
                val migratedValue = when (rawValue) {
                    app.getString(R.string.startup_show_history) -> "history"
                    app.getString(R.string.startup_show_favorites) -> "favorites"
                    app.getString(R.string.startup_show_all_stations) -> "stations"
                    app.getString(R.string.startup_show_last_view) -> "last"
                    else -> "last"
                }
                sharedPref.edit { putString("startup_action", migratedValue) }
            }

            val currentAction = sharedPref.getString("startup_action", defaultStartupAction) ?: defaultStartupAction

            _uiState.update {
                it.copy(
                    themeName = sharedPref.getString("theme_name", "system") ?: "system",
                    uiScaleLevel = sharedPref.getString("ui_scale_level", "standard") ?: "standard",
                    language = sharedPref.getString("settings_language", "system") ?: "system",
                    localCountry = sharedPref.getString("settings_manual_country_code", "SYSTEM") ?: "SYSTEM",
                    startupAction = currentAction,
                    playExternal = sharedPref.getBoolean("play_external", false),
                    warnNoWifi = sharedPref.getBoolean("warn_no_wifi", false),
                    pauseWhenNoisy = sharedPref.getBoolean("pause_when_noisy", true),
                    autoResumeHeadset = sharedPref.getBoolean("auto_resume_on_wired_headset_connection", false),
                    autoResumeBluetooth = sharedPref.getBoolean("auto_resume_on_bluetooth_a2dp_connection", false),
                    connectTimeout = sharedPref.getInt("stream_connect_timeout", 5),
                    readTimeout = sharedPref.getInt("stream_read_timeout", 10),
                    retryTimeout = sharedPref.getInt("settings_retry_timeout", 10),
                    retryDelay = sharedPref.getInt("settings_retry_delay", 100),
                    resumeWithin = sharedPref.getInt("settings_resume_within", 60),
                    autoDbUpdate = sharedPref.getBoolean("settings_auto_db_update", app.resources.getBoolean(R.bool.default_auto_db_update)),
                    stationClickCounter = sharedPref.getBoolean("settings_station_click_counter", app.resources.getBoolean(R.bool.default_station_click_counter)),
                    removeNotificationOnStop = sharedPref.getBoolean("settings_remove_notification_on_stop", false),
                    autoResumeAudioFocus = sharedPref.getBoolean("settings_auto_resume_audio_focus", true),
                    volumeNormalization = sharedPref.getBoolean("settings_volume_normalization", false),
                    dynamicRangeCompression = com.ounben.amaradio.audio.DynamicRangeCompressionMode.fromPrefValue(
                        sharedPref.getString(
                            com.ounben.amaradio.audio.StationAudioManager.PREF_DYNAMIC_RANGE_COMPRESSION,
                            com.ounben.amaradio.audio.DynamicRangeCompressionMode.OFF.prefValue
                        )
                    ).prefValue,
                    coverArtProvider = sharedPref.getString("settings_cover_art_provider", "off") ?: "off",
                    loadIcons = sharedPref.getBoolean(
                        com.ounben.amaradio.Utils.PREF_LOAD_ICONS,
                        com.ounben.amaradio.Utils.DEFAULT_LOAD_ICONS
                    ),
                    castBackend = com.ounben.amaradio.cast.CastBackend.resolve(
                        sharedPref.getString(com.ounben.amaradio.cast.CastBackend.PREF_KEY, null),
                        com.ounben.amaradio.cast.CastManager.isGoogleCastSupported
                    ).prefValue,
                    androidAutoLayout = sharedPref.getString(
                        com.ounben.amaradio.service.AMARadioBrowser.PREF_KEY_ANDROID_AUTO_LAYOUT,
                        com.ounben.amaradio.service.AMARadioBrowser.ANDROID_AUTO_LAYOUT_GRID
                    ) ?: com.ounben.amaradio.service.AMARadioBrowser.ANDROID_AUTO_LAYOUT_GRID,
                    skipQueueAfterRestart = sharedPref.getString(
                        com.ounben.amaradio.service.PlaybackSource.PREF_KEY_MODE,
                        com.ounben.amaradio.service.PlaybackSource.MODE_HISTORY
                    ) ?: com.ounben.amaradio.service.PlaybackSource.MODE_HISTORY,
                    showShuffleButton = sharedPref.getBoolean("settings_show_shuffle_button", true),
                    showScrollButtons = sharedPref.getBoolean("settings_show_scroll_buttons", true),
                    shakeConfig = com.ounben.amaradio.shake.ShakeSettings.load(sharedPref),
                    isReviewCompleted = sharedPref.getBoolean("review_completed", false)
                )
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to load settings", t)
        }
    }

    fun updateString(key: String, value: String) {
        try {
            if (key == "settings_language") {
                sharedPref.edit { putString(key, value) }
                LocaleUtils.applyLocale(value)
            } else if (key == com.ounben.amaradio.cast.CastBackend.PREF_KEY) {
                sharedPref.edit { putString(key, value) }
                val selected = com.ounben.amaradio.cast.CastBackend.resolve(
                    value,
                    com.ounben.amaradio.cast.CastManager.isGoogleCastSupported
                )
                if (selected != com.ounben.amaradio.cast.CastBackend.GOOGLE_CAST) {
                    try {
                        com.ounben.amaradio.cast.CastManager.getInstance()?.stopAndDisconnectCastSession(true)
                    } catch (t: Throwable) {
                        Log.w(TAG, "Failed to disconnect Google Cast session on backend switch", t)
                    }
                } else {
                    try {
                        val appContext = getApplication<Application>().applicationContext
                        com.ounben.amaradio.cast.CastManager.getInstance(appContext)?.ensureInitializedAsync(appContext)
                    } catch (t: Throwable) {
                        Log.w(TAG, "Failed to initialize Google Cast on backend switch", t)
                    }
                }
                if (selected != com.ounben.amaradio.cast.CastBackend.FCAST) {
                    try {
                        com.ounben.amaradio.cast.fcast.FCastManager.getInstance(getApplication()).disconnect(true)
                    } catch (t: Throwable) {
                        Log.w(TAG, "Failed to disconnect FCast session on backend switch", t)
                    }
                }
            } else {
                sharedPref.edit { putString(key, value) }
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to update string setting key='$key'", t)
        }
    }

    fun updateBoolean(key: String, value: Boolean) {
        try {
            sharedPref.edit { putBoolean(key, value) }
            if (key == "settings_auto_db_update") {
                com.ounben.amaradio.service.SyncWorker.enqueue(getApplication())
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to update boolean setting key='$key'", t)
        }
    }

    fun updateInt(key: String, value: Int) {
        try {
            sharedPref.edit { putInt(key, value) }
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to update int setting key='$key'", t)
        }
    }
}
