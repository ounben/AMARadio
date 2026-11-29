package com.ounben.amaradio.audio

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.core.content.edit
import androidx.preference.PreferenceManager
import com.ounben.amaradio.database.user.AMARadioUserDatabase
import com.ounben.amaradio.database.user.StationAudioEntity
import com.ounben.amaradio.players.exoplayer.VolumeNormalizationAudioProcessor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArraySet
import kotlin.math.abs
import kotlin.math.roundToInt

data class StationEqProfile(
    val presetIndex: Int = -1,
    val bands: List<Short> = emptyList()
)

/**
 * Manages global automatic loudness normalization and per-station manual gain, learned gain,
 * and optional per-station equalizer overrides.
 *
 * Keeps an in-memory lock-free cache for instant reads from ExoPlayer's audio pipeline while
 * persisting per-station settings in Room (`station_audio_settings`) and global toggle state
 * in default SharedPreferences.
 */
class StationAudioManager(context: Context) {

    interface Listener {
        fun onAutoNormalizationChanged(enabled: Boolean)
        fun onStationManualGainChanged(stationUuid: String, manualGainDb: Float)
        fun onStationEqChanged(stationUuid: String, profile: StationEqProfile?) {}
    }

    companion object {
        private const val TAG = "StationAudioManager"
        const val PREF_VOLUME_NORMALIZATION = "settings_volume_normalization"

        fun normalizeGainStep(gainDb: Float): Float {
            val clamped = gainDb.coerceIn(
                VolumeNormalizationAudioProcessor.MIN_MANUAL_GAIN_DB,
                VolumeNormalizationAudioProcessor.MAX_MANUAL_GAIN_DB
            )
            // Snap to 0.5 dB increments
            val snapped = (clamped * 2f).roundToInt() / 2f
            return if (abs(snapped) < 0.01f) 0f else snapped
        }

        fun formatGainDb(gainDb: Float): String {
            val normalized = normalizeGainStep(gainDb)
            return when {
                normalized > 0f -> String.format(java.util.Locale.US, "+%.1f dB", normalized)
                normalized < 0f -> String.format(java.util.Locale.US, "%.1f dB", normalized)
                else -> "0.0 dB"
            }
        }

        fun parseBands(raw: String?): List<Short> {
            if (raw.isNullOrBlank()) return emptyList()
            return raw.split(",").mapNotNull { it.trim().toShortOrNull() }
        }

        fun serializeBands(bands: List<Short>): String = bands.joinToString(",")
    }

    private val appContext = context.applicationContext
    private val sharedPref = PreferenceManager.getDefaultSharedPreferences(appContext)
    private val dao = AMARadioUserDatabase.getDatabase(appContext).stationAudioDao()
    private val scope = CoroutineScope(
        Dispatchers.IO + SupervisorJob() + CoroutineExceptionHandler { _, throwable ->
            Log.e(TAG, "Uncaught coroutine exception in StationAudioManager", throwable)
        }
    )

    private val cache = ConcurrentHashMap<String, StationAudioEntity>()
    private val listeners = CopyOnWriteArraySet<Listener>()

    private val _stationGains = MutableStateFlow<Map<String, Float>>(emptyMap())
    val stationGains: StateFlow<Map<String, Float>> = _stationGains.asStateFlow()

    private val _stationEqProfiles = MutableStateFlow<Map<String, StationEqProfile>>(emptyMap())
    val stationEqProfiles: StateFlow<Map<String, StationEqProfile>> = _stationEqProfiles.asStateFlow()

    private val _isAutoNormalizationEnabled = MutableStateFlow(
        try {
            sharedPref.getBoolean(PREF_VOLUME_NORMALIZATION, false)
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to read initial volume normalization preference", t)
            false
        }
    )
    val isAutoNormalizationEnabled: StateFlow<Boolean> = _isAutoNormalizationEnabled.asStateFlow()

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
        if (key == PREF_VOLUME_NORMALIZATION || key == null) {
            val enabled = try {
                prefs.getBoolean(PREF_VOLUME_NORMALIZATION, false)
            } catch (t: Throwable) {
                Log.w(TAG, "Failed to read volume normalization preference", t)
                return@OnSharedPreferenceChangeListener
            }
            if (_isAutoNormalizationEnabled.value != enabled) {
                _isAutoNormalizationEnabled.value = enabled
                listeners.forEach { listener ->
                    try {
                        listener.onAutoNormalizationChanged(enabled)
                    } catch (t: Throwable) {
                        Log.w(TAG, "Listener failed in onAutoNormalizationChanged", t)
                    }
                }
            }
        }
    }

    init {
        sharedPref.registerOnSharedPreferenceChangeListener(prefListener)
        reloadFromDb()
    }

    fun reloadFromDb() {
        scope.launch {
            try {
                val all = dao.getAll()
                cache.clear()
                val manualMap = HashMap<String, Float>(all.size)
                val eqMap = HashMap<String, StationEqProfile>()
                all.forEach { entity ->
                    cache[entity.stationUuid] = entity
                    if (abs(entity.manualGainDb) >= 0.01f) {
                        manualMap[entity.stationUuid] = entity.manualGainDb
                    }
                    entity.toEqProfileOrNull()?.let { profile ->
                        eqMap[entity.stationUuid] = profile
                    }
                }
                _stationGains.value = manualMap
                _stationEqProfiles.value = eqMap
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to load station audio settings", t)
            }
        }
    }

    fun addListener(listener: Listener) {
        listeners.add(listener)
    }

    fun removeListener(listener: Listener) {
        listeners.remove(listener)
    }

    fun getManualGainDb(stationUuid: String?): Float {
        if (stationUuid.isNullOrBlank()) return 0f
        return cache[stationUuid]?.manualGainDb ?: 0f
    }

    fun getLearnedGainDb(stationUuid: String?): Float? {
        if (stationUuid.isNullOrBlank()) return null
        return cache[stationUuid]?.learnedGainDb
    }

    fun getStationEqProfile(stationUuid: String?): StationEqProfile? {
        if (stationUuid.isNullOrBlank()) return null
        return cache[stationUuid]?.toEqProfileOrNull()
    }

    fun setAutoNormalizationEnabled(enabled: Boolean) {
        sharedPref.edit { putBoolean(PREF_VOLUME_NORMALIZATION, enabled) }
        if (_isAutoNormalizationEnabled.value != enabled) {
            _isAutoNormalizationEnabled.value = enabled
            listeners.forEach { it.onAutoNormalizationChanged(enabled) }
        }
    }

    fun setManualGainDb(stationUuid: String, gainDb: Float) {
        if (stationUuid.isBlank()) return
        val normalized = normalizeGainStep(gainDb)
        val existing = cache[stationUuid]
        val updated = StationAudioEntity(
            stationUuid = stationUuid,
            manualGainDb = normalized,
            learnedGainDb = existing?.learnedGainDb,
            eqEnabled = existing?.eqEnabled,
            eqPresetIndex = existing?.eqPresetIndex,
            eqBands = existing?.eqBands,
            updatedAt = System.currentTimeMillis()
        )
        updateCacheAndPersist(stationUuid, updated)

        // Update Compose-facing flow immediately
        val updatedMap = HashMap(_stationGains.value)
        if (normalized == 0f) {
            updatedMap.remove(stationUuid)
        } else {
            updatedMap[stationUuid] = normalized
        }
        _stationGains.value = updatedMap

        // Notify live audio pipeline immediately
        listeners.forEach { it.onStationManualGainChanged(stationUuid, normalized) }
    }

    fun setStationEqProfile(stationUuid: String, profile: StationEqProfile?) {
        if (stationUuid.isBlank()) return
        val existing = cache[stationUuid]
        val updated = StationAudioEntity(
            stationUuid = stationUuid,
            manualGainDb = existing?.manualGainDb ?: 0f,
            learnedGainDb = existing?.learnedGainDb,
            eqEnabled = if (profile != null) true else null,
            eqPresetIndex = profile?.presetIndex,
            eqBands = profile?.let { serializeBands(it.bands) },
            updatedAt = System.currentTimeMillis()
        )
        updateCacheAndPersist(stationUuid, updated)

        val updatedMap = HashMap(_stationEqProfiles.value)
        if (profile == null) {
            updatedMap.remove(stationUuid)
        } else {
            updatedMap[stationUuid] = profile
        }
        _stationEqProfiles.value = updatedMap

        listeners.forEach { it.onStationEqChanged(stationUuid, profile) }
    }

    fun saveLearnedGainDb(stationUuid: String, learnedGainDb: Float) {
        if (stationUuid.isBlank()) return
        val clamped = learnedGainDb.coerceIn(
            VolumeNormalizationAudioProcessor.MIN_AUTO_GAIN_DB,
            VolumeNormalizationAudioProcessor.MAX_AUTO_GAIN_DB
        )
        val existing = cache[stationUuid]
        val updated = StationAudioEntity(
            stationUuid = stationUuid,
            manualGainDb = existing?.manualGainDb ?: 0f,
            learnedGainDb = clamped,
            eqEnabled = existing?.eqEnabled,
            eqPresetIndex = existing?.eqPresetIndex,
            eqBands = existing?.eqBands,
            updatedAt = System.currentTimeMillis()
        )
        updateCacheAndPersist(stationUuid, updated)
    }

    private fun updateCacheAndPersist(stationUuid: String, entity: StationAudioEntity) {
        val isEmpty = abs(entity.manualGainDb) < 0.01f &&
            entity.learnedGainDb == null &&
            entity.eqEnabled != true

        if (isEmpty) {
            cache.remove(stationUuid)
        } else {
            cache[stationUuid] = entity
        }

        scope.launch {
            try {
                if (isEmpty) {
                    dao.deleteByStationUuid(stationUuid)
                } else {
                    dao.upsert(entity)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to persist station audio settings for $stationUuid", e)
            }
        }
    }

    private fun StationAudioEntity.toEqProfileOrNull(): StationEqProfile? {
        if (eqEnabled != true) return null
        return StationEqProfile(
            presetIndex = eqPresetIndex ?: -1,
            bands = parseBands(eqBands)
        )
    }
}
