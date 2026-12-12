package com.ounben.amaradio.backup

import android.content.Context
import android.util.Log
import androidx.core.content.edit
import androidx.preference.PreferenceManager
import com.ounben.amaradio.AMARadioApp
import com.ounben.amaradio.database.user.AMARadioUserDatabase
import com.ounben.amaradio.database.user.FavoriteListEntity
import com.ounben.amaradio.database.user.FavoriteListItemEntity
import com.ounben.amaradio.database.user.FilterTabEntity
import com.ounben.amaradio.database.user.StationAudioEntity
import com.ounben.amaradio.station.DataRadioStation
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
    @SerialName("version") val version: Int = 4,
    @SerialName("createdAt") val createdAt: Long = System.currentTimeMillis(),
    @SerialName("favorites") val favorites: List<DataRadioStation> = emptyList(),
    @SerialName("customStations") val customStations: List<DataRadioStation> = emptyList(),
    @SerialName("filterTabs") val filterTabs: List<FilterTabEntity> = emptyList(),
    @SerialName("favoriteLists") val favoriteLists: List<FavoriteListEntity> = emptyList(),
    @SerialName("favoriteListItems") val favoriteListItems: List<FavoriteListItemEntity> = emptyList(),
    @SerialName("stationAudioSettings") val stationAudioSettings: List<StationAudioEntity> = emptyList(),
    @SerialName("settings") val settings: Map<String, String> = emptyMap()
)

object BackupManager {

    private const val TAG = "BackupManager"
    private const val MAX_BACKUP_JSON_BYTES = 20L * 1024L * 1024L
    private const val MAX_ICON_BYTES = 10L * 1024L * 1024L
    private const val MAX_TOTAL_ICON_BYTES = 100L * 1024L * 1024L

    private val _filterTabsImportVersion = MutableStateFlow(0L)
    val filterTabsImportVersion: StateFlow<Long> = _filterTabsImportVersion.asStateFlow()

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    suspend fun exportBackup(context: Context, outputStream: OutputStream): Boolean = withContext(Dispatchers.IO) {
        try {
            val app = context.applicationContext as? AMARadioApp
            if (app == null) {
                Log.e(TAG, "Export backup failed: applicationContext is not AMARadioApp")
                return@withContext false
            }
            val userDb = AMARadioUserDatabase.getDatabase(app)

            val favorites = app.favouriteManager.getList()
            val customStations = app.customStationManager.getList()
            val filterTabs = userDb.filterTabDao().getAllTabs()
            val favoriteLists = userDb.favoriteListDao().getAllLists()
            val favoriteListItems = userDb.favoriteListDao().getAllItems()
            val stationAudioSettings = userDb.stationAudioDao().getAll()

            // Filter out temporary runtime keys
            val exportedSettings = try {
                val sharedPref = PreferenceManager.getDefaultSharedPreferences(app)
                sharedPref.all
                    .filterKeys { key ->
                        !key.startsWith("last_") && key != "filter_selected_index"
                    }
                    .mapValues { it.value?.toString() ?: "" }
            } catch (t: Throwable) {
                Log.w(TAG, "Failed to read SharedPreferences for backup export", t)
                emptyMap()
            }

            val backupData = BackupData(
                version = 4,
                createdAt = System.currentTimeMillis(),
                favorites = favorites,
                customStations = customStations,
                filterTabs = filterTabs,
                favoriteLists = favoriteLists,
                favoriteListItems = favoriteListItems,
                stationAudioSettings = stationAudioSettings,
                settings = exportedSettings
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
                "Exported backup: favorites=${favorites.size}, custom=${customStations.size}, " +
                    "lists=${favoriteLists.size}, icons=$exportedIcons"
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

            // 1. Restore Custom Stations sequentially
            if (data.customStations.isNotEmpty()) {
                try {
                    val newCustom = data.customStations.filter { !app.customStationManager.has(it.StationUuid) }
                    if (newCustom.isNotEmpty()) {
                        app.customStationManager.addMultiple(newCustom)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    Log.e(TAG, "Failed to restore custom stations", t)
                }
            }

            // 2. Restore Favorites sequentially
            if (data.favorites.isNotEmpty()) {
                try {
                    val newFavs = data.favorites.filter { !app.favouriteManager.has(it.StationUuid) }
                    if (newFavs.isNotEmpty()) {
                        app.favouriteManager.addMultiple(newFavs)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    Log.e(TAG, "Failed to restore favorites", t)
                }
            }

            val userDb = AMARadioUserDatabase.getDatabase(app)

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

            // 3b. Restore Favorite Playlists (v3+, backward-compatible with v1/v2)
            if (data.favoriteLists.isNotEmpty()) {
                try {
                    val favoriteListDao = userDb.favoriteListDao()
                    favoriteListDao.insertListsIgnore(data.favoriteLists)
                    if (data.favoriteListItems.isNotEmpty()) {
                        val validListIds = favoriteListDao.getAllLists().mapTo(HashSet()) { it.id }
                        val validItems = data.favoriteListItems.filter { it.listId in validListIds }
                        if (validItems.isNotEmpty()) {
                            favoriteListDao.insertItemsIgnore(validItems)
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    Log.e(TAG, "Failed to restore favorite playlists", t)
                }
            }

            // 3c. Restore Per-Station Audio Gain Settings (v4+, backward-compatible with v1-v3)
            if (data.stationAudioSettings.isNotEmpty()) {
                try {
                    userDb.stationAudioDao().insertAllIgnore(data.stationAudioSettings)
                    app.stationAudioManager.reloadFromDb()
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    Log.e(TAG, "Failed to restore per-station audio settings", t)
                }
            }

            // 4. Restore App Settings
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
                            try {
                                val existing = existingPrefs[key]
                                when {
                                    existing is Float && strValue.toFloatOrNull() != null ->
                                        putFloat(key, strValue.toFloat())
                                    existing is Long && strValue.toLongOrNull() != null ->
                                        putLong(key, strValue.toLong())
                                    strValue == "true" || strValue == "false" ->
                                        putBoolean(key, strValue.toBoolean())
                                    strValue.toIntOrNull() != null ->
                                        putInt(key, strValue.toInt())
                                    else ->
                                        putString(key, strValue)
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

            Log.i(
                TAG,
                "Imported backup v${data.version}: favorites=${data.favorites.size}, " +
                    "custom=${data.customStations.size}, lists=${data.favoriteLists.size}, icons=$importedIcons"
            )
            true
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.e(TAG, "Import backup failed", t)
            false
        }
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
