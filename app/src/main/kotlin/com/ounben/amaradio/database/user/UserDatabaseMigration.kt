package com.ounben.amaradio.database.user

import android.content.Context
import android.util.Log
import androidx.preference.PreferenceManager
import com.ounben.amaradio.database.AMARadioDatabase
import com.ounben.amaradio.station.DataRadioStation
import com.ounben.amaradio.ui.FilterTabItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.util.Date

object UserDatabaseMigration {
    private const val TAG = "Migration"
    private const val PREF_MIGRATION_DONE = "user_db_migration_done_v1"

    private val json = Json { ignoreUnknownKeys = true }

    suspend fun migrateIfNeeded(context: Context) = withContext(Dispatchers.IO) {
        try {
            val appContext = context.applicationContext ?: context
            val sharedPref = PreferenceManager.getDefaultSharedPreferences(appContext)
            val alreadyDone = try {
                sharedPref.getBoolean(PREF_MIGRATION_DONE, false)
            } catch (t: Throwable) {
                Log.w(TAG, "Failed to read $PREF_MIGRATION_DONE flag", t)
                false
            }
            if (alreadyDone) {
                return@withContext
            }

            Log.i(TAG, "Starting migration to UserDatabase...")
            val userDb = AMARadioUserDatabase.getDatabase(appContext)
            val catalogDb = AMARadioDatabase.getDatabase(appContext)

            // 1. Migrate Favorites
            try {
                val favJson = sharedPref.getString("favourites", null)
                if (!favJson.isNullOrEmpty()) {
                    val stations = DataRadioStation.DecodeJson(favJson)
                    var migratedCount = 0
                    stations?.forEachIndexed { index, station ->
                        try {
                            userDb.favoriteDao().insert(station.toFavoriteEntity(index))
                            migratedCount++
                        } catch (e: CancellationException) {
                            throw e
                        } catch (t: Throwable) {
                            Log.w(TAG, "Failed to migrate favorite station uuid=${station.StationUuid}", t)
                        }
                    }
                    Log.d(TAG, "Migrated $migratedCount favorites")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to migrate favorites", t)
            }

            // 2. Migrate History
            try {
                val historyJson = sharedPref.getString("history", null)
                if (!historyJson.isNullOrEmpty()) {
                    val stations = DataRadioStation.DecodeJson(historyJson)
                    val baseTime = System.currentTimeMillis()
                    var migratedCount = 0
                    stations?.forEachIndexed { index, station ->
                        try {
                            // Set artificial dates to maintain order (older = earlier)
                            val date = Date(baseTime - (index * 1000L))
                            userDb.historyDao().insert(station.toHistoryEntity(date))
                            migratedCount++
                        } catch (e: CancellationException) {
                            throw e
                        } catch (t: Throwable) {
                            Log.w(TAG, "Failed to migrate history station uuid=${station.StationUuid}", t)
                        }
                    }
                    Log.d(TAG, "Migrated $migratedCount history items")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to migrate history", t)
            }

            // 3. Migrate Filter Tabs
            try {
                val tabsJson = sharedPref.getString("filter_tabs_json", null)
                if (!tabsJson.isNullOrEmpty()) {
                    val tabs = json.decodeFromString<List<FilterTabItem>>(tabsJson)
                    val entities = tabs.mapIndexed { index, tab -> tab.toEntity(index) }
                    userDb.filterTabDao().insertAll(entities)
                    Log.d(TAG, "Migrated ${tabs.size} filter tabs")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to migrate filter tabs", t)
            }

            // 4. Migrate Track History (Song Titles) only if legacy catalog DAO is distinct from userDb DAO
            try {
                val legacySongDao = catalogDb.songHistoryDao()
                val userSongDao = userDb.songHistoryDao()
                if (legacySongDao !== userSongDao) {
                    val oldEntries = legacySongDao.getAllHistory()
                    if (oldEntries.isNotEmpty()) {
                        oldEntries.forEach { entry ->
                            try {
                                userSongDao.insert(entry)
                            } catch (e: CancellationException) {
                                throw e
                            } catch (t: Throwable) {
                                Log.w(TAG, "Failed to migrate song history entry uid=${entry.uid}", t)
                            }
                        }
                        Log.d(TAG, "Migrated ${oldEntries.size} song history entries")
                        // Clear old table to save space in catalog DB
                        legacySongDao.deleteHistory()
                    }
                } else {
                    Log.d(TAG, "Skipping legacy song history migration: catalogDb already delegates to UserDatabase")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.e(TAG, "Track history migration failed (might not exist yet)", t)
            }

            // Mark as done
            try {
                sharedPref.edit().putBoolean(PREF_MIGRATION_DONE, true).apply()
            } catch (t: Throwable) {
                Log.w(TAG, "Failed to persist $PREF_MIGRATION_DONE flag", t)
            }
            Log.i(TAG, "Migration to UserDatabase completed successfully.")
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.e(TAG, "Migration failed", t)
        }
    }

    private fun DataRadioStation.toFavoriteEntity(order: Int) = FavoriteEntity(
        StationUuid = StationUuid, Name = Name, Url = StreamUrl, Favicon = IconUrl,
        Homepage = HomePageUrl, Country = Country, CountryCode = CountryCode,
        Tags = TagsAll, Language = Language, Codec = Codec, Bitrate = Bitrate,
        Votes = Votes, Subcountry = State, clickcount = ClickCount,
        ClickTrend = ClickTrend, LastChangeTime = LastChangeTime,
        Creation = Creation, ChangeUuid = ChangeUuid, LastCheckOkTime = LastCheckOkTime,
        addedAt = Date(), displayOrder = order
    )

    private fun DataRadioStation.toHistoryEntity(date: Date) = HistoryEntity(
        StationUuid = StationUuid, Name = Name, Url = StreamUrl, Favicon = IconUrl,
        Homepage = HomePageUrl, Country = Country, CountryCode = CountryCode,
        Tags = TagsAll, Language = Language, Codec = Codec, Bitrate = Bitrate,
        Votes = Votes, Subcountry = State, clickcount = ClickCount,
        ClickTrend = ClickTrend, LastChangeTime = LastChangeTime,
        Creation = Creation, ChangeUuid = ChangeUuid, LastCheckOkTime = LastCheckOkTime,
        lastPlayedAt = date
    )

    private fun FilterTabItem.toEntity(pos: Int) = FilterTabEntity(
        id = id,
        label = label,
        name = name,
        countryCode = countryCode,
        countryLabel = countryLabel,
        countryEmoji = countryEmoji,
        languageCode = languageCode,
        languageLabel = languageLabel,
        tag = tag,
        sortBy = sortBy,
        reverse = reverse,
        position = pos
    )
}
