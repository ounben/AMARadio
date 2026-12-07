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
import com.ounben.amaradio.ActivityMain
import com.ounben.amaradio.R
import com.ounben.amaradio.recorder.RecordManager
import com.ounben.amaradio.recorder.RecordService
import com.ounben.amaradio.station.DataRadioStation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow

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

    private val appContext = context.applicationContext
    private val store = RecordingScheduleStore(appContext)
    val schedules: StateFlow<List<RecordingSchedule>> = store.schedules
    val failures: StateFlow<List<RecordingScheduleFailure>> = store.failures

    fun getPendingSchedule(scheduleId: String): RecordingSchedule? = store.getById(scheduleId)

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
        startTimeMs: Long,
        endTimeMs: Long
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

            val window = ScheduleWindow(
                startTimeMs = startTimeMs,
                endTimeMs = endTimeMs,
                crossesMidnight = false
            )
            val validationError = RecordingScheduleTimeCalculator.validateWindow(window)
            if (validationError != null) {
                Log.w(RECORDING_SCHEDULE_TAG, "Validation failed for '${station.Name}': $validationError")
                return ScheduleResult.ValidationFailed(validationError)
            }

            val schedule = RecordingSchedule.fromStation(
                station = station,
                startTimeMs = startTimeMs,
                endTimeMs = endTimeMs
            )

            val registered = registerStartAlarm(schedule)
            if (!registered) {
                return ScheduleResult.Failure("AlarmManager rejected exact alarm registration")
            }

            store.upsert(schedule)
            Log.i(
                RECORDING_SCHEDULE_TAG,
                "Scheduled recording [${schedule.id}] for '${schedule.stationName}' " +
                    "from ${schedule.startTimeMs} to ${schedule.endTimeMs} " +
                    "(duration=${schedule.durationMs / 1000L}s, batteryUnrestricted=${isIgnoringBatteryOptimizations()})"
            )
            ScheduleResult.Success(schedule)
        } catch (t: Throwable) {
            Log.e(RECORDING_SCHEDULE_TAG, "Unexpected error scheduling recording for '${station.Name}'", t)
            ScheduleResult.Failure(t.localizedMessage ?: "Unexpected scheduling error")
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

    fun rescheduleAllPending() {
        try {
            if (!isRecordingFeatureEnabled(appContext)) {
                return
            }

            val now = System.currentTimeMillis()
            val canExact = canScheduleExactAlarms()
            val expired = store.pruneExpired(now)
            expired.forEach { schedule ->
                cancelAlarmsForId(schedule.id)
                recordFailure(
                    schedule = schedule,
                    reason = if (!canExact) {
                        RecordingScheduleFailureReason.EXACT_ALARM_PERMISSION_MISSING
                    } else {
                        RecordingScheduleFailureReason.MISSED_WINDOW
                    }
                )
            }
            if (expired.isNotEmpty()) {
                Log.w(RECORDING_SCHEDULE_TAG, "Pruned and logged ${expired.size} missed scheduled recording(s)")
            }

            val pending = store.getAll()
            if (pending.isEmpty()) return

            for (schedule in pending) {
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
                        store.remove(schedule.id)
                        cancelAlarmsForId(schedule.id)
                        recordFailure(
                            schedule = schedule,
                            reason = RecordingScheduleFailureReason.BACKGROUND_START_BLOCKED
                        )
                    }
                } else if (schedule.startTimeMs > now) {
                    if (canExact) {
                        registerStartAlarm(schedule)
                    } else {
                        Log.w(
                            RECORDING_SCHEDULE_TAG,
                            "Cannot reschedule [${schedule.id}] for '${schedule.stationName}': exact alarm permission revoked"
                        )
                    }
                } else {
                    store.remove(schedule.id)
                    cancelAlarmsForId(schedule.id)
                    recordFailure(
                        schedule = schedule,
                        reason = RecordingScheduleFailureReason.MISSED_WINDOW
                    )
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
        return try {
            if (!isRecordingFeatureEnabled(appContext)) {
                Log.w(RECORDING_SCHEDULE_TAG, "Ignoring scheduled recording [$scheduleId]: recording feature disabled")
                return false
            }

            val schedule = store.getById(scheduleId)
            if (schedule == null) {
                Log.w(RECORDING_SCHEDULE_TAG, "Scheduled recording [$scheduleId] not found in store (already executed or cancelled)")
                return false
            }
            loadedSchedule = schedule

            val now = System.currentTimeMillis()
            if (schedule.endTimeMs <= now + MIN_EXECUTION_REMAINING_MS) {
                Log.w(RECORDING_SCHEDULE_TAG, "Scheduled recording [${schedule.id}] for '${schedule.stationName}' already expired")
                store.remove(schedule.id)
                cancelAlarmsForId(schedule.id)
                recordFailure(
                    schedule = schedule,
                    reason = RecordingScheduleFailureReason.MISSED_WINDOW
                )
                return false
            }

            Log.i(
                RECORDING_SCHEDULE_TAG,
                "Executing scheduled recording [${schedule.id}] for '${schedule.stationName}' " +
                    "(remaining=${(schedule.endTimeMs - now) / 1000L}s)"
            )

            // Remove from pending queue so it won't fire again
            store.remove(schedule.id)

            // On a locked phone waking from deep Doze, Wi-Fi/cellular may need a few seconds to come online
            awaitNetworkReady(maxWaitMs = NETWORK_WAKEUP_WAIT_MS)

            val afterWaitNow = System.currentTimeMillis()
            if (schedule.endTimeMs <= afterWaitNow + MIN_EXECUTION_REMAINING_MS) {
                Log.w(RECORDING_SCHEDULE_TAG, "Scheduled recording [${schedule.id}] window expired while waiting for network")
                recordFailure(
                    schedule = schedule,
                    reason = RecordingScheduleFailureReason.MISSED_WINDOW,
                    detail = "Network wakeup timeout"
                )
                return false
            }

            val startedSessionId = RecordManager.getInstance(appContext).stopActiveAndStartScheduledRecording(
                station = schedule.toDataRadioStation(),
                scheduledStartTimeMs = schedule.startTimeMs,
                plannedEndTimeMs = schedule.endTimeMs,
                scheduleId = schedule.id
            )
            if (startedSessionId == null) {
                Log.e(RECORDING_SCHEDULE_TAG, "RecordManager did not start scheduled recording [${schedule.id}]")
                recordFailure(
                    schedule = schedule,
                    reason = RecordingScheduleFailureReason.UNEXPECTED_ERROR,
                    detail = "Could not start recording session"
                )
                false
            } else {
                // Arm backup stop alarm bound strictly to this unique sessionId + scheduleId
                registerBackupStopAlarm(schedule, startedSessionId)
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
                    schedule = schedule,
                    reason = RecordingScheduleFailureReason.UNEXPECTED_ERROR,
                    detail = t.message ?: t.javaClass.simpleName
                )
            }
            false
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

    private fun registerBackupStopAlarm(schedule: RecordingSchedule, sessionId: Long) {
        val am = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val stopPendingIntent = buildStopPendingIntent(
            scheduleId = schedule.id,
            sessionId = sessionId
        )
        try {
            if (canScheduleExactAlarms()) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, schedule.endTimeMs, stopPendingIntent)
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, schedule.endTimeMs, stopPendingIntent)
            }
            Log.d(
                RECORDING_SCHEDULE_TAG,
                "Registered backup stop alarm for [${schedule.id}] [session=$sessionId] at ${schedule.endTimeMs}"
            )
        } catch (t: Throwable) {
            Log.w(RECORDING_SCHEDULE_TAG, "Failed registering backup stop alarm for [${schedule.id}]", t)
        }
    }

    private fun cancelAlarmsForId(scheduleId: String) {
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
        cancelStopAlarmOnly(scheduleId)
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
