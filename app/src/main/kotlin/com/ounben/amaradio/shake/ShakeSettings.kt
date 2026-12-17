package com.ounben.amaradio.shake

import android.content.SharedPreferences
import android.util.Log
import androidx.core.content.edit
import com.ounben.amaradio.Utils
import com.ounben.amaradio.station.DataRadioStation

enum class ShakeActionMode(val prefValue: String) {
    OFF("off"),
    NEXT("next"),
    RANDOM("random"),
    RECORD("record");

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
    LOW("low", 27.0f),
    MEDIUM("medium", 20.0f),
    HIGH("high", 14.5f);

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
    private const val TAG = "ShakeSettings"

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
                safeGetString(prefs, PREF_ACTION, ShakeActionMode.OFF.prefValue)
            ),
            randomSource = ShakeRandomSource.fromPrefValue(
                safeGetString(prefs, PREF_RANDOM_SOURCE, ShakeRandomSource.CURRENT_LIST.prefValue)
            ),
            sensitivity = ShakeSensitivity.fromPrefValue(
                safeGetString(prefs, PREF_SENSITIVITY, ShakeSensitivity.MEDIUM.prefValue)
            ),
            workInBackground = safeGetBoolean(prefs, PREF_WORK_IN_BACKGROUND, false),
            ignoreWhileRecording = safeGetBoolean(prefs, PREF_IGNORE_WHILE_RECORDING, true),
            hapticFeedback = safeGetBoolean(prefs, PREF_HAPTIC_FEEDBACK, true)
        )
    }

    fun saveActionMode(prefs: SharedPreferences?, mode: ShakeActionMode) {
        safePutString(prefs, PREF_ACTION, mode.prefValue)
    }

    fun saveRandomSource(prefs: SharedPreferences?, source: ShakeRandomSource) {
        safePutString(prefs, PREF_RANDOM_SOURCE, source.prefValue)
    }

    fun saveSensitivity(prefs: SharedPreferences?, sensitivity: ShakeSensitivity) {
        safePutString(prefs, PREF_SENSITIVITY, sensitivity.prefValue)
    }

    fun saveWorkInBackground(prefs: SharedPreferences?, enabled: Boolean) {
        safePutBoolean(prefs, PREF_WORK_IN_BACKGROUND, enabled)
    }

    fun saveIgnoreWhileRecording(prefs: SharedPreferences?, enabled: Boolean) {
        safePutBoolean(prefs, PREF_IGNORE_WHILE_RECORDING, enabled)
    }

    fun saveHapticFeedback(prefs: SharedPreferences?, enabled: Boolean) {
        safePutBoolean(prefs, PREF_HAPTIC_FEEDBACK, enabled)
    }

    private fun safeGetString(prefs: SharedPreferences, key: String, default: String): String {
        return try {
            prefs.getString(key, default) ?: default
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to read string preference '$key', falling back to '$default'", t)
            default
        }
    }

    private fun safeGetBoolean(prefs: SharedPreferences, key: String, default: Boolean): Boolean {
        return try {
            prefs.getBoolean(key, default)
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to read boolean preference '$key', falling back to $default", t)
            default
        }
    }

    private fun safePutString(prefs: SharedPreferences?, key: String, value: String) {
        if (prefs == null) {
            Log.w(TAG, "Cannot save '$key=$value': SharedPreferences is null")
            return
        }
        try {
            prefs.edit { putString(key, value) }
            if (Utils.isDebug) {
                Log.d(TAG, "Saved $key=$value")
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to save string preference '$key=$value'", t)
        }
    }

    private fun safePutBoolean(prefs: SharedPreferences?, key: String, value: Boolean) {
        if (prefs == null) {
            Log.w(TAG, "Cannot save '$key=$value': SharedPreferences is null")
            return
        }
        try {
            prefs.edit { putBoolean(key, value) }
            if (Utils.isDebug) {
                Log.d(TAG, "Saved $key=$value")
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to save boolean preference '$key=$value'", t)
        }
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

    /**
     * Resolves which list route should supply stations for "Current list" shuffle / shake.
     * When the user is viewing a non-list screen (e.g. Settings, About, Statistics, Alarm)
     * or before navigation settles (`currentRoute == null`), falls back to [lastListRoute].
     */
    fun resolveEffectiveListRoute(
        currentRoute: String?,
        lastListRoute: String,
        listRoutes: Set<String>
    ): String = if (currentRoute != null && currentRoute in listRoutes) {
        currentRoute
    } else {
        lastListRoute
    }
}
