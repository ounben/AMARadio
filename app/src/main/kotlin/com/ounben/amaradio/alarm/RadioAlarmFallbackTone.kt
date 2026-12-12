package com.ounben.amaradio.alarm

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import com.ounben.amaradio.ActivityMain
import com.ounben.amaradio.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds

/**
 * Plays a looping fallback wake-up alarm tone on [AudioAttributes.USAGE_ALARM] whenever a
 * scheduled radio alarm cannot play its target station (e.g., network offline, stream error,
 * or buffering timeout). Posts a high-priority alarm notification with a one-tap Stop action
 * and exposes [activeStationName] so the in-app UI can also silence the tone immediately.
 */
object RadioAlarmFallbackTone {

    private const val CHANNEL_ID = "radio_alarm_fallback_tone"
    private const val NOTIFICATION_ID = 3301
    private const val STOP_REQUEST_CODE = 3302
    private const val OPEN_APP_REQUEST_CODE = 3303
    private const val WAKE_LOCK_TAG = "AMARadio:AlarmFallbackToneLock"
    private const val MAX_TONE_DURATION_MS = 5L * 60_000L

    private val lock = Any()
    private val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
        Log.e(RADIO_ALARM_TAG, "Unhandled error in RadioAlarmFallbackTone coroutine", throwable)
    }
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob() + exceptionHandler)

    private var mediaPlayer: MediaPlayer? = null
    private var toneGenerator: ToneGenerator? = null
    private var beepLoopJob: Job? = null
    private var autoStopJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null

    private val _activeStationName = MutableStateFlow<String?>(null)
    val activeStationName: StateFlow<String?> = _activeStationName.asStateFlow()

    fun isPlaying(): Boolean = _activeStationName.value != null

    fun start(context: Context, stationName: String) {
        val appContext = context.applicationContext
        val resolvedName = stationName.ifBlank {
            try {
                appContext.getString(R.string.action_alarm)
            } catch (_: Throwable) {
                "Alarm"
            }
        }

        synchronized(lock) {
            stopLocked(appContext)
            acquireWakeLockLocked(appContext)

            val startedMediaPlayer = tryStartSystemAlarmMediaPlayerLocked(appContext)
            if (!startedMediaPlayer) {
                startFallbackBeepLoopLocked()
            }

            _activeStationName.value = resolvedName
            postWarningNotification(appContext, resolvedName)

            autoStopJob = scope.launch {
                try {
                    delay(MAX_TONE_DURATION_MS.milliseconds)
                    Log.i(RADIO_ALARM_TAG, "Auto-stopping fallback alarm tone after timeout for '$resolvedName'")
                    stop(appContext)
                } catch (_: CancellationException) {
                    // Cancelled when user stops the tone earlier
                }
            }

            Log.w(
                RADIO_ALARM_TAG,
                "Started fallback alarm tone for '$resolvedName' (systemRingtone=$startedMediaPlayer)"
            )
        }
    }

    fun stop(context: Context) {
        val appContext = context.applicationContext
        synchronized(lock) {
            if (_activeStationName.value != null || mediaPlayer != null || toneGenerator != null || beepLoopJob != null) {
                Log.i(RADIO_ALARM_TAG, "Stopping fallback alarm tone")
            }
            stopLocked(appContext)
        }
    }

    private fun stopLocked(appContext: Context) {
        autoStopJob?.cancel()
        autoStopJob = null

        beepLoopJob?.cancel()
        beepLoopJob = null

        mediaPlayer?.let { mp ->
            try {
                if (mp.isPlaying) {
                    mp.stop()
                }
            } catch (t: Throwable) {
                Log.w(RADIO_ALARM_TAG, "Failed stopping fallback MediaPlayer", t)
            }
            try {
                mp.release()
            } catch (t: Throwable) {
                Log.w(RADIO_ALARM_TAG, "Failed releasing fallback MediaPlayer", t)
            }
        }
        mediaPlayer = null

        toneGenerator?.let { tg ->
            try {
                tg.stopTone()
            } catch (_: Throwable) {
            }
            try {
                tg.release()
            } catch (_: Throwable) {
            }
        }
        toneGenerator = null

        releaseWakeLockLocked()
        cancelWarningNotification(appContext)
        _activeStationName.value = null
    }

    private fun tryStartSystemAlarmMediaPlayerLocked(appContext: Context): Boolean {
        val alarmUri = try {
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
        } catch (t: Throwable) {
            Log.w(RADIO_ALARM_TAG, "Failed resolving default alarm ringtone URI", t)
            null
        } ?: return false

        val player = MediaPlayer()
        return try {
            player.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            player.setDataSource(appContext, alarmUri)
            player.isLooping = true
            player.prepare()
            player.start()
            mediaPlayer = player
            true
        } catch (t: Throwable) {
            Log.w(RADIO_ALARM_TAG, "System alarm ringtone playback failed; falling back to ToneGenerator", t)
            try {
                player.release()
            } catch (_: Throwable) {
            }
            false
        }
    }

    private fun startFallbackBeepLoopLocked() {
        beepLoopJob = scope.launch {
            var generator: ToneGenerator? = null
            try {
                generator = ToneGenerator(AudioManager.STREAM_ALARM, 100)
                synchronized(lock) {
                    toneGenerator = generator
                }
                while (isActive) {
                    try {
                        generator.startTone(ToneGenerator.TONE_SUP_RINGTONE, 1200)
                    } catch (t: Throwable) {
                        Log.w(RADIO_ALARM_TAG, "Fallback ToneGenerator beep failed", t)
                        break
                    }
                    delay(1800.milliseconds)
                }
            } catch (_: CancellationException) {
                // Normal cancellation
            } catch (t: Throwable) {
                Log.e(RADIO_ALARM_TAG, "Failed initializing fallback ToneGenerator", t)
            } finally {
                try {
                    generator?.stopTone()
                } catch (_: Throwable) {
                }
                try {
                    generator?.release()
                } catch (_: Throwable) {
                }
                synchronized(lock) {
                    if (toneGenerator === generator) {
                        toneGenerator = null
                    }
                }
            }
        }
    }

    private fun acquireWakeLockLocked(appContext: Context) {
        try {
            val pm = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
            val wl = wakeLock ?: pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, WAKE_LOCK_TAG).apply {
                setReferenceCounted(false)
                wakeLock = this
            }
            wl.acquire(MAX_TONE_DURATION_MS + 10_000L)
        } catch (t: Throwable) {
            Log.w(RADIO_ALARM_TAG, "Failed acquiring fallback alarm WakeLock", t)
        }
    }

    private fun releaseWakeLockLocked() {
        try {
            wakeLock?.let { if (it.isHeld) it.release() }
        } catch (t: Throwable) {
            Log.w(RADIO_ALARM_TAG, "Failed releasing fallback alarm WakeLock", t)
        }
    }

    private fun postWarningNotification(appContext: Context, stationName: String) {
        try {
            val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val alarmLabel = try {
                appContext.getString(R.string.action_alarm)
            } catch (_: Throwable) {
                "Alarm"
            }
            val message = try {
                appContext.getString(R.string.alarm_fallback_tone_message)
            } catch (_: Throwable) {
                "Could not play station. Alarm tone is playing."
            }
            val stopLabel = try {
                appContext.getString(R.string.action_stop)
            } catch (_: Throwable) {
                "Stop"
            }

            val channel = NotificationChannel(
                CHANNEL_ID,
                alarmLabel,
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = message
                setSound(null, null) // Audio is played directly via USAGE_ALARM MediaPlayer/ToneGenerator
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            nm.createNotificationChannel(channel)

            val stopIntent = Intent(appContext, RadioAlarmReceiver::class.java).apply {
                action = RadioAlarmReceiver.ACTION_STOP_FALLBACK_TONE
            }
            val stopPi = PendingIntent.getBroadcast(
                appContext,
                STOP_REQUEST_CODE,
                stopIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val openIntent = Intent(appContext, ActivityMain::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val openPi = PendingIntent.getActivity(
                appContext,
                OPEN_APP_REQUEST_CODE,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val notification = NotificationCompat.Builder(appContext, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_radio_24dp)
                .setContentTitle("$alarmLabel: $stationName")
                .setContentText(message)
                .setStyle(NotificationCompat.BigTextStyle().bigText(message))
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setOngoing(true)
                .setSilent(true)
                .setContentIntent(openPi)
                .setDeleteIntent(stopPi)
                .addAction(R.drawable.ic_stop_24dp, stopLabel, stopPi)
                .build()

            nm.notify(NOTIFICATION_ID, notification)
        } catch (t: Throwable) {
            Log.w(RADIO_ALARM_TAG, "Failed posting fallback alarm warning notification", t)
        }
    }

    private fun cancelWarningNotification(appContext: Context) {
        try {
            val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.cancel(NOTIFICATION_ID)
        } catch (t: Throwable) {
            Log.w(RADIO_ALARM_TAG, "Failed cancelling fallback alarm warning notification", t)
        }
    }
}
