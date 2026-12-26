package com.ounben.amaradio.backup

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.core.content.edit
import androidx.preference.PreferenceManager
import com.ounben.amaradio.AMARadioApp
import com.ounben.amaradio.alarm.RadioAlarm
import com.ounben.amaradio.alarm.RadioAlarmManager
import com.ounben.amaradio.database.toCustomEntity
import com.ounben.amaradio.database.user.AMARadioUserDatabase
import com.ounben.amaradio.database.user.FavoriteEntity
import com.ounben.amaradio.database.user.FavoriteListEntity
import com.ounben.amaradio.database.user.FavoriteListItemEntity
import com.ounben.amaradio.database.user.FilterTabEntity
import com.ounben.amaradio.database.user.StationAudioEntity
import com.ounben.amaradio.recorder.schedule.RecordingSchedule
import com.ounben.amaradio.recorder.schedule.RecordingScheduleManager
import com.ounben.amaradio.service.SyncWorker
import com.ounben.amaradio.station.DataRadioStation
import com.ounben.amaradio.utils.LocaleUtils
import com.ounben.amaradio.widget.WidgetUpdateHelper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

@Serializable
data class BackupData(
    @SerialName("version") val version: Int = 5,
    @SerialName("createdAt") val createdAt: Long = System.currentTimeMillis(),
    @SerialName("favorites") val favorites: List<DataRadioStation> = emptyList(),
    @SerialName("customStations") val customStations: List<DataRadioStation> = emptyList(),
    @SerialName("filterTabs") val filterTabs: List<FilterTabEntity> = emptyList(),
    @SerialName("favoriteLists") val favoriteLists: List<FavoriteListEntity> = emptyList(),
    @SerialName("favoriteListItems") val favoriteListItems: List<FavoriteListItemEntity> = emptyList(),
    @SerialName("stationAudioSettings") val stationAudioSettings: List<StationAudioEntity> = emptyList(),
    @SerialName("settings") val settings: Map<String, String> = emptyMap(),
    @SerialName("settingTypes") val settingTypes: Map<String, String> = emptyMap(),
    @SerialName("radioAlarms") val radioAlarms: List<RadioAlarm> = emptyList(),
    @SerialName("recordingSchedules") val recordingSchedules: List<RecordingSchedule> = emptyList()
)

data class BackupInspection(
    val version: Int,
    val favoritesCount: Int,
    val customStationsCount: Int,
    val favoriteListsCount: Int,
    val filterTabsCount: Int,
    val settingsCount: Int,
    val radioAlarmsCount: Int = 0,
    val recordingSchedulesCount: Int = 0
)

object BackupManager {

    private const val TAG = "BackupManager"
    private const val MAX_BACKUP_JSON_BYTES = 20L * 1024L * 1024L
    private const val MAX_ICON_BYTES = 10L * 1024L * 1024L
    private const val MAX_TOTAL_ICON_BYTES = 100L * 1024L * 1024L

    internal const val TYPE_STRING = "string"
    internal const val TYPE_BOOLEAN = "boolean"
    internal const val TYPE_INT = "int"
    internal const val TYPE_LONG = "long"
    internal const val TYPE_FLOAT = "float"
    internal const val TYPE_STRING_SET = "string_set"

    /**
     * Device-specific, runtime-state, or legacy-migration preference keys that must not be
     * transferred across devices (filtered on both export and import for v1–v4 compatibility).
     */
    private val EXCLUDED_SETTING_KEYS = setOf(
        "filter_selected_index",
        "player_last_tab_index",
        "recording_saf_tree_uri",
        "user_db_migrated_v1",
        "favourites",
        "history",
        "filter_tabs_json"
    )

    /**
     * Authoritative type registry for all known DefaultSharedPreferences keys.
     * Prevents type corruption (e.g. `ui_scale_level` stored as numeric String `"125"` being
     * restored as Int) even when restoring legacy v1–v4 backups that lack `settingTypes`.
     */
    private val KNOWN_SETTING_TYPES: Map<String, String> = mapOf(
        // Appearance, locale & navigation
        "theme_name" to TYPE_STRING,
        "ui_scale_level" to TYPE_STRING,
        "settings_language" to TYPE_STRING,
        "settings_manual_country_code" to TYPE_STRING,
        "startup_action" to TYPE_STRING,
        "settings_skip_queue_after_restart" to TYPE_STRING,
        "android_auto_layout" to TYPE_STRING,
        "icons_only_favorites_style" to TYPE_BOOLEAN,
        "single_use_tags" to TYPE_BOOLEAN,
        "load_icons" to TYPE_BOOLEAN,
        "settings_show_shuffle_button" to TYPE_BOOLEAN,
        "settings_show_scroll_buttons" to TYPE_BOOLEAN,

        // Playback, network & proxy
        "play_external" to TYPE_BOOLEAN,
        "warn_no_wifi" to TYPE_BOOLEAN,
        "pause_when_noisy" to TYPE_BOOLEAN,
        "auto_resume_on_wired_headset_connection" to TYPE_BOOLEAN,
        "auto_resume_on_bluetooth_a2dp_connection" to TYPE_BOOLEAN,
        "settings_remove_notification_on_stop" to TYPE_BOOLEAN,
        "settings_auto_resume_audio_focus" to TYPE_BOOLEAN,
        "auto_favorite" to TYPE_BOOLEAN,
        "stream_connect_timeout" to TYPE_INT,
        "stream_read_timeout" to TYPE_INT,
        "settings_retry_timeout" to TYPE_INT,
        "settings_retry_delay" to TYPE_INT,
        "settings_resume_within" to TYPE_INT,
        "sleep_timer_default_minutes" to TYPE_INT,
        "proxySettings" to TYPE_STRING,

        // Audio processing & equalizer
        "settings_volume_normalization" to TYPE_BOOLEAN,
        "settings_dynamic_range_compression" to TYPE_STRING,
        "in_app_eq_enabled" to TYPE_BOOLEAN,
        "in_app_eq_preset" to TYPE_INT,
        "in_app_eq_preset_key" to TYPE_STRING,
        "in_app_eq_bands" to TYPE_STRING,

        // Cover art
        "settings_cover_art_provider" to TYPE_STRING,
        "settings_cover_art_last_provider" to TYPE_STRING,

        // Shake gesture
        "settings_shake_action" to TYPE_STRING,
        "settings_shake_random_source" to TYPE_STRING,
        "settings_shake_sensitivity" to TYPE_STRING,
        "settings_shake_in_background" to TYPE_BOOLEAN,
        "settings_shake_ignore_while_recording" to TYPE_BOOLEAN,
        "settings_shake_haptic_feedback" to TYPE_BOOLEAN,

        // Cast & sync / privacy
        "settings_cast_backend" to TYPE_STRING,
        "fcast_last_manual_host" to TYPE_STRING,
        "settings_auto_db_update" to TYPE_BOOLEAN,
        "settings_station_click_counter" to TYPE_BOOLEAN
    )

    private val _filterTabsImportVersion = MutableStateFlow(0L)
    val filterTabsImportVersion: StateFlow<Long> = _filterTabsImportVersion.asStateFlow()

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    internal fun shouldExcludeSettingKey(key: String): Boolean {
        return key.startsWith("last_") ||
            key.startsWith("review_") ||
            key in EXCLUDED_SETTING_KEYS
    }

    internal data class ExportedPreferences(
        val settings: Map<String, String>,
        val settingTypes: Map<String, String>
    )

    internal fun exportPreferencesMap(rawPrefs: Map<String, *>): ExportedPreferences {
        val values = LinkedHashMap<String, String>()
        val types = LinkedHashMap<String, String>()
        rawPrefs.forEach { (key, rawValue) ->
            if (shouldExcludeSettingKey(key) || rawValue == null) return@forEach
            when (rawValue) {
                is Boolean -> {
                    values[key] = rawValue.toString()
                    types[key] = TYPE_BOOLEAN
                }
                is Int -> {
                    values[key] = rawValue.toString()
                    types[key] = TYPE_INT
                }
                is Long -> {
                    values[key] = rawValue.toString()
                    types[key] = TYPE_LONG
                }
                is Float -> {
                    values[key] = rawValue.toString()
                    types[key] = TYPE_FLOAT
                }
                is String -> {
                    values[key] = rawValue
                    types[key] = TYPE_STRING
                }
                is Set<*> -> {
                    val stringList = rawValue.filterIsInstance<String>()
                    values[key] = json.encodeToString(stringList)
                    types[key] = TYPE_STRING_SET
                }
                else -> {
                    values[key] = rawValue.toString()
                    types[key] = TYPE_STRING
                }
            }
        }
        return ExportedPreferences(values, types)
    }

    internal fun resolveSettingType(
        key: String,
        explicitType: String?,
        existingValue: Any?,
        strValue: String
    ): String {
        if (explicitType != null && explicitType in setOf(
                TYPE_STRING, TYPE_BOOLEAN, TYPE_INT, TYPE_LONG, TYPE_FLOAT, TYPE_STRING_SET
            )
        ) {
            return explicitType
        }
        KNOWN_SETTING_TYPES[key]?.let { return it }
        when (existingValue) {
            is String -> return TYPE_STRING
            is Boolean -> return TYPE_BOOLEAN
            is Int -> return TYPE_INT
            is Long -> return TYPE_LONG
            is Float -> return TYPE_FLOAT
            is Set<*> -> return TYPE_STRING_SET
        }
        return when {
            strValue == "true" || strValue == "false" -> TYPE_BOOLEAN
            strValue.toIntOrNull() != null -> TYPE_INT
            else -> TYPE_STRING
        }
    }

    internal fun applyRestoredSetting(
        editor: SharedPreferences.Editor,
        key: String,
        strValue: String,
        resolvedType: String
    ) {
        when (resolvedType) {
            TYPE_BOOLEAN -> {
                if (strValue == "true" || strValue == "false") {
                    editor.putBoolean(key, strValue.toBoolean())
                } else {
                    Log.w(TAG, "Skipping invalid boolean value for '$key': '$strValue'")
                }
            }
            TYPE_INT -> {
                val parsed = strValue.toIntOrNull()
                if (parsed != null) editor.putInt(key, parsed)
                else Log.w(TAG, "Skipping invalid int value for '$key': '$strValue'")
            }
            TYPE_LONG -> {
                val parsed = strValue.toLongOrNull()
                if (parsed != null) editor.putLong(key, parsed)
                else Log.w(TAG, "Skipping invalid long value for '$key': '$strValue'")
            }
            TYPE_FLOAT -> {
                val parsed = strValue.toFloatOrNull()
                if (parsed != null && parsed.isFinite()) editor.putFloat(key, parsed)
                else Log.w(TAG, "Skipping invalid float value for '$key': '$strValue'")
            }
            TYPE_STRING_SET -> {
                try {
                    val parsed = json.decodeFromString<List<String>>(strValue).toSet()
                    editor.putStringSet(key, parsed)
                } catch (t: Throwable) {
                    Log.w(TAG, "Failed decoding string_set for '$key'", t)
                }
            }
            else -> editor.putString(key, strValue)
        }
    }

    internal fun mergeStationAudioEntity(
        existing: StationAudioEntity?,
        incoming: StationAudioEntity
    ): StationAudioEntity {
        if (existing == null) return incoming
        return incoming.copy(
            learnedGainDb = incoming.learnedGainDb ?: existing.learnedGainDb
        )
    }

    /**
     * Validates that [inputStream] is a ZIP archive containing a valid, parseable `backup.json`
     * without modifying any app data or extracting icons.
     */
    suspend fun inspectBackup(inputStream: InputStream): BackupInspection? = withContext(Dispatchers.IO) {
        try {
            ZipInputStream(inputStream.buffered()).use { zipIn ->
                var entry: ZipEntry? = zipIn.nextEntry
                while (entry != null) {
                    val entryName = entry.name
                    try {
                        if (!entry.isDirectory && entryName == "backup.json") {
                            val jsonBytes = readBackupJsonBytes(zipIn) ?: return@withContext null
                            val data = json.decodeFromString<BackupData>(String(jsonBytes, Charsets.UTF_8))
                            return@withContext BackupInspection(
                                version = data.version,
                                favoritesCount = data.favorites.size,
                                customStationsCount = data.customStations.size,
                                favoriteListsCount = data.favoriteLists.size,
                                filterTabsCount = data.filterTabs.size,
                                settingsCount = data.settings.count { !shouldExcludeSettingKey(it.key) },
                                radioAlarmsCount = data.radioAlarms.size,
                                recordingSchedulesCount = data.recordingSchedules.size
                            )
                        }
                    } finally {
                        runCatching { zipIn.closeEntry() }
                    }
                    entry = zipIn.nextEntry
                }
            }
            null
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.w(TAG, "Backup inspection failed", t)
            null
        }
    }

    suspend fun exportBackup(context: Context, outputStream: OutputStream): Boolean = withContext(Dispatchers.IO) {
        try {
            val app = context.applicationContext as? AMARadioApp
            if (app == null) {
                Log.e(TAG, "Export backup failed: applicationContext is not AMARadioApp")
                return@withContext false
            }
            val userDb = AMARadioUserDatabase.getDatabase(app)

            val favorites = app.favouriteManager.getOrderedStationsFromDb()
            val customStations = app.customStationManager.getOrderedStationsFromDb()
            val filterTabs = userDb.filterTabDao().getAllTabs()
            app.favoriteListManager.awaitLoaded()
            app.favoriteListManager.awaitPendingPersistence()
            val favoriteLists = userDb.favoriteListDao().getAllLists()
            val favoriteListItems = userDb.favoriteListDao().getAllItems()
            val stationAudioSettings = userDb.stationAudioDao().getAll()

            val exportedPrefs = try {
                val sharedPref = PreferenceManager.getDefaultSharedPreferences(app)
                exportPreferencesMap(sharedPref.all)
            } catch (t: Throwable) {
                Log.w(TAG, "Failed to read SharedPreferences for backup export", t)
                ExportedPreferences(emptyMap(), emptyMap())
            }

            val radioAlarms = try {
                RadioAlarmManager.getInstance(app).getAllAlarmsForBackup()
            } catch (t: Throwable) {
                Log.w(TAG, "Failed to read radio alarms for backup export", t)
                emptyList()
            }

            val recordingSchedules = try {
                RecordingScheduleManager.getInstance(app).getAllSchedulesForBackup()
            } catch (t: Throwable) {
                Log.w(TAG, "Failed to read recording schedules for backup export", t)
                emptyList()
            }

            val backupData = BackupData(
                version = 5,
                createdAt = System.currentTimeMillis(),
                favorites = favorites,
                customStations = customStations,
                filterTabs = filterTabs,
                favoriteLists = favoriteLists,
                favoriteListItems = favoriteListItems,
                stationAudioSettings = stationAudioSettings,
                settings = exportedPrefs.settings,
                settingTypes = exportedPrefs.settingTypes,
                radioAlarms = radioAlarms,
                recordingSchedules = recordingSchedules
            )

            val jsonString = json.encodeToString(backupData)
            var exportedIcons = 0

            ZipOutputStream(outputStream.buffered()).use { zipOut ->
                // 1. Write backup.json
                val jsonEntry = ZipEntry("backup.json")
                zipOut.putNextEntry(jsonEntry)
                zipOut.write(jsonString.toByteArray(Charsets.UTF_8))
                zipOut.closeEntry()

                // 2. Export custom station icons
                val iconDir = File(app.filesDir, "station_icons")
                if (iconDir.exists() && iconDir.isDirectory) {
                    val iconDirCanonical = iconDir.canonicalPath
                    val allUuids = (favorites.map { it.StationUuid } + customStations.map { it.StationUuid }).toSet()
                    allUuids.forEach { uuid ->
                        if (uuid.isBlank() || uuid.contains('/') || uuid.contains('\\') || uuid == "." || uuid == "..") {
                            Log.w(TAG, "Skipping icon export for unsafe UUID: $uuid")
                            return@forEach
                        }
                        val iconFile = File(iconDir, "$uuid.jpg")
                        if (iconFile.isFile && iconFile.canRead()) {
                            var entryOpened = false
                            try {
                                if (!iconFile.canonicalPath.startsWith("$iconDirCanonical${File.separator}")) {
                                    Log.w(TAG, "Skipping icon outside station_icons dir for UUID: $uuid")
                                    return@forEach
                                }
                                val iconEntry = ZipEntry("icons/$uuid.jpg")
                                zipOut.putNextEntry(iconEntry)
                                entryOpened = true
                                FileInputStream(iconFile).use { fis ->
                                    fis.copyTo(zipOut)
                                }
                                exportedIcons++
                            } catch (e: CancellationException) {
                                throw e
                            } catch (t: Throwable) {
                                Log.e(TAG, "Failed to zip icon $uuid", t)
                            } finally {
                                if (entryOpened) {
                                    try {
                                        zipOut.closeEntry()
                                    } catch (t: Throwable) {
                                        Log.w(TAG, "Failed to close zip entry for icon $uuid", t)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Log.i(
                TAG,
                "Exported backup v5: favorites=${favorites.size}, custom=${customStations.size}, " +
                    "lists=${favoriteLists.size}, settings=${exportedPrefs.settings.size}, " +
                    "alarms=${radioAlarms.size}, schedules=${recordingSchedules.size}, icons=$exportedIcons"
            )
            true
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.e(TAG, "Export backup failed", t)
            false
        }
    }

    suspend fun importBackup(context: Context, inputStream: InputStream): Boolean = withContext(Dispatchers.IO) {
        try {
            val app = context.applicationContext as? AMARadioApp
            if (app == null) {
                Log.e(TAG, "Import backup failed: applicationContext is not AMARadioApp")
                return@withContext false
            }
            val iconDir = File(app.filesDir, "station_icons")
            if (!iconDir.exists() && !iconDir.mkdirs()) {
                Log.w(TAG, "Could not create station_icons directory: ${iconDir.absolutePath}")
            }
            val iconDirCanonical = try {
                iconDir.canonicalPath
            } catch (t: Throwable) {
                Log.w(TAG, "Failed to resolve canonical path for station_icons", t)
                null
            }

            var backupData: BackupData? = null
            var importedIcons = 0
            var totalIconBytes = 0L

            ZipInputStream(inputStream.buffered()).use { zipIn ->
                var entry: ZipEntry? = zipIn.nextEntry
                while (entry != null) {
                    val entryName = entry.name
                    try {
                        if (!entry.isDirectory && entryName == "backup.json") {
                            val jsonBytes = readBackupJsonBytes(zipIn)
                            if (jsonBytes == null) {
                                Log.e(TAG, "Import backup rejected: backup.json exceeds $MAX_BACKUP_JSON_BYTES bytes")
                                return@withContext false
                            }
                            val jsonText = String(jsonBytes, Charsets.UTF_8)
                            backupData = json.decodeFromString<BackupData>(jsonText)
                        } else if (!entry.isDirectory && entryName.startsWith("icons/") && iconDirCanonical != null) {
                            val fileName = File(entryName).name
                            val isSafeName = fileName.endsWith(".jpg") &&
                                !fileName.contains('/') &&
                                !fileName.contains('\\') &&
                                fileName != "." &&
                                fileName != ".."
                            if (!isSafeName) {
                                Log.w(TAG, "Skipping unsafe icon entry in backup: $entryName")
                            } else if (totalIconBytes >= MAX_TOTAL_ICON_BYTES) {
                                Log.w(TAG, "Skipping icon $fileName: total icon extraction limit reached")
                            } else {
                                val targetFile = File(iconDir, fileName)
                                try {
                                    if (!targetFile.canonicalPath.startsWith("$iconDirCanonical${File.separator}")) {
                                        Log.w(TAG, "Rejected Zip Slip icon entry: $entryName")
                                    } else {
                                        val remaining = (MAX_TOTAL_ICON_BYTES - totalIconBytes).coerceAtMost(MAX_ICON_BYTES)
                                        val written = copyLimitedToFile(zipIn, targetFile, remaining)
                                        totalIconBytes += written
                                        importedIcons++
                                    }
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (t: Throwable) {
                                    Log.w(TAG, "Failed to extract icon $fileName from backup", t)
                                    try {
                                        if (targetFile.exists()) targetFile.delete()
                                    } catch (dt: Throwable) {
                                        Log.w(TAG, "Failed to clean up partial icon $fileName", dt)
                                    }
                                }
                            }
                        }
                    } finally {
                        try {
                            zipIn.closeEntry()
                        } catch (t: Throwable) {
                            Log.w(TAG, "Failed to close zip entry '$entryName'", t)
                        }
                    }
                    entry = zipIn.nextEntry
                }
            }

            val data = backupData
            if (data == null) {
                Log.w(TAG, "Import backup aborted: archive does not contain backup.json")
                return@withContext false
            }

            val userDb = AMARadioUserDatabase.getDatabase(app)

            // 1. Restore Custom Stations synchronously (upsert existing UUIDs, append new ones)
            if (data.customStations.isNotEmpty()) {
                try {
                    val customDao = userDb.customStationDao()
                    val existingByUuid = customDao.getAllCustomStations().associateBy { it.StationUuid }
                    var nextOrder = (customDao.getMaxOrder() ?: -1) + 1
                    val toUpsert = data.customStations.mapNotNull { station ->
                        if (station.StationUuid.isBlank()) return@mapNotNull null
                        val existing = existingByUuid[station.StationUuid]
                        if (existing != null) {
                            station.toCustomEntity(existing.displayOrder).copy(addedAt = existing.addedAt)
                        } else {
                            station.toCustomEntity(nextOrder++)
                        }
                    }
                    if (toUpsert.isNotEmpty()) {
                        customDao.insertAll(toUpsert)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    Log.e(TAG, "Failed to restore custom stations", t)
                }
            }

            // 2. Restore Favorites synchronously (preserve existing order, append new ones)
            if (data.favorites.isNotEmpty()) {
                try {
                    val favoriteDao = userDb.favoriteDao()
                    val existingUuids = favoriteDao.getAllFavorites().mapTo(HashSet()) { it.StationUuid }
                    var nextOrder = (favoriteDao.getMaxOrder() ?: -1) + 1
                    val toInsert = data.favorites.mapNotNull { station ->
                        if (station.StationUuid.isBlank() || station.StationUuid in existingUuids) {
                            return@mapNotNull null
                        }
                        existingUuids.add(station.StationUuid)
                        station.toFavoriteEntityForBackup(nextOrder++)
                    }
                    if (toInsert.isNotEmpty()) {
                        favoriteDao.insertAll(toInsert)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    Log.e(TAG, "Failed to restore favorites", t)
                }
            }

            // 3. Restore Custom Filter Tabs
            if (data.filterTabs.isNotEmpty()) {
                try {
                    userDb.filterTabDao().updateAllTabs(data.filterTabs)
                    com.ounben.amaradio.service.PlaybackSource.clearFilterCache()
                    _filterTabsImportVersion.update { it + 1L }
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    Log.e(TAG, "Failed to restore custom filter tabs", t)
                }
            }

            // 3b. Restore Favorite Playlists (v3+, upsert names & item order)
            if (data.favoriteLists.isNotEmpty()) {
                try {
                    val favoriteListDao = userDb.favoriteListDao()
                    data.favoriteLists.forEach { list ->
                        favoriteListDao.insertList(list)
                    }
                    if (data.favoriteListItems.isNotEmpty()) {
                        val validListIds = favoriteListDao.getAllLists().mapTo(HashSet()) { it.id }
                        val validItems = data.favoriteListItems.filter { it.listId in validListIds }
                        if (validItems.isNotEmpty()) {
                            favoriteListDao.insertItems(validItems)
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    Log.e(TAG, "Failed to restore favorite playlists", t)
                }
            }

            // 3c. Restore Per-Station Audio Settings (v4+, merge/upsert so manual gain/EQ/DRC aren't dropped)
            if (data.stationAudioSettings.isNotEmpty()) {
                try {
                    val audioDao = userDb.stationAudioDao()
                    val existingByUuid = audioDao.getAll().associateBy { it.stationUuid }
                    data.stationAudioSettings.forEach { incoming ->
                        if (incoming.stationUuid.isNotBlank()) {
                            val merged = mergeStationAudioEntity(existingByUuid[incoming.stationUuid], incoming)
                            audioDao.upsert(merged)
                        }
                    }
                    app.stationAudioManager.reloadFromDb()
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    Log.e(TAG, "Failed to restore per-station audio settings", t)
                }
            }

            // 4. Restore App Settings (type-safe, excluding device-specific/runtime keys)
            var restoredLanguage: String? = null
            var restoredProxy = false
            var restoredAutoDbUpdate = false
            var restoredEqPref = false
            if (data.settings.isNotEmpty()) {
                try {
                    val sharedPref = PreferenceManager.getDefaultSharedPreferences(app)
                    val existingPrefs = try {
                        sharedPref.all
                    } catch (t: Throwable) {
                        Log.w(TAG, "Failed to inspect existing SharedPreferences before restore", t)
                        emptyMap()
                    }
                    sharedPref.edit {
                        data.settings.forEach { (key, strValue) ->
                            if (shouldExcludeSettingKey(key)) return@forEach
                            try {
                                val resolvedType = resolveSettingType(
                                    key = key,
                                    explicitType = data.settingTypes[key],
                                    existingValue = existingPrefs[key],
                                    strValue = strValue
                                )
                                applyRestoredSetting(this, key, strValue, resolvedType)
                                when (key) {
                                    "settings_language" -> restoredLanguage = strValue
                                    "proxySettings" -> restoredProxy = true
                                    "settings_auto_db_update" -> restoredAutoDbUpdate = true
                                    "in_app_eq_enabled", "in_app_eq_preset", "in_app_eq_preset_key", "in_app_eq_bands" ->
                                        restoredEqPref = true
                                }
                            } catch (t: Throwable) {
                                Log.w(TAG, "Failed to restore setting '$key'", t)
                            }
                        }
                    }
                } catch (t: Throwable) {
                    Log.e(TAG, "Failed to restore app settings", t)
                }
            }

            // 5. Restore Radio Alarms (v5+)
            var restoredAlarms = 0
            if (data.radioAlarms.isNotEmpty()) {
                try {
                    restoredAlarms = RadioAlarmManager.getInstance(app).restoreAlarmsFromBackup(data.radioAlarms)
                } catch (t: Throwable) {
                    Log.e(TAG, "Failed to restore radio alarms", t)
                }
            }

            // 6. Restore Recording Schedules (v5+)
            var restoredSchedules = 0
            if (data.recordingSchedules.isNotEmpty()) {
                try {
                    restoredSchedules = RecordingScheduleManager.getInstance(app)
                        .restoreSchedulesFromBackup(data.recordingSchedules)
                } catch (t: Throwable) {
                    Log.e(TAG, "Failed to restore recording schedules", t)
                }
            }

            // 7. Apply immediate post-restore side effects so changes take effect without restart
            if (restoredProxy) {
                try {
                    app.rebuildHttpClient()
                } catch (t: Throwable) {
                    Log.w(TAG, "Failed rebuilding HTTP client after proxy restore", t)
                }
            }
            if (restoredAutoDbUpdate) {
                try {
                    SyncWorker.enqueue(app)
                } catch (t: Throwable) {
                    Log.w(TAG, "Failed updating SyncWorker after restore", t)
                }
            }
            if (restoredEqPref || data.stationAudioSettings.isNotEmpty()) {
                try {
                    app.inAppEqualizerManager.reloadFromPreferences()
                } catch (t: Throwable) {
                    Log.w(TAG, "Failed reloading equalizer after restore", t)
                }
            }
            restoredLanguage?.let { lang ->
                try {
                    withContext(Dispatchers.Main) {
                        LocaleUtils.applyLocale(lang)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    Log.w(TAG, "Failed applying restored locale '$lang'", t)
                }
            }
            try {
                WidgetUpdateHelper.refreshAllWidgets(app)
            } catch (t: Throwable) {
                Log.w(TAG, "Failed refreshing widgets after restore", t)
            }

            Log.i(
                TAG,
                "Imported backup v${data.version}: favorites=${data.favorites.size}, " +
                    "custom=${data.customStations.size}, lists=${data.favoriteLists.size}, " +
                    "alarms=$restoredAlarms, schedules=$restoredSchedules, icons=$importedIcons"
            )
            true
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.e(TAG, "Import backup failed", t)
            false
        }
    }

    private fun DataRadioStation.toFavoriteEntityForBackup(displayOrder: Int): FavoriteEntity {
        return FavoriteEntity(
            StationUuid = this.StationUuid,
            Name = this.Name,
            Url = this.StreamUrl,
            Homepage = this.HomePageUrl,
            Favicon = this.IconUrl,
            Country = this.Country,
            CountryCode = this.CountryCode,
            Tags = this.TagsAll,
            Language = this.Language,
            Votes = this.Votes,
            Subcountry = this.State,
            clickcount = this.ClickCount,
            ClickTrend = this.ClickTrend,
            Codec = this.Codec,
            Bitrate = this.Bitrate,
            LastChangeTime = this.LastChangeTime,
            Creation = this.Creation,
            ChangeUuid = this.ChangeUuid,
            LastCheckOkTime = this.LastCheckOkTime,
            displayOrder = displayOrder
        )
    }

    private fun readBackupJsonBytes(input: InputStream): ByteArray? {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read == -1) break
            total += read
            if (total > MAX_BACKUP_JSON_BYTES) return null
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    private fun copyLimitedToFile(input: InputStream, targetFile: File, maxBytes: Long): Long {
        var total = 0L
        FileOutputStream(targetFile).use { fos ->
            val buffer = ByteArray(8192)
            while (true) {
                val read = input.read(buffer)
                if (read == -1) break
                total += read
                if (total > maxBytes) {
                    throw IOException("Icon entry exceeded max size of $maxBytes bytes")
                }
                fos.write(buffer, 0, read)
            }
        }
        return total
    }
}
