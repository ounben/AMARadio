package com.ounben.amaradio.recorder.schedule

import android.content.Context
import android.os.PowerManager
import android.util.Log

/**
 * Holds a short-lived CPU partial wake lock bridging the gap between [RecordingScheduleReceiver.onReceive]
 * returning and [com.ounben.amaradio.recorder.RecordService.onStartCommand] promoting to foreground
 * when the phone is locked and in deep Doze sleep.
 */
object RecordingScheduleWakeLock {

    private const val TRANSITION_TAG = "AMARadio:RecordingScheduleTransition"
    private const val TRANSITION_TIMEOUT_MS = 60_000L

    private val lock = Any()
    private var transitionWakeLock: PowerManager.WakeLock? = null

    fun acquireTransitionLock(context: Context) {
        synchronized(lock) {
            try {
                val pm = context.applicationContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
                if (pm == null) {
                    Log.w(RECORDING_SCHEDULE_TAG, "PowerManager unavailable; cannot acquire transition WakeLock")
                    return
                }
                val wl = transitionWakeLock ?: pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, TRANSITION_TAG).apply {
                    setReferenceCounted(false)
                    transitionWakeLock = this
                }
                wl.acquire(TRANSITION_TIMEOUT_MS)
                Log.d(RECORDING_SCHEDULE_TAG, "Acquired transition Partial WakeLock (${TRANSITION_TIMEOUT_MS}ms timeout)")
            } catch (t: Throwable) {
                Log.e(RECORDING_SCHEDULE_TAG, "Failed acquiring transition WakeLock", t)
            }
        }
    }

    fun releaseTransitionLock() {
        synchronized(lock) {
            try {
                val wl = transitionWakeLock
                if (wl != null && wl.isHeld) {
                    wl.release()
                    Log.d(RECORDING_SCHEDULE_TAG, "Released transition Partial WakeLock")
                }
            } catch (t: Throwable) {
                Log.w(RECORDING_SCHEDULE_TAG, "Failed releasing transition WakeLock", t)
            }
        }
    }
}
