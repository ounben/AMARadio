package com.ounben.amaradio.shake

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioAttributes
import android.os.Build
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import com.ounben.amaradio.Utils
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.sqrt

/**
 * Pure-Kotlin shake detection state machine.
 *
 * Requires [requiredPeaks] (default 3) distinct, direction-reversing acceleration peaks within
 * [shakeWindowMs] (separated by at least [minPeakGapMs]) to confirm a deliberate back-and-forth
 * shake while filtering out single bumps, pocket jostling, or placing the device down quickly
 * on a table. When fed raw accelerometer data (`isLinearAcceleration = false`), a low-pass
 * gravity estimate removes 1g reliably without triggering on the very first sample.
 */
internal class ShakeDetectionAlgorithm(
    @Volatile
    var thresholdMetersPerSecSq: Float = ShakeSensitivity.MEDIUM.thresholdMetersPerSecSq,
    private val shakeWindowMs: Long = DEFAULT_SHAKE_WINDOW_MS,
    private val minPeakGapMs: Long = DEFAULT_MIN_PEAK_GAP_MS,
    private val cooldownMs: Long = DEFAULT_COOLDOWN_MS,
    private val requiredPeaks: Int = DEFAULT_REQUIRED_PEAKS
) {

    private var gravityInitialized = false
    private var gravityX = 0f
    private var gravityY = 0f
    private var gravityZ = 0f

    private var peakCount = 0
    private var firstPeakMs = Long.MIN_VALUE
    private var lastPeakMs = Long.MIN_VALUE
    private var lastPeakX = 0f
    private var lastPeakY = 0f
    private var lastPeakZ = 0f
    private var lastPeakMag = 0f
    private var lastTriggerMs = Long.MIN_VALUE

    fun reset() {
        gravityInitialized = false
        gravityX = 0f
        gravityY = 0f
        gravityZ = 0f
        clearPeakState()
    }

    /**
     * Processes one sensor reading and returns `true` if a shake gesture was confirmed.
     */
    fun onSample(
        x: Float,
        y: Float,
        z: Float,
        isLinearAcceleration: Boolean,
        timestampMs: Long
    ): Boolean {
        // Ignore corrupt/non-finite readings so a buggy sensor HAL can never poison the gravity filter
        if (!x.isFinite() || !y.isFinite() || !z.isFinite()) {
            return false
        }

        val lx: Float
        val ly: Float
        val lz: Float
        if (isLinearAcceleration) {
            lx = x
            ly = y
            lz = z
        } else {
            if (!gravityInitialized) {
                gravityX = x
                gravityY = y
                gravityZ = z
                gravityInitialized = true
                return false
            }
            gravityX = GRAVITY_ALPHA * gravityX + (1f - GRAVITY_ALPHA) * x
            gravityY = GRAVITY_ALPHA * gravityY + (1f - GRAVITY_ALPHA) * y
            gravityZ = GRAVITY_ALPHA * gravityZ + (1f - GRAVITY_ALPHA) * z
            lx = x - gravityX
            ly = y - gravityY
            lz = z - gravityZ
        }

        val magnitude = sqrt(lx * lx + ly * ly + lz * lz)
        if (!magnitude.isFinite() || magnitude < thresholdMetersPerSecSq) {
            return false
        }

        if (lastTriggerMs != Long.MIN_VALUE) {
            val sinceTrigger = timestampMs - lastTriggerMs
            if (sinceTrigger in 0 until cooldownMs) {
                return false
            }
        }

        if (firstPeakMs == Long.MIN_VALUE ||
            timestampMs < firstPeakMs ||
            (timestampMs - firstPeakMs) > shakeWindowMs
        ) {
            return startNewSequence(lx, ly, lz, magnitude, timestampMs)
        }

        if (timestampMs < lastPeakMs || (timestampMs - lastPeakMs) < minPeakGapMs) {
            return false
        }

        val denom = lastPeakMag * magnitude
        if (denom > 0f) {
            val cosAngle = (lastPeakX * lx + lastPeakY * ly + lastPeakZ * lz) / denom
            if (cosAngle > MAX_REVERSAL_COSINE) {
                // If an orthogonal axis starts shaking after a lone stray bump, start a fresh sequence
                if (peakCount == 1 && cosAngle <= SAME_DIRECTION_COSINE) {
                    return startNewSequence(lx, ly, lz, magnitude, timestampMs)
                }
                // Same-direction bounce (e.g. placing phone down on a table) -> ignore
                return false
            }
        }

        lastPeakMs = timestampMs
        lastPeakX = lx
        lastPeakY = ly
        lastPeakZ = lz
        lastPeakMag = magnitude
        peakCount++
        if (peakCount >= requiredPeaks) {
            completeTrigger(timestampMs)
            return true
        }
        return false
    }

    private fun startNewSequence(
        lx: Float,
        ly: Float,
        lz: Float,
        magnitude: Float,
        timestampMs: Long
    ): Boolean {
        firstPeakMs = timestampMs
        lastPeakMs = timestampMs
        lastPeakX = lx
        lastPeakY = ly
        lastPeakZ = lz
        lastPeakMag = magnitude
        peakCount = 1
        return if (peakCount >= requiredPeaks) {
            completeTrigger(timestampMs)
            true
        } else {
            false
        }
    }

    private fun clearPeakState() {
        peakCount = 0
        firstPeakMs = Long.MIN_VALUE
        lastPeakMs = Long.MIN_VALUE
        lastPeakX = 0f
        lastPeakY = 0f
        lastPeakZ = 0f
        lastPeakMag = 0f
    }

    private fun completeTrigger(timestampMs: Long) {
        lastTriggerMs = timestampMs
        clearPeakState()
    }

    companion object {
        private const val GRAVITY_ALPHA = 0.8f
        private const val MAX_REVERSAL_COSINE = -0.25f
        private const val SAME_DIRECTION_COSINE = 0.3f
        const val DEFAULT_SHAKE_WINDOW_MS = 750L
        const val DEFAULT_MIN_PEAK_GAP_MS = 90L
        const val DEFAULT_COOLDOWN_MS = 1_500L
        const val DEFAULT_REQUIRED_PEAKS = 3
    }
}

/**
 * Coordinates foreground ([com.ounben.amaradio.ui.MainScreen]) and background
 * ([com.ounben.amaradio.service.PlayerService]) shake listeners so only one listener
 * is active at a time and rapid handoffs can never fire duplicate shake actions.
 */
object ShakeCoordinator {
    private const val TAG = "ShakeCoordinator"
    private val foregroundActive = AtomicBoolean(false)
    private val lastConsumedTriggerMs = AtomicLong(Long.MIN_VALUE)
    private val listeners = CopyOnWriteArraySet<(Boolean) -> Unit>()

    val isForegroundActive: Boolean
        get() = foregroundActive.get()

    fun setForegroundActive(active: Boolean) {
        val previous = foregroundActive.getAndSet(active)
        if (previous != active) {
            if (Utils.isDebug) {
                Log.d(TAG, "Foreground active changed: $previous -> $active (listeners=${listeners.size})")
            }
            listeners.forEach { listener ->
                try {
                    listener(active)
                } catch (t: Throwable) {
                    Log.w(TAG, "Foreground listener failed for active=$active", t)
                }
            }
        }
    }

    fun addForegroundListener(listener: (Boolean) -> Unit) {
        listeners.add(listener)
    }

    fun removeForegroundListener(listener: (Boolean) -> Unit) {
        listeners.remove(listener)
    }

    /**
     * Atomic cross-layer cooldown gate so a shake cannot be handled twice across
     * foreground/background transitions.
     */
    fun tryConsumeTrigger(
        nowMs: Long = SystemClock.elapsedRealtime(),
        cooldownMs: Long = ShakeDetectionAlgorithm.DEFAULT_COOLDOWN_MS
    ): Boolean {
        while (true) {
            val prev = lastConsumedTriggerMs.get()
            if (prev != Long.MIN_VALUE && nowMs >= prev && (nowMs - prev) < cooldownMs) {
                if (Utils.isDebug) {
                    Log.d(TAG, "Suppressed duplicate shake trigger (${nowMs - prev}ms < ${cooldownMs}ms)")
                }
                return false
            }
            if (lastConsumedTriggerMs.compareAndSet(prev, nowMs)) {
                return true
            }
        }
    }

    internal fun resetForTest() {
        foregroundActive.set(false)
        lastConsumedTriggerMs.set(Long.MIN_VALUE)
        listeners.clear()
    }
}

enum class ShakeHapticStyle(
    val timings: LongArray,
    val amplitudes: IntArray
) {
    /** Single crisp pulse for station skip / random shake. */
    STANDARD(
        timings = longArrayOf(0L, 85L),
        amplitudes = intArrayOf(0, 220)
    ),
    /** Three longer pulses so recording start is unmistakable without looking. */
    RECORDING_START(
        timings = longArrayOf(0L, 180L, 110L, 180L, 110L, 320L),
        amplitudes = intArrayOf(0, 255, 0, 255, 0, 255)
    ),
    /** Two strong pulses so recording stop is clearly distinguishable from start. */
    RECORDING_STOP(
        timings = longArrayOf(0L, 240L, 120L, 240L),
        amplitudes = intArrayOf(0, 240, 0, 240)
    );

    val totalDurationMs: Long
        get() = timings.sum()

    val pulseCount: Int
        get() = amplitudes.count { it > 0 }
}

/**
 * Provides clear tactile confirmation when a shake gesture triggers, working in both
 * foreground and background via the system [Vibrator] with media usage attributes so it
 * remains perceptible mid-shake and isn't silently swallowed by disabled touch haptics.
 */
object ShakeFeedback {
    private const val TAG = "ShakeFeedback"

    private fun resolveVibrator(context: Context): Vibrator? {
        return try {
            val appCtx = context.applicationContext
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val manager = appCtx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                manager?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                appCtx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to resolve Vibrator", t)
            null
        }
    }

    fun isSupported(context: Context): Boolean {
        return try {
            resolveVibrator(context)?.hasVibrator() == true
        } catch (t: Throwable) {
            Log.w(TAG, "Failed checking vibrator availability", t)
            false
        }
    }

    fun performHaptic(context: Context, style: ShakeHapticStyle = ShakeHapticStyle.STANDARD) {
        try {
            val vibrator = resolveVibrator(context)
            if (vibrator == null || !vibrator.hasVibrator()) {
                if (Utils.isDebug) {
                    Log.d(TAG, "Skipping haptic feedback: no vibrator available")
                }
                return
            }

            val hasAmplitude = vibrator.hasAmplitudeControl()
            val effect = if (style.timings.size == 2 && style.timings[0] == 0L) {
                val amplitude = if (hasAmplitude) {
                    style.amplitudes[1]
                } else {
                    VibrationEffect.DEFAULT_AMPLITUDE
                }
                VibrationEffect.createOneShot(style.timings[1], amplitude)
            } else if (hasAmplitude) {
                VibrationEffect.createWaveform(style.timings, style.amplitudes, -1)
            } else {
                VibrationEffect.createWaveform(style.timings, -1)
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val attrs = VibrationAttributes.Builder()
                    .setUsage(VibrationAttributes.USAGE_MEDIA)
                    .build()
                vibrator.vibrate(effect, attrs)
            } else {
                @Suppress("DEPRECATION")
                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                @Suppress("DEPRECATION")
                vibrator.vibrate(effect, attrs)
            }
            if (Utils.isDebug) {
                Log.d(
                    TAG,
                    "Triggered haptic feedback (style=$style, pulses=${style.pulseCount}, total=${style.totalDurationMs}ms, hasAmplitude=$hasAmplitude)"
                )
            }
        } catch (se: SecurityException) {
            Log.w(TAG, "Vibrator permission denied for haptic feedback", se)
        } catch (t: Throwable) {
            Log.w(TAG, "Vibrator haptic feedback failed", t)
        }
    }
}

/**
 * Lifecycle-managed accelerometer / linear-acceleration shake listener.
 * Always call [stop] when the owning UI or service is paused/stopped to avoid battery drain.
 */
class ShakeDetector(
    context: Context,
    sensitivity: ShakeSensitivity = ShakeSensitivity.MEDIUM,
    private val onShake: () -> Unit
) : SensorEventListener {

    private val sensorManager: SensorManager? = try {
        context.applicationContext.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    } catch (t: Throwable) {
        Log.w(TAG, "Failed to obtain SensorManager", t)
        null
    }
    private val linearAccelSensor: Sensor? = try {
        sensorManager?.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)
    } catch (t: Throwable) {
        Log.w(TAG, "Failed to query TYPE_LINEAR_ACCELERATION sensor", t)
        null
    }
    private val accelerometerSensor: Sensor? = try {
        sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    } catch (t: Throwable) {
        Log.w(TAG, "Failed to query TYPE_ACCELEROMETER sensor", t)
        null
    }
    private val activeSensor: Sensor? = linearAccelSensor ?: accelerometerSensor
    private val usesLinearAcceleration: Boolean = linearAccelSensor != null

    private val algorithm = ShakeDetectionAlgorithm(
        thresholdMetersPerSecSq = sensitivity.thresholdMetersPerSecSq
    )
    private var isRegistered = false

    fun updateSensitivity(sensitivity: ShakeSensitivity) {
        val prev = algorithm.thresholdMetersPerSecSq
        algorithm.thresholdMetersPerSecSq = sensitivity.thresholdMetersPerSecSq
        if (Utils.isDebug && prev != sensitivity.thresholdMetersPerSecSq) {
            Log.d(TAG, "Updated shake sensitivity to ${sensitivity.prefValue} (threshold=${sensitivity.thresholdMetersPerSecSq})")
        }
    }

    fun start(): Boolean {
        if (isRegistered) return true
        val manager = sensorManager ?: run {
            Log.w(TAG, "Cannot start shake detector: SensorManager is unavailable")
            return false
        }
        val sensor = activeSensor ?: run {
            Log.w(TAG, "Cannot start shake detector: no accelerometer sensor available")
            return false
        }
        algorithm.reset()
        return try {
            val registered = manager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_UI)
            isRegistered = registered
            if (registered) {
                if (Utils.isDebug) {
                    Log.d(
                        TAG,
                        "Started shake detector (sensor=${sensor.name}, linear=$usesLinearAcceleration, threshold=${algorithm.thresholdMetersPerSecSq})"
                    )
                }
            } else {
                Log.w(TAG, "SensorManager.registerListener returned false for sensor=${sensor.name}")
            }
            registered
        } catch (se: SecurityException) {
            Log.w(TAG, "Permission denied while registering shake sensor listener", se)
            false
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to register shake sensor listener", t)
            false
        }
    }

    fun stop() {
        if (!isRegistered) return
        isRegistered = false
        try {
            sensorManager?.unregisterListener(this)
            if (Utils.isDebug) {
                Log.d(TAG, "Stopped shake detector")
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to unregister shake sensor listener", t)
        }
        algorithm.reset()
    }

    override fun onSensorChanged(event: SensorEvent?) {
        try {
            val values = event?.values ?: return
            if (values.size < 3) return
            val nowMs = SystemClock.elapsedRealtime()
            if (algorithm.onSample(values[0], values[1], values[2], usesLinearAcceleration, nowMs)) {
                if (ShakeCoordinator.tryConsumeTrigger(nowMs)) {
                    if (Utils.isDebug) {
                        Log.d(
                            TAG,
                            "Shake detected (linear=$usesLinearAcceleration, threshold=${algorithm.thresholdMetersPerSecSq})"
                        )
                    }
                    try {
                        onShake()
                    } catch (t: Throwable) {
                        Log.e(TAG, "onShake callback failed", t)
                    }
                }
            }
        } catch (t: Throwable) {
            Log.e(TAG, "onSensorChanged failed", t)
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
        if (Utils.isDebug && accuracy == SensorManager.SENSOR_STATUS_UNRELIABLE) {
            Log.d(TAG, "Shake sensor reported unreliable accuracy (sensor=${sensor?.name})")
        }
    }

    companion object {
        private const val TAG = "ShakeDetector"

        fun isSupported(context: Context): Boolean {
            return try {
                val manager = context.applicationContext
                    .getSystemService(Context.SENSOR_SERVICE) as? SensorManager
                    ?: return false
                manager.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION) != null ||
                    manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) != null
            } catch (t: Throwable) {
                Log.w(TAG, "Failed checking accelerometer availability", t)
                false
            }
        }
    }
}
