package com.ounben.amaradio.recorder.schedule

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json

internal val RECORDING_SCHEDULE_DISPLAY_COMPARATOR: Comparator<RecordingSchedule> =
    compareBy<RecordingSchedule>(
        { it.effectiveStartHourMinute().first },
        { it.effectiveStartHourMinute().second },
        { it.effectiveEndHourMinute().first },
        { it.effectiveEndHourMinute().second },
        { it.createdAtMs },
        { it.id }
    )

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
                .sortedWith(RECORDING_SCHEDULE_DISPLAY_COMPARATOR)
        } catch (t: Throwable) {
            Log.e(RECORDING_SCHEDULE_TAG, "Failed to decode scheduled recordings JSON", t)
            emptyList()
        }
    }
}

internal object RecordingScheduleFailureCodec {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encode(failures: List<RecordingScheduleFailure>): String {
        return json.encodeToString(failures)
    }

    fun decode(raw: String?): List<RecordingScheduleFailure> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            json.decodeFromString<List<RecordingScheduleFailure>>(raw)
                .filter { it.id.isNotBlank() && it.stationName.isNotBlank() }
                .sortedByDescending { it.failedAtMs }
                .take(MAX_FAILURE_HISTORY)
        } catch (t: Throwable) {
            Log.e(RECORDING_SCHEDULE_TAG, "Failed to decode scheduled recording failures JSON", t)
            emptyList()
        }
    }

    const val MAX_FAILURE_HISTORY = 25
}

/**
 * Persists scheduled recordings and failure logs in dedicated SharedPreferences so Room database
 * schemas remain completely untouched. Thread-safe with reactive StateFlow updates for Compose UI.
 */
class RecordingScheduleStore(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val lock = Any()
    private val _schedules = MutableStateFlow(loadLocked())
    val schedules: StateFlow<List<RecordingSchedule>> = _schedules.asStateFlow()

    private val _failures = MutableStateFlow(loadFailuresLocked())
    val failures: StateFlow<List<RecordingScheduleFailure>> = _failures.asStateFlow()

    fun getAll(): List<RecordingSchedule> = synchronized(lock) {
        _schedules.value
    }

    fun getById(id: String): RecordingSchedule? = synchronized(lock) {
        _schedules.value.firstOrNull { it.id == id }
    }

    fun upsert(schedule: RecordingSchedule) {
        synchronized(lock) {
            val updated = (_schedules.value.filterNot { it.id == schedule.id } + schedule)
                .sortedWith(RECORDING_SCHEDULE_DISPLAY_COMPARATOR)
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

    fun addFailure(failure: RecordingScheduleFailure) {
        synchronized(lock) {
            val deduped = if (failure.scheduleId.isNotBlank()) {
                _failures.value.filterNot { it.scheduleId == failure.scheduleId }
            } else {
                _failures.value
            }
            val updated = (listOf(failure) + deduped)
                .sortedByDescending { it.failedAtMs }
                .take(RecordingScheduleFailureCodec.MAX_FAILURE_HISTORY)
            saveFailuresLocked(updated)
        }
    }

    fun removeFailure(failureId: String): Boolean = synchronized(lock) {
        val current = _failures.value
        val updated = current.filterNot { it.id == failureId }
        if (updated.size == current.size) return false
        saveFailuresLocked(updated)
        true
    }

    fun clearFailures() {
        synchronized(lock) {
            if (_failures.value.isNotEmpty()) {
                saveFailuresLocked(emptyList())
            }
        }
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

    private fun loadFailuresLocked(): List<RecordingScheduleFailure> {
        return try {
            RecordingScheduleFailureCodec.decode(prefs.getString(KEY_FAILURES_JSON, null))
        } catch (t: Throwable) {
            Log.e(RECORDING_SCHEDULE_TAG, "Failed loading scheduled recording failures from preferences", t)
            emptyList()
        }
    }

    private fun saveFailuresLocked(list: List<RecordingScheduleFailure>) {
        try {
            val encoded = RecordingScheduleFailureCodec.encode(list)
            prefs.edit().putString(KEY_FAILURES_JSON, encoded).apply()
            _failures.value = list
        } catch (t: Throwable) {
            Log.e(RECORDING_SCHEDULE_TAG, "Failed saving scheduled recording failures to preferences", t)
        }
    }

    companion object {
        private const val PREFS_NAME = "amaradio_recording_schedules"
        private const val KEY_SCHEDULES_JSON = "schedules_json_v1"
        private const val KEY_FAILURES_JSON = "failures_json_v1"
    }
}
