package com.ounben.amaradio.recorder.schedule

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.ounben.amaradio.recorder.RecordService
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Receives exact start and backup stop alarms for scheduled recordings.
 *
 * Acquires [RecordingScheduleWakeLock] synchronously inside [onReceive] BEFORE returning so the
 * CPU stays awake while Android dispatches [RecordService.onStartCommand] on a locked phone.
 */
class RecordingScheduleReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        try {
            if (!isRecordingFeatureEnabled(context)) {
                Log.d(RECORDING_SCHEDULE_TAG, "Ignoring alarm broadcast: recording feature disabled in this flavor")
                return
            }
            val action = intent?.action ?: return
            when (action) {
                ACTION_TRIGGER_SCHEDULED_RECORDING -> {
                    val scheduleId = intent.getStringExtra(EXTRA_SCHEDULE_ID)
                    val stationName = intent.getStringExtra(EXTRA_STATION_NAME).orEmpty()
                    if (scheduleId.isNullOrBlank()) {
                        Log.w(RECORDING_SCHEDULE_TAG, "Start alarm received without scheduleId")
                        return
                    }
                    Log.i(
                        RECORDING_SCHEDULE_TAG,
                        "Start alarm received for [$scheduleId] ('$stationName'); acquiring transition WakeLock"
                    )
                    RecordingScheduleWakeLock.acquireTransitionLock(context)
                    val started = RecordService.startScheduledService(
                        context = context,
                        scheduleId = scheduleId,
                        stationName = stationName
                    )
                    if (!started) {
                        Log.e(
                            RECORDING_SCHEDULE_TAG,
                            "Failed to launch RecordService for [$scheduleId]; releasing transition WakeLock"
                        )
                        RecordingScheduleWakeLock.releaseTransitionLock()
                        val manager = RecordingScheduleManager.getInstance(context)
                        val pending = manager.getPendingSchedule(scheduleId)
                        if (pending != null) {
                            manager.cancelSchedule(scheduleId)
                            manager.recordFailure(
                                schedule = pending,
                                reason = RecordingScheduleFailureReason.BACKGROUND_START_BLOCKED
                            )
                        } else {
                            manager.recordFailure(
                                scheduleId = scheduleId,
                                stationUuid = "",
                                stationName = stationName.ifBlank { "Radio" },
                                reason = RecordingScheduleFailureReason.BACKGROUND_START_BLOCKED
                            )
                        }
                    }
                }

                ACTION_STOP_SCHEDULED_RECORDING -> {
                    val scheduleId = intent.getStringExtra(EXTRA_SCHEDULE_ID).orEmpty()
                    val sessionId = intent.getLongExtra(EXTRA_SESSION_ID, 0L)
                    Log.i(RECORDING_SCHEDULE_TAG, "Backup stop alarm received for [$scheduleId] [session=$sessionId]")
                    RecordingScheduleManager.getInstance(context)
                        .handleStopAlarm(scheduleId = scheduleId, sessionId = sessionId)
                }

                else -> {
                    Log.d(RECORDING_SCHEDULE_TAG, "Ignoring unknown action: $action")
                }
            }
        } catch (t: Throwable) {
            Log.e(RECORDING_SCHEDULE_TAG, "Unhandled error in RecordingScheduleReceiver.onReceive", t)
            RecordingScheduleWakeLock.releaseTransitionLock()
        }
    }

    companion object {
        const val ACTION_TRIGGER_SCHEDULED_RECORDING =
            "com.ounben.amaradio.recorder.schedule.ACTION_TRIGGER_SCHEDULED_RECORDING"
        const val ACTION_STOP_SCHEDULED_RECORDING =
            "com.ounben.amaradio.recorder.schedule.ACTION_STOP_SCHEDULED_RECORDING"

        const val EXTRA_SCHEDULE_ID = "extra_schedule_id"
        const val EXTRA_STATION_NAME = "extra_station_name"
        const val EXTRA_SESSION_ID = "extra_session_id"
    }
}

/**
 * Re-registers pending exact alarms after device reboot, app update, clock/timezone changes,
 * or exact-alarm permission state changes.
 */
class RecordingScheduleBootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        if (!isRecordingFeatureEnabled(context)) return
        val action = intent?.action ?: return
        if (action !in SUPPORTED_ACTIONS) return

        Log.i(RECORDING_SCHEDULE_TAG, "Rescheduling pending recordings due to broadcast: $action")
        val pendingResult = goAsync()
        val appContext = context.applicationContext
        val handler = CoroutineExceptionHandler { _, throwable ->
            Log.e(RECORDING_SCHEDULE_TAG, "Uncaught error rescheduling after $action", throwable)
        }
        CoroutineScope(Dispatchers.IO + SupervisorJob() + handler).launch {
            try {
                RecordingScheduleManager.getInstance(appContext).rescheduleAllPending()
            } catch (t: Throwable) {
                Log.e(RECORDING_SCHEDULE_TAG, "Failed rescheduling pending recordings after $action", t)
            } finally {
                try {
                    pendingResult.finish()
                } catch (t: Throwable) {
                    Log.w(RECORDING_SCHEDULE_TAG, "Failed finishing boot receiver pendingResult", t)
                }
            }
        }
    }

    companion object {
        // String literal used instead of AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED
        // to remain clean on minSdk 26 without API-31 lint warnings.
        private const val ACTION_EXACT_ALARM_PERMISSION_STATE_CHANGED =
            "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED"

        private val SUPPORTED_ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            ACTION_EXACT_ALARM_PERMISSION_STATE_CHANGED
        )
    }
}
