package com.ounben.amaradio.audio

import android.content.Context
import android.media.audiofx.DynamicsProcessing
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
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
    }

    private val lock = Any()
    private var dynamicsProcessing: Any? = null // android.media.audiofx.DynamicsProcessing on API 28+
    private var attachedSessionId: Int = 0
    private var lastActiveSessionId: Int = 0
    private var activeStationUuid: String? = null
    private var hardwareSupported: Boolean = isApiSupported

    private val _uiState = MutableStateFlow(buildUiStateLocked())
    val uiState: StateFlow<DynamicRangeCompressorUiState> = _uiState.asStateFlow()

    private val stationAudioListener = object : StationAudioManager.Listener {
        override fun onAutoNormalizationChanged(enabled: Boolean) = Unit
        override fun onStationManualGainChanged(stationUuid: String, manualGainDb: Float) = Unit

        override fun onGlobalDrcModeChanged(mode: DynamicRangeCompressionMode) {
            syncForCurrentSession()
        }

        override fun onStationDrcChanged(stationUuid: String, mode: DynamicRangeCompressionMode?) {
            synchronized(lock) {
                if (stationUuid == activeStationUuid) {
                    applyForSessionLocked(lastActiveSessionId)
                }
                refreshUiStateLocked()
            }
        }

        override fun onSettingsLoaded() {
            syncForCurrentSession()
        }
    }

    init {
        stationAudioManager.addListener(stationAudioListener)
    }

    /**
     * Called by PlayerService when playback enters PrePlaying or Playing with a valid audioSessionId.
     */
    fun onPlaybackSessionActive(audioSessionId: Int, stationUuid: String?) {
        synchronized(lock) {
            try {
                if (!stationUuid.isNullOrBlank()) {
                    activeStationUuid = stationUuid
                }
                if (audioSessionId > 0) {
                    lastActiveSessionId = audioSessionId
                    applyForSessionLocked(audioSessionId)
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
                if (audioSessionId <= 0) return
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
                activeStationUuid = stationUuid
                val sessionId = if (audioSessionId > 0) audioSessionId else lastActiveSessionId
                if (sessionId > 0) {
                    lastActiveSessionId = sessionId
                    applyForSessionLocked(sessionId)
                }
                refreshUiStateLocked()
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to update DynamicsProcessing on station change", t)
            }
        }
    }

    /**
     * Called when playback stops, switches to remote Cast/FCast, or PlayerService is destroyed.
     */
    fun releaseSession() {
        synchronized(lock) {
            try {
                lastActiveSessionId = 0
                releaseHardwareLocked()
                refreshUiStateLocked()
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to release DynamicsProcessing session", t)
            }
        }
    }

    fun setGlobalMode(mode: DynamicRangeCompressionMode, audioSessionId: Int = 0) {
        synchronized(lock) {
            if (audioSessionId > 0) {
                lastActiveSessionId = audioSessionId
            }
        }
        stationAudioManager.setGlobalDrcMode(mode)
        syncForCurrentSession(audioSessionId)
    }

    fun setStationOverride(stationUuid: String, mode: DynamicRangeCompressionMode?, audioSessionId: Int = 0) {
        synchronized(lock) {
            if (audioSessionId > 0) {
                lastActiveSessionId = audioSessionId
            }
        }
        stationAudioManager.setStationDrcMode(stationUuid, mode)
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
                Log.e(TAG, "Failed to synchronize DynamicsProcessing state", t)
            }
        }
    }

    private fun resolveEffectiveModeLocked(): DynamicRangeCompressionMode {
        if (!isApiSupported) return DynamicRangeCompressionMode.OFF
        return stationAudioManager.getEffectiveDrcMode(activeStationUuid)
    }

    private fun applyForSessionLocked(audioSessionId: Int) {
        if (!isApiSupported || audioSessionId <= 0) {
            releaseHardwareLocked()
            return
        }

        val effectiveMode = resolveEffectiveModeLocked()
        val preset = effectiveMode.preset
        if (preset == null) {
            releaseHardwareLocked()
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val dp = ensureHardwareAttachedLocked(audioSessionId) ?: return
            applyPresetLocked(dp, preset)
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
    private fun applyPresetLocked(dp: DynamicsProcessing, preset: DrcPreset) {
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

            dp.enabled = true
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to apply DynamicsProcessing preset; releasing effect", t)
            releaseHardwareLocked()
        }
    }

    private fun releaseHardwareLocked() {
        val dp = dynamicsProcessing
        dynamicsProcessing = null
        attachedSessionId = 0
        if (dp == null) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val effect = dp as? DynamicsProcessing ?: return
            try {
                effect.enabled = false
            } catch (t: Throwable) {
                Log.w(TAG, "Failed to disable DynamicsProcessing during release", t)
            }
            try {
                effect.release()
            } catch (t: Throwable) {
                Log.w(TAG, "Failed to release DynamicsProcessing native resources", t)
            }
        }
    }

    private fun refreshUiStateLocked() {
        _uiState.value = buildUiStateLocked()
    }

    private fun buildUiStateLocked(): DynamicRangeCompressorUiState {
        return DynamicRangeCompressorUiState(
            globalMode = stationAudioManager.globalDrcMode.value,
            effectiveMode = resolveEffectiveModeLocked(),
            isApiSupported = isApiSupported,
            isHardwareSupported = hardwareSupported,
            isAttachedToSession = dynamicsProcessing != null && attachedSessionId > 0
        )
    }
}
