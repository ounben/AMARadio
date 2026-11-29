package com.ounben.amaradio.utils

import android.content.Context
import android.util.Log
import androidx.preference.PreferenceManager
import kotlin.math.roundToInt

object UiScaler {
    private const val TAG = "UiScaler"
    const val PREF_KEY_UI_SCALE = "ui_scale_level"

    const val MIN_SCALE = 0.80f
    const val MAX_SCALE = 1.25f
    const val STEP_SCALE = 0.05f
    const val SLIDER_STEPS = 8 // 80%, 85%, 90%, 95%, 100%, 105%, 110%, 115%, 120%, 125%

    const val SCALE_COMPACT = 0.85f
    const val SCALE_STANDARD = 1.0f
    const val SCALE_LARGE = 1.25f

    fun parseScaleFactor(rawValue: String?): Float {
        return when (rawValue?.trim()?.lowercase()) {
            null, "", "standard" -> SCALE_STANDARD
            "compact" -> SCALE_COMPACT
            "large", "extra_large" -> SCALE_LARGE
            else -> {
                val parsed = rawValue.trim().toFloatOrNull() ?: return SCALE_STANDARD
                val asFactor = if (parsed > 2f) parsed / 100f else parsed
                normalizeScaleFactor(asFactor)
            }
        }
    }

    fun normalizeScaleFactor(value: Float): Float {
        if (!value.isFinite()) return SCALE_STANDARD
        val snapped = (value / STEP_SCALE).roundToInt() * STEP_SCALE
        return snapped.coerceIn(MIN_SCALE, MAX_SCALE)
    }

    fun toPrefValue(scale: Float): String {
        val percent = (normalizeScaleFactor(scale) * 100f).roundToInt()
        return percent.toString()
    }

    fun formatPercent(scale: Float): String {
        val percent = (normalizeScaleFactor(scale) * 100f).roundToInt()
        return "$percent%"
    }

    fun getScaleFactor(context: Context): Float {
        return try {
            val prefs = PreferenceManager.getDefaultSharedPreferences(context)
            parseScaleFactor(prefs.getString(PREF_KEY_UI_SCALE, "standard"))
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to read UI scale preference, using standard scale", t)
            SCALE_STANDARD
        }
    }

    /**
     * Kept as a no-op hook for Activity base context wrapping.
     * Compose scales both dp and sp proportionally via LocalDensity in AMARadioTheme,
     * preserving the user's Android system fontScale without double/triple scaling.
     */
    fun wrapContext(context: Context): Context = context

    fun scaleDimension(context: Context, dimenResId: Int): Int {
        return try {
            val original = context.resources.getDimensionPixelSize(dimenResId)
            (original * getScaleFactor(context)).toInt()
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to scale dimension resId=$dimenResId", t)
            0
        }
    }

    fun scaleValue(context: Context, value: Int): Int {
        return (value * getScaleFactor(context)).toInt()
    }

    fun scaleValue(context: Context, value: Float): Float {
        return value * getScaleFactor(context)
    }

    fun getGridColumnCount(context: Context): Int {
        return try {
            val factor = getScaleFactor(context)
            val displayMetrics = context.resources.displayMetrics
            if (displayMetrics.density <= 0f || factor <= 0f) return 2
            val screenWidthDp = displayMetrics.widthPixels / displayMetrics.density
            val itemWidthDp = 100f * factor
            (screenWidthDp / itemWidthDp).toInt().coerceAtLeast(2)
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to compute grid column count", t)
            2
        }
    }
}
