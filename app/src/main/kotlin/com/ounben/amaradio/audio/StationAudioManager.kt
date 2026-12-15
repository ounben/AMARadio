package com.ounben.amaradio.audio

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.core.content.edit
import androidx.preference.PreferenceManager
import com.ounben.amaradio.Utils
import com.ounben.amaradio.database.user.AMARadioUserDatabase
import com.ounben.amaradio.database.user.StationAudioDao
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
        fun onGlobalDrcModeChanged(mode: DynamicRangeCompressionMode) {}
        fun onStationDrcChanged(stationUuid: String, mode: DynamicRangeCompressionMode?) {}
        fun onSettingsLoaded() {}
    }

    companion object {
        private const val TAG = "StationAudioManager"
        const val PREF_VOLUME_NORMALIZATION = "settings_volume_normalization"
        const val PREF_DYNAMIC_RANGE_COMPRESSION = "settings_dynamic_range_compression"

        fun normalizeGainStep(gainDb: Float): Float {
            if (gainDb.isNaN()) return 0f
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

        internal fun isEntityEmpty(entity: StationAudioEntity): Boolean {
            return abs(entity.manualGainDb) < 0.01f &&
                entity.learnedGainDb == null &&
                entity.eqEnabled != true &&
                entity.drcMode.isNullOrBlank()
        }
    }

    private val appContext = context.applicationContext ?: context
    private val sharedPref: SharedPreferences? = try {
        PreferenceManager.getDefaultSharedPreferences(appContext)
    } catch (t: Throwable) {
        Log.e(TAG, "Failed to obtain default SharedPreferences", t)
        null
    }

    @Volatile
    private var cachedDao: StationAudioDao? = null

    private fun getDaoOrNull(): StationAudioDao? {
        cachedDao?.let { return it }
        return try {
            AMARadioUserDatabase.getDatabase(appContext).stationAudioDao().also {
                cachedDao = it
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to obtain StationAudioDao", t)
            null
        }
    }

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

    private val _stationDrcModes = MutableStateFlow<Map<String, DynamicRangeCompressionMode>>(emptyMap())
    val stationDrcModes: StateFlow<Map<String, DynamicRangeCompressionMode>> = _stationDrcModes.asStateFlow()

    private val _isAutoNormalizationEnabled = MutableStateFlow(
        try {
            sharedPref?.getBoolean(PREF_VOLUME_NORMALIZATION, false) ?: false
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to read initial volume normalization preference", t)
            false
        }
    )
    val isAutoNormalizationEnabled: StateFlow<Boolean> = _isAutoNormalizationEnabled.asStateFlow()

    private val _globalDrcMode = MutableStateFlow(
        try {
            DynamicRangeCompressionMode.fromPrefValue(
                sharedPref?.getString(PREF_DYNAMIC_RANGE_COMPRESSION, DynamicRangeCompressionMode.OFF.prefValue)
            )
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to read initial DRC preference", t)
            DynamicRangeCompressionMode.OFF
        }
    )
    val globalDrcMode: StateFlow<DynamicRangeCompressionMode> = _globalDrcMode.asStateFlow()

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
        if (key == PREF_VOLUME_NORMALIZATION || key == null) {
            val enabled = try {
                prefs.getBoolean(PREF_VOLUME_NORMALIZATION, false)
            } catch (t: Throwable) {
                Log.w(TAG, "Failed to read volume normalization preference", t)
                null
            }
            if (enabled != null && _isAutoNormalizationEnabled.value != enabled) {
                _isAutoNormalizationEnabled.value = enabled
                notifyListeners("onAutoNormalizationChanged") {
                    it.onAutoNormalizationChanged(enabled)
                }
            }
        }
        if (key == PREF_DYNAMIC_RANGE_COMPRESSION || key == null) {
            val mode = try {
                DynamicRangeCompressionMode.fromPrefValue(
                    prefs.getString(PREF_DYNAMIC_RANGE_COMPRESSION, DynamicRangeCompressionMode.OFF.prefValue)
                )
            } catch (t: Throwable) {
                Log.w(TAG, "Failed to read DRC preference", t)
                null
            }
            if (mode != null && _globalDrcMode.value != mode) {
                if (Utils.isDebug) Log.d(TAG, "Preference changed global DRC mode: ${_globalDrcMode.value} -> $mode")
                _globalDrcMode.value = mode
                notifyListeners("onGlobalDrcModeChanged") {
                    it.onGlobalDrcModeChanged(mode)
                }
            }
        }
    }

    init {
        try {
            sharedPref?.registerOnSharedPreferenceChangeListener(prefListener)
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to register SharedPreferences listener", t)
        }
        reloadFromDb()
    }

    fun reloadFromDb() {
        scope.launch {
            try {
                val dao = getDaoOrNull() ?: return@launch
                val all = dao.getAll()
                cache.clear()
                val manualMap = HashMap<String, Float>(all.size)
                val eqMap = HashMap<String, StationEqProfile>()
                val drcMap = HashMap<String, DynamicRangeCompressionMode>()
                all.forEach { entity ->
                    if (entity.stationUuid.isBlank()) return@forEach
                    cache[entity.stationUuid] = entity
                    if (entity.manualGainDb.isFinite() && abs(entity.manualGainDb) >= 0.01f) {
                        manualMap[entity.stationUuid] = entity.manualGainDb
                    }
                    entity.toEqProfileOrNull()?.let { profile ->
                        eqMap[entity.stationUuid] = profile
                    }
                    entity.toDrcModeOrNull()?.let { mode ->
                        drcMap[entity.stationUuid] = mode
                    }
                }
                _stationGains.value = manualMap
                _stationEqProfiles.value = eqMap
                _stationDrcModes.value = drcMap
                if (Utils.isDebug) {
                    Log.d(
                        TAG,
                        "Loaded station audio settings from DB: total=${all.size}, " +
                            "gains=${manualMap.size}, eq=${eqMap.size}, drc=${drcMap.size}"
                    )
                }
                notifyListeners("onSettingsLoaded") {
                    it.onSettingsLoaded()
                }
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
        val gain = cache[stationUuid]?.manualGainDb ?: 0f
        return if (gain.isFinite()) gain else 0f
    }

    fun getLearnedGainDb(stationUuid: String?): Float? {
        if (stationUuid.isNullOrBlank()) return null
        return cache[stationUuid]?.learnedGainDb?.takeIf { it.isFinite() }
    }

    fun getStationEqProfile(stationUuid: String?): StationEqProfile? {
        if (stationUuid.isNullOrBlank()) return null
        return cache[stationUuid]?.toEqProfileOrNull()
    }

    fun getStationDrcMode(stationUuid: String?): DynamicRangeCompressionMode? {
        if (stationUuid.isNullOrBlank()) return null
        return cache[stationUuid]?.toDrcModeOrNull()
    }

    fun getEffectiveDrcMode(stationUuid: String?): DynamicRangeCompressionMode {
        return getStationDrcMode(stationUuid) ?: _globalDrcMode.value
    }

    fun setAutoNormalizationEnabled(enabled: Boolean) {
        try {
            sharedPref?.edit { putBoolean(PREF_VOLUME_NORMALIZATION, enabled) }
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to persist volume normalization preference", t)
        }
        if (_isAutoNormalizationEnabled.value != enabled) {
            _isAutoNormalizationEnabled.value = enabled
            notifyListeners("onAutoNormalizationChanged") {
                it.onAutoNormalizationChanged(enabled)
            }
        }
    }

    fun setGlobalDrcMode(mode: DynamicRangeCompressionMode) {
        if (Utils.isDebug) Log.d(TAG, "setGlobalDrcMode: ${_globalDrcMode.value} -> $mode")
        try {
            sharedPref?.edit { putString(PREF_DYNAMIC_RANGE_COMPRESSION, mode.prefValue) }
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to persist global DRC preference (mode=$mode)", t)
        }
        if (_globalDrcMode.value != mode) {
            _globalDrcMode.value = mode
            notifyListeners("onGlobalDrcModeChanged") {
                it.onGlobalDrcModeChanged(mode)
            }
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
            drcMode = existing?.drcMode,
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
        notifyListeners("onStationManualGainChanged") {
            it.onStationManualGainChanged(stationUuid, normalized)
        }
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
            drcMode = existing?.drcMode,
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

        notifyListeners("onStationEqChanged") {
            it.onStationEqChanged(stationUuid, profile)
        }
    }

    fun setStationDrcMode(stationUuid: String, mode: DynamicRangeCompressionMode?) {
        if (stationUuid.isBlank()) {
            Log.w(TAG, "Ignoring setStationDrcMode with blank stationUuid (mode=$mode)")
            return
        }
        if (Utils.isDebug) Log.d(TAG, "setStationDrcMode: stationUuid=$stationUuid, mode=$mode")
        try {
            val existing = cache[stationUuid]
            val updated = StationAudioEntity(
                stationUuid = stationUuid,
                manualGainDb = existing?.manualGainDb ?: 0f,
                learnedGainDb = existing?.learnedGainDb,
                eqEnabled = existing?.eqEnabled,
                eqPresetIndex = existing?.eqPresetIndex,
                eqBands = existing?.eqBands,
                drcMode = mode?.prefValue,
                updatedAt = System.currentTimeMillis()
            )
            updateCacheAndPersist(stationUuid, updated)

            val updatedMap = HashMap(_stationDrcModes.value)
            if (mode == null) {
                updatedMap.remove(stationUuid)
            } else {
                updatedMap[stationUuid] = mode
            }
            _stationDrcModes.value = updatedMap

            notifyListeners("onStationDrcChanged") {
                it.onStationDrcChanged(stationUuid, mode)
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to update station DRC mode for $stationUuid (mode=$mode)", t)
        }
    }

    fun saveLearnedGainDb(stationUuid: String, learnedGainDb: Float) {
        if (stationUuid.isBlank()) return
        if (!learnedGainDb.isFinite()) {
            Log.w(TAG, "Ignoring non-finite learned gain ($learnedGainDb) for $stationUuid")
            return
        }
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
            drcMode = existing?.drcMode,
            updatedAt = System.currentTimeMillis()
        )
        updateCacheAndPersist(stationUuid, updated)
    }

    private inline fun notifyListeners(callbackName: String, action: (Listener) -> Unit) {
        listeners.forEach { listener ->
            try {
                action(listener)
            } catch (t: Throwable) {
                Log.w(TAG, "Listener failed in $callbackName", t)
            }
        }
    }

    private fun updateCacheAndPersist(stationUuid: String, entity: StationAudioEntity) {
        val isEmpty = isEntityEmpty(entity)

        if (isEmpty) {
            cache.remove(stationUuid)
        } else {
            cache[stationUuid] = entity
        }

        scope.launch {
            try {
                val dao = getDaoOrNull() ?: return@launch
                if (isEmpty) {
                    dao.deleteByStationUuid(stationUuid)
                } else {
                    dao.upsert(entity)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to persist station audio settings for $stationUuid", t)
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

    private fun StationAudioEntity.toDrcModeOrNull(): DynamicRangeCompressionMode? {
        return DynamicRangeCompressionMode.fromOverrideOrNull(drcMode)
    }
}
