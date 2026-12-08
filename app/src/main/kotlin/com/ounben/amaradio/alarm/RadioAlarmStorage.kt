package com.ounben.amaradio.alarm

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json

internal val RADIO_ALARM_DISPLAY_COMPARATOR: Comparator<RadioAlarm> =
    compareBy<RadioAlarm>({ it.hour }, { it.minute }, { it.createdAtMs }, { it.id })

internal object RadioAlarmCodec {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encode(alarms: List<RadioAlarm>): String {
        return json.encodeToString(alarms)
    }

    fun decode(raw: String?): List<RadioAlarm> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            json.decodeFromString<List<RadioAlarm>>(raw)
                .filter {
                    it.id.isNotBlank() &&
                        it.stationUuid.isNotBlank() &&
                        it.streamUrl.isNotBlank() &&
                        it.hour in 0..23 &&
                        it.minute in 0..59
                }
                .sortedWith(RADIO_ALARM_DISPLAY_COMPARATOR)
        } catch (t: Throwable) {
            Log.e(RADIO_ALARM_TAG, "Failed to decode radio alarms JSON", t)
            emptyList()
        }
    }
}

/**
 * Persists radio alarms in dedicated SharedPreferences so Room database schemas remain untouched.
 * Thread-safe with reactive StateFlow updates for Compose UI.
 */
class RadioAlarmStore(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val lock = Any()
    private val _alarms = MutableStateFlow(loadLocked())
    val alarms: StateFlow<List<RadioAlarm>> = _alarms.asStateFlow()

    fun getAll(): List<RadioAlarm> = synchronized(lock) {
        _alarms.value
    }

    fun getById(id: String): RadioAlarm? = synchronized(lock) {
        _alarms.value.firstOrNull { it.id == id }
    }

    fun upsert(alarm: RadioAlarm) {
        synchronized(lock) {
            val updated = (_alarms.value.filterNot { it.id == alarm.id } + alarm)
                .sortedWith(RADIO_ALARM_DISPLAY_COMPARATOR)
            saveLocked(updated)
        }
    }

    fun remove(id: String): RadioAlarm? = synchronized(lock) {
        val current = _alarms.value
        val removed = current.firstOrNull { it.id == id } ?: return null
        val updated = current.filterNot { it.id == id }
        saveLocked(updated)
        removed
    }

    private fun loadLocked(): List<RadioAlarm> {
        return try {
            RadioAlarmCodec.decode(prefs.getString(KEY_ALARMS_JSON, null))
        } catch (t: Throwable) {
            Log.e(RADIO_ALARM_TAG, "Failed loading radio alarms from preferences", t)
            emptyList()
        }
    }

    private fun saveLocked(list: List<RadioAlarm>) {
        try {
            val encoded = RadioAlarmCodec.encode(list)
            prefs.edit().putString(KEY_ALARMS_JSON, encoded).apply()
            _alarms.value = list
        } catch (t: Throwable) {
            Log.e(RADIO_ALARM_TAG, "Failed saving radio alarms to preferences", t)
        }
    }

    companion object {
        private const val PREFS_NAME = "amaradio_radio_alarms"
        private const val KEY_ALARMS_JSON = "alarms_json_v1"
    }
}
