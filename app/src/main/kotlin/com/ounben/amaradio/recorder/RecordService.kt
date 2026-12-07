package com.ounben.amaradio.recorder

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import com.ounben.amaradio.ActivityMain
import com.ounben.amaradio.R
import com.ounben.amaradio.recorder.schedule.RECORDING_SCHEDULE_TAG
import com.ounben.amaradio.recorder.schedule.RecordingScheduleFailureReason
import com.ounben.amaradio.recorder.schedule.RecordingScheduleManager
import com.ounben.amaradio.recorder.schedule.RecordingScheduleTimeCalculator
import com.ounben.amaradio.recorder.schedule.RecordingScheduleWakeLock
import com.ounben.amaradio.recorder.schedule.isRecordingFeatureEnabled
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Foreground Service for active radio recordings (manual, timed, and exact-time scheduled).
 * Holds a CPU Partial WakeLock and WifiLock while recording so streams survive screen lock and
 * deep Doze sleep, and shows elapsed duration, file size, end time, and remaining time.
 */
class RecordService : Service() {

    private val scopeExceptionHandler = CoroutineExceptionHandler { _, throwable ->
        Log.e(TAG, "Unhandled coroutine exception in RecordService", throwable)
    }
    private val serviceScope = CoroutineScope(Dispatchers.Main + SupervisorJob() + scopeExceptionHandler)
    private var updateJob: Job? = null
    private var scheduledJob: Job? = null

    private val lockGuard = Any()
    private var cpuWakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null

    @Volatile
    private var isStartingScheduled: Boolean = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return try {
            val action = intent?.action
            if (action == ACTION_STOP) {
                try {
                    RecordManager.getInstance(applicationContext).stopRecording()
                } catch (t: Throwable) {
                    Log.e(TAG, "Failed to stop recording from notification action", t)
                }
                releaseRecordingLocks()
                RecordingScheduleWakeLock.releaseTransitionLock()
                stopSelf()
                return START_NOT_STICKY
            }

            createNotificationChannel()

            if (action == ACTION_START_SCHEDULED) {
                val scheduleId = intent.getStringExtra(EXTRA_SCHEDULE_ID)
                val stationName = intent.getStringExtra(EXTRA_STATION_NAME).orEmpty().ifBlank { "Radio" }

                val preparingText = try {
                    getString(R.string.recording_switching_notification, stationName)
                } catch (_: Throwable) {
                    "Preparing scheduled recording: $stationName"
                }

                // Promote immediately within the Android foreground-service timeout window,
                // then hand off from the BroadcastReceiver transition lock to persistent service locks.
                promoteToForeground(buildNotification(stationName, preparingText))
                acquireRecordingLocks()
                RecordingScheduleWakeLock.releaseTransitionLock()

                if (scheduleId.isNullOrBlank()) {
                    Log.w(RECORDING_SCHEDULE_TAG, "RecordService received ACTION_START_SCHEDULED without scheduleId")
                    if (!RecordManager.getInstance(applicationContext).recordingState.value.isRecording) {
                        releaseRecordingLocks()
                        stopSelf()
                    }
                    return START_NOT_STICKY
                }

                isStartingScheduled = true
                startNotificationUpdates(stationName)

                scheduledJob?.cancel()
                scheduledJob = serviceScope.launch(Dispatchers.IO) {
                    var started = false
                    try {
                        started = RecordingScheduleManager.getInstance(applicationContext)
                            .executeScheduledRecording(scheduleId)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (t: Throwable) {
                        Log.e(RECORDING_SCHEDULE_TAG, "RecordService failed executing scheduled recording [$scheduleId]", t)
                    } finally {
                        isStartingScheduled = false
                        if (!started && !RecordManager.getInstance(applicationContext).recordingState.value.isRecording) {
                            withContext(Dispatchers.Main) {
                                Log.w(RECORDING_SCHEDULE_TAG, "Stopping RecordService after unsuccessful scheduled start [$scheduleId]")
                                releaseRecordingLocks()
                                try { stopSelf() } catch (_: Throwable) {}
                            }
                        }
                    }
                }
                return START_NOT_STICKY
            }

            val stationName = intent?.getStringExtra(EXTRA_STATION_NAME) ?: "Radio"
            promoteToForeground(buildNotification(stationName, "00:00 • 0 KB"))
            acquireRecordingLocks()
            RecordingScheduleWakeLock.releaseTransitionLock()
            startNotificationUpdates(stationName)
            START_STICKY
        } catch (t: Throwable) {
            Log.e(TAG, "onStartCommand failed (e.g. foreground service start restricted)", t)
            if (intent?.action == ACTION_START_SCHEDULED) {
                val scheduleId = intent.getStringExtra(EXTRA_SCHEDULE_ID).orEmpty()
                val stationName = intent.getStringExtra(EXTRA_STATION_NAME).orEmpty().ifBlank { "Radio" }
                try {
                    val manager = RecordingScheduleManager.getInstance(applicationContext)
                    val pending = if (scheduleId.isNotBlank()) manager.getPendingSchedule(scheduleId) else null
                    if (pending != null) {
                        manager.cancelSchedule(pending.id)
                        manager.recordFailure(
                            schedule = pending,
                            reason = RecordingScheduleFailureReason.BACKGROUND_START_BLOCKED,
                            detail = t.javaClass.simpleName
                        )
                    } else if (scheduleId.isNotBlank()) {
                        manager.recordFailure(
                            scheduleId = scheduleId,
                            stationUuid = "",
                            stationName = stationName,
                            reason = RecordingScheduleFailureReason.BACKGROUND_START_BLOCKED,
                            detail = t.javaClass.simpleName
                        )
                    }
                } catch (logErr: Throwable) {
                    Log.e(RECORDING_SCHEDULE_TAG, "Failed logging FGS startup error for [$scheduleId]", logErr)
                }
            }
            releaseRecordingLocks()
            RecordingScheduleWakeLock.releaseTransitionLock()
            try { stopSelf() } catch (_: Exception) {}
            START_NOT_STICKY
        }
    }

    private fun promoteToForeground(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun acquireRecordingLocks() {
        synchronized(lockGuard) {
            try {
                val pm = applicationContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
                if (pm != null) {
                    val wl = cpuWakeLock ?: pm.newWakeLock(
                        PowerManager.PARTIAL_WAKE_LOCK,
                        WAKE_LOCK_TAG
                    ).apply {
                        setReferenceCounted(false)
                        cpuWakeLock = this
                    }
                    wl.acquire(WAKE_LOCK_MAX_TIMEOUT_MS)
                }
            } catch (t: Throwable) {
                Log.w(TAG, "Failed acquiring recording CPU Partial WakeLock", t)
            }

            try {
                val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                if (wm != null) {
                    val wifiMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                    } else {
                        @Suppress("DEPRECATION")
                        WifiManager.WIFI_MODE_FULL_HIGH_PERF
                    }
                    val lock = wifiLock ?: wm.createWifiLock(wifiMode, WIFI_LOCK_TAG).apply {
                        setReferenceCounted(false)
                        wifiLock = this
                    }
                    if (!lock.isHeld) {
                        lock.acquire()
                    }
                }
            } catch (t: Throwable) {
                Log.w(TAG, "Failed acquiring recording WifiLock", t)
            }
        }
    }

    private fun releaseRecordingLocks() {
        synchronized(lockGuard) {
            try {
                cpuWakeLock?.let { if (it.isHeld) it.release() }
            } catch (t: Throwable) {
                Log.w(TAG, "Failed releasing recording CPU WakeLock", t)
            }
            try {
                wifiLock?.let { if (it.isHeld) it.release() }
            } catch (t: Throwable) {
                Log.w(TAG, "Failed releasing recording WifiLock", t)
            }
        }
    }

    private fun startNotificationUpdates(initialStationName: String) {
        updateJob?.cancel()
        updateJob = serviceScope.launch {
            try {
                val recordManager = RecordManager.getInstance(applicationContext)
                while (isActive) {
                    val state = recordManager.recordingState.value
                    if (!state.isRecording) {
                        if (!isStartingScheduled) {
                            releaseRecordingLocks()
                            try { stopSelf() } catch (e: Exception) { Log.w(TAG, "stopSelf failed", e) }
                            break
                        }
                        delay(500L)
                        continue
                    }

                    try {
                        val now = System.currentTimeMillis()
                        val elapsedMs = if (state.startTimeMs > 0L) {
                            (now - state.startTimeMs).coerceAtLeast(0L)
                        } else {
                            state.durationMs
                        }
                        val durationStr = formatDuration(elapsedMs)
                        val sizeStr = formatFileSize(state.fileSizeBytes)
                        val endPart = if (state.hasPlannedEnd) {
                            val endDisplay = RecordingScheduleTimeCalculator.formatEndTimeForContext(
                                context = this@RecordService,
                                endTimeMs = state.plannedEndTimeMs,
                                nowMs = now,
                                includeDateForTomorrow = false
                            )
                            val remStr = RecordingScheduleTimeCalculator.formatRemainingCompact(
                                state.remainingMs(now) ?: 0L
                            )
                            getString(R.string.recording_ends_at_remaining, endDisplay, remStr)
                        } else {
                            getString(R.string.timer_infinite)
                        }
                        val activeStationName = state.stationName.ifBlank { initialStationName }
                        val notification = buildNotification(
                            stationName = activeStationName,
                            contentText = "$durationStr • $sizeStr • $endPart"
                        )
                        val nm = getSystemService(NOTIFICATION_SERVICE) as? NotificationManager
                        nm?.notify(NOTIFICATION_ID, notification)
                    } catch (t: Throwable) {
                        Log.w(TAG, "Failed to update recording notification", t)
                    }

                    delay(1000L)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.e(TAG, "Notification updates loop failed", t)
            }
        }
    }

    private fun buildNotification(stationName: String, contentText: String): Notification {
        val stopIntent = Intent(this, RecordService::class.java).apply { action = ACTION_STOP }
        val stopPendingIntent = PendingIntent.getService(
            this, 0, stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val mainIntent = Intent(this, ActivityMain::class.java)
        val mainPendingIntent = PendingIntent.getActivity(
            this, 0, mainIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val recordStr = getString(R.string.action_record)
        val stopStr = getString(R.string.action_stop)

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("$recordStr: $stationName")
            .setContentText(contentText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(contentText))
            .setSmallIcon(R.drawable.ic_radio_24dp)
            .setContentIntent(mainPendingIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSound(null)
            .setDefaults(0)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(R.drawable.ic_stop_24dp, stopStr, stopPendingIntent)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "Radio Recorder",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Active Radio Recording Progress"
                    setShowBadge(true)
                    setSound(null, null)
                    enableVibration(false)
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                }
                val nm = getSystemService(NOTIFICATION_SERVICE) as? NotificationManager
                nm?.createNotificationChannel(channel)
            } catch (t: Throwable) {
                Log.w(TAG, "Failed to create recording notification channel", t)
            }
        }
    }

    override fun onDestroy() {
        try { scheduledJob?.cancel() } catch (e: Exception) { Log.w(TAG, "Failed to cancel scheduledJob", e) }
        try { updateJob?.cancel() } catch (e: Exception) { Log.w(TAG, "Failed to cancel updateJob", e) }
        try { serviceScope.cancel() } catch (e: Exception) { Log.w(TAG, "Failed to cancel serviceScope", e) }
        releaseRecordingLocks()
        RecordingScheduleWakeLock.releaseTransitionLock()
        super.onDestroy()
    }

    private fun formatDuration(ms: Long): String {
        val totalSeconds = (ms / 1000L).coerceAtLeast(0L)
        val seconds = totalSeconds % 60
        val minutes = (totalSeconds / 60) % 60
        val hours = totalSeconds / 3600
        return if (hours > 0) String.format(java.util.Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        else String.format(java.util.Locale.US, "%02d:%02d", minutes, seconds)
    }

    private fun formatFileSize(bytes: Long): String {
        val kb = bytes / 1024.0
        val mb = kb / 1024.0
        return if (mb >= 1.0) String.format(java.util.Locale.US, "%.1f MB", mb) else String.format(java.util.Locale.US, "%.0f KB", kb)
    }

    companion object {
        private const val TAG = "RecordService"
        private const val NOTIFICATION_ID = 3001
        private const val CHANNEL_ID = "record_service_channel"
        private const val WAKE_LOCK_TAG = "AMARadio:ActiveRecordingWakeLock"
        private const val WIFI_LOCK_TAG = "AMARadio:ActiveRecordingWifiLock"
        // 24 hours + 15 minute safety margin so WakeLock can never leak indefinitely
        private const val WAKE_LOCK_MAX_TIMEOUT_MS = (24L * 60L + 15L) * 60L * 1000L

        const val ACTION_STOP = "com.ounben.amaradio.recorder.ACTION_STOP"
        const val ACTION_START_SCHEDULED = "com.ounben.amaradio.recorder.ACTION_START_SCHEDULED"
        const val EXTRA_STATION_NAME = "extra_station_name"
        const val EXTRA_SCHEDULE_ID = "extra_schedule_id"

        fun startService(context: Context, stationName: String) {
            try {
                val intent = Intent(context, RecordService::class.java).apply {
                    putExtra(EXTRA_STATION_NAME, stationName)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to start RecordService for $stationName", t)
            }
        }

        fun startScheduledService(context: Context, scheduleId: String, stationName: String): Boolean {
            if (!isRecordingFeatureEnabled(context)) {
                Log.d(RECORDING_SCHEDULE_TAG, "Skipping startScheduledService [$scheduleId]: recording feature disabled")
                return false
            }
            return try {
                val intent = Intent(context, RecordService::class.java).apply {
                    action = ACTION_START_SCHEDULED
                    putExtra(EXTRA_SCHEDULE_ID, scheduleId)
                    putExtra(EXTRA_STATION_NAME, stationName)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
                Log.i(RECORDING_SCHEDULE_TAG, "Dispatched startForegroundService for scheduled recording [$scheduleId]")
                true
            } catch (t: Throwable) {
                Log.e(RECORDING_SCHEDULE_TAG, "Failed to start RecordService for scheduled recording [$scheduleId]", t)
                false
            }
        }

        fun stopService(context: Context) {
            try {
                val intent = Intent(context, RecordService::class.java)
                context.stopService(intent)
            } catch (t: Throwable) {
                Log.w(TAG, "Failed to stop RecordService", t)
            }
        }
    }
}
