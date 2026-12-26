package com.ounben.amaradio.audio

import android.content.Context
import android.content.SharedPreferences
import android.media.audiofx.Equalizer
import android.util.Log
import androidx.core.content.edit
import androidx.preference.PreferenceManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class EqualizerBandInfo(
    val index: Int,
    val centerFreqHz: Int,
    val levelMb: Short,
    val minMb: Short,
    val maxMb: Short
)

data class EqualizerUiState(
    val enabled: Boolean = false,
    val activePreset: EqualizerPreset? = null,
    val presetIndex: Int = -1, // -1 = Custom
    val presetNames: List<String> = emptyList(),
    val bands: List<EqualizerBandInfo> = emptyList(),
    val isAttachedToSession: Boolean = false,
    val isSupported: Boolean = true,
    val editingStationUuid: String? = null
)

/**
 * Built-in crash-safe 5-band Equalizer (via [android.media.audiofx.Equalizer]) supporting both:
 * - Global equalizer settings (persisted in SharedPreferences)
 * - Optional per-station equalizer overrides (persisted in Room via [StationAudioManager])
 *
 * Whenever a station has a custom EQ profile enabled, it overrides the global EQ while that
 * station is playing. Switching to a station without an override seamlessly restores the global EQ.
 * When neither global nor station EQ is enabled, the native [Equalizer] is released.
 */
class InAppEqualizerManager(
    context: Context,
    private val stationAudioManager: StationAudioManager
) {

    companion object {
        private const val TAG = "InAppEqualizerManager"
        const val PREF_EQ_ENABLED = "in_app_eq_enabled"
        const val PREF_EQ_PRESET = "in_app_eq_preset"
        const val PREF_EQ_PRESET_KEY = "in_app_eq_preset_key"
        const val PREF_EQ_BANDS = "in_app_eq_bands"

        private val DEFAULT_CENTER_FREQS_HZ = EqualizerPreset.REFERENCE_CENTER_FREQS_HZ
        private const val DEFAULT_MIN_MB: Short = -1500
        private const val DEFAULT_MAX_MB: Short = 1500
        private const val MAX_SUPPORTED_BANDS = 64

        fun formatFrequency(freqHz: Int): String {
            return if (freqHz >= 1000) {
                val khz = freqHz / 1000.0
                if (freqHz % 1000 == 0) "${freqHz / 1000}k"
                else String.format(java.util.Locale.US, "%.1fk", khz)
            } else {
                "$freqHz"
            }
        }
    }

    private val appContext = context.applicationContext ?: context
    private val sharedPref: SharedPreferences? = try {
        PreferenceManager.getDefaultSharedPreferences(appContext)
    } catch (t: Throwable) {
        Log.e(TAG, "Failed to obtain default SharedPreferences", t)
        null
    }
    private val lock = Any()

    private var equalizer: Equalizer? = null
    private var attachedSessionId: Int = 0
    private var playbackSessionActive: Boolean = false
    private var appliedEnabled: Boolean? = null
    private var appliedBands: List<Short>? = null
    private var activeStationUuid: String? = null
    private var editingStationUuid: String? = null
    private var dialogOpen: Boolean = false
    private var hardwareSupported: Boolean = true

    // Cached device hardware capabilities (populated once an Equalizer attaches to any session)
    private var cachedCenterFreqsHz: List<Int> = DEFAULT_CENTER_FREQS_HZ
    private var cachedMinMb: Short = DEFAULT_MIN_MB
    private var cachedMaxMb: Short = DEFAULT_MAX_MB

    private val _uiState = MutableStateFlow(buildUiStateLocked(null))
    val uiState: StateFlow<EqualizerUiState> = _uiState.asStateFlow()

    val isGlobalEnabled: Boolean
        get() = try {
            sharedPref?.getBoolean(PREF_EQ_ENABLED, false) ?: false
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to read global EQ enabled preference", t)
            false
        }

    /**
     * Re-reads global equalizer preferences (e.g. after a backup restore), syncs any attached
     * audio session hardware, and refreshes the UI state immediately.
     */
    fun reloadFromPreferences() {
        synchronized(lock) {
            try {
                if (attachedSessionId > 0) {
                    if (isEffectiveEqEnabledLocked() || dialogOpen) {
                        ensureHardwareAttachedLocked(attachedSessionId)
                        applyEffectiveProfileLocked()
                    } else {
                        releaseHardwareLocked()
                    }
                }
                refreshUiStateLocked()
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to reload equalizer state from preferences", t)
            }
        }
    }

    fun getPresetDisplayName(presetIndex: Int): String? {
        return EqualizerPreset.fromIndex(presetIndex)?.key
    }

    /**
     * Called by PlayerService when playback enters Playing with a valid audioSessionId.
     */
    fun onPlaybackSessionActive(audioSessionId: Int, stationUuid: String?) {
        synchronized(lock) {
            try {
                if (!stationUuid.isNullOrBlank()) {
                    activeStationUuid = stationUuid
                }
                if (audioSessionId <= 0) return

                playbackSessionActive = true
                val needsHardware = isEffectiveEqEnabledLocked() || dialogOpen
                if (needsHardware) {
                    ensureHardwareAttachedLocked(audioSessionId)
                    applyEffectiveProfileLocked()
                } else if (attachedSessionId != 0) {
                    releaseHardwareLocked()
                }
                refreshUiStateLocked()
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to handle active playback session $audioSessionId", t)
            }
        }
    }

    /**
     * Called on station transitions (including when ExoPlayer reuses the same audioSessionId).
     */
    fun onStationChanged(stationUuid: String?, audioSessionId: Int) {
        synchronized(lock) {
            try {
                activeStationUuid = stationUuid
                val sessionId = if (audioSessionId > 0) audioSessionId else attachedSessionId
                if (sessionId > 0) {
                    val needsHardware = isEffectiveEqEnabledLocked() || dialogOpen
                    if (needsHardware) {
                        ensureHardwareAttachedLocked(sessionId)
                        applyEffectiveProfileLocked()
                    } else if (attachedSessionId != 0) {
                        releaseHardwareLocked()
                    }
                }
                refreshUiStateLocked()
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to update equalizer on station change", t)
            }
        }
    }

    /**
     * Called when playback pauses/stops or PlayerService is destroyed.
     */
    fun releaseSession() {
        synchronized(lock) {
            try {
                playbackSessionActive = false
                releaseHardwareLocked()
                refreshUiStateLocked()
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to release equalizer session", t)
            }
        }
    }

    /**
     * Opens the Equalizer UI for either global settings ([stationUuid] == null)
     * or a specific station's override ([stationUuid] != null).
     */
    fun onDialogOpened(audioSessionId: Int, stationUuid: String? = null) {
        synchronized(lock) {
            try {
                dialogOpen = true
                editingStationUuid = stationUuid
                if (audioSessionId > 0) {
                    ensureHardwareAttachedLocked(audioSessionId)
                    applyEffectiveProfileLocked()
                }
                refreshUiStateLocked()
            } catch (t: Throwable) {
                Log.e(TAG, "Failed while opening equalizer dialog", t)
            }
        }
    }

    /**
     * Closes the Equalizer UI and releases native resources if playback is not active or
     * neither global nor active station EQ is enabled.
     */
    fun onDialogClosed() {
        synchronized(lock) {
            try {
                dialogOpen = false
                editingStationUuid = null
                if (!playbackSessionActive || !isEffectiveEqEnabledLocked()) {
                    releaseHardwareLocked()
                }
                refreshUiStateLocked()
            } catch (t: Throwable) {
                Log.e(TAG, "Failed while closing equalizer dialog", t)
            }
        }
    }

    fun setEnabled(enabled: Boolean, audioSessionId: Int, stationUuid: String? = null) {
        synchronized(lock) {
            try {
                if (stationUuid == null) {
                    try {
                        sharedPref?.edit { putBoolean(PREF_EQ_ENABLED, enabled) }
                    } catch (t: Throwable) {
                        Log.e(TAG, "Failed to persist global EQ enabled state", t)
                    }
                } else {
                    if (enabled) {
                        val existing = stationAudioManager.getStationEqProfile(stationUuid)
                        val initialProfile = existing ?: run {
                            val globalBands = loadGlobalBandLevelsLocked()
                            val globalPreset = resolveGlobalPresetLocked(globalBands)
                            val resolvedBands = resolveBandsForCurrentLayoutLocked(globalPreset, globalBands)
                            StationEqProfile(
                                presetIndex = globalPreset?.ordinal ?: -1,
                                bands = resolvedBands
                            )
                        }
                        stationAudioManager.setStationEqProfile(stationUuid, initialProfile)
                    } else {
                        stationAudioManager.setStationEqProfile(stationUuid, null)
                    }
                }

                syncHardwareAfterEditLocked(audioSessionId)
                refreshUiStateLocked()
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to update equalizer enabled state", t)
            }
        }
    }

    fun setBandLevel(bandIndex: Int, levelMb: Short, audioSessionId: Int, stationUuid: String? = null) {
        synchronized(lock) {
            try {
                val bandCount = cachedCenterFreqsHz.size
                if (bandIndex !in 0 until bandCount) return
                val clamped = coerceBandLevelLocked(levelMb)

                val currentLevels = loadResolvedTargetBandLevelsLocked(stationUuid).toMutableList()
                while (currentLevels.size < bandCount) currentLevels.add(0)
                currentLevels[bandIndex] = clamped

                // Manual slider adjustment deselects any active preset without resetting the sliders
                saveTargetProfileLocked(stationUuid, preset = null, bands = currentLevels)
                syncHardwareAfterEditLocked(audioSessionId)
                refreshUiStateLocked()
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to set band $bandIndex level to $levelMb", t)
            }
        }
    }

    fun selectPreset(preset: EqualizerPreset, audioSessionId: Int, stationUuid: String? = null) {
        synchronized(lock) {
            try {
                if (audioSessionId > 0) {
                    ensureHardwareAttachedLocked(audioSessionId)
                }
                val minMb = currentMinMbLocked()
                val maxMb = currentMaxMbLocked()
                val mappedLevels = preset.toBandLevelsMb(cachedCenterFreqsHz, minMb, maxMb)

                saveTargetProfileLocked(stationUuid, preset = preset, bands = mappedLevels)
                syncHardwareAfterEditLocked(audioSessionId)
                refreshUiStateLocked()
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to select equalizer preset ${preset.key}", t)
            }
        }
    }

    fun selectPreset(presetIndex: Int, audioSessionId: Int, stationUuid: String? = null) {
        val preset = EqualizerPreset.fromIndex(presetIndex) ?: return
        selectPreset(preset, audioSessionId, stationUuid)
    }

    fun reset(audioSessionId: Int, stationUuid: String? = null) {
        synchronized(lock) {
            try {
                val minMb = currentMinMbLocked()
                val maxMb = currentMaxMbLocked()
                val flatBands = EqualizerPreset.FLAT.toBandLevelsMb(cachedCenterFreqsHz, minMb, maxMb)
                saveTargetProfileLocked(stationUuid, preset = EqualizerPreset.FLAT, bands = flatBands)
                syncHardwareAfterEditLocked(audioSessionId)
                refreshUiStateLocked()
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to reset equalizer profile", t)
            }
        }
    }

    private fun readGlobalPresetSafe(): Int {
        return try {
            sharedPref?.getInt(PREF_EQ_PRESET, -1) ?: -1
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to read global EQ preset preference", t)
            -1
        }
    }

    private fun readGlobalPresetKeySafe(): String? {
        return try {
            sharedPref?.getString(PREF_EQ_PRESET_KEY, null)
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to read global EQ preset key preference", t)
            null
        }
    }

    private fun currentMinMbLocked(): Short =
        if (cachedMinMb < cachedMaxMb) cachedMinMb else DEFAULT_MIN_MB

    private fun currentMaxMbLocked(): Short =
        if (cachedMinMb < cachedMaxMb) cachedMaxMb else DEFAULT_MAX_MB

    private fun coerceBandLevelLocked(levelMb: Short): Short {
        val min = if (cachedMinMb < cachedMaxMb) cachedMinMb else DEFAULT_MIN_MB
        val max = if (cachedMinMb < cachedMaxMb) cachedMaxMb else DEFAULT_MAX_MB
        return levelMb.coerceIn(min, max)
    }

    private fun isEffectiveEqEnabledLocked(): Boolean {
        val stationOverride = stationAudioManager.getStationEqProfile(activeStationUuid)
        return stationOverride != null || isGlobalEnabled
    }

    private fun syncHardwareAfterEditLocked(audioSessionId: Int) {
        val sessionId = if (audioSessionId > 0) audioSessionId else attachedSessionId
        if (sessionId <= 0) return

        val needsHardware = isEffectiveEqEnabledLocked() || dialogOpen
        if (needsHardware) {
            ensureHardwareAttachedLocked(sessionId)
            applyEffectiveProfileLocked()
        } else {
            releaseHardwareLocked()
        }
    }

    private fun ensureHardwareAttachedLocked(audioSessionId: Int): Equalizer? {
        if (audioSessionId <= 0) return null
        if (equalizer != null && attachedSessionId == audioSessionId) {
            return equalizer
        }

        releaseHardwareLocked()

        return try {
            val eq = Equalizer(0, audioSessionId)
            equalizer = eq
            attachedSessionId = audioSessionId
            hardwareSupported = true
            captureHardwareMetadataLocked(eq)
            eq
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to initialize Android Equalizer for session $audioSessionId", t)
            equalizer = null
            attachedSessionId = 0
            hardwareSupported = false
            null
        }
    }

    private fun captureHardwareMetadataLocked(eq: Equalizer) {
        try {
            val bandCount = eq.numberOfBands.toInt()
            if (bandCount !in 1..MAX_SUPPORTED_BANDS) {
                Log.w(TAG, "Ignoring unsupported hardware EQ band count: $bandCount")
                return
            }
            val range = eq.bandLevelRange
            val rawMin = range?.getOrNull(0) ?: DEFAULT_MIN_MB
            val rawMax = range?.getOrNull(1) ?: DEFAULT_MAX_MB
            val validMin: Short
            val validMax: Short
            if (rawMin < rawMax) {
                validMin = rawMin
                validMax = rawMax
            } else {
                Log.w(TAG, "Invalid hardware EQ band level range [$rawMin, $rawMax], using defaults")
                validMin = DEFAULT_MIN_MB
                validMax = DEFAULT_MAX_MB
            }

            val freqs = (0 until bandCount).map { idx ->
                (eq.getCenterFreq(idx.toShort()) / 1000).coerceAtLeast(1)
            }

            cachedMinMb = validMin
            cachedMaxMb = validMax
            cachedCenterFreqsHz = freqs
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to read hardware EQ metadata", t)
        }
    }

    private fun applyEffectiveProfileLocked() {
        val eq = equalizer ?: return
        try {
            val stationOverride = stationAudioManager.getStationEqProfile(activeStationUuid)
            val effectiveEnabled = stationOverride != null || isGlobalEnabled
            if (!effectiveEnabled) {
                if (appliedEnabled == false) return
                eq.enabled = false
                appliedEnabled = false
                appliedBands = null
                return
            }

            val savedBands = stationOverride?.bands ?: loadGlobalBandLevelsLocked()
            val activePreset = if (stationOverride != null) {
                resolveStationPresetLocked(stationOverride)
            } else {
                resolveGlobalPresetLocked(savedBands)
            }
            val effectiveBands = resolveBandsForCurrentLayoutLocked(activePreset, savedBands)

            val bandCount = eq.numberOfBands.toInt().coerceAtLeast(0)
            val coercedBands = List(bandCount) { i ->
                coerceBandLevelLocked(effectiveBands.getOrElse(i) { 0.toShort() })
            }
            if (appliedEnabled == true && appliedBands == coercedBands) {
                return
            }
            for (i in 0 until bandCount) {
                eq.setBandLevel(i.toShort(), coercedBands[i])
            }
            eq.enabled = true
            appliedEnabled = true
            appliedBands = coercedBands
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to apply effective EQ profile", t)
        }
    }

    private fun resolveGlobalPresetLocked(savedBands: List<Short>): EqualizerPreset? {
        val rawKey = readGlobalPresetKeySafe()
        if (rawKey != null) {
            val keyedPreset = EqualizerPreset.fromKey(rawKey) ?: return null
            return validatePresetAgainstBandsLocked(keyedPreset, savedBands)
        }

        val legacyIndex = readGlobalPresetSafe()
        if (legacyIndex >= 0) {
            val indexedPreset = EqualizerPreset.fromIndex(legacyIndex)
            return if (indexedPreset != null) {
                validatePresetAgainstBandsLocked(indexedPreset, savedBands)
            } else {
                null
            }
        }

        // Untouched initial global state (no saved bands and no explicit custom key) starts Flat
        return if (savedBands.isEmpty()) EqualizerPreset.FLAT else null
    }

    private fun resolveStationPresetLocked(profile: StationEqProfile): EqualizerPreset? {
        val indexedPreset = EqualizerPreset.fromIndex(profile.presetIndex)
        if (indexedPreset != null) {
            return validatePresetAgainstBandsLocked(indexedPreset, profile.bands)
        }
        return if (profile.bands.isEmpty()) EqualizerPreset.FLAT else null
    }

    private fun validatePresetAgainstBandsLocked(
        candidate: EqualizerPreset,
        savedBands: List<Short>
    ): EqualizerPreset? {
        if (savedBands.isEmpty()) return candidate
        val minMb = currentMinMbLocked()
        val maxMb = currentMaxMbLocked()
        if (savedBands.size == cachedCenterFreqsHz.size) {
            return if (candidate.matchesBands(savedBands, cachedCenterFreqsHz, minMb, maxMb)) {
                candidate
            } else {
                null
            }
        }
        // If band layout changed (e.g. before hardware attached vs 7/10-band device), verify
        // against the default 5-band reference curve before re-projecting the preset.
        return if (
            savedBands.size == DEFAULT_CENTER_FREQS_HZ.size &&
            candidate.matchesBands(savedBands, DEFAULT_CENTER_FREQS_HZ, DEFAULT_MIN_MB, DEFAULT_MAX_MB)
        ) {
            candidate
        } else {
            null
        }
    }

    private fun resolveBandsForCurrentLayoutLocked(
        activePreset: EqualizerPreset?,
        savedBands: List<Short>
    ): List<Short> {
        val minMb = currentMinMbLocked()
        val maxMb = currentMaxMbLocked()
        if (activePreset != null) {
            return activePreset.toBandLevelsMb(cachedCenterFreqsHz, minMb, maxMb)
        }
        return List(cachedCenterFreqsHz.size) { idx ->
            savedBands.getOrElse(idx) { 0.toShort() }.coerceIn(minMb, maxMb)
        }
    }

    private fun loadGlobalBandLevelsLocked(): List<Short> {
        val raw = try {
            sharedPref?.getString(PREF_EQ_BANDS, "") ?: ""
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to read global EQ bands preference", t)
            ""
        }
        return StationAudioManager.parseBands(raw)
    }

    private fun loadResolvedTargetBandLevelsLocked(stationUuid: String?): List<Short> {
        return if (stationUuid == null) {
            val savedBands = loadGlobalBandLevelsLocked()
            val activePreset = resolveGlobalPresetLocked(savedBands)
            resolveBandsForCurrentLayoutLocked(activePreset, savedBands)
        } else {
            val profile = stationAudioManager.getStationEqProfile(stationUuid)
            val savedBands = profile?.bands ?: emptyList()
            val activePreset = profile?.let { resolveStationPresetLocked(it) }
            resolveBandsForCurrentLayoutLocked(activePreset, savedBands)
        }
    }

    private fun saveTargetProfileLocked(
        stationUuid: String?,
        preset: EqualizerPreset?,
        bands: List<Short>
    ) {
        val presetIndex = preset?.ordinal ?: -1
        if (stationUuid == null) {
            try {
                sharedPref?.edit {
                    putInt(PREF_EQ_PRESET, presetIndex)
                    putString(PREF_EQ_PRESET_KEY, preset?.key ?: "")
                    putString(PREF_EQ_BANDS, StationAudioManager.serializeBands(bands))
                }
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to persist global EQ profile", t)
            }
        } else {
            stationAudioManager.setStationEqProfile(
                stationUuid,
                StationEqProfile(presetIndex = presetIndex, bands = bands)
            )
        }
    }

    private fun refreshUiStateLocked() {
        _uiState.value = buildUiStateLocked(editingStationUuid)
    }

    private fun buildUiStateLocked(targetStationUuid: String?): EqualizerUiState {
        return try {
            val isEnabled: Boolean
            val activePreset: EqualizerPreset?
            val savedBands: List<Short>

            if (targetStationUuid == null) {
                isEnabled = isGlobalEnabled
                savedBands = loadGlobalBandLevelsLocked()
                activePreset = resolveGlobalPresetLocked(savedBands)
            } else {
                val override = stationAudioManager.getStationEqProfile(targetStationUuid)
                isEnabled = override != null
                savedBands = override?.bands ?: emptyList()
                activePreset = if (override != null) resolveStationPresetLocked(override) else null
            }

            val minMb = currentMinMbLocked()
            val maxMb = currentMaxMbLocked()
            val resolvedLevels = resolveBandsForCurrentLayoutLocked(activePreset, savedBands)
            val bands = cachedCenterFreqsHz.mapIndexed { idx, freq ->
                EqualizerBandInfo(
                    index = idx,
                    centerFreqHz = freq,
                    levelMb = resolvedLevels.getOrElse(idx) { 0.toShort() }.coerceIn(minMb, maxMb),
                    minMb = minMb,
                    maxMb = maxMb
                )
            }

            EqualizerUiState(
                enabled = isEnabled,
                activePreset = activePreset,
                presetIndex = activePreset?.ordinal ?: -1,
                presetNames = EqualizerPreset.entries.map { it.key },
                bands = bands,
                isAttachedToSession = equalizer != null && attachedSessionId > 0,
                isSupported = hardwareSupported,
                editingStationUuid = targetStationUuid
            )
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to build equalizer UI state", t)
            EqualizerUiState(
                isSupported = hardwareSupported,
                editingStationUuid = targetStationUuid
            )
        }
    }

    private fun releaseHardwareLocked() {
        val eq = equalizer
        equalizer = null
        attachedSessionId = 0
        appliedEnabled = null
        appliedBands = null
        if (eq == null) return
        try {
            eq.enabled = false
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to disable Equalizer during release", t)
        }
        try {
            eq.release()
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to release Equalizer native resources", t)
        }
    }
}
