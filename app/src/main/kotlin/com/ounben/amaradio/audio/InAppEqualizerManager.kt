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
        const val PREF_EQ_BANDS = "in_app_eq_bands"

        private val DEFAULT_CENTER_FREQS_HZ = listOf(60, 230, 910, 3600, 14000)
        private const val DEFAULT_MIN_MB: Short = -1500
        private const val DEFAULT_MAX_MB: Short = 1500
        private const val MAX_SUPPORTED_BANDS = 64
        private const val MAX_SUPPORTED_PRESETS = 128

        private val FALLBACK_PRESETS: List<Pair<String, List<Short>>> = listOf(
            "Flat" to listOf(0, 0, 0, 0, 0),
            "Bass Boost" to listOf(500, 300, 0, 0, 100),
            "Vocal" to listOf(-200, 100, 400, 300, -100),
            "Pop" to listOf(-100, 200, 400, 200, -100),
            "Rock" to listOf(400, 200, -100, 300, 400),
            "Jazz" to listOf(300, 100, -100, 200, 300),
            "Classical" to listOf(400, 200, -100, 200, 300)
        )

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
    private var activeStationUuid: String? = null
    private var editingStationUuid: String? = null
    private var dialogOpen: Boolean = false
    private var hardwareSupported: Boolean = true

    // Cached device hardware capabilities (populated once an Equalizer attaches to any session)
    private var cachedCenterFreqsHz: List<Int> = DEFAULT_CENTER_FREQS_HZ
    private var cachedMinMb: Short = DEFAULT_MIN_MB
    private var cachedMaxMb: Short = DEFAULT_MAX_MB
    private var cachedPresetNames: List<String> = FALLBACK_PRESETS.map { it.first }
    private var hasRealHardwareMetadata: Boolean = false

    private val _uiState = MutableStateFlow(buildUiStateLocked(null))
    val uiState: StateFlow<EqualizerUiState> = _uiState.asStateFlow()

    val isGlobalEnabled: Boolean
        get() = try {
            sharedPref?.getBoolean(PREF_EQ_ENABLED, false) ?: false
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to read global EQ enabled preference", t)
            false
        }

    fun getPresetDisplayName(presetIndex: Int): String? {
        synchronized(lock) {
            return cachedPresetNames.getOrNull(presetIndex)
        }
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
     * Called when playback stops or PlayerService is destroyed.
     */
    fun releaseSession() {
        synchronized(lock) {
            try {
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
     * Closes the Equalizer UI and releases native resources if neither global nor active station EQ is enabled.
     */
    fun onDialogClosed() {
        synchronized(lock) {
            try {
                dialogOpen = false
                editingStationUuid = null
                if (!isEffectiveEqEnabledLocked()) {
                    releaseHardwareLocked()
                }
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
                        val initialProfile = existing ?: StationEqProfile(
                            presetIndex = readGlobalPresetSafe(),
                            bands = loadGlobalBandLevelsLocked().ifEmpty { List(cachedCenterFreqsHz.size) { 0.toShort() } }
                        )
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

                val currentLevels = loadTargetBandLevelsLocked(stationUuid).toMutableList()
                while (currentLevels.size < bandCount) currentLevels.add(0)
                currentLevels[bandIndex] = clamped

                saveTargetProfileLocked(stationUuid, presetIndex = -1, bands = currentLevels)
                syncHardwareAfterEditLocked(audioSessionId)
                refreshUiStateLocked()
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to set band $bandIndex level to $levelMb", t)
            }
        }
    }

    fun selectPreset(presetIndex: Int, audioSessionId: Int, stationUuid: String? = null) {
        synchronized(lock) {
            try {
                if (presetIndex !in cachedPresetNames.indices) return

                val eq = if (audioSessionId > 0) ensureHardwareAttachedLocked(audioSessionId) else equalizer
                val resolvedLevels: List<Short> = if (eq != null && hasRealHardwareMetadata) {
                    resolveHardwarePresetLevelsLocked(eq, presetIndex)
                } else {
                    FALLBACK_PRESETS.getOrNull(presetIndex)?.second?.map {
                        coerceBandLevelLocked(it)
                    } ?: List(cachedCenterFreqsHz.size) { 0.toShort() }
                }

                saveTargetProfileLocked(stationUuid, presetIndex = presetIndex, bands = resolvedLevels)
                syncHardwareAfterEditLocked(audioSessionId)
                refreshUiStateLocked()
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to select equalizer preset $presetIndex", t)
            }
        }
    }

    fun reset(audioSessionId: Int, stationUuid: String? = null) {
        synchronized(lock) {
            try {
                val zeroBands = List(cachedCenterFreqsHz.size) { 0.toShort() }
                saveTargetProfileLocked(stationUuid, presetIndex = -1, bands = zeroBands)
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
            val presetCount = eq.numberOfPresets.toInt()
            val presets = if (presetCount in 1..MAX_SUPPORTED_PRESETS) {
                (0 until presetCount).map { idx ->
                    sanitizePresetName(eq.getPresetName(idx.toShort()), idx)
                }
            } else {
                null
            }

            cachedMinMb = validMin
            cachedMaxMb = validMax
            cachedCenterFreqsHz = freqs
            if (presets != null) {
                cachedPresetNames = presets
            }
            hasRealHardwareMetadata = true
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to read hardware EQ metadata", t)
        }
    }

    private fun sanitizePresetName(rawName: String?, index: Int): String {
        val trimmed = rawName?.trim().orEmpty()
        if (trimmed.isBlank()) return "Preset ${index + 1}"

        val lower = trimmed.lowercase(java.util.Locale.US)

        return when {
            lower.startsWith("flat") -> "Flat"
            lower.startsWith("hip hop") || lower.startsWith("hiphop") || lower.startsWith("hip-hop") -> "Hip Hop"
            lower.startsWith("danc") -> "Dance"
            lower.contains("metal") -> "Metal"
            lower.startsWith("pop") -> "Pop"
            lower.startsWith("rock") -> "Rock"
            lower.startsWith("jazz") -> "Jazz"
            lower.startsWith("folk") -> "Folk"
            lower.startsWith("classic") -> "Classical"
            lower.startsWith("vocal") || lower.startsWith("voice") -> "Vocal"
            lower.startsWith("bass") -> if (lower.contains("boost")) "Bass Boost" else "Bass"
            lower.startsWith("treble") -> if (lower.contains("boost")) "Treble Boost" else "Treble"
            lower.startsWith("acoust") -> "Acoustic"
            lower.startsWith("electr") -> "Electronic"
            lower.startsWith("latin") -> "Latin"
            lower.startsWith("loung") -> "Lounge"
            lower.startsWith("piano") -> "Piano"
            lower.startsWith("r&b") || lower.startsWith("rnb") -> "R&B"
            lower.startsWith("speech") || lower.startsWith("spoken") -> "Speech"
            lower.startsWith("small") -> "Small Speakers"
            else -> {
                var clean = trimmed
                val suffixes = listOf("eical", "etal", "ical")
                for (s in suffixes) {
                    if (clean.lowercase(java.util.Locale.US).endsWith(s) && !clean.equals("Classical", ignoreCase = true)) {
                        clean = clean.dropLast(s.length).trim()
                    }
                }
                clean.ifBlank { "Preset ${index + 1}" }
            }
        }
    }

    /**
     * Reads band levels for [presetIndex] from hardware without leaving the wrong preset active
     * (caller immediately calls [applyEffectiveProfileLocked] right afterward).
     */
    private fun resolveHardwarePresetLevelsLocked(eq: Equalizer, presetIndex: Int): List<Short> {
        return try {
            val presetCount = eq.numberOfPresets.toInt()
            val bandCount = eq.numberOfBands.toInt()
            if (presetIndex in 0 until presetCount && bandCount in 1..MAX_SUPPORTED_BANDS) {
                eq.usePreset(presetIndex.toShort())
                (0 until bandCount).map { idx -> coerceBandLevelLocked(eq.getBandLevel(idx.toShort())) }
            } else {
                List(cachedCenterFreqsHz.size) { 0.toShort() }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to resolve hardware preset $presetIndex", t)
            List(cachedCenterFreqsHz.size) { 0.toShort() }
        }
    }

    private fun applyEffectiveProfileLocked() {
        val eq = equalizer ?: return
        try {
            val stationOverride = stationAudioManager.getStationEqProfile(activeStationUuid)
            val effectiveEnabled = stationOverride != null || isGlobalEnabled
            val effectivePreset = stationOverride?.presetIndex ?: readGlobalPresetSafe()
            val effectiveBands = stationOverride?.bands ?: loadGlobalBandLevelsLocked()

            if (!effectiveEnabled) {
                eq.enabled = false
                return
            }

            val bandCount = eq.numberOfBands.toInt().coerceAtLeast(0)
            val presetCount = eq.numberOfPresets.toInt().coerceAtLeast(0)
            if (effectivePreset in 0 until presetCount) {
                eq.usePreset(effectivePreset.toShort())
            } else {
                for (i in 0 until bandCount) {
                    val lvl = coerceBandLevelLocked(effectiveBands.getOrElse(i) { 0.toShort() })
                    eq.setBandLevel(i.toShort(), lvl)
                }
            }
            eq.enabled = true
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to apply effective EQ profile", t)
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

    private fun loadTargetBandLevelsLocked(stationUuid: String?): List<Short> {
        return if (stationUuid == null) {
            loadGlobalBandLevelsLocked()
        } else {
            stationAudioManager.getStationEqProfile(stationUuid)?.bands ?: emptyList()
        }
    }

    private fun saveTargetProfileLocked(stationUuid: String?, presetIndex: Int, bands: List<Short>) {
        if (stationUuid == null) {
            try {
                sharedPref?.edit {
                    putInt(PREF_EQ_PRESET, presetIndex)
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
            val presetIndex: Int
            val savedBands: List<Short>

            if (targetStationUuid == null) {
                isEnabled = isGlobalEnabled
                presetIndex = readGlobalPresetSafe()
                savedBands = loadGlobalBandLevelsLocked()
            } else {
                val override = stationAudioManager.getStationEqProfile(targetStationUuid)
                isEnabled = override != null
                presetIndex = override?.presetIndex ?: -1
                savedBands = override?.bands ?: emptyList()
            }

            val minMb = if (cachedMinMb < cachedMaxMb) cachedMinMb else DEFAULT_MIN_MB
            val maxMb = if (cachedMinMb < cachedMaxMb) cachedMaxMb else DEFAULT_MAX_MB
            val bands = cachedCenterFreqsHz.mapIndexed { idx, freq ->
                val lvl = savedBands.getOrElse(idx) { 0.toShort() }.coerceIn(minMb, maxMb)
                EqualizerBandInfo(
                    index = idx,
                    centerFreqHz = freq,
                    levelMb = lvl,
                    minMb = minMb,
                    maxMb = maxMb
                )
            }
            val validPreset = if (presetIndex in cachedPresetNames.indices) presetIndex else -1

            EqualizerUiState(
                enabled = isEnabled,
                presetIndex = validPreset,
                presetNames = cachedPresetNames,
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
