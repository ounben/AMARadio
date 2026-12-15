package com.ounben.amaradio.audio

import android.media.audiofx.AudioEffect
import com.ounben.amaradio.database.user.StationAudioEntity
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DynamicRangeCompressorTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun prefParsingHandlesAllModesAndFallbacks() {
        assertEquals(DynamicRangeCompressionMode.OFF, DynamicRangeCompressionMode.fromPrefValue(null))
        assertEquals(DynamicRangeCompressionMode.OFF, DynamicRangeCompressionMode.fromPrefValue(""))
        assertEquals(DynamicRangeCompressionMode.OFF, DynamicRangeCompressionMode.fromPrefValue("unknown"))
        assertEquals(DynamicRangeCompressionMode.OFF, DynamicRangeCompressionMode.fromPrefValue("off"))
        assertEquals(DynamicRangeCompressionMode.GENTLE, DynamicRangeCompressionMode.fromPrefValue("gentle"))
        assertEquals(DynamicRangeCompressionMode.GENTLE, DynamicRangeCompressionMode.fromPrefValue(" GENTLE "))
        assertEquals(DynamicRangeCompressionMode.NIGHT, DynamicRangeCompressionMode.fromPrefValue("night"))
        assertEquals(DynamicRangeCompressionMode.NIGHT, DynamicRangeCompressionMode.fromPrefValue("NIGHT"))
    }

    @Test
    fun overrideParsingReturnsNullForGlobalFallback() {
        assertNull(DynamicRangeCompressionMode.fromOverrideOrNull(null))
        assertNull(DynamicRangeCompressionMode.fromOverrideOrNull(""))
        assertNull(DynamicRangeCompressionMode.fromOverrideOrNull("   "))
        assertNull(DynamicRangeCompressionMode.fromOverrideOrNull("invalid"))
        assertEquals(DynamicRangeCompressionMode.OFF, DynamicRangeCompressionMode.fromOverrideOrNull("off"))
        assertEquals(DynamicRangeCompressionMode.GENTLE, DynamicRangeCompressionMode.fromOverrideOrNull("gentle"))
        assertEquals(DynamicRangeCompressionMode.NIGHT, DynamicRangeCompressionMode.fromOverrideOrNull("night"))
    }

    @Test
    fun presetsHaveExpectedAcousticParameters() {
        assertNull(DynamicRangeCompressionMode.OFF.preset)

        val gentle = DynamicRangeCompressionMode.GENTLE.preset
        val night = DynamicRangeCompressionMode.NIGHT.preset
        assertNotNull(gentle)
        assertNotNull(night)
        requireNotNull(gentle)
        requireNotNull(night)

        // Gentle / Balanced targets
        assertEquals(-18.0f, gentle.mbcThresholdDb, 0.01f)
        assertEquals(3.0f, gentle.mbcRatio, 0.01f)
        assertEquals(10.0f, gentle.mbcAttackMs, 0.01f)
        assertEquals(120.0f, gentle.mbcReleaseMs, 0.01f)
        assertEquals(-2.0f, gentle.limiterThresholdDb, 0.01f)

        // Night Mode / Strong targets
        assertEquals(-24.0f, night.mbcThresholdDb, 0.01f)
        assertTrue("Night ratio should be 6:1..8:1", night.mbcRatio in 6.0f..8.0f)
        assertEquals(5.0f, night.mbcAttackMs, 0.01f)
        assertEquals(150.0f, night.mbcReleaseMs, 0.01f)
        assertEquals(-3.0f, night.limiterThresholdDb, 0.01f)
        assertTrue("Night mode should include positive make-up gain", night.mbcPostGainDb > gentle.mbcPostGainDb)

        // Night mode is strictly stronger than Gentle mode
        assertTrue(night.mbcThresholdDb < gentle.mbcThresholdDb)
        assertTrue(night.mbcRatio > gentle.mbcRatio)
        assertTrue(night.mbcAttackMs <= gentle.mbcAttackMs)
        assertTrue(night.limiterThresholdDb < gentle.limiterThresholdDb)
        assertTrue(gentle.limiterRatio >= 10.0f)
        assertTrue(night.limiterRatio >= 10.0f)
    }

    @Test
    fun entityRetentionOnlyDeletesWhenGainEqAndDrcAreAllEmpty() {
        val empty = StationAudioEntity(stationUuid = "s1")
        assertTrue(StationAudioManager.isEntityEmpty(empty))

        val onlyDrcOverride = empty.copy(drcMode = DynamicRangeCompressionMode.NIGHT.prefValue)
        assertFalse(StationAudioManager.isEntityEmpty(onlyDrcOverride))

        val onlyDrcOffOverride = empty.copy(drcMode = DynamicRangeCompressionMode.OFF.prefValue)
        assertFalse(
            "Explicit per-station OFF override must be retained to override global Night Mode",
            StationAudioManager.isEntityEmpty(onlyDrcOffOverride)
        )

        val onlyGain = empty.copy(manualGainDb = 2.5f)
        assertFalse(StationAudioManager.isEntityEmpty(onlyGain))

        val onlyLearnedGain = empty.copy(learnedGainDb = -3.0f)
        assertFalse(StationAudioManager.isEntityEmpty(onlyLearnedGain))

        val onlyEq = empty.copy(eqEnabled = true, eqPresetIndex = 1, eqBands = "0,100,200,100,0")
        assertFalse(StationAudioManager.isEntityEmpty(onlyEq))

        val clearedOverride = onlyDrcOverride.copy(drcMode = null)
        assertTrue(StationAudioManager.isEntityEmpty(clearedOverride))
    }

    @Test
    fun legacyStationAudioBackupWithoutDrcModeDeserializesCleanly() {
        val legacyJson = """{"stationUuid":"abc-123","manualGainDb":3.0,"learnedGainDb":-2.5,"eqEnabled":true,"eqPresetIndex":-1,"eqBands":"100,0,0,0,100","updatedAt":1700000000000}"""
        val decoded = json.decodeFromString<StationAudioEntity>(legacyJson)
        assertEquals("abc-123", decoded.stationUuid)
        assertEquals(3.0f, decoded.manualGainDb, 0.001f)
        assertEquals(-2.5f, decoded.learnedGainDb ?: 0f, 0.001f)
        assertEquals(true, decoded.eqEnabled)
        assertNull(decoded.drcMode)
    }

    @Test
    fun stationAudioEntityRoundTripsDrcModeInBackupJson() {
        val entity = StationAudioEntity(
            stationUuid = "abc-456",
            manualGainDb = -1.5f,
            drcMode = DynamicRangeCompressionMode.NIGHT.prefValue,
            updatedAt = 1700000001000L
        )
        val encoded = json.encodeToString(StationAudioEntity.serializer(), entity)
        val decoded = json.decodeFromString<StationAudioEntity>(encoded)
        assertEquals(entity, decoded)
        assertEquals(DynamicRangeCompressionMode.NIGHT, DynamicRangeCompressionMode.fromOverrideOrNull(decoded.drcMode))
    }

    @Test
    fun audioEffectStatusHelpersClassifyFatalAndTransientStatuses() {
        assertEquals("SUCCESS", DynamicRangeCompressorManager.audioEffectStatusName(AudioEffect.SUCCESS))
        assertEquals("ERROR_NO_INIT", DynamicRangeCompressorManager.audioEffectStatusName(AudioEffect.ERROR_NO_INIT))
        assertEquals("ERROR_BAD_VALUE", DynamicRangeCompressorManager.audioEffectStatusName(AudioEffect.ERROR_BAD_VALUE))
        assertEquals("ERROR_INVALID_OPERATION", DynamicRangeCompressorManager.audioEffectStatusName(AudioEffect.ERROR_INVALID_OPERATION))
        assertEquals("ERROR_NO_MEMORY", DynamicRangeCompressorManager.audioEffectStatusName(AudioEffect.ERROR_NO_MEMORY))
        assertEquals("ERROR_DEAD_OBJECT", DynamicRangeCompressorManager.audioEffectStatusName(AudioEffect.ERROR_DEAD_OBJECT))
        assertEquals("UNKNOWN(-999)", DynamicRangeCompressorManager.audioEffectStatusName(-999))

        assertTrue(DynamicRangeCompressorManager.isFatalAudioEffectStatus(AudioEffect.ERROR_NO_INIT))
        assertTrue(DynamicRangeCompressorManager.isFatalAudioEffectStatus(AudioEffect.ERROR_BAD_VALUE))
        assertTrue(DynamicRangeCompressorManager.isFatalAudioEffectStatus(AudioEffect.ERROR_INVALID_OPERATION))
        assertTrue(DynamicRangeCompressorManager.isFatalAudioEffectStatus(AudioEffect.ERROR_NO_MEMORY))
        assertFalse(DynamicRangeCompressorManager.isFatalAudioEffectStatus(AudioEffect.SUCCESS))
        assertFalse(DynamicRangeCompressorManager.isFatalAudioEffectStatus(AudioEffect.ERROR_DEAD_OBJECT))
        assertFalse(DynamicRangeCompressorManager.isFatalAudioEffectStatus(AudioEffect.ALREADY_EXISTS))
    }
}
