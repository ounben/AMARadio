package com.ounben.amaradio.alarm

import android.content.Context
import android.os.PowerManager
import android.util.Log

/**
 * Holds a short-lived CPU partial wake lock bridging the gap between [RadioAlarmReceiver.onReceive]
 * returning and [com.ounben.amaradio.service.PlayerService.onStartCommand] promoting to foreground
 * and starting playback when the phone is locked and in deep Doze sleep.
 */
object RadioAlarmWakeLock {

    private const val TRANSITION_TAG = "AMARadio:RadioAlarmTransition"
    private const val TRANSITION_TIMEOUT_MS = 60_000L

    private val lock = Any()
    private var transitionWakeLock: PowerManager.WakeLock? = null

    fun acquireTransitionLock(context: Context) {
        synchronized(lock) {
            try {
                val pm = context.applicationContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
                if (pm == null) {
                    Log.w(RADIO_ALARM_TAG, "PowerManager unavailable; cannot acquire alarm transition WakeLock")
                    return
                }
                val wl = transitionWakeLock ?: pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, TRANSITION_TAG).apply {
                    setReferenceCounted(false)
                    transitionWakeLock = this
                }
                wl.acquire(TRANSITION_TIMEOUT_MS)
                Log.d(RADIO_ALARM_TAG, "Acquired alarm transition Partial WakeLock (${TRANSITION_TIMEOUT_MS}ms timeout)")
            } catch (t: Throwable) {
                Log.e(RADIO_ALARM_TAG, "Failed acquiring alarm transition WakeLock", t)
            }
        }
    }

    fun releaseTransitionLock() {
        synchronized(lock) {
            try {
                val wl = transitionWakeLock
                if (wl != null && wl.isHeld) {
                    wl.release()
                    Log.d(RADIO_ALARM_TAG, "Released alarm transition Partial WakeLock")
                }
            } catch (t: Throwable) {
                Log.w(RADIO_ALARM_TAG, "Failed releasing alarm transition WakeLock", t)
            }
        }
    }
}
