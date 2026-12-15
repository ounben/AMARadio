package com.ounben.amaradio.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class EqualizerPresetTest {

    private val standardFreqs = listOf(60, 230, 910, 3600, 14000)

    @Test
    fun standardFiveBandMappingMatchesExactDbValues() {
        assertEquals(6, EqualizerPreset.entries.size)

        assertEquals(
            listOf<Short>(0, 0, 0, 0, 0),
            EqualizerPreset.FLAT.toBandLevelsMb(standardFreqs, -1500, 1500)
        )
        assertEquals(
            listOf<Short>(-500, -100, 300, 400, -200),
            EqualizerPreset.VOICE.toBandLevelsMb(standardFreqs, -1500, 1500)
        )
        assertEquals(
            listOf<Short>(500, 200, 0, 0, 0),
            EqualizerPreset.BASS_BOOST.toBandLevelsMb(standardFreqs, -1500, 1500)
        )
        assertEquals(
            listOf<Short>(0, -200, 100, 300, 400),
            EqualizerPreset.CLARITY.toBandLevelsMb(standardFreqs, -1500, 1500)
        )
        assertEquals(
            listOf<Short>(300, -100, -200, 200, 300),
            EqualizerPreset.MUSIC.toBandLevelsMb(standardFreqs, -1500, 1500)
        )
        assertEquals(
            listOf<Short>(500, 100, -100, 200, 400),
            EqualizerPreset.NIGHT.toBandLevelsMb(standardFreqs, -1500, 1500)
        )
    }

    @Test
    fun minorFiveBandFrequencyVariationsApplyDirectValues() {
        val oemFiveBand = listOf(60, 250, 1000, 4000, 16000)
        assertTrue(EqualizerPreset.isStandardFiveBandLayout(oemFiveBand))
        assertEquals(
            listOf<Short>(500, 100, -100, 200, 400),
            EqualizerPreset.NIGHT.toBandLevelsMb(oemFiveBand, -1500, 1500)
        )
    }

    @Test
    fun bandLevelsClampToNarrowDeviceRange() {
        val clampedVoice = EqualizerPreset.VOICE.toBandLevelsMb(standardFreqs, -300, 300)
        assertEquals(listOf<Short>(-300, -100, 300, 300, -200), clampedVoice)

        val clampedBass = EqualizerPreset.BASS_BOOST.toBandLevelsMb(standardFreqs, -200, 400)
        assertEquals(listOf<Short>(400, 200, 0, 0, 0), clampedBass)
    }

    @Test
    fun tenBandLayoutInterpolatesSmoothlyInLogFrequencySpace() {
        val tenBands = listOf(31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000)
        assertFalse(EqualizerPreset.isStandardFiveBandLayout(tenBands))

        val voiceLevels = EqualizerPreset.VOICE.toBandLevelsMb(tenBands, -1500, 1500)
        assertEquals(10, voiceLevels.size)
        // Outer anchors clamp to first (-500 mB) and last (-200 mB) gains
        assertEquals((-500).toShort(), voiceLevels.first())
        assertEquals((-200).toShort(), voiceLevels.last())
        // Midrange vocal presence (1 kHz .. 4 kHz) is boosted
        assertTrue(voiceLevels[5] >= 300)
        assertTrue(voiceLevels[6] >= 300)
        assertTrue(voiceLevels[7] >= 300)
        // Low bass (<= 125 Hz) is cut
        assertTrue(voiceLevels[1] <= -400)
        assertTrue(voiceLevels[2] < 0)

        val flatLevels = EqualizerPreset.FLAT.toBandLevelsMb(tenBands, -1500, 1500)
        assertEquals(List(10) { 0.toShort() }, flatLevels)
    }

    @Test
    fun threeBandLayoutMapsProportionally() {
        val threeBands = listOf(60, 1000, 14000)
        val bassBoost = EqualizerPreset.BASS_BOOST.toBandLevelsMb(threeBands, -1500, 1500)
        assertEquals(listOf<Short>(500, 0, 0), bassBoost)

        val clarity = EqualizerPreset.CLARITY.toBandLevelsMb(threeBands, -1500, 1500)
        assertEquals(listOf<Short>(0, 100, 400), clarity)
    }

    @Test
    fun keyParsingUsesLocaleRootSafelyUnderTurkishLocale() {
        val previous = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("tr-TR"))
            assertEquals(EqualizerPreset.FLAT, EqualizerPreset.fromKey("FLAT"))
            assertEquals(EqualizerPreset.VOICE, EqualizerPreset.fromKey("VOICE"))
            assertEquals(EqualizerPreset.BASS_BOOST, EqualizerPreset.fromKey("  BASS_BOOST "))
            assertEquals(EqualizerPreset.CLARITY, EqualizerPreset.fromKey("CLARITY"))
            assertEquals(EqualizerPreset.MUSIC, EqualizerPreset.fromKey("MUSIC"))
            assertEquals(EqualizerPreset.NIGHT, EqualizerPreset.fromKey("NIGHT"))
            assertNull(EqualizerPreset.fromKey(""))
            assertNull(EqualizerPreset.fromKey("   "))
            assertNull(EqualizerPreset.fromKey("unknown"))
            assertNull(EqualizerPreset.fromKey(null))
        } finally {
            Locale.setDefault(previous)
        }
    }

    @Test
    fun fromIndexAndMatchBandsDetectManualModification() {
        assertEquals(EqualizerPreset.FLAT, EqualizerPreset.fromIndex(0))
        assertEquals(EqualizerPreset.NIGHT, EqualizerPreset.fromIndex(5))
        assertNull(EqualizerPreset.fromIndex(-1))
        assertNull(EqualizerPreset.fromIndex(6))

        val musicBands = EqualizerPreset.MUSIC.toBandLevelsMb(standardFreqs, -1500, 1500)
        assertEquals(
            EqualizerPreset.MUSIC,
            EqualizerPreset.matchBands(musicBands, standardFreqs, -1500, 1500)
        )

        // Modifying a single band by 1 dB should deselect the preset (Custom)
        val tweaked = musicBands.toMutableList().apply { this[0] = (this[0] + 100).toShort() }
        assertNull(EqualizerPreset.matchBands(tweaked, standardFreqs, -1500, 1500))
    }

    @Test
    fun emptyBandListReturnsEmptyResultSafely() {
        assertEquals(emptyList<Short>(), EqualizerPreset.VOICE.toBandLevelsMb(emptyList(), -1500, 1500))
        assertFalse(EqualizerPreset.VOICE.matchesBands(emptyList(), emptyList(), -1500, 1500))
    }
}
