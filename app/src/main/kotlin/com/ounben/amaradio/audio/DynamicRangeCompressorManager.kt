package com.ounben.amaradio.audio

import android.content.Context
import android.media.audiofx.AudioEffect
import android.media.audiofx.DynamicsProcessing
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import com.ounben.amaradio.Utils
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Tuning parameters for the 1-band fullband MBC + Limiter stages of [DynamicsProcessing].
 *
 * Pre-EQ and Post-EQ remain disabled (`preEqInUse = false`, `postEqInUse = false`) so the
 * existing [InAppEqualizerManager] operates undisturbed on the same `audioSessionId`.
 */
data class DrcPreset(
    val mbcThresholdDb: Float,
    val mbcRatio: Float,
    val mbcAttackMs: Float,
    val mbcReleaseMs: Float,
    val mbcKneeWidthDb: Float,
    val mbcPostGainDb: Float,
    val limiterThresholdDb: Float,
    val limiterRatio: Float,
    val limiterAttackMs: Float,
    val limiterReleaseMs: Float,
    val limiterPostGainDb: Float
)

/**
 * User-selectable real-time dynamic range compression / limiting modes.
 */
enum class DynamicRangeCompressionMode(
    val prefValue: String,
    val preset: DrcPreset?
) {
    OFF(
        prefValue = "off",
        preset = null
    ),
    GENTLE(
        prefValue = "gentle",
        preset = DrcPreset(
            mbcThresholdDb = -18.0f,
            mbcRatio = 3.0f,
            mbcAttackMs = 10.0f,
            mbcReleaseMs = 120.0f,
            mbcKneeWidthDb = 6.0f,
            mbcPostGainDb = 2.0f,
            limiterThresholdDb = -2.0f,
            limiterRatio = 10.0f,
            limiterAttackMs = 2.0f,
            limiterReleaseMs = 60.0f,
            limiterPostGainDb = 0.0f
        )
    ),
    NIGHT(
        prefValue = "night",
        preset = DrcPreset(
            mbcThresholdDb = -24.0f,
            mbcRatio = 7.0f,
            mbcAttackMs = 5.0f,
            mbcReleaseMs = 150.0f,
            mbcKneeWidthDb = 6.0f,
            mbcPostGainDb = 4.0f,
            limiterThresholdDb = -3.0f,
            limiterRatio = 10.0f,
            limiterAttackMs = 1.0f,
            limiterReleaseMs = 60.0f,
            limiterPostGainDb = 0.0f
        )
    );

    companion object {
        fun fromPrefValue(value: String?): DynamicRangeCompressionMode {
            return entries.firstOrNull { it.prefValue.equals(value?.trim(), ignoreCase = true) } ?: OFF
        }

        fun fromOverrideOrNull(value: String?): DynamicRangeCompressionMode? {
            if (value.isNullOrBlank()) return null
            return entries.firstOrNull { it.prefValue.equals(value.trim(), ignoreCase = true) }
        }
    }
}

data class DynamicRangeCompressorUiState(
    val globalMode: DynamicRangeCompressionMode = DynamicRangeCompressionMode.OFF,
    val effectiveMode: DynamicRangeCompressionMode = DynamicRangeCompressionMode.OFF,
    val isApiSupported: Boolean = DynamicRangeCompressorManager.isApiSupported,
    val isHardwareSupported: Boolean = DynamicRangeCompressorManager.isApiSupported,
    val isAttachedToSession: Boolean = false
)

/**
 * Crash-safe real-time Dynamic Range Compressor / Limiter ("Night Mode") powered by
 * Android API 28+ [DynamicsProcessing] (1-band fullband MBC + Limiter).
 *
 * - Runs alongside [InAppEqualizerManager] on the same `audioSessionId` without modifying
 *   Pre-EQ or Post-EQ (`preEqInUse = false`, `postEqInUse = false`).
 * - Complements [com.ounben.amaradio.players.exoplayer.VolumeNormalizationAudioProcessor]:
 *   normalization balances average station loudness pre-AudioTrack, while this compressor
 *   tames sudden loud jumps (e.g., commercials during quiet spoken-word or late-night programs)
 *   in real time.
 * - Supports both a global setting (SharedPreferences) and optional per-station overrides
 *   (Room via [StationAudioManager]).
 * - Releases native [DynamicsProcessing] resources whenever the effective mode is
 *   [DynamicRangeCompressionMode.OFF], when switching to remote Cast/FCast playback, or when
 *   playback stops / the service is destroyed.
 */
class DynamicRangeCompressorManager(
    @Suppress("UNUSED_PARAMETER") context: Context,
    private val stationAudioManager: StationAudioManager
) {
    companion object {
        private const val TAG = "DynamicRangeCompressor"
        private const val CHANNEL_COUNT = 2
        private const val MBC_BAND_COUNT = 1
        private const val MBC_CUTOFF_FREQ_HZ = 20000.0f
        private const val NOISE_GATE_THRESHOLD_DB = -90.0f
        private const val EXPANDER_RATIO = 1.0f
        private const val LIMITER_LINK_GROUP = 0

        val isApiSupported: Boolean
            get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P

        internal fun audioEffectStatusName(status: Int): String = when (status) {
            AudioEffect.SUCCESS -> "SUCCESS"
            AudioEffect.ERROR -> "ERROR"
            AudioEffect.ALREADY_EXISTS -> "ALREADY_EXISTS"
            AudioEffect.ERROR_NO_INIT -> "ERROR_NO_INIT"
            AudioEffect.ERROR_BAD_VALUE -> "ERROR_BAD_VALUE"
            AudioEffect.ERROR_INVALID_OPERATION -> "ERROR_INVALID_OPERATION"
            AudioEffect.ERROR_NO_MEMORY -> "ERROR_NO_MEMORY"
            AudioEffect.ERROR_DEAD_OBJECT -> "ERROR_DEAD_OBJECT"
            else -> "UNKNOWN($status)"
        }

        internal fun isFatalAudioEffectStatus(status: Int): Boolean = when (status) {
            AudioEffect.ERROR_NO_INIT,
            AudioEffect.ERROR_BAD_VALUE,
            AudioEffect.ERROR_INVALID_OPERATION,
            AudioEffect.ERROR_NO_MEMORY -> true
            else -> false
        }
    }

    private val lock = Any()
    private var dynamicsProcessing: Any? = null // android.media.audiofx.DynamicsProcessing on API 28+
    private var attachedSessionId: Int = 0
    private var lastActiveSessionId: Int = 0
    private var appliedMode: DynamicRangeCompressionMode? = null
    private var activeStationUuid: String? = null
    private var hardwareSupported: Boolean = isApiSupported

    private val _uiState = MutableStateFlow(buildUiStateLocked())
    val uiState: StateFlow<DynamicRangeCompressorUiState> = _uiState.asStateFlow()

    private val stationAudioListener = object : StationAudioManager.Listener {
        override fun onAutoNormalizationChanged(enabled: Boolean) = Unit
        override fun onStationManualGainChanged(stationUuid: String, manualGainDb: Float) = Unit

        override fun onGlobalDrcModeChanged(mode: DynamicRangeCompressionMode) {
            if (Utils.isDebug) Log.d(TAG, "onGlobalDrcModeChanged: mode=$mode")
            syncForCurrentSession()
        }

        override fun onStationDrcChanged(stationUuid: String, mode: DynamicRangeCompressionMode?) {
            synchronized(lock) {
                try {
                    if (Utils.isDebug) {
                        Log.d(
                            TAG,
                            "onStationDrcChanged: stationUuid=$stationUuid, mode=$mode, activeStationUuid=$activeStationUuid"
                        )
                    }
                    if (stationUuid == activeStationUuid) {
                        applyForSessionLocked(lastActiveSessionId)
                    }
                    refreshUiStateLocked()
                } catch (t: Throwable) {
                    Log.e(TAG, "Failed to handle station DRC change for $stationUuid (mode=$mode)", t)
                }
            }
        }

        override fun onSettingsLoaded() {
            if (Utils.isDebug) Log.d(TAG, "onSettingsLoaded: syncing DRC state")
            syncForCurrentSession()
        }
    }

    init {
        try {
            stationAudioManager.addListener(stationAudioListener)
            if (Utils.isDebug) {
                Log.d(
                    TAG,
                    "Initialized (apiSupported=$isApiSupported, globalMode=${stationAudioManager.globalDrcMode.value})"
                )
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to register StationAudioManager listener", t)
        }
    }

    /**
     * Called by PlayerService when playback enters PrePlaying or Playing with a valid audioSessionId.
     */
    fun onPlaybackSessionActive(audioSessionId: Int, stationUuid: String?) {
        synchronized(lock) {
            try {
                if (Utils.isDebug) {
                    Log.d(
                        TAG,
                        "onPlaybackSessionActive: audioSessionId=$audioSessionId, stationUuid=$stationUuid"
                    )
                }
                if (!stationUuid.isNullOrBlank()) {
                    activeStationUuid = stationUuid
                }
                if (audioSessionId > 0) {
                    lastActiveSessionId = audioSessionId
                    applyForSessionLocked(audioSessionId)
                } else if (Utils.isDebug) {
                    Log.d(TAG, "onPlaybackSessionActive: ignoring non-positive audioSessionId=$audioSessionId")
                }
                refreshUiStateLocked()
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to handle active playback session $audioSessionId", t)
            }
        }
    }

    /**
     * Called by PlayerService when ExoPlayer reports a new audioSessionId during playback.
     */
    fun onAudioSessionIdChanged(audioSessionId: Int) {
        synchronized(lock) {
            try {
                if (audioSessionId <= 0) {
                    if (Utils.isDebug) {
                        Log.d(TAG, "onAudioSessionIdChanged: ignoring non-positive audioSessionId=$audioSessionId")
                    }
                    return
                }
                if (Utils.isDebug) {
                    Log.d(TAG, "onAudioSessionIdChanged: $lastActiveSessionId -> $audioSessionId")
                }
                lastActiveSessionId = audioSessionId
                applyForSessionLocked(audioSessionId)
                refreshUiStateLocked()
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to rebind DynamicsProcessing for session $audioSessionId", t)
            }
        }
    }

    /**
     * Called on station transitions (including when ExoPlayer reuses the same audioSessionId).
     */
    fun onStationChanged(stationUuid: String?, audioSessionId: Int) {
        synchronized(lock) {
            try {
                if (Utils.isDebug) {
                    Log.d(
                        TAG,
                        "onStationChanged: stationUuid=$stationUuid, audioSessionId=$audioSessionId, lastActiveSessionId=$lastActiveSessionId"
                    )
                }
                activeStationUuid = stationUuid
                val sessionId = if (audioSessionId > 0) audioSessionId else lastActiveSessionId
                if (sessionId > 0) {
                    lastActiveSessionId = sessionId
                    applyForSessionLocked(sessionId)
                }
                refreshUiStateLocked()
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to update DynamicsProcessing on station change (stationUuid=$stationUuid)", t)
            }
        }
    }

    /**
     * Called when playback stops, switches to remote Cast/FCast, or PlayerService is destroyed.
     */
    fun releaseSession() {
        synchronized(lock) {
            try {
                if (Utils.isDebug) {
                    Log.d(
                        TAG,
                        "releaseSession: lastActiveSessionId=$lastActiveSessionId, attachedSessionId=$attachedSessionId"
                    )
                }
                lastActiveSessionId = 0
                releaseHardwareLocked()
                refreshUiStateLocked()
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to release DynamicsProcessing session", t)
            }
        }
    }

    fun setGlobalMode(mode: DynamicRangeCompressionMode, audioSessionId: Int = 0) {
        if (Utils.isDebug) Log.d(TAG, "setGlobalMode: mode=$mode, audioSessionId=$audioSessionId")
        synchronized(lock) {
            if (audioSessionId > 0) {
                lastActiveSessionId = audioSessionId
            }
        }
        try {
            stationAudioManager.setGlobalDrcMode(mode)
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to persist global DRC mode $mode", t)
        }
        syncForCurrentSession(audioSessionId)
    }

    fun setStationOverride(stationUuid: String, mode: DynamicRangeCompressionMode?, audioSessionId: Int = 0) {
        if (stationUuid.isBlank()) {
            Log.w(TAG, "Ignoring setStationOverride with blank stationUuid (mode=$mode)")
            return
        }
        if (Utils.isDebug) {
            Log.d(
                TAG,
                "setStationOverride: stationUuid=$stationUuid, mode=$mode, audioSessionId=$audioSessionId"
            )
        }
        synchronized(lock) {
            if (audioSessionId > 0) {
                lastActiveSessionId = audioSessionId
            }
        }
        try {
            stationAudioManager.setStationDrcMode(stationUuid, mode)
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to persist station DRC override for $stationUuid (mode=$mode)", t)
        }
        syncForCurrentSession(audioSessionId)
    }

    private fun syncForCurrentSession(explicitSessionId: Int = 0) {
        synchronized(lock) {
            try {
                val sessionId = if (explicitSessionId > 0) explicitSessionId else lastActiveSessionId
                if (sessionId > 0) {
                    lastActiveSessionId = sessionId
                    applyForSessionLocked(sessionId)
                } else {
                    releaseHardwareLocked()
                }
                refreshUiStateLocked()
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to synchronize DynamicsProcessing state (explicitSessionId=$explicitSessionId)", t)
            }
        }
    }

    private fun resolveEffectiveModeLocked(): DynamicRangeCompressionMode {
        if (!isApiSupported) return DynamicRangeCompressionMode.OFF
        return try {
            stationAudioManager.getEffectiveDrcMode(activeStationUuid)
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to resolve effective DRC mode for station=$activeStationUuid; defaulting to OFF", t)
            DynamicRangeCompressionMode.OFF
        }
    }

    private fun applyForSessionLocked(audioSessionId: Int) {
        if (!isApiSupported) {
            if (Utils.isDebug) Log.d(TAG, "Skipping DRC apply: API < 28 is not supported")
            releaseHardwareLocked()
            return
        }
        if (audioSessionId <= 0) {
            releaseHardwareLocked()
            return
        }

        val effectiveMode = resolveEffectiveModeLocked()
        val preset = effectiveMode.preset
        if (preset == null) {
            if (Utils.isDebug) {
                Log.d(
                    TAG,
                    "Effective DRC mode is OFF (station=$activeStationUuid, session=$audioSessionId); releasing hardware"
                )
            }
            releaseHardwareLocked()
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val existing = dynamicsProcessing as? DynamicsProcessing
            if (existing != null && attachedSessionId == audioSessionId && appliedMode == effectiveMode) {
                return
            }
            val dp = ensureHardwareAttachedLocked(audioSessionId) ?: return
            applyPresetLocked(dp, effectiveMode, preset)
        }
    }

    @RequiresApi(Build.VERSION_CODES.P)
    private fun ensureHardwareAttachedLocked(audioSessionId: Int): DynamicsProcessing? {
        if (audioSessionId <= 0) return null
        val existing = dynamicsProcessing as? DynamicsProcessing
        if (existing != null && attachedSessionId == audioSessionId) {
            return existing
        }

        releaseHardwareLocked()

        return try {
            val config = DynamicsProcessing.Config.Builder(
                DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                CHANNEL_COUNT,
                /* preEqInUse = */ false,
                /* preEqBandCount = */ 0,
                /* mbcInUse = */ true,
                /* mbcBandCount = */ MBC_BAND_COUNT,
                /* postEqInUse = */ false,
                /* postEqBandCount = */ 0,
                /* limiterInUse = */ true
            ).build()
            val dp = DynamicsProcessing(0, audioSessionId, config)
            dynamicsProcessing = dp
            attachedSessionId = audioSessionId
            hardwareSupported = true
            if (Utils.isDebug) Log.d(TAG, "Attached DynamicsProcessing to audioSessionId=$audioSessionId")
            dp
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to initialize DynamicsProcessing for session $audioSessionId", t)
            dynamicsProcessing = null
            attachedSessionId = 0
            hardwareSupported = false
            null
        }
    }

    @RequiresApi(Build.VERSION_CODES.P)
    private fun applyPresetLocked(
        dp: DynamicsProcessing,
        mode: DynamicRangeCompressionMode,
        preset: DrcPreset
    ) {
        try {
            dp.setInputGainAllChannelsTo(0.0f)

            val band = DynamicsProcessing.MbcBand(
                /* enabled = */ true,
                /* cutoffFrequency = */ MBC_CUTOFF_FREQ_HZ,
                /* attackTime = */ preset.mbcAttackMs,
                /* releaseTime = */ preset.mbcReleaseMs,
                /* ratio = */ preset.mbcRatio,
                /* threshold = */ preset.mbcThresholdDb,
                /* kneeWidth = */ preset.mbcKneeWidthDb,
                /* noiseGateThreshold = */ NOISE_GATE_THRESHOLD_DB,
                /* expanderRatio = */ EXPANDER_RATIO,
                /* preGain = */ 0.0f,
                /* postGain = */ preset.mbcPostGainDb
            )
            val mbc = DynamicsProcessing.Mbc(
                /* inUse = */ true,
                /* enabled = */ true,
                /* bandCount = */ MBC_BAND_COUNT
            ).apply {
                setBand(0, band)
            }
            dp.setMbcAllChannelsTo(mbc)

            val limiter = DynamicsProcessing.Limiter(
                /* inUse = */ true,
                /* enabled = */ true,
                /* linkGroup = */ LIMITER_LINK_GROUP,
                /* attackTime = */ preset.limiterAttackMs,
                /* releaseTime = */ preset.limiterReleaseMs,
                /* ratio = */ preset.limiterRatio,
                /* threshold = */ preset.limiterThresholdDb,
                /* postGain = */ preset.limiterPostGainDb
            )
            dp.setLimiterAllChannelsTo(limiter)

            val enableStatus = dp.setEnabled(true)
            if (enableStatus != AudioEffect.SUCCESS) {
                Log.w(
                    TAG,
                    "DynamicsProcessing.setEnabled(true) failed with status=$enableStatus " +
                        "(${audioEffectStatusName(enableStatus)}) for mode=$mode, session=$attachedSessionId; releasing effect"
                )
                if (isFatalAudioEffectStatus(enableStatus)) {
                    hardwareSupported = false
                }
                releaseHardwareLocked()
                return
            }

            appliedMode = mode

            if (Utils.isDebug) {
                Log.d(
                    TAG,
                    "Applied DRC preset mode=$mode to session=$attachedSessionId " +
                        "(mbcThreshold=${preset.mbcThresholdDb}dB, mbcRatio=${preset.mbcRatio}:1, " +
                        "mbcPostGain=${preset.mbcPostGainDb}dB, limiterThreshold=${preset.limiterThresholdDb}dB)"
                )
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to apply DynamicsProcessing preset mode=$mode for session=$attachedSessionId; releasing effect", t)
            releaseHardwareLocked()
        }
    }

    private fun releaseHardwareLocked() {
        val dp = dynamicsProcessing
        val prevSessionId = attachedSessionId
        dynamicsProcessing = null
        attachedSessionId = 0
        appliedMode = null
        if (dp == null) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val effect = dp as? DynamicsProcessing ?: return
            try {
                val disableStatus = effect.setEnabled(false)
                if (disableStatus != AudioEffect.SUCCESS) {
                    Log.w(
                        TAG,
                        "DynamicsProcessing.setEnabled(false) returned status=$disableStatus " +
                            "(${audioEffectStatusName(disableStatus)}) during release of session=$prevSessionId"
                    )
                }
            } catch (t: Throwable) {
                Log.w(TAG, "Failed to disable DynamicsProcessing during release of session=$prevSessionId", t)
            }
            try {
                effect.release()
                if (Utils.isDebug) Log.d(TAG, "Released DynamicsProcessing for session=$prevSessionId")
            } catch (t: Throwable) {
                Log.w(TAG, "Failed to release DynamicsProcessing native resources for session=$prevSessionId", t)
            }
        }
    }

    private fun refreshUiStateLocked() {
        _uiState.value = buildUiStateLocked()
    }

    private fun buildUiStateLocked(): DynamicRangeCompressorUiState {
        val globalMode = try {
            stationAudioManager.globalDrcMode.value
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to read global DRC mode for UI state; defaulting to OFF", t)
            DynamicRangeCompressionMode.OFF
        }
        return DynamicRangeCompressorUiState(
            globalMode = globalMode,
            effectiveMode = resolveEffectiveModeLocked(),
            isApiSupported = isApiSupported,
            isHardwareSupported = hardwareSupported,
            isAttachedToSession = dynamicsProcessing != null && attachedSessionId > 0
        )
    }
}
