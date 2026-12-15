package com.ounben.amaradio.audio

import java.util.Locale
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.roundToInt

/**
 * Built-in international equalizer presets defined in decibels (dB) for a standard
 * 5-band layout (~60 Hz, 230 Hz, 910 Hz, 3.6 kHz, 14 kHz).
 *
 * When a device exposes a different band count or significantly shifted center frequencies,
 * the curve is proportionally interpolated in log-frequency space and clamped to the device's
 * supported millibel range.
 */
enum class EqualizerPreset(
    val key: String,
    val gainsDb: List<Int>
) {
    FLAT("flat", listOf(0, 0, 0, 0, 0)),
    VOICE("voice", listOf(-5, -1, 3, 4, -2)),
    BASS_BOOST("bass_boost", listOf(5, 2, 0, 0, 0)),
    CLARITY("clarity", listOf(0, -2, 1, 3, 4)),
    MUSIC("music", listOf(3, -1, -2, 2, 3)),
    NIGHT("night", listOf(5, 1, -1, 2, 4));

    /**
     * Maps this preset's dB curve onto the device's equalizer bands in millibels (1 dB = 100 mB),
     * clamped to `[minMb, maxMb]`.
     */
    fun toBandLevelsMb(
        centerFreqsHz: List<Int>,
        minMb: Short,
        maxMb: Short
    ): List<Short> {
        if (centerFreqsHz.isEmpty()) return emptyList()
        val safeMin = minOf(minMb, maxMb).toInt()
        val safeMax = maxOf(minMb, maxMb).toInt()

        if (isStandardFiveBandLayout(centerFreqsHz)) {
            return gainsDb.map { db ->
                (db * MB_PER_DB).coerceIn(safeMin, safeMax).toShort()
            }
        }

        return centerFreqsHz.map { freqHz ->
            val interpolatedDb = interpolateGainDb(freqHz)
            // Snap interpolated gains to 1 dB (100 mB) steps so sliders and audio engine stay aligned
            val snappedMb = interpolatedDb.roundToInt() * MB_PER_DB
            snappedMb.coerceIn(safeMin, safeMax).toShort()
        }
    }

    /**
     * Returns true when [bandsMb] (after clamping to `[minMb, maxMb]`) matches this preset's
     * mapped curve for [centerFreqsHz].
     */
    fun matchesBands(
        bandsMb: List<Short>,
        centerFreqsHz: List<Int>,
        minMb: Short,
        maxMb: Short
    ): Boolean {
        if (bandsMb.size != centerFreqsHz.size || bandsMb.isEmpty()) return false
        val safeMin = minOf(minMb, maxMb)
        val safeMax = maxOf(minMb, maxMb)
        val expected = toBandLevelsMb(centerFreqsHz, safeMin, safeMax)
        return bandsMb.indices.all { idx ->
            bandsMb[idx].coerceIn(safeMin, safeMax) == expected[idx]
        }
    }

    private fun interpolateGainDb(freqHz: Int): Double {
        val clampedFreq = freqHz.coerceAtLeast(1).toDouble()
        val firstFreq = REFERENCE_CENTER_FREQS_HZ.first().toDouble()
        val lastFreq = REFERENCE_CENTER_FREQS_HZ.last().toDouble()

        if (clampedFreq <= firstFreq) return gainsDb.first().toDouble()
        if (clampedFreq >= lastFreq) return gainsDb.last().toDouble()

        val logFreq = ln(clampedFreq)
        for (i in 0 until REFERENCE_CENTER_FREQS_HZ.lastIndex) {
            val f0 = REFERENCE_CENTER_FREQS_HZ[i].toDouble()
            val f1 = REFERENCE_CENTER_FREQS_HZ[i + 1].toDouble()
            if (clampedFreq in f0..f1) {
                val logF0 = ln(f0)
                val logF1 = ln(f1)
                val t = if (logF1 > logF0) (logFreq - logF0) / (logF1 - logF0) else 0.0
                val g0 = gainsDb[i].toDouble()
                val g1 = gainsDb[i + 1].toDouble()
                return g0 + t * (g1 - g0)
            }
        }
        return gainsDb.last().toDouble()
    }

    companion object {
        const val MB_PER_DB = 100
        val REFERENCE_CENTER_FREQS_HZ: List<Int> = listOf(60, 230, 910, 3600, 14000)

        // Allow minor OEM deviations (e.g., 3.6 kHz vs 4.0 kHz or 230 Hz vs 250 Hz) to still apply
        // exact 5-band dB values directly; larger shifts fall back to log-frequency interpolation.
        private val STANDARD_BAND_LOG_TOLERANCE = ln(1.25)

        fun fromKey(raw: String?): EqualizerPreset? {
            val normalized = raw?.trim()?.lowercase(Locale.ROOT) ?: return null
            if (normalized.isEmpty()) return null
            return entries.firstOrNull { it.key == normalized }
        }

        fun fromIndex(index: Int): EqualizerPreset? = entries.getOrNull(index)

        fun isStandardFiveBandLayout(centerFreqsHz: List<Int>): Boolean {
            if (centerFreqsHz.size != REFERENCE_CENTER_FREQS_HZ.size) return false
            return centerFreqsHz.indices.all { idx ->
                val actual = centerFreqsHz[idx]
                if (actual <= 0) return false
                val ref = REFERENCE_CENTER_FREQS_HZ[idx]
                abs(ln(actual.toDouble() / ref.toDouble())) <= STANDARD_BAND_LOG_TOLERANCE
            }
        }

        fun matchBands(
            bandsMb: List<Short>,
            centerFreqsHz: List<Int>,
            minMb: Short,
            maxMb: Short
        ): EqualizerPreset? {
            return entries.firstOrNull { it.matchesBands(bandsMb, centerFreqsHz, minMb, maxMb) }
        }
    }
}
