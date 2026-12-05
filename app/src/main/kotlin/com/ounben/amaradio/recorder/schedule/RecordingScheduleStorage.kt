package com.ounben.amaradio.recorder.schedule

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json

internal object RecordingScheduleCodec {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encode(schedules: List<RecordingSchedule>): String {
        return json.encodeToString(schedules)
    }

    fun decode(raw: String?): List<RecordingSchedule> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            json.decodeFromString<List<RecordingSchedule>>(raw)
                .filter { it.id.isNotBlank() && it.stationUuid.isNotBlank() && it.streamUrl.isNotBlank() && it.endTimeMs > it.startTimeMs }
                .sortedBy { it.startTimeMs }
        } catch (t: Throwable) {
            Log.e(RECORDING_SCHEDULE_TAG, "Failed to decode scheduled recordings JSON", t)
            emptyList()
        }
    }
}

/**
 * Persists scheduled recordings in dedicated SharedPreferences so Room database schemas remain
 * completely untouched. Thread-safe with reactive StateFlow updates for Compose UI.
 */
class RecordingScheduleStore(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val lock = Any()
    private val _schedules = MutableStateFlow(loadLocked())
    val schedules: StateFlow<List<RecordingSchedule>> = _schedules.asStateFlow()

    fun getAll(): List<RecordingSchedule> = synchronized(lock) {
        _schedules.value
    }

    fun getById(id: String): RecordingSchedule? = synchronized(lock) {
        _schedules.value.firstOrNull { it.id == id }
    }

    fun upsert(schedule: RecordingSchedule) {
        synchronized(lock) {
            val updated = (_schedules.value.filterNot { it.id == schedule.id } + schedule)
                .sortedBy { it.startTimeMs }
            saveLocked(updated)
        }
    }

    fun remove(id: String): RecordingSchedule? = synchronized(lock) {
        val current = _schedules.value
        val removed = current.firstOrNull { it.id == id } ?: return null
        val updated = current.filterNot { it.id == id }
        saveLocked(updated)
        removed
    }

    fun pruneExpired(nowMs: Long = System.currentTimeMillis()): List<RecordingSchedule> = synchronized(lock) {
        val current = _schedules.value
        val (expired, active) = current.partition { it.endTimeMs <= nowMs }
        if (expired.isNotEmpty()) {
            saveLocked(active)
        }
        expired
    }

    private fun loadLocked(): List<RecordingSchedule> {
        return try {
            RecordingScheduleCodec.decode(prefs.getString(KEY_SCHEDULES_JSON, null))
        } catch (t: Throwable) {
            Log.e(RECORDING_SCHEDULE_TAG, "Failed loading scheduled recordings from preferences", t)
            emptyList()
        }
    }

    private fun saveLocked(list: List<RecordingSchedule>) {
        try {
            val encoded = RecordingScheduleCodec.encode(list)
            prefs.edit().putString(KEY_SCHEDULES_JSON, encoded).apply()
            _schedules.value = list
        } catch (t: Throwable) {
            Log.e(RECORDING_SCHEDULE_TAG, "Failed saving scheduled recordings to preferences", t)
        }
    }

    companion object {
        private const val PREFS_NAME = "amaradio_recording_schedules"
        private const val KEY_SCHEDULES_JSON = "schedules_json_v1"
    }
}
