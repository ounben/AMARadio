package com.ounben.amaradio.alarm

import android.app.AlarmManager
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
import androidx.core.content.ContextCompat
import com.ounben.amaradio.ActivityMain
import com.ounben.amaradio.service.PlayerService
import com.ounben.amaradio.station.DataRadioStation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow

/**
 * Coordinates scheduling, toggling, deleting, rescheduling, and executing exact-time radio alarms.
 * Available in both FOSS and Play flavors (playback only).
 *
 * Reliability on locked phones & deep Doze (Android 12-17):
 * 1. Uses [AlarmManager.setAlarmClock] as primary trigger so Android wakes out of deep Doze
 *    at the exact minute, grants an undisputed background FGS start exemption, and restores network access.
 * 2. Falls back to [AlarmManager.setExactAndAllowWhileIdle] if `setAlarmClock` is unavailable.
 * 3. Waits for Doze network reactivation via [awaitNetworkReady] before starting stream playback.
 */
class RadioAlarmManager private constructor(context: Context) {

    sealed class AlarmScheduleResult {
        data class Success(val alarm: RadioAlarm) : AlarmScheduleResult()
        data class ValidationFailed(val error: AlarmValidationError) : AlarmScheduleResult()
        data object MissingExactAlarmPermission : AlarmScheduleResult()
        data object InvalidStation : AlarmScheduleResult()
        data class Failure(val reason: String) : AlarmScheduleResult()
    }

    private val appContext = context.applicationContext
    private val store = RadioAlarmStore(appContext)
    val alarms: StateFlow<List<RadioAlarm>> = store.alarms

    fun getAlarm(alarmId: String): RadioAlarm? = store.getById(alarmId)

    fun getAllAlarmsForBackup(): List<RadioAlarm> = store.getAll()

    /**
     * Restores radio alarms imported from a backup ZIP, updates reactive UI state, and schedules
     * active repeating or future one-shot alarms without firing already-elapsed one-shot alarms.
     */
    fun restoreAlarmsFromBackup(importedAlarms: List<RadioAlarm>): Int {
        if (importedAlarms.isEmpty()) return 0
        var restoredCount = 0
        try {
            val now = System.currentTimeMillis()
            val canExact = canScheduleExactAlarms()
            for (raw in importedAlarms) {
                if (raw.id.isBlank() ||
                    raw.stationUuid.isBlank() ||
                    raw.streamUrl.isBlank() ||
                    raw.hour !in 0..23 ||
                    raw.minute !in 0..59
                ) {
                    continue
                }
                val normalized = when {
                    raw.isRepeating && raw.enabled -> {
                        val nextTrigger = RadioAlarmTimeCalculator.computeNextRepeatingTriggerMs(
                            hour = raw.hour,
                            minute = raw.minute,
                            repeatDays = raw.repeatDays,
                            nowMs = now
                        )
                        raw.copy(nextTriggerTimeMs = nextTrigger)
                    }
                    !raw.isRepeating && raw.enabled && raw.nextTriggerTimeMs <= now -> {
                        raw.copy(enabled = false)
                    }
                    else -> raw
                }
                cancelAlarmById(normalized.id)
                store.upsert(normalized)
                if (normalized.enabled && canExact) {
                    registerAlarm(normalized)
                }
                restoredCount++
            }
            Log.i(RADIO_ALARM_TAG, "Restored $restoredCount radio alarms from backup")
        } catch (t: Throwable) {
            Log.e(RADIO_ALARM_TAG, "Failed restoring radio alarms from backup", t)
        }
        return restoredCount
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
            Log.e(RADIO_ALARM_TAG, "Failed checking exact alarm permission", t)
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
            Log.w(RADIO_ALARM_TAG, "Failed checking battery optimization status", t)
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
            Log.w(RADIO_ALARM_TAG, "Failed resolving battery settings intent, using app details", t)
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.parse("package:${appContext.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
    }

    fun scheduleAlarm(
        station: DataRadioStation,
        selectedDateUtcMillis: Long,
        hour: Int,
        minute: Int,
        repeatDays: Set<Int>,
        existingAlarmId: String? = null
    ): AlarmScheduleResult {
        return try {
            val resolvedUrl = station.playableUrl?.takeIf { it.isNotBlank() } ?: station.StreamUrl
            if (station.StationUuid.isBlank() || resolvedUrl.isBlank()) {
                Log.w(RADIO_ALARM_TAG, "Refusing to schedule alarm with empty UUID or URL: '${station.Name}'")
                return AlarmScheduleResult.InvalidStation
            }

            if (!canScheduleExactAlarms()) {
                Log.w(RADIO_ALARM_TAG, "Cannot schedule alarm for '${station.Name}': SCHEDULE_EXACT_ALARM not granted")
                return AlarmScheduleResult.MissingExactAlarmPermission
            }

            val now = System.currentTimeMillis()
            val triggerTimeMs = RadioAlarmTimeCalculator.computeTriggerTimeMs(
                selectedDateUtcMillis = selectedDateUtcMillis,
                hour = hour,
                minute = minute,
                repeatDays = repeatDays,
                nowMs = now
            )
            val validationError = RadioAlarmTimeCalculator.validateTriggerTime(
                triggerTimeMs = triggerTimeMs,
                isRepeating = repeatDays.isNotEmpty(),
                nowMs = now
            )
            if (validationError != null) {
                Log.w(RADIO_ALARM_TAG, "Validation failed for alarm '${station.Name}': $validationError")
                return AlarmScheduleResult.ValidationFailed(validationError)
            }

            val existing = existingAlarmId?.let { store.getById(it) }
            val alarm = RadioAlarm.fromStation(
                station = station,
                hour = hour,
                minute = minute,
                repeatDays = repeatDays,
                nextTriggerTimeMs = triggerTimeMs,
                id = existing?.id ?: existingAlarmId ?: java.util.UUID.randomUUID().toString(),
                enabled = true,
                createdAtMs = existing?.createdAtMs ?: now
            )

            if (existing != null) {
                cancelAlarmById(existing.id)
            }

            if (!registerAlarm(alarm)) {
                return AlarmScheduleResult.Failure("AlarmManager rejected exact alarm registration")
            }

            store.upsert(alarm)
            Log.i(
                RADIO_ALARM_TAG,
                "${if (existing != null) "Updated" else "Scheduled"} radio alarm [${alarm.id}] " +
                    "for '${alarm.stationName}' at ${alarm.nextTriggerTimeMs} " +
                    "(repeating=${alarm.isRepeating}, days=${alarm.repeatDays})"
            )
            AlarmScheduleResult.Success(alarm)
        } catch (t: Throwable) {
            Log.e(RADIO_ALARM_TAG, "Unexpected error scheduling radio alarm for '${station.Name}'", t)
            AlarmScheduleResult.Failure(t.localizedMessage ?: "Unexpected alarm error")
        }
    }

    fun setAlarmEnabled(alarmId: String, enabled: Boolean): AlarmScheduleResult {
        return try {
            val existing = store.getById(alarmId)
                ?: return AlarmScheduleResult.Failure("Alarm not found")

            if (!enabled) {
                cancelAlarmById(alarmId)
                val disabled = existing.copy(enabled = false)
                store.upsert(disabled)
                Log.i(RADIO_ALARM_TAG, "Disabled radio alarm [$alarmId] ('${existing.stationName}')")
                return AlarmScheduleResult.Success(disabled)
            }

            if (!canScheduleExactAlarms()) {
                Log.w(RADIO_ALARM_TAG, "Cannot enable alarm [$alarmId]: SCHEDULE_EXACT_ALARM not granted")
                return AlarmScheduleResult.MissingExactAlarmPermission
            }

            val now = System.currentTimeMillis()
            val nextTrigger = when {
                existing.isRepeating -> RadioAlarmTimeCalculator.computeNextRepeatingTriggerMs(
                    hour = existing.hour,
                    minute = existing.minute,
                    repeatDays = existing.repeatDays,
                    nowMs = now
                )
                existing.nextTriggerTimeMs > now + RadioAlarmTimeCalculator.MIN_LEAD_TIME_MS -> existing.nextTriggerTimeMs
                else -> RadioAlarmTimeCalculator.computeNextOneShotOccurrenceMs(
                    hour = existing.hour,
                    minute = existing.minute,
                    nowMs = now
                )
            }

            val updated = existing.copy(enabled = true, nextTriggerTimeMs = nextTrigger)
            if (!registerAlarm(updated)) {
                return AlarmScheduleResult.Failure("AlarmManager rejected exact alarm registration")
            }
            store.upsert(updated)
            Log.i(
                RADIO_ALARM_TAG,
                "Enabled radio alarm [$alarmId] ('${updated.stationName}') for ${updated.nextTriggerTimeMs}"
            )
            AlarmScheduleResult.Success(updated)
        } catch (t: Throwable) {
            Log.e(RADIO_ALARM_TAG, "Failed updating enabled state for alarm [$alarmId]", t)
            AlarmScheduleResult.Failure(t.localizedMessage ?: "Unexpected error")
        }
    }

    fun deleteAlarm(alarmId: String): Boolean {
        return try {
            cancelAlarmById(alarmId)
            val removed = store.remove(alarmId)
            Log.i(RADIO_ALARM_TAG, "Deleted radio alarm [$alarmId] (found=${removed != null})")
            removed != null
        } catch (t: Throwable) {
            Log.e(RADIO_ALARM_TAG, "Failed deleting radio alarm [$alarmId]", t)
            false
        }
    }

    fun rescheduleAllPending() {
        try {
            val allAlarms = store.getAll()
            if (allAlarms.isEmpty()) return

            val now = System.currentTimeMillis()
            val canExact = canScheduleExactAlarms()

            for (alarm in allAlarms) {
                if (!alarm.enabled) {
                    cancelAlarmById(alarm.id)
                    continue
                }

                if (alarm.isRepeating) {
                    val nextTrigger = RadioAlarmTimeCalculator.computeNextRepeatingTriggerMs(
                        hour = alarm.hour,
                        minute = alarm.minute,
                        repeatDays = alarm.repeatDays,
                        nowMs = now
                    )
                    val updated = if (nextTrigger != alarm.nextTriggerTimeMs) {
                        alarm.copy(nextTriggerTimeMs = nextTrigger).also { store.upsert(it) }
                    } else {
                        alarm
                    }
                    if (canExact) {
                        registerAlarm(updated)
                    } else {
                        Log.w(RADIO_ALARM_TAG, "Cannot reschedule repeating alarm [${alarm.id}]: exact alarm permission revoked")
                    }
                } else {
                    if (alarm.nextTriggerTimeMs > now) {
                        if (canExact) {
                            registerAlarm(alarm)
                        } else {
                            Log.w(RADIO_ALARM_TAG, "Cannot reschedule one-shot alarm [${alarm.id}]: exact alarm permission revoked")
                        }
                    } else if (now - alarm.nextTriggerTimeMs <= CATCHUP_GRACE_WINDOW_MS) {
                        Log.i(RADIO_ALARM_TAG, "Catching up recently missed one-shot alarm [${alarm.id}] ('${alarm.stationName}')")
                        triggerAlarmPlayback(alarm.id, alarm.stationName)
                    } else {
                        // Missed by more than the grace window (e.g. phone was powered off overnight): disable cleanly
                        Log.i(RADIO_ALARM_TAG, "Disabling expired one-shot alarm [${alarm.id}] ('${alarm.stationName}')")
                        cancelAlarmById(alarm.id)
                        store.upsert(alarm.copy(enabled = false))
                    }
                }
            }
        } catch (t: Throwable) {
            Log.e(RADIO_ALARM_TAG, "Failed rescheduling radio alarms", t)
        }
    }

    /**
     * Launches [PlayerService] in the foreground to play the given alarm.
     * Acquires [RadioAlarmWakeLock] synchronously before starting the service.
     */
    fun triggerAlarmPlayback(alarmId: String, stationName: String): Boolean {
        RadioAlarmWakeLock.acquireTransitionLock(appContext)
        return try {
            val serviceIntent = Intent(appContext, PlayerService::class.java).apply {
                action = PlayerService.ACTION_PLAY_ALARM
                putExtra(PlayerService.EXTRA_ALARM_ID, alarmId)
                putExtra(PlayerService.EXTRA_ALARM_STATION_NAME, stationName)
            }
            ContextCompat.startForegroundService(appContext, serviceIntent)
            Log.i(RADIO_ALARM_TAG, "Dispatched ACTION_PLAY_ALARM to PlayerService for [$alarmId] ('$stationName')")
            true
        } catch (t: Throwable) {
            Log.e(RADIO_ALARM_TAG, "Failed starting PlayerService for alarm [$alarmId]", t)
            RadioAlarmWakeLock.releaseTransitionLock()
            false
        }
    }

    /**
     * Called from [PlayerService] while already running in the foreground.
     * Updates alarm state (disables one-shot or schedules next repeating occurrence),
     * waits for network reactivation after Deep Doze, and returns the station to play.
     */
    suspend fun prepareAlarmPlayback(alarmId: String): DataRadioStation? {
        return try {
            val alarm = store.getById(alarmId)
            if (alarm == null || !alarm.enabled) {
                Log.w(RADIO_ALARM_TAG, "Radio alarm [$alarmId] not found or already disabled")
                return null
            }

            val now = System.currentTimeMillis()
            if (alarm.isRepeating) {
                val baseMs = maxOf(now, alarm.nextTriggerTimeMs) + 1_000L
                val nextTrigger = RadioAlarmTimeCalculator.computeNextRepeatingTriggerMs(
                    hour = alarm.hour,
                    minute = alarm.minute,
                    repeatDays = alarm.repeatDays,
                    nowMs = baseMs
                )
                val updated = alarm.copy(nextTriggerTimeMs = nextTrigger)
                store.upsert(updated)
                if (canScheduleExactAlarms()) {
                    registerAlarm(updated)
                }
                Log.i(
                    RADIO_ALARM_TAG,
                    "Advanced repeating alarm [${alarm.id}] ('${alarm.stationName}') to next trigger $nextTrigger"
                )
            } else {
                cancelAlarmById(alarm.id)
                store.upsert(alarm.copy(enabled = false))
                Log.i(RADIO_ALARM_TAG, "Marked one-shot alarm [${alarm.id}] ('${alarm.stationName}') as completed/disabled")
            }

            // Wait for Wi-Fi / cellular after Deep Doze wakeup before starting stream playback
            awaitNetworkReady(maxWaitMs = NETWORK_WAKEUP_WAIT_MS)
            alarm.toDataRadioStation()
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.e(RADIO_ALARM_TAG, "Error preparing alarm playback for [$alarmId]", t)
            null
        }
    }

    private suspend fun awaitNetworkReady(maxWaitMs: Long) {
        if (isNetworkConnected()) {
            Log.d(RADIO_ALARM_TAG, "Network immediately available after alarm wakeup")
            return
        }
        Log.i(RADIO_ALARM_TAG, "Network not yet active after Doze wakeup; waiting up to ${maxWaitMs}ms...")
        val deadline = System.currentTimeMillis() + maxWaitMs
        while (System.currentTimeMillis() < deadline) {
            delay(1000L)
            if (isNetworkConnected()) {
                Log.i(RADIO_ALARM_TAG, "Network became available after alarm wakeup")
                return
            }
        }
        Log.w(RADIO_ALARM_TAG, "Network still unavailable after ${maxWaitMs}ms; attempting playback anyway")
    }

    private fun isNetworkConnected(): Boolean {
        return try {
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return true
            val network = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(network) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (t: Throwable) {
            Log.w(RADIO_ALARM_TAG, "Failed checking network connectivity", t)
            true
        }
    }

    private fun registerAlarm(alarm: RadioAlarm): Boolean {
        val am = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
        if (am == null) {
            Log.e(RADIO_ALARM_TAG, "AlarmManager unavailable")
            return false
        }

        val triggerPi = buildTriggerPendingIntent(alarm)
        val showPi = buildShowAppPendingIntent(alarm.id)

        try {
            val clockInfo = AlarmManager.AlarmClockInfo(alarm.nextTriggerTimeMs, showPi)
            am.setAlarmClock(clockInfo, triggerPi)
            Log.d(RADIO_ALARM_TAG, "Registered AlarmClock for [${alarm.id}] at ${alarm.nextTriggerTimeMs}")
            return true
        } catch (se: SecurityException) {
            Log.w(RADIO_ALARM_TAG, "setAlarmClock denied for [${alarm.id}], trying setExactAndAllowWhileIdle", se)
        } catch (t: Throwable) {
            Log.w(RADIO_ALARM_TAG, "setAlarmClock failed for [${alarm.id}], trying setExactAndAllowWhileIdle", t)
        }

        return try {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, alarm.nextTriggerTimeMs, triggerPi)
            Log.d(RADIO_ALARM_TAG, "Registered setExactAndAllowWhileIdle for [${alarm.id}] at ${alarm.nextTriggerTimeMs}")
            true
        } catch (t: Throwable) {
            Log.e(RADIO_ALARM_TAG, "Failed registering fallback exact alarm for [${alarm.id}]", t)
            false
        }
    }

    private fun cancelAlarmById(alarmId: String) {
        val am = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        try {
            val intent = Intent(appContext, RadioAlarmReceiver::class.java).apply {
                action = RadioAlarmReceiver.ACTION_TRIGGER_RADIO_ALARM
            }
            val pi = PendingIntent.getBroadcast(
                appContext,
                requestCodeFor(alarmId),
                intent,
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            )
            if (pi != null) {
                am.cancel(pi)
                pi.cancel()
            }
        } catch (t: Throwable) {
            Log.w(RADIO_ALARM_TAG, "Failed cancelling alarm PendingIntent for [$alarmId]", t)
        }
    }

    private fun buildTriggerPendingIntent(alarm: RadioAlarm): PendingIntent {
        val intent = Intent(appContext, RadioAlarmReceiver::class.java).apply {
            action = RadioAlarmReceiver.ACTION_TRIGGER_RADIO_ALARM
            putExtra(RadioAlarmReceiver.EXTRA_ALARM_ID, alarm.id)
            putExtra(RadioAlarmReceiver.EXTRA_STATION_NAME, alarm.stationName)
        }
        return PendingIntent.getBroadcast(
            appContext,
            requestCodeFor(alarm.id),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun buildShowAppPendingIntent(alarmId: String): PendingIntent {
        val intent = Intent(appContext, ActivityMain::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            appContext,
            showRequestCodeFor(alarmId),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    companion object {
        private const val NETWORK_WAKEUP_WAIT_MS = 20_000L
        private const val CATCHUP_GRACE_WINDOW_MS = 5 * 60_000L

        @Volatile
        private var instance: RadioAlarmManager? = null

        fun getInstance(context: Context): RadioAlarmManager {
            return instance ?: synchronized(this) {
                instance ?: RadioAlarmManager(context.applicationContext).also { instance = it }
            }
        }

        internal fun requestCodeFor(alarmId: String): Int {
            return 0x4000_0000 or ((alarmId.hashCode() and 0x1FFF_FFFF))
        }

        private fun showRequestCodeFor(alarmId: String): Int {
            return 0x5000_0000 or ((alarmId.hashCode() and 0x1FFF_FFFF))
        }
    }
}
