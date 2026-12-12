package com.ounben.amaradio.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Receives exact radio alarms and starts [com.ounben.amaradio.service.PlayerService] in the foreground
 * while holding a transition WakeLock so a locked phone stays awake during startup.
 */
class RadioAlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        try {
            val action = intent?.action ?: return
            when (action) {
                ACTION_STOP_FALLBACK_TONE -> {
                    Log.i(RADIO_ALARM_TAG, "Stopping fallback alarm tone from notification action")
                    RadioAlarmFallbackTone.stop(context)
                    return
                }

                ACTION_TRIGGER_RADIO_ALARM -> {
                    val alarmId = intent.getStringExtra(EXTRA_ALARM_ID)
                    val stationName = intent.getStringExtra(EXTRA_STATION_NAME).orEmpty()
                    if (alarmId.isNullOrBlank()) {
                        Log.w(RADIO_ALARM_TAG, "Radio alarm received without alarmId")
                        return
                    }

                    Log.i(RADIO_ALARM_TAG, "Radio alarm received for [$alarmId] ('$stationName')")
                    RadioAlarmManager.getInstance(context).triggerAlarmPlayback(
                        alarmId = alarmId,
                        stationName = stationName
                    )
                }

                else -> {
                    Log.d(RADIO_ALARM_TAG, "Ignoring unknown radio alarm action: $action")
                }
            }
        } catch (t: Throwable) {
            Log.e(RADIO_ALARM_TAG, "Unhandled error in RadioAlarmReceiver.onReceive", t)
            RadioAlarmWakeLock.releaseTransitionLock()
        }
    }

    companion object {
        const val ACTION_TRIGGER_RADIO_ALARM = "com.ounben.amaradio.alarm.ACTION_TRIGGER_RADIO_ALARM"
        const val ACTION_STOP_FALLBACK_TONE = "com.ounben.amaradio.alarm.ACTION_STOP_FALLBACK_TONE"
        const val EXTRA_ALARM_ID = "extra_alarm_id"
        const val EXTRA_STATION_NAME = "extra_station_name"
    }
}

/**
 * Re-registers enabled radio alarms after device reboot, app update, clock/timezone changes,
 * or exact-alarm permission state changes. Active in both FOSS and Play flavors.
 */
class RadioAlarmBootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action !in SUPPORTED_ACTIONS) return

        Log.i(RADIO_ALARM_TAG, "Rescheduling radio alarms due to broadcast: $action")
        val pendingResult = goAsync()
        val appContext = context.applicationContext
        val handler = CoroutineExceptionHandler { _, throwable ->
            Log.e(RADIO_ALARM_TAG, "Uncaught error rescheduling radio alarms after $action", throwable)
        }
        CoroutineScope(Dispatchers.IO + SupervisorJob() + handler).launch {
            try {
                RadioAlarmManager.getInstance(appContext).rescheduleAllPending()
            } catch (t: Throwable) {
                Log.e(RADIO_ALARM_TAG, "Failed rescheduling radio alarms after $action", t)
            } finally {
                try {
                    pendingResult.finish()
                } catch (t: Throwable) {
                    Log.w(RADIO_ALARM_TAG, "Failed finishing alarm boot receiver pendingResult", t)
                }
            }
        }
    }

    companion object {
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
