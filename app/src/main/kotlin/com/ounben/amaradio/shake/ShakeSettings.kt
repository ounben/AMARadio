package com.ounben.amaradio.shake

import android.content.SharedPreferences
import androidx.core.content.edit
import com.ounben.amaradio.station.DataRadioStation

enum class ShakeActionMode(val prefValue: String) {
    OFF("off"),
    NEXT("next"),
    RANDOM("random");

    companion object {
        fun fromPrefValue(value: String?): ShakeActionMode =
            entries.firstOrNull { it.prefValue == value } ?: OFF
    }
}

enum class ShakeRandomSource(val prefValue: String) {
    CURRENT_LIST("current_list"),
    ALL_STATIONS("all_stations");

    companion object {
        fun fromPrefValue(value: String?): ShakeRandomSource =
            entries.firstOrNull { it.prefValue == value } ?: CURRENT_LIST
    }
}

enum class ShakeSensitivity(
    val prefValue: String,
    /** Linear acceleration magnitude threshold in m/s² (gravity removed). */
    val thresholdMetersPerSecSq: Float
) {
    LOW("low", 17.5f),
    MEDIUM("medium", 13.0f),
    HIGH("high", 9.0f);

    companion object {
        fun fromPrefValue(value: String?): ShakeSensitivity =
            entries.firstOrNull { it.prefValue == value } ?: MEDIUM
    }
}

data class ShakeConfig(
    val actionMode: ShakeActionMode = ShakeActionMode.OFF,
    val randomSource: ShakeRandomSource = ShakeRandomSource.CURRENT_LIST,
    val sensitivity: ShakeSensitivity = ShakeSensitivity.MEDIUM,
    val workInBackground: Boolean = false,
    val ignoreWhileRecording: Boolean = true,
    val hapticFeedback: Boolean = true
) {
    val isEnabled: Boolean
        get() = actionMode != ShakeActionMode.OFF
}

object ShakeSettings {
    const val PREF_ACTION = "settings_shake_action"
    const val PREF_RANDOM_SOURCE = "settings_shake_random_source"
    const val PREF_SENSITIVITY = "settings_shake_sensitivity"
    const val PREF_WORK_IN_BACKGROUND = "settings_shake_in_background"
    const val PREF_IGNORE_WHILE_RECORDING = "settings_shake_ignore_while_recording"
    const val PREF_HAPTIC_FEEDBACK = "settings_shake_haptic_feedback"

    val ALL_PREF_KEYS: Set<String> = setOf(
        PREF_ACTION,
        PREF_RANDOM_SOURCE,
        PREF_SENSITIVITY,
        PREF_WORK_IN_BACKGROUND,
        PREF_IGNORE_WHILE_RECORDING,
        PREF_HAPTIC_FEEDBACK
    )

    fun load(prefs: SharedPreferences?): ShakeConfig {
        if (prefs == null) return ShakeConfig()
        return ShakeConfig(
            actionMode = ShakeActionMode.fromPrefValue(
                prefs.getString(PREF_ACTION, ShakeActionMode.OFF.prefValue)
            ),
            randomSource = ShakeRandomSource.fromPrefValue(
                prefs.getString(PREF_RANDOM_SOURCE, ShakeRandomSource.CURRENT_LIST.prefValue)
            ),
            sensitivity = ShakeSensitivity.fromPrefValue(
                prefs.getString(PREF_SENSITIVITY, ShakeSensitivity.MEDIUM.prefValue)
            ),
            workInBackground = prefs.getBoolean(PREF_WORK_IN_BACKGROUND, false),
            ignoreWhileRecording = prefs.getBoolean(PREF_IGNORE_WHILE_RECORDING, true),
            hapticFeedback = prefs.getBoolean(PREF_HAPTIC_FEEDBACK, true)
        )
    }

    fun saveActionMode(prefs: SharedPreferences?, mode: ShakeActionMode) {
        prefs?.edit { putString(PREF_ACTION, mode.prefValue) }
    }

    fun saveRandomSource(prefs: SharedPreferences?, source: ShakeRandomSource) {
        prefs?.edit { putString(PREF_RANDOM_SOURCE, source.prefValue) }
    }

    fun saveSensitivity(prefs: SharedPreferences?, sensitivity: ShakeSensitivity) {
        prefs?.edit { putString(PREF_SENSITIVITY, sensitivity.prefValue) }
    }

    fun saveWorkInBackground(prefs: SharedPreferences?, enabled: Boolean) {
        prefs?.edit { putBoolean(PREF_WORK_IN_BACKGROUND, enabled) }
    }

    fun saveIgnoreWhileRecording(prefs: SharedPreferences?, enabled: Boolean) {
        prefs?.edit { putBoolean(PREF_IGNORE_WHILE_RECORDING, enabled) }
    }

    fun saveHapticFeedback(prefs: SharedPreferences?, enabled: Boolean) {
        prefs?.edit { putBoolean(PREF_HAPTIC_FEEDBACK, enabled) }
    }

    /**
     * Picks a random station from [stations], avoiding [excludeUuid] whenever there is
     * at least one other station in the list.
     */
    fun pickRandomExcluding(
        stations: List<DataRadioStation>,
        excludeUuid: String?
    ): DataRadioStation? {
        if (stations.isEmpty()) return null
        if (excludeUuid.isNullOrBlank() || stations.size == 1) {
            return stations.random()
        }
        val candidates = stations.filter { it.StationUuid != excludeUuid }
        return if (candidates.isNotEmpty()) candidates.random() else stations.random()
    }
}
