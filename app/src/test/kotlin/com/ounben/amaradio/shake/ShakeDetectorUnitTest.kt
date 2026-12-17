package com.ounben.amaradio.shake

import com.ounben.amaradio.station.DataRadioStation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ShakeDetectorUnitTest {

    @Before
    fun setUp() {
        ShakeCoordinator.resetForTest()
    }

    @Test
    fun algorithm_linearAcceleration_requiresThreeDirectionReversingPeaksWithinWindow() {
        val algo = ShakeDetectionAlgorithm(
            thresholdMetersPerSecSq = ShakeSensitivity.MEDIUM.thresholdMetersPerSecSq
        )

        // Single bump must not trigger
        assertFalse(algo.onSample(22f, 0f, 0f, isLinearAcceleration = true, timestampMs = 1_000L))
        // Sample too close to first peak (< minPeakGapMs = 90ms) is part of the same bump
        assertFalse(algo.onSample(-22f, 0f, 0f, isLinearAcceleration = true, timestampMs = 1_040L))
        // Second distinct opposing peak still not enough (prevents table-drop false triggers)
        assertFalse(algo.onSample(-22f, 0f, 0f, isLinearAcceleration = true, timestampMs = 1_150L))
        // Third distinct opposing peak within window confirms deliberate back-and-forth shake
        assertTrue(algo.onSample(22f, 0f, 0f, isLinearAcceleration = true, timestampMs = 1_300L))
    }

    @Test
    fun algorithm_ignoresSameDirectionTablePlacementBounces() {
        val algo = ShakeDetectionAlgorithm(
            thresholdMetersPerSecSq = ShakeSensitivity.HIGH.thresholdMetersPerSecSq
        )

        // Repeated +Z spikes (placing phone down quickly + micro-bounces) must never trigger
        assertFalse(algo.onSample(0f, 0f, 22f, isLinearAcceleration = true, timestampMs = 1_000L))
        assertFalse(algo.onSample(0f, 0f, 20f, isLinearAcceleration = true, timestampMs = 1_140L))
        assertFalse(algo.onSample(0f, 0f, 18f, isLinearAcceleration = true, timestampMs = 1_280L))
        assertFalse(algo.onSample(0f, 0f, 19f, isLinearAcceleration = true, timestampMs = 1_420L))

        // Immediately followed by a real horizontal shake -> must still detect cleanly
        assertFalse(algo.onSample(16f, 0f, 0f, isLinearAcceleration = true, timestampMs = 1_560L))
        assertFalse(algo.onSample(-16f, 0f, 0f, isLinearAcceleration = true, timestampMs = 1_700L))
        assertTrue(algo.onSample(16f, 0f, 0f, isLinearAcceleration = true, timestampMs = 1_840L))
    }

    @Test
    fun algorithm_linearAcceleration_ignoresPeaksOutsideWindowAndRespectsCooldown() {
        val algo = ShakeDetectionAlgorithm(
            thresholdMetersPerSecSq = ShakeSensitivity.MEDIUM.thresholdMetersPerSecSq
        )

        // First peak at 1000ms, next peak at 1900ms (> 750ms window) -> resets window, does not trigger
        assertFalse(algo.onSample(22f, 0f, 0f, isLinearAcceleration = true, timestampMs = 1_000L))
        assertFalse(algo.onSample(-22f, 0f, 0f, isLinearAcceleration = true, timestampMs = 1_900L))
        assertFalse(algo.onSample(22f, 0f, 0f, isLinearAcceleration = true, timestampMs = 2_050L))
        // Third opposing peak within window of 1900ms -> triggers at 2200ms
        assertTrue(algo.onSample(-22f, 0f, 0f, isLinearAcceleration = true, timestampMs = 2_200L))

        // Peaks during cooldown (1500ms after 2200ms = until 3700ms) must be ignored
        assertFalse(algo.onSample(25f, 0f, 0f, isLinearAcceleration = true, timestampMs = 2_500L))
        assertFalse(algo.onSample(-25f, 0f, 0f, isLinearAcceleration = true, timestampMs = 2_650L))
        assertFalse(algo.onSample(25f, 0f, 0f, isLinearAcceleration = true, timestampMs = 2_800L))

        // After cooldown expires (>= 3700ms), three opposing peaks trigger again
        assertFalse(algo.onSample(22f, 0f, 0f, isLinearAcceleration = true, timestampMs = 3_800L))
        assertFalse(algo.onSample(-22f, 0f, 0f, isLinearAcceleration = true, timestampMs = 3_950L))
        assertTrue(algo.onSample(22f, 0f, 0f, isLinearAcceleration = true, timestampMs = 4_100L))
    }

    @Test
    fun algorithm_sensitivityThresholds_matchLowMediumHigh() {
        val high = ShakeDetectionAlgorithm(ShakeSensitivity.HIGH.thresholdMetersPerSecSq)
        val medium = ShakeDetectionAlgorithm(ShakeSensitivity.MEDIUM.thresholdMetersPerSecSq)
        val low = ShakeDetectionAlgorithm(ShakeSensitivity.LOW.thresholdMetersPerSecSq)

        // Gentle shake (16.0 m/s²): triggers HIGH only
        assertFalse(high.onSample(16.0f, 0f, 0f, true, 1_000L))
        assertFalse(high.onSample(-16.0f, 0f, 0f, true, 1_150L))
        assertTrue(high.onSample(16.0f, 0f, 0f, true, 1_300L))

        assertFalse(medium.onSample(16.0f, 0f, 0f, true, 1_000L))
        assertFalse(medium.onSample(-16.0f, 0f, 0f, true, 1_150L))
        assertFalse(medium.onSample(16.0f, 0f, 0f, true, 1_300L))

        // Medium shake (22.0 m/s²): triggers MEDIUM, not LOW
        assertFalse(medium.onSample(22.0f, 0f, 0f, true, 2_000L))
        assertFalse(medium.onSample(-22.0f, 0f, 0f, true, 2_150L))
        assertTrue(medium.onSample(22.0f, 0f, 0f, true, 2_300L))

        assertFalse(low.onSample(22.0f, 0f, 0f, true, 2_000L))
        assertFalse(low.onSample(-22.0f, 0f, 0f, true, 2_150L))
        assertFalse(low.onSample(22.0f, 0f, 0f, true, 2_300L))

        // Firm shake (29.0 m/s²): triggers LOW
        assertFalse(low.onSample(29.0f, 0f, 0f, true, 3_000L))
        assertFalse(low.onSample(-29.0f, 0f, 0f, true, 3_150L))
        assertTrue(low.onSample(29.0f, 0f, 0f, true, 3_300L))
    }

    @Test
    fun algorithm_rawAccelerometer_filtersStaticGravityAndDetectsShake() {
        val algo = ShakeDetectionAlgorithm(
            thresholdMetersPerSecSq = ShakeSensitivity.MEDIUM.thresholdMetersPerSecSq
        )

        // Resting phone with 9.81 m/s² gravity on Z axis must never trigger
        for (i in 0..10) {
            assertFalse(algo.onSample(0f, 0f, 9.81f, isLinearAcceleration = false, timestampMs = i * 60L))
        }

        // Deliberate shake on X axis while gravity remains on Z axis
        assertFalse(algo.onSample(28f, 0f, 9.81f, isLinearAcceleration = false, timestampMs = 1_000L))
        assertFalse(algo.onSample(-28f, 0f, 9.81f, isLinearAcceleration = false, timestampMs = 1_150L))
        assertTrue(algo.onSample(28f, 0f, 9.81f, isLinearAcceleration = false, timestampMs = 1_300L))
    }

    @Test
    fun shakeSettings_enumsParseKnownAndFallbackUnknownValues() {
        assertEquals(ShakeActionMode.OFF, ShakeActionMode.fromPrefValue(null))
        assertEquals(ShakeActionMode.OFF, ShakeActionMode.fromPrefValue("invalid"))
        assertEquals(ShakeActionMode.NEXT, ShakeActionMode.fromPrefValue("next"))
        assertEquals(ShakeActionMode.RANDOM, ShakeActionMode.fromPrefValue("random"))
        assertEquals(ShakeActionMode.RECORD, ShakeActionMode.fromPrefValue("record"))
        assertTrue(ShakeConfig(actionMode = ShakeActionMode.RECORD).isEnabled)

        assertEquals(ShakeRandomSource.CURRENT_LIST, ShakeRandomSource.fromPrefValue(null))
        assertEquals(ShakeRandomSource.ALL_STATIONS, ShakeRandomSource.fromPrefValue("all_stations"))

        assertEquals(ShakeSensitivity.MEDIUM, ShakeSensitivity.fromPrefValue(null))
        assertEquals(ShakeSensitivity.LOW, ShakeSensitivity.fromPrefValue("low"))
        assertEquals(ShakeSensitivity.HIGH, ShakeSensitivity.fromPrefValue("high"))
    }

    @Test
    fun shakeHapticStyle_recordingStartAndStopPatternsAreDistinctAndValid() {
        assertEquals(1, ShakeHapticStyle.STANDARD.pulseCount)
        assertEquals(3, ShakeHapticStyle.RECORDING_START.pulseCount)
        assertEquals(2, ShakeHapticStyle.RECORDING_STOP.pulseCount)

        assertTrue(ShakeHapticStyle.RECORDING_START.totalDurationMs > ShakeHapticStyle.RECORDING_STOP.totalDurationMs)
        assertTrue(ShakeHapticStyle.RECORDING_STOP.totalDurationMs > ShakeHapticStyle.STANDARD.totalDurationMs)

        ShakeHapticStyle.entries.forEach { style ->
            assertEquals(style.timings.size, style.amplitudes.size)
            assertTrue(style.timings.size >= 2)
        }
    }

    @Test
    fun pickRandomExcluding_avoidsCurrentStationWhenAlternativesExist() {
        val s1 = DataRadioStation(StationUuid = "u1", Name = "One", StreamUrl = "https://example.com/1")
        val s2 = DataRadioStation(StationUuid = "u2", Name = "Two", StreamUrl = "https://example.com/2")

        assertNull(ShakeSettings.pickRandomExcluding(emptyList(), "u1"))
        assertEquals(s1, ShakeSettings.pickRandomExcluding(listOf(s1), "u1"))

        repeat(20) {
            val picked = ShakeSettings.pickRandomExcluding(listOf(s1, s2), "u1")
            assertNotEquals("u1", picked?.StationUuid)
            assertEquals("u2", picked?.StationUuid)
        }
    }

    @Test
    fun resolveEffectiveListRoute_keepsLastListOnSettingsAndNullRoute() {
        val listRoutes = setOf("stations", "favourites", "history")

        assertEquals(
            "favourites",
            ShakeSettings.resolveEffectiveListRoute("favourites", "stations", listRoutes)
        )
        assertEquals(
            "favourites",
            ShakeSettings.resolveEffectiveListRoute("settings", "favourites", listRoutes)
        )
        assertEquals(
            "history",
            ShakeSettings.resolveEffectiveListRoute("about", "history", listRoutes)
        )
        assertEquals(
            "favourites",
            ShakeSettings.resolveEffectiveListRoute(null, "favourites", listRoutes)
        )
    }

    @Test
    fun coordinator_deduplicatesTriggersAndNotifiesForegroundListeners() {
        val observed = mutableListOf<Boolean>()
        val listener: (Boolean) -> Unit = { observed += it }
        ShakeCoordinator.addForegroundListener(listener)

        ShakeCoordinator.setForegroundActive(true)
        ShakeCoordinator.setForegroundActive(true) // duplicate state should not re-notify
        ShakeCoordinator.setForegroundActive(false)
        ShakeCoordinator.removeForegroundListener(listener)
        ShakeCoordinator.setForegroundActive(true)

        assertEquals(listOf(true, false), observed)

        assertTrue(ShakeCoordinator.tryConsumeTrigger(nowMs = 1_000L, cooldownMs = 1_500L))
        assertFalse(ShakeCoordinator.tryConsumeTrigger(nowMs = 2_000L, cooldownMs = 1_500L))
        assertTrue(ShakeCoordinator.tryConsumeTrigger(nowMs = 2_500L, cooldownMs = 1_500L))
    }

    @Test
    fun algorithm_ignoresNonFiniteSamplesWithoutPoisoningGravityFilter() {
        val algo = ShakeDetectionAlgorithm(
            thresholdMetersPerSecSq = ShakeSensitivity.MEDIUM.thresholdMetersPerSecSq
        )

        // Seed gravity filter normally
        assertFalse(algo.onSample(0f, 0f, 9.81f, isLinearAcceleration = false, timestampMs = 100L))
        // Feed NaN and Infinity — must be ignored cleanly
        assertFalse(algo.onSample(Float.NaN, 0f, 9.81f, isLinearAcceleration = false, timestampMs = 200L))
        assertFalse(algo.onSample(Float.POSITIVE_INFINITY, 0f, 9.81f, isLinearAcceleration = false, timestampMs = 300L))
        assertFalse(algo.onSample(Float.NEGATIVE_INFINITY, Float.NaN, 0f, isLinearAcceleration = true, timestampMs = 400L))

        // Subsequent valid shake must still detect normally
        assertFalse(algo.onSample(28f, 0f, 9.81f, isLinearAcceleration = false, timestampMs = 1_000L))
        assertFalse(algo.onSample(-28f, 0f, 9.81f, isLinearAcceleration = false, timestampMs = 1_150L))
        assertTrue(algo.onSample(28f, 0f, 9.81f, isLinearAcceleration = false, timestampMs = 1_300L))
    }
}
