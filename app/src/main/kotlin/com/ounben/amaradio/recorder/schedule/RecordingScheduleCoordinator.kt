package com.ounben.amaradio.recorder.schedule

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.ounben.amaradio.ActivityMain
import com.ounben.amaradio.R
import com.ounben.amaradio.recorder.RecordManager
import com.ounben.amaradio.recorder.RecordService
import com.ounben.amaradio.service.PlayerService
import com.ounben.amaradio.station.DataRadioStation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import java.util.concurrent.ConcurrentHashMap

/**
 * Coordinates scheduling, cancelling, rescheduling, and executing exact-time radio recordings.
 *
 * Reliability on locked phones & deep Doze (Android 12-17):
 * 1. Uses [AlarmManager.setAlarmClock] as primary start trigger so Android wakes out of deep Doze
 *    at the exact minute, grants an undisputed background FGS start exemption, and restores network access.
 * 2. Falls back to [AlarmManager.setExactAndAllowWhileIdle] if `setAlarmClock` is unavailable.
 * 3. Waits for Doze network reactivation via [awaitNetworkReady] before launching the audio stream.
 * 4. Schedules an exact backup stop alarm in case coroutine timers drift while the device is locked.
 */
class RecordingScheduleManager private constructor(context: Context) {

    sealed class ScheduleResult {
        data class Success(val schedule: RecordingSchedule) : ScheduleResult()
        data class ValidationFailed(val error: ScheduleValidationError) : ScheduleResult()
        data object MissingExactAlarmPermission : ScheduleResult()
        data object InvalidStation : ScheduleResult()
        data class Failure(val reason: String) : ScheduleResult()
    }

    private data class ScheduledPlaybackRequest(
        val station: DataRadioStation,
        val plannedEndTimeMs: Long
    )

    private val appContext = context.applicationContext
    private val store = RecordingScheduleStore(appContext)
    private val pendingPlaybackRequests = ConcurrentHashMap<String, ScheduledPlaybackRequest>()
    val schedules: StateFlow<List<RecordingSchedule>> = store.schedules
    val failures: StateFlow<List<RecordingScheduleFailure>> = store.failures

    fun getPendingSchedule(scheduleId: String): RecordingSchedule? = store.getById(scheduleId)

    fun getAllSchedulesForBackup(): List<RecordingSchedule> = store.getAll()

    /**
     * Restores scheduled recordings imported from a backup ZIP, updates reactive UI state, and
     * schedules active repeating or future one-shot schedules without firing overdue catch-ups.
     */
    fun restoreSchedulesFromBackup(importedSchedules: List<RecordingSchedule>): Int {
        if (importedSchedules.isEmpty()) return 0
        var restoredCount = 0
        try {
            val now = System.currentTimeMillis()
            val featureEnabled = isRecordingFeatureEnabled(appContext)
            val canExact = featureEnabled && canScheduleExactAlarms()
            for (raw in importedSchedules) {
                if (raw.id.isBlank() ||
                    raw.stationUuid.isBlank() ||
                    raw.streamUrl.isBlank() ||
                    raw.endTimeMs <= raw.startTimeMs
                ) {
                    continue
                }
                val normalizedTzId = RecordingScheduleTimeZoneHelper.normalizeTimeZoneId(raw.timeZoneId)
                val scheduleTz = RecordingScheduleTimeZoneHelper.resolveTimeZone(normalizedTzId)
                val normalized = when {
                    raw.isRepeating -> {
                        val (sH, sM) = raw.effectiveStartHourMinute(scheduleTz)
                        val (eH, eM) = raw.effectiveEndHourMinute(scheduleTz)
                        val nextWindow = RecordingScheduleTimeCalculator.computeNextRepeatingWindow(
                            startHour = sH,
                            startMinute = sM,
                            endHour = eH,
                            endMinute = eM,
                            repeatDays = raw.repeatDays,
                            nowMs = now,
                            timeZone = scheduleTz
                        )
                        raw.copy(
                            startTimeMs = nextWindow.startTimeMs,
                            endTimeMs = nextWindow.endTimeMs,
                            startHour = sH,
                            startMinute = sM,
                            endHour = eH,
                            endMinute = eM,
                            timeZoneId = normalizedTzId
                        )
                    }
                    raw.endTimeMs <= now -> {
                        // Skip already-elapsed one-shot schedules from older backups
                        continue
                    }
                    raw.startTimeMs <= now -> {
                        raw.copy(enabled = false, timeZoneId = normalizedTzId)
                    }
                    else -> raw.copy(timeZoneId = normalizedTzId)
                }
                cancelStartAlarmOnly(normalized.id)
                store.upsert(normalized)
                if (featureEnabled && normalized.enabled && normalized.startTimeMs > now && canExact) {
                    registerStartAlarm(normalized)
                }
                restoredCount++
            }
            Log.i(RECORDING_SCHEDULE_TAG, "Restored $restoredCount recording schedules from backup")
        } catch (t: Throwable) {
            Log.e(RECORDING_SCHEDULE_TAG, "Failed restoring recording schedules from backup", t)
        }
        return restoredCount
    }

    fun dismissFailure(failureId: String): Boolean {
        return try {
            val removed = store.removeFailure(failureId)
            Log.i(RECORDING_SCHEDULE_TAG, "Dismissed scheduled recording failure [$failureId] (found=$removed)")
            removed
        } catch (t: Throwable) {
            Log.e(RECORDING_SCHEDULE_TAG, "Failed dismissing scheduled recording failure [$failureId]", t)
            false
        }
    }

    fun clearFailures() {
        try {
            store.clearFailures()
            Log.i(RECORDING_SCHEDULE_TAG, "Cleared all scheduled recording failure notices")
        } catch (t: Throwable) {
            Log.e(RECORDING_SCHEDULE_TAG, "Failed clearing scheduled recording failure notices", t)
        }
    }

    fun recordFailure(
        schedule: RecordingSchedule,
        reason: RecordingScheduleFailureReason,
        detail: String = ""
    ) {
        recordFailure(
            scheduleId = schedule.id,
            stationUuid = schedule.stationUuid,
            stationName = schedule.stationName,
            iconUrl = schedule.iconUrl,
            scheduledStartTimeMs = schedule.startTimeMs,
            scheduledEndTimeMs = schedule.endTimeMs,
            reason = reason,
            detail = detail
        )
    }

    fun recordFailure(
        scheduleId: String,
        stationUuid: String,
        stationName: String,
        iconUrl: String = "",
        scheduledStartTimeMs: Long = 0L,
        scheduledEndTimeMs: Long = 0L,
        reason: RecordingScheduleFailureReason,
        detail: String = ""
    ) {
        try {
            if (!isRecordingFeatureEnabled(appContext)) return
            val safeName = stationName.ifBlank { "Radio" }
            val trimmedDetail = detail.trim().take(240)
            Log.e(
                RECORDING_SCHEDULE_TAG,
                "Scheduled recording FAILED [$scheduleId] '$safeName': reason=$reason" +
                    if (trimmedDetail.isNotEmpty()) " detail=$trimmedDetail" else ""
            )
            val failure = RecordingScheduleFailure(
                scheduleId = scheduleId,
                stationUuid = stationUuid,
                stationName = safeName,
                iconUrl = iconUrl,
                scheduledStartTimeMs = scheduledStartTimeMs,
                scheduledEndTimeMs = scheduledEndTimeMs,
                failedAtMs = System.currentTimeMillis(),
                reason = reason,
                detail = trimmedDetail
            )
            store.addFailure(failure)
            postFailureNotification(failure)
        } catch (t: Throwable) {
            Log.e(RECORDING_SCHEDULE_TAG, "Failed recording scheduled failure for [$scheduleId]", t)
        }
    }

    fun canScheduleExactAlarms(): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val am = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
                am?.canScheduleExactAlarms() == true
            } else {
                true
            }
        } catch (t: Throwable) {
            Log.e(RECORDING_SCHEDULE_TAG, "Failed checking exact alarm permission", t)
            false
        }
    }

    fun buildExactAlarmSettingsIntent(): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                data = Uri.parse("package:${appContext.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.parse("package:${appContext.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
    }

    fun isIgnoringBatteryOptimizations(): Boolean {
        return try {
            val pm = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
            pm?.isIgnoringBatteryOptimizations(appContext.packageName) == true
        } catch (t: Throwable) {
            Log.w(RECORDING_SCHEDULE_TAG, "Failed checking battery optimization status", t)
            true
        }
    }

    fun buildBatteryOptimizationSettingsIntent(): Intent {
        val batteryIntent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            if (batteryIntent.resolveActivity(appContext.packageManager) != null) {
                batteryIntent
            } else {
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.parse("package:${appContext.packageName}")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
        } catch (t: Throwable) {
            Log.w(RECORDING_SCHEDULE_TAG, "Failed resolving battery settings intent, using app details", t)
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.parse("package:${appContext.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
    }

    fun scheduleRecording(
        station: DataRadioStation,
        selectedDateUtcMillis: Long,
        startHour: Int,
        startMinute: Int,
        endHour: Int,
        endMinute: Int,
        repeatDays: Set<Int> = emptySet(),
        playAudio: Boolean = false,
        timeZoneId: String? = null,
        existingScheduleId: String? = null
    ): ScheduleResult {
        return try {
            if (!isRecordingFeatureEnabled(appContext)) {
                Log.w(RECORDING_SCHEDULE_TAG, "Recording feature disabled for this build flavor")
                return ScheduleResult.Failure("Recording feature disabled")
            }

            if (station.StationUuid.isBlank() || station.StreamUrl.isBlank()) {
                Log.w(RECORDING_SCHEDULE_TAG, "Refusing to schedule station with empty UUID or URL: '${station.Name}'")
                return ScheduleResult.InvalidStation
            }

            if (!canScheduleExactAlarms()) {
                Log.w(RECORDING_SCHEDULE_TAG, "Cannot schedule recording for '${station.Name}': SCHEDULE_EXACT_ALARM not granted")
                return ScheduleResult.MissingExactAlarmPermission
            }

            val now = System.currentTimeMillis()
            val normalizedTzId = RecordingScheduleTimeZoneHelper.normalizeTimeZoneId(timeZoneId)
            val scheduleTz = RecordingScheduleTimeZoneHelper.resolveTimeZone(normalizedTzId)
            val validRepeatDays = repeatDays.filter { it in java.util.Calendar.SUNDAY..java.util.Calendar.SATURDAY }.toSet()
            val window = RecordingScheduleTimeCalculator.computeScheduleWindow(
                selectedDateUtcMillis = selectedDateUtcMillis,
                startHour = startHour,
                startMinute = startMinute,
                endHour = endHour,
                endMinute = endMinute,
                repeatDays = validRepeatDays,
                nowMs = now,
                timeZone = scheduleTz
            )
            val validationError = RecordingScheduleTimeCalculator.validateWindow(
                window = window,
                nowMs = now,
                isRepeating = validRepeatDays.isNotEmpty()
            )
            if (validationError != null) {
                Log.w(RECORDING_SCHEDULE_TAG, "Validation failed for '${station.Name}': $validationError")
                return ScheduleResult.ValidationFailed(validationError)
            }

            val existing = existingScheduleId?.let { store.getById(it) }
            val schedule = RecordingSchedule.fromStation(
                station = station,
                startTimeMs = window.startTimeMs,
                endTimeMs = window.endTimeMs,
                startHour = startHour,
                startMinute = startMinute,
                endHour = endHour,
                endMinute = endMinute,
                repeatDays = validRepeatDays,
                playAudio = playAudio,
                enabled = true,
                id = existing?.id ?: existingScheduleId ?: java.util.UUID.randomUUID().toString(),
                createdAtMs = existing?.createdAtMs ?: now,
                timeZoneId = normalizedTzId
            )

            if (existing != null) {
                cancelStartAlarmOnly(existing.id)
            }

            val registered = registerStartAlarm(schedule)
            if (!registered) {
                return ScheduleResult.Failure("AlarmManager rejected exact alarm registration")
            }

            store.upsert(schedule)
            Log.i(
                RECORDING_SCHEDULE_TAG,
                "${if (existing != null) "Updated" else "Scheduled"} recording [${schedule.id}] for '${schedule.stationName}' " +
                    "from ${schedule.startTimeMs} to ${schedule.endTimeMs} " +
                    "(duration=${schedule.durationMs / 1000L}s, repeating=${schedule.isRepeating}, days=${schedule.repeatDays}, " +
                    "playAudio=${schedule.playAudio}, timeZone=${schedule.timeZoneId ?: "device"}, " +
                    "batteryUnrestricted=${isIgnoringBatteryOptimizations()})"
            )
            ScheduleResult.Success(schedule)
        } catch (t: Throwable) {
            Log.e(RECORDING_SCHEDULE_TAG, "Unexpected error scheduling recording for '${station.Name}'", t)
            ScheduleResult.Failure(t.localizedMessage ?: "Unexpected scheduling error")
        }
    }

    fun setScheduleEnabled(scheduleId: String, enabled: Boolean): ScheduleResult {
        return try {
            if (!isRecordingFeatureEnabled(appContext)) {
                return ScheduleResult.Failure("Recording feature disabled")
            }
            val existing = store.getById(scheduleId)
                ?: return ScheduleResult.Failure("Schedule not found")

            if (!enabled) {
                cancelStartAlarmOnly(scheduleId)
                val disabled = existing.copy(enabled = false)
                if (RecordingScheduleTimeCalculator.isElapsedDisabledOneShot(disabled, System.currentTimeMillis())) {
                    store.remove(scheduleId)
                    Log.i(
                        RECORDING_SCHEDULE_TAG,
                        "Removed elapsed one-shot scheduled recording [$scheduleId] ('${existing.stationName}') on disable"
                    )
                } else {
                    store.upsert(disabled)
                    Log.i(RECORDING_SCHEDULE_TAG, "Disabled scheduled recording [$scheduleId] ('${existing.stationName}')")
                }
                return ScheduleResult.Success(disabled)
            }

            if (!canScheduleExactAlarms()) {
                Log.w(RECORDING_SCHEDULE_TAG, "Cannot enable schedule [$scheduleId]: SCHEDULE_EXACT_ALARM not granted")
                return ScheduleResult.MissingExactAlarmPermission
            }

            val now = System.currentTimeMillis()
            val scheduleTz = existing.effectiveTimeZone()
            val (sH, sM) = existing.effectiveStartHourMinute(scheduleTz)
            val (eH, eM) = existing.effectiveEndHourMinute(scheduleTz)
            val nextWindow = when {
                existing.isRepeating -> RecordingScheduleTimeCalculator.computeNextRepeatingWindow(
                    startHour = sH,
                    startMinute = sM,
                    endHour = eH,
                    endMinute = eM,
                    repeatDays = existing.repeatDays,
                    nowMs = now,
                    timeZone = scheduleTz
                )
                existing.startTimeMs > now + RecordingScheduleTimeCalculator.MIN_LEAD_TIME_MS &&
                    existing.endTimeMs > existing.startTimeMs -> ScheduleWindow(
                    startTimeMs = existing.startTimeMs,
                    endTimeMs = existing.endTimeMs,
                    crossesMidnight = false
                )
                else -> RecordingScheduleTimeCalculator.computeNextOneShotWindow(
                    startHour = sH,
                    startMinute = sM,
                    endHour = eH,
                    endMinute = eM,
                    nowMs = now,
                    timeZone = scheduleTz
                )
            }

            val validationError = RecordingScheduleTimeCalculator.validateWindow(
                window = nextWindow,
                nowMs = now,
                isRepeating = existing.isRepeating
            )
            if (validationError != null) {
                return ScheduleResult.ValidationFailed(validationError)
            }

            val updated = existing.copy(
                startTimeMs = nextWindow.startTimeMs,
                endTimeMs = nextWindow.endTimeMs,
                startHour = sH,
                startMinute = sM,
                endHour = eH,
                endMinute = eM,
                enabled = true
            )
            if (!registerStartAlarm(updated)) {
                return ScheduleResult.Failure("AlarmManager rejected exact alarm registration")
            }
            store.upsert(updated)
            Log.i(
                RECORDING_SCHEDULE_TAG,
                "Enabled scheduled recording [$scheduleId] ('${updated.stationName}') for ${updated.startTimeMs}..${updated.endTimeMs}"
            )
            ScheduleResult.Success(updated)
        } catch (t: Throwable) {
            Log.e(RECORDING_SCHEDULE_TAG, "Failed updating enabled state for schedule [$scheduleId]", t)
            ScheduleResult.Failure(t.localizedMessage ?: "Unexpected error")
        }
    }

    fun cancelSchedule(scheduleId: String): Boolean {
        return try {
            val removed = store.remove(scheduleId)
            cancelAlarmsForId(scheduleId)
            Log.i(RECORDING_SCHEDULE_TAG, "Cancelled scheduled recording [$scheduleId] (found=${removed != null})")
            removed != null
        } catch (t: Throwable) {
            Log.e(RECORDING_SCHEDULE_TAG, "Failed cancelling scheduled recording [$scheduleId]", t)
            false
        }
    }

    fun pruneExpiredOneShotSchedules(nowMs: Long = System.currentTimeMillis()): Int {
        return try {
            var pruned = 0
            for (schedule in store.getAll()) {
                if (RecordingScheduleTimeCalculator.isElapsedDisabledOneShot(schedule, nowMs)) {
                    cancelStartAlarmOnly(schedule.id)
                    if (store.remove(schedule.id) != null) {
                        pruned++
                        Log.i(
                            RECORDING_SCHEDULE_TAG,
                            "Pruned elapsed one-shot schedule [${schedule.id}] ('${schedule.stationName}')"
                        )
                    }
                }
            }
            pruned
        } catch (t: Throwable) {
            Log.e(RECORDING_SCHEDULE_TAG, "Failed pruning elapsed one-shot schedules", t)
            0
        }
    }

    fun handleBackgroundStartBlocked(
        scheduleId: String,
        fallbackStationName: String,
        detail: String = ""
    ) {
        try {
            val pending = if (scheduleId.isNotBlank()) store.getById(scheduleId) else null
            if (pending != null) {
                recordFailure(
                    schedule = pending,
                    reason = RecordingScheduleFailureReason.BACKGROUND_START_BLOCKED,
                    detail = detail
                )
                advanceOrRemoveSchedule(
                    schedule = pending,
                    referenceNowMs = maxOf(System.currentTimeMillis(), pending.startTimeMs) + 1_000L
                )
            } else if (scheduleId.isNotBlank()) {
                recordFailure(
                    scheduleId = scheduleId,
                    stationUuid = "",
                    stationName = fallbackStationName.ifBlank { "Radio" },
                    reason = RecordingScheduleFailureReason.BACKGROUND_START_BLOCKED,
                    detail = detail
                )
            }
        } catch (t: Throwable) {
            Log.e(RECORDING_SCHEDULE_TAG, "Failed handling background start blocked for [$scheduleId]", t)
        }
    }

    fun rescheduleAllPending() {
        try {
            if (!isRecordingFeatureEnabled(appContext)) {
                return
            }

            val allSchedules = store.getAll()
            if (allSchedules.isEmpty()) return

            val now = System.currentTimeMillis()
            val canExact = canScheduleExactAlarms()

            for (schedule in allSchedules) {
                if (!schedule.enabled) {
                    cancelStartAlarmOnly(schedule.id)
                    if (RecordingScheduleTimeCalculator.isElapsedDisabledOneShot(schedule, now)) {
                        store.remove(schedule.id)
                        Log.i(
                            RECORDING_SCHEDULE_TAG,
                            "Removed elapsed disabled one-shot schedule [${schedule.id}] ('${schedule.stationName}')"
                        )
                    }
                    continue
                }

                if (schedule.startTimeMs <= now && schedule.endTimeMs > now + CATCHUP_MIN_REMAINING_MS) {
                    Log.i(
                        RECORDING_SCHEDULE_TAG,
                        "Catching up overdue scheduled recording [${schedule.id}] for '${schedule.stationName}'"
                    )
                    RecordingScheduleWakeLock.acquireTransitionLock(appContext)
                    val started = RecordService.startScheduledService(
                        context = appContext,
                        scheduleId = schedule.id,
                        stationName = schedule.stationName
                    )
                    if (!started) {
                        RecordingScheduleWakeLock.releaseTransitionLock()
                        handleBackgroundStartBlocked(schedule.id, schedule.stationName)
                    } else if (schedule.playAudio) {
                        triggerScheduledAudioPlayback(schedule)
                    }
                } else if (schedule.startTimeMs > now) {
                    val targetSchedule = if (schedule.isRepeating) {
                        val scheduleTz = schedule.effectiveTimeZone()
                        val (sH, sM) = schedule.effectiveStartHourMinute(scheduleTz)
                        val (eH, eM) = schedule.effectiveEndHourMinute(scheduleTz)
                        val nextWindow = RecordingScheduleTimeCalculator.computeNextRepeatingWindow(
                            startHour = sH,
                            startMinute = sM,
                            endHour = eH,
                            endMinute = eM,
                            repeatDays = schedule.repeatDays,
                            nowMs = now,
                            timeZone = scheduleTz
                        )
                        if (nextWindow.startTimeMs != schedule.startTimeMs || nextWindow.endTimeMs != schedule.endTimeMs) {
                            schedule.copy(
                                startTimeMs = nextWindow.startTimeMs,
                                endTimeMs = nextWindow.endTimeMs,
                                startHour = sH,
                                startMinute = sM,
                                endHour = eH,
                                endMinute = eM
                            ).also { store.upsert(it) }
                        } else {
                            schedule
                        }
                    } else {
                        schedule
                    }
                    if (canExact) {
                        registerStartAlarm(targetSchedule)
                    } else {
                        Log.w(
                            RECORDING_SCHEDULE_TAG,
                            "Cannot reschedule [${targetSchedule.id}] for '${targetSchedule.stationName}': exact alarm permission revoked"
                        )
                    }
                } else {
                    recordFailure(
                        schedule = schedule,
                        reason = if (!canExact) {
                            RecordingScheduleFailureReason.EXACT_ALARM_PERMISSION_MISSING
                        } else {
                            RecordingScheduleFailureReason.MISSED_WINDOW
                        }
                    )
                    advanceOrRemoveSchedule(schedule = schedule, referenceNowMs = now)
                }
            }
        } catch (t: Throwable) {
            Log.e(RECORDING_SCHEDULE_TAG, "Failed rescheduling pending recordings", t)
        }
    }

    /**
     * Called from [RecordService] while already running in the foreground with CPU & Wi-Fi locks held.
     */
    suspend fun executeScheduledRecording(scheduleId: String): Boolean {
        var loadedSchedule: RecordingSchedule? = null
        var occurrenceStartMs = 0L
        var occurrenceEndMs = 0L
        return try {
            if (!isRecordingFeatureEnabled(appContext)) {
                Log.w(RECORDING_SCHEDULE_TAG, "Ignoring scheduled recording [$scheduleId]: recording feature disabled")
                return false
            }

            val schedule = store.getById(scheduleId)
            if (schedule == null || !schedule.enabled) {
                Log.w(RECORDING_SCHEDULE_TAG, "Scheduled recording [$scheduleId] not found or disabled")
                return false
            }
            loadedSchedule = schedule
            occurrenceStartMs = schedule.startTimeMs
            occurrenceEndMs = schedule.endTimeMs

            val now = System.currentTimeMillis()
            if (occurrenceEndMs <= now + MIN_EXECUTION_REMAINING_MS) {
                Log.w(RECORDING_SCHEDULE_TAG, "Scheduled recording [${schedule.id}] for '${schedule.stationName}' already expired")
                recordFailure(
                    schedule = schedule,
                    reason = RecordingScheduleFailureReason.MISSED_WINDOW
                )
                advanceOrRemoveSchedule(schedule = schedule, referenceNowMs = now)
                return false
            }

            Log.i(
                RECORDING_SCHEDULE_TAG,
                "Executing scheduled recording [${schedule.id}] for '${schedule.stationName}' " +
                    "(remaining=${(occurrenceEndMs - now) / 1000L}s, repeating=${schedule.isRepeating})"
            )

            // Advance repeating schedule to next occurrence or remove completed one-shot so it cannot double-fire
            advanceOrRemoveSchedule(
                schedule = schedule,
                referenceNowMs = maxOf(now, occurrenceStartMs) + 1_000L
            )

            // On a locked phone waking from deep Doze, Wi-Fi/cellular may need a few seconds to come online
            awaitNetworkReady(maxWaitMs = NETWORK_WAKEUP_WAIT_MS)

            val afterWaitNow = System.currentTimeMillis()
            if (occurrenceEndMs <= afterWaitNow + MIN_EXECUTION_REMAINING_MS) {
                Log.w(RECORDING_SCHEDULE_TAG, "Scheduled recording [${schedule.id}] window expired while waiting for network")
                recordFailure(
                    scheduleId = schedule.id,
                    stationUuid = schedule.stationUuid,
                    stationName = schedule.stationName,
                    iconUrl = schedule.iconUrl,
                    scheduledStartTimeMs = occurrenceStartMs,
                    scheduledEndTimeMs = occurrenceEndMs,
                    reason = RecordingScheduleFailureReason.MISSED_WINDOW,
                    detail = "Network wakeup timeout"
                )
                return false
            }

            val startedSessionId = RecordManager.getInstance(appContext).stopActiveAndStartScheduledRecording(
                station = schedule.toDataRadioStation(),
                scheduledStartTimeMs = occurrenceStartMs,
                plannedEndTimeMs = occurrenceEndMs,
                scheduleId = schedule.id,
                playAudio = schedule.playAudio
            )
            if (startedSessionId == null) {
                Log.e(RECORDING_SCHEDULE_TAG, "RecordManager did not start scheduled recording [${schedule.id}]")
                recordFailure(
                    scheduleId = schedule.id,
                    stationUuid = schedule.stationUuid,
                    stationName = schedule.stationName,
                    iconUrl = schedule.iconUrl,
                    scheduledStartTimeMs = occurrenceStartMs,
                    scheduledEndTimeMs = occurrenceEndMs,
                    reason = RecordingScheduleFailureReason.UNEXPECTED_ERROR,
                    detail = "Could not start recording session"
                )
                false
            } else {
                // Arm backup stop alarm bound strictly to this unique sessionId + scheduleId
                registerBackupStopAlarm(schedule.id, occurrenceEndMs, startedSessionId)
                Log.i(
                    RECORDING_SCHEDULE_TAG,
                    "Scheduled recording [${schedule.id}] started successfully [session=$startedSessionId] for '${schedule.stationName}'"
                )
                true
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.e(RECORDING_SCHEDULE_TAG, "Fatal error executing scheduled recording [$scheduleId]", t)
            loadedSchedule?.let { schedule ->
                recordFailure(
                    scheduleId = schedule.id,
                    stationUuid = schedule.stationUuid,
                    stationName = schedule.stationName,
                    iconUrl = schedule.iconUrl,
                    scheduledStartTimeMs = occurrenceStartMs,
                    scheduledEndTimeMs = occurrenceEndMs,
                    reason = RecordingScheduleFailureReason.UNEXPECTED_ERROR,
                    detail = t.message ?: t.javaClass.simpleName
                )
            }
            false
        }
    }

    /**
     * Launches [PlayerService] in the foreground to play the scheduled recording's station aloud.
     * Should be called synchronously during the exact-alarm broadcast / catchup window so Android
     * 12+ background foreground-service start exemptions apply to [PlayerService] as well.
     */
    fun triggerScheduledAudioPlayback(schedule: RecordingSchedule): Boolean {
        return try {
            if (!isRecordingFeatureEnabled(appContext)) return false
            if (schedule.endTimeMs <= System.currentTimeMillis() + MIN_EXECUTION_REMAINING_MS) {
                return false
            }
            pendingPlaybackRequests[schedule.id] = ScheduledPlaybackRequest(
                station = schedule.toDataRadioStation(),
                plannedEndTimeMs = schedule.endTimeMs
            )
            val serviceIntent = Intent(appContext, PlayerService::class.java).apply {
                action = PlayerService.ACTION_PLAY_SCHEDULED_RECORDING
                putExtra(PlayerService.EXTRA_SCHEDULE_ID, schedule.id)
                putExtra(PlayerService.EXTRA_STATION_ID, schedule.stationUuid)
                putExtra(PlayerService.EXTRA_ALARM_STATION_NAME, schedule.stationName)
            }
            ContextCompat.startForegroundService(appContext, serviceIntent)
            Log.i(
                RECORDING_SCHEDULE_TAG,
                "Dispatched ACTION_PLAY_SCHEDULED_RECORDING to PlayerService for [${schedule.id}] ('${schedule.stationName}')"
            )
            true
        } catch (t: Throwable) {
            pendingPlaybackRequests.remove(schedule.id)
            Log.w(
                RECORDING_SCHEDULE_TAG,
                "Failed starting PlayerService for scheduled recording [${schedule.id}] ('${schedule.stationName}')",
                t
            )
            false
        }
    }

    /**
     * Called from [PlayerService] after foreground promotion to wait for network reactivation
     * after Deep Doze and obtain the station snapshot to play for [scheduleId].
     */
    suspend fun prepareScheduledAudioPlayback(scheduleId: String): DataRadioStation? {
        return try {
            val request = pendingPlaybackRequests.remove(scheduleId)
                ?: store.getById(scheduleId)?.takeIf { it.playAudio }?.let {
                    ScheduledPlaybackRequest(
                        station = it.toDataRadioStation(),
                        plannedEndTimeMs = it.endTimeMs
                    )
                }
                ?: return null

            awaitNetworkReady(maxWaitMs = NETWORK_WAKEUP_WAIT_MS)
            if (request.plannedEndTimeMs <= System.currentTimeMillis() + MIN_EXECUTION_REMAINING_MS) {
                Log.w(
                    RECORDING_SCHEDULE_TAG,
                    "Skipping scheduled audio playback for [$scheduleId]: recording window already expired"
                )
                return null
            }
            request.station
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.e(RECORDING_SCHEDULE_TAG, "Error preparing scheduled audio playback for [$scheduleId]", t)
            null
        }
    }

    private fun advanceOrRemoveSchedule(schedule: RecordingSchedule, referenceNowMs: Long) {
        if (schedule.isRepeating) {
            val scheduleTz = schedule.effectiveTimeZone()
            val (sH, sM) = schedule.effectiveStartHourMinute(scheduleTz)
            val (eH, eM) = schedule.effectiveEndHourMinute(scheduleTz)
            val nextWindow = RecordingScheduleTimeCalculator.computeNextRepeatingWindow(
                startHour = sH,
                startMinute = sM,
                endHour = eH,
                endMinute = eM,
                repeatDays = schedule.repeatDays,
                nowMs = referenceNowMs,
                timeZone = scheduleTz
            )
            val updated = schedule.copy(
                startTimeMs = nextWindow.startTimeMs,
                endTimeMs = nextWindow.endTimeMs,
                startHour = sH,
                startMinute = sM,
                endHour = eH,
                endMinute = eM,
                enabled = true
            )
            store.upsert(updated)
            if (canScheduleExactAlarms()) {
                registerStartAlarm(updated)
            }
            Log.i(
                RECORDING_SCHEDULE_TAG,
                "Advanced repeating schedule [${schedule.id}] ('${schedule.stationName}') to next window ${nextWindow.startTimeMs}..${nextWindow.endTimeMs}"
            )
        } else {
            cancelStartAlarmOnly(schedule.id)
            store.remove(schedule.id)
            Log.i(
                RECORDING_SCHEDULE_TAG,
                "Removed elapsed one-shot schedule [${schedule.id}] ('${schedule.stationName}')"
            )
        }
    }

    fun handleStopAlarm(scheduleId: String, sessionId: Long) {
        try {
            if (!isRecordingFeatureEnabled(appContext)) return
            if (sessionId <= 0L) {
                Log.w(
                    RECORDING_SCHEDULE_TAG,
                    "Ignoring backup stop alarm [$scheduleId] without valid sessionId ($sessionId)"
                )
                return
            }

            val stopped = RecordManager.getInstance(appContext).stopRecordingIfMatches(
                sessionId = sessionId,
                scheduleId = scheduleId.ifBlank { null }
            )
            if (stopped) {
                Log.i(
                    RECORDING_SCHEDULE_TAG,
                    "Backup stop alarm [$scheduleId] stopped matching recording [session=$sessionId]"
                )
            } else {
                Log.d(
                    RECORDING_SCHEDULE_TAG,
                    "Backup stop alarm [$scheduleId] ignored: [session=$sessionId] is no longer the active recording"
                )
            }
        } catch (t: Throwable) {
            Log.e(RECORDING_SCHEDULE_TAG, "Failed handling backup stop alarm [$scheduleId]", t)
        }
    }

    fun cancelStopAlarm(scheduleId: String) {
        if (scheduleId.isBlank()) return
        cancelStopAlarmOnly(scheduleId)
    }

    private suspend fun awaitNetworkReady(maxWaitMs: Long) {
        if (isNetworkConnected()) {
            Log.d(RECORDING_SCHEDULE_TAG, "Network is immediately available after wakeup")
            return
        }
        Log.i(RECORDING_SCHEDULE_TAG, "Network not yet active after Doze wakeup; waiting up to ${maxWaitMs}ms...")
        val deadline = System.currentTimeMillis() + maxWaitMs
        while (System.currentTimeMillis() < deadline) {
            delay(1000L)
            if (isNetworkConnected()) {
                Log.i(RECORDING_SCHEDULE_TAG, "Network became available after Doze wakeup")
                return
            }
        }
        Log.w(RECORDING_SCHEDULE_TAG, "Network still unavailable after ${maxWaitMs}ms; proceeding to stream connect with retries")
    }

    private fun isNetworkConnected(): Boolean {
        return try {
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return true
            val network = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(network) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (t: Throwable) {
            Log.w(RECORDING_SCHEDULE_TAG, "Failed checking network connectivity", t)
            true
        }
    }

    private fun registerStartAlarm(schedule: RecordingSchedule): Boolean {
        val am = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
        if (am == null) {
            Log.e(RECORDING_SCHEDULE_TAG, "AlarmManager unavailable")
            return false
        }

        val startPendingIntent = buildStartPendingIntent(schedule)
        val showIntent = buildShowAppPendingIntent(schedule.id)

        // Primary: setAlarmClock guarantees exact wakeup out of deep Doze + Android 12-17 background FGS exemption
        try {
            val clockInfo = AlarmManager.AlarmClockInfo(schedule.startTimeMs, showIntent)
            am.setAlarmClock(clockInfo, startPendingIntent)
            Log.d(RECORDING_SCHEDULE_TAG, "Registered AlarmClock start alarm for [${schedule.id}] at ${schedule.startTimeMs}")
            return true
        } catch (se: SecurityException) {
            Log.w(RECORDING_SCHEDULE_TAG, "setAlarmClock denied for [${schedule.id}], trying setExactAndAllowWhileIdle", se)
        } catch (t: Throwable) {
            Log.w(RECORDING_SCHEDULE_TAG, "setAlarmClock failed for [${schedule.id}], trying setExactAndAllowWhileIdle", t)
        }

        // Fallback: setExactAndAllowWhileIdle
        return try {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, schedule.startTimeMs, startPendingIntent)
            Log.d(RECORDING_SCHEDULE_TAG, "Registered setExactAndAllowWhileIdle start alarm for [${schedule.id}] at ${schedule.startTimeMs}")
            true
        } catch (t: Throwable) {
            Log.e(RECORDING_SCHEDULE_TAG, "Failed registering fallback exact start alarm for [${schedule.id}]", t)
            false
        }
    }

    private fun registerBackupStopAlarm(scheduleId: String, endTimeMs: Long, sessionId: Long) {
        val am = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val stopPendingIntent = buildStopPendingIntent(
            scheduleId = scheduleId,
            sessionId = sessionId
        )
        try {
            if (canScheduleExactAlarms()) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, endTimeMs, stopPendingIntent)
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, endTimeMs, stopPendingIntent)
            }
            Log.d(
                RECORDING_SCHEDULE_TAG,
                "Registered backup stop alarm for [$scheduleId] [session=$sessionId] at $endTimeMs"
            )
        } catch (t: Throwable) {
            Log.w(RECORDING_SCHEDULE_TAG, "Failed registering backup stop alarm for [$scheduleId]", t)
        }
    }

    private fun cancelAlarmsForId(scheduleId: String) {
        cancelStartAlarmOnly(scheduleId)
        cancelStopAlarmOnly(scheduleId)
    }

    private fun cancelStartAlarmOnly(scheduleId: String) {
        val am = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        try {
            val startIntent = Intent(appContext, RecordingScheduleReceiver::class.java).apply {
                action = RecordingScheduleReceiver.ACTION_TRIGGER_SCHEDULED_RECORDING
            }
            val startPi = PendingIntent.getBroadcast(
                appContext,
                requestCodeFor(scheduleId, isStop = false),
                startIntent,
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            )
            if (startPi != null) {
                am.cancel(startPi)
                startPi.cancel()
            }
        } catch (t: Throwable) {
            Log.w(RECORDING_SCHEDULE_TAG, "Failed cancelling start alarm for [$scheduleId]", t)
        }
    }

    private fun cancelStopAlarmOnly(scheduleId: String) {
        val am = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        try {
            val stopIntent = Intent(appContext, RecordingScheduleReceiver::class.java).apply {
                action = RecordingScheduleReceiver.ACTION_STOP_SCHEDULED_RECORDING
            }
            val stopPi = PendingIntent.getBroadcast(
                appContext,
                requestCodeFor(scheduleId, isStop = true),
                stopIntent,
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            )
            if (stopPi != null) {
                am.cancel(stopPi)
                stopPi.cancel()
            }
        } catch (t: Throwable) {
            Log.w(RECORDING_SCHEDULE_TAG, "Failed cancelling stop alarm for [$scheduleId]", t)
        }
    }

    private fun buildStartPendingIntent(schedule: RecordingSchedule): PendingIntent {
        val intent = Intent(appContext, RecordingScheduleReceiver::class.java).apply {
            action = RecordingScheduleReceiver.ACTION_TRIGGER_SCHEDULED_RECORDING
            putExtra(RecordingScheduleReceiver.EXTRA_SCHEDULE_ID, schedule.id)
            putExtra(RecordingScheduleReceiver.EXTRA_STATION_NAME, schedule.stationName)
        }
        return PendingIntent.getBroadcast(
            appContext,
            requestCodeFor(schedule.id, isStop = false),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun buildStopPendingIntent(
        scheduleId: String,
        sessionId: Long
    ): PendingIntent {
        val intent = Intent(appContext, RecordingScheduleReceiver::class.java).apply {
            action = RecordingScheduleReceiver.ACTION_STOP_SCHEDULED_RECORDING
            putExtra(RecordingScheduleReceiver.EXTRA_SCHEDULE_ID, scheduleId)
            putExtra(RecordingScheduleReceiver.EXTRA_SESSION_ID, sessionId)
        }
        return PendingIntent.getBroadcast(
            appContext,
            requestCodeFor(scheduleId, isStop = true),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun buildShowAppPendingIntent(scheduleId: String): PendingIntent {
        val intent = Intent(appContext, ActivityMain::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            appContext,
            requestCodeFor(scheduleId, isStop = false) xor 0x5A5A,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun postFailureNotification(failure: RecordingScheduleFailure) {
        try {
            val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val failedLabel = appContext.getString(R.string.recording_failed)
            val channel = NotificationChannel(
                FAILURE_CHANNEL_ID,
                failedLabel,
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = failedLabel
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            nm.createNotificationChannel(channel)

            val title = "$failedLabel: ${failure.stationName}"
            val reasonText = appContext.getString(failure.reason.messageResId())
            val body = if (failure.detail.isNotBlank()) {
                "$reasonText (${failure.detail})"
            } else {
                reasonText
            }
            val openIntent = buildShowAppPendingIntent(failure.id)
            val notification = NotificationCompat.Builder(appContext, FAILURE_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_radio_24dp)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setContentIntent(openIntent)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .build()

            val notifId = FAILURE_NOTIFICATION_BASE_ID + ((failure.id.hashCode() and 0x7FFF) % 500)
            nm.notify(notifId, notification)
        } catch (t: Throwable) {
            Log.w(RECORDING_SCHEDULE_TAG, "Failed posting scheduled recording failure notification", t)
        }
    }

    private fun requestCodeFor(scheduleId: String, isStop: Boolean): Int {
        val base = (scheduleId.hashCode() and 0x3FFFFFFF)
        return if (isStop) base or 0x40000000 else base
    }

    companion object {
        private const val NETWORK_WAKEUP_WAIT_MS = 20_000L
        private const val MIN_EXECUTION_REMAINING_MS = 5_000L
        private const val CATCHUP_MIN_REMAINING_MS = 30_000L
        private const val FAILURE_CHANNEL_ID = "recording_schedule_failures"
        private const val FAILURE_NOTIFICATION_BASE_ID = 3200

        @Volatile
        private var instance: RecordingScheduleManager? = null

        fun getInstance(context: Context): RecordingScheduleManager {
            return instance ?: synchronized(this) {
                instance ?: RecordingScheduleManager(context.applicationContext).also { instance = it }
            }
        }
    }
}
