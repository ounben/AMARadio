package com.ounben.amaradio.database.user

import android.content.Context
import android.util.Log
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.ounben.amaradio.database.Converters
import com.ounben.amaradio.history.TrackHistoryDao
import com.ounben.amaradio.history.TrackHistoryEntry
import java.util.concurrent.Executor
import java.util.concurrent.Executors

@Database(
    entities = [
        FavoriteEntity::class,
        HistoryEntity::class,
        FilterTabEntity::class,
        TrackHistoryEntry::class,
        CustomStationEntity::class,
        RecordEntity::class,
        RecordTrackEntity::class,
        FavoriteListEntity::class,
        FavoriteListItemEntity::class,
        StationAudioEntity::class
    ],
    version = 12,
    exportSchema = false
)
@TypeConverters(Converters::class)
abstract class AMARadioUserDatabase : RoomDatabase() {
    abstract fun favoriteDao(): FavoriteDao
    abstract fun historyDao(): HistoryDao
    abstract fun filterTabDao(): FilterTabDao
    abstract fun songHistoryDao(): TrackHistoryDao
    abstract fun customStationDao(): CustomStationDao
    abstract fun recordDao(): RecordDao
    abstract fun favoriteListDao(): FavoriteListDao
    abstract fun stationAudioDao(): StationAudioDao

    private val rawExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "UserDatabase Executor")
    }

    val databaseExecutor: Executor = Executor { task ->
        try {
            rawExecutor.execute {
                try {
                    task.run()
                } catch (t: Throwable) {
                    Log.e(TAG, "Uncaught exception on UserDatabase Executor", t)
                }
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to submit task to UserDatabase Executor", t)
        }
    }

    companion object {
        private const val TAG = "AMARadioUserDatabase"

        @Volatile
        private var INSTANCE: AMARadioUserDatabase? = null

        private fun runMigration(startVersion: Int, endVersion: Int, block: () -> Unit) {
            Log.i(TAG, "Running UserDatabase migration $startVersion -> $endVersion")
            try {
                block()
                Log.i(TAG, "Completed UserDatabase migration $startVersion -> $endVersion")
            } catch (t: Throwable) {
                Log.e(TAG, "UserDatabase migration $startVersion -> $endVersion failed", t)
                throw t
            }
        }

        private fun hasColumn(db: SupportSQLiteDatabase, tableName: String, columnName: String): Boolean {
            return try {
                db.query("PRAGMA table_info(`$tableName`)").use { cursor ->
                    val nameIdx = cursor.getColumnIndex("name")
                    if (nameIdx == -1) return false
                    while (cursor.moveToNext()) {
                        if (cursor.getString(nameIdx).equals(columnName, ignoreCase = true)) {
                            return true
                        }
                    }
                    false
                }
            } catch (t: Throwable) {
                Log.w(TAG, "Failed to inspect columns for table '$tableName'", t)
                false
            }
        }

        private fun addColumnIfMissing(
            db: SupportSQLiteDatabase,
            tableName: String,
            columnName: String,
            columnDef: String
        ) {
            if (hasColumn(db, tableName, columnName)) {
                Log.w(TAG, "Column '$columnName' already exists on '$tableName'; skipping ALTER TABLE")
                return
            }
            db.execSQL("ALTER TABLE `$tableName` ADD COLUMN `$columnName` $columnDef")
        }

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) = runMigration(1, 2) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `custom_station` (
                        `stationUuid` TEXT NOT NULL, 
                        `name` TEXT NOT NULL, 
                        `streamUrl` TEXT NOT NULL, 
                        `iconUrl` TEXT NOT NULL, 
                        `country` TEXT NOT NULL DEFAULT '', 
                        `countryCode` TEXT NOT NULL DEFAULT '', 
                        `tags` TEXT NOT NULL DEFAULT '', 
                        `language` TEXT NOT NULL DEFAULT '', 
                        `codec` TEXT NOT NULL DEFAULT '', 
                        `bitrate` INTEGER NOT NULL DEFAULT 0, 
                        `displayOrder` INTEGER NOT NULL DEFAULT 0, 
                        `addedAt` INTEGER NOT NULL, 
                        PRIMARY KEY(`stationUuid`)
                    )
                """.trimIndent())
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) = runMigration(2, 3) {
                // 1. Add displayOrder column to station_favourite
                addColumnIfMissing(db, "station_favourite", "displayOrder", "INTEGER NOT NULL DEFAULT 0")

                // 2. Initialize displayOrder based on existing addedAt (DESC)
                // This ensures the current visual order is preserved as the new base order.
                db.execSQL("""
                    UPDATE `station_favourite` 
                    SET `displayOrder` = (
                        SELECT COUNT(*) 
                        FROM `station_favourite` AS f2 
                        WHERE f2.`addedAt` > `station_favourite`.`addedAt`
                    )
                """.trimIndent())
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) = runMigration(3, 4) {
                // Migration for station_favourite
                db.execSQL("""
                    CREATE TABLE `station_favourite_new` (
                        `StationUuid` TEXT NOT NULL, `Name` TEXT NOT NULL, `Url` TEXT NOT NULL, 
                        `Homepage` TEXT NOT NULL DEFAULT '', `Favicon` TEXT NOT NULL, 
                        `Country` TEXT NOT NULL, `CountryCode` TEXT NOT NULL, `Tags` TEXT NOT NULL, 
                        `Language` TEXT NOT NULL, `Votes` INTEGER NOT NULL DEFAULT 0, 
                        `Subcountry` TEXT NOT NULL DEFAULT '', `clickcount` INTEGER NOT NULL DEFAULT 0, 
                        `ClickTrend` INTEGER NOT NULL DEFAULT 0, `Codec` TEXT NOT NULL, 
                        `Bitrate` INTEGER NOT NULL, `LastChangeTime` TEXT NOT NULL DEFAULT '', 
                        `Creation` TEXT NOT NULL DEFAULT '', `ChangeUuid` TEXT NOT NULL DEFAULT '', 
                        `LastCheckOkTime` TEXT NOT NULL DEFAULT '', `addedAt` INTEGER NOT NULL, 
                        `displayOrder` INTEGER NOT NULL, PRIMARY KEY(`StationUuid`)
                    )
                """.trimIndent())
                db.execSQL("""
                    INSERT INTO `station_favourite_new` 
                    (`StationUuid`, `Name`, `Url`, `Favicon`, `Country`, `CountryCode`, `Tags`, `Language`, `Codec`, `Bitrate`, `addedAt`, `displayOrder`)
                    SELECT `stationUuid`, `name`, `streamUrl`, `iconUrl`, `country`, `countryCode`, `tags`, `language`, `codec`, `bitrate`, `addedAt`, `displayOrder` 
                    FROM `station_favourite`
                """.trimIndent())
                db.execSQL("DROP TABLE `station_favourite`")
                db.execSQL("ALTER TABLE `station_favourite_new` RENAME TO `station_favourite`")

                // Migration for station_history
                db.execSQL("""
                    CREATE TABLE `station_history_new` (
                        `StationUuid` TEXT NOT NULL, `Name` TEXT NOT NULL, `Url` TEXT NOT NULL, 
                        `Homepage` TEXT NOT NULL DEFAULT '', `Favicon` TEXT NOT NULL, 
                        `Country` TEXT NOT NULL, `CountryCode` TEXT NOT NULL, `Tags` TEXT NOT NULL, 
                        `Language` TEXT NOT NULL, `Votes` INTEGER NOT NULL DEFAULT 0, 
                        `Subcountry` TEXT NOT NULL DEFAULT '', `clickcount` INTEGER NOT NULL DEFAULT 0, 
                        `ClickTrend` INTEGER NOT NULL DEFAULT 0, `Codec` TEXT NOT NULL, 
                        `Bitrate` INTEGER NOT NULL, `LastChangeTime` TEXT NOT NULL DEFAULT '', 
                        `Creation` TEXT NOT NULL DEFAULT '', `ChangeUuid` TEXT NOT NULL DEFAULT '', 
                        `LastCheckOkTime` TEXT NOT NULL DEFAULT '', `lastPlayedAt` INTEGER NOT NULL, 
                        PRIMARY KEY(`StationUuid`)
                    )
                """.trimIndent())
                db.execSQL("""
                    INSERT INTO `station_history_new` 
                    (`StationUuid`, `Name`, `Url`, `Favicon`, `Country`, `CountryCode`, `Tags`, `Language`, `Codec`, `Bitrate`, `lastPlayedAt`)
                    SELECT `stationUuid`, `name`, `streamUrl`, `iconUrl`, `country`, `countryCode`, `tags`, `language`, `codec`, `bitrate`, `lastPlayedAt` 
                    FROM `station_history`
                """.trimIndent())
                db.execSQL("DROP TABLE `station_history`")
                db.execSQL("ALTER TABLE `station_history_new` RENAME TO `station_history`")

                // Migration for custom_station
                db.execSQL("""
                    CREATE TABLE `custom_station_new` (
                        `StationUuid` TEXT NOT NULL, `Name` TEXT NOT NULL, `Url` TEXT NOT NULL, 
                        `Homepage` TEXT NOT NULL DEFAULT '', `Favicon` TEXT NOT NULL, 
                        `Country` TEXT NOT NULL DEFAULT '', `CountryCode` TEXT NOT NULL DEFAULT '', 
                        `Tags` TEXT NOT NULL DEFAULT '', `Language` TEXT NOT NULL DEFAULT '', 
                        `Votes` INTEGER NOT NULL DEFAULT 0, `Subcountry` TEXT NOT NULL DEFAULT '', 
                        `clickcount` INTEGER NOT NULL DEFAULT 0, `ClickTrend` INTEGER NOT NULL DEFAULT 0, 
                        `Codec` TEXT NOT NULL DEFAULT '', `Bitrate` INTEGER NOT NULL DEFAULT 0, 
                        `LastChangeTime` TEXT NOT NULL DEFAULT '', `Creation` TEXT NOT NULL DEFAULT '', 
                        `ChangeUuid` TEXT NOT NULL DEFAULT '', `LastCheckOkTime` TEXT NOT NULL DEFAULT '', 
                        `displayOrder` INTEGER NOT NULL DEFAULT 0, `addedAt` INTEGER NOT NULL, 
                        PRIMARY KEY(`StationUuid`)
                    )
                """.trimIndent())
                db.execSQL("""
                    INSERT INTO `custom_station_new` 
                    (`StationUuid`, `Name`, `Url`, `Favicon`, `Country`, `CountryCode`, `Tags`, `Language`, `Codec`, `Bitrate`, `displayOrder`, `addedAt`)
                    SELECT `stationUuid`, `name`, `streamUrl`, `iconUrl`, `country`, `countryCode`, `tags`, `language`, `codec`, `bitrate`, `displayOrder`, `addedAt` 
                    FROM `custom_station`
                """.trimIndent())
                db.execSQL("DROP TABLE `custom_station`")
                db.execSQL("ALTER TABLE `custom_station_new` RENAME TO `custom_station`")
            }
        }

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) = runMigration(4, 5) {
                addColumnIfMissing(db, "filter_tab", "tag2", "TEXT NOT NULL DEFAULT ''")
                addColumnIfMissing(db, "filter_tab", "tag3", "TEXT NOT NULL DEFAULT ''")
                addColumnIfMissing(db, "filter_tab", "tagOperator", "TEXT NOT NULL DEFAULT 'AND'")
            }
        }

        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) = runMigration(5, 6) {
                addColumnIfMissing(db, "filter_tab", "codec", "TEXT NOT NULL DEFAULT ''")
                addColumnIfMissing(db, "filter_tab", "bitrate", "INTEGER NOT NULL DEFAULT 0")
                addColumnIfMissing(db, "filter_tab", "bitrateOperator", "TEXT NOT NULL DEFAULT '>='")
            }
        }

        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) = runMigration(6, 7) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `recordings` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, 
                        `stationUuid` TEXT NOT NULL, 
                        `stationName` TEXT NOT NULL, 
                        `fileUri` TEXT NOT NULL, 
                        `timestamp` INTEGER NOT NULL, 
                        `durationMs` INTEGER NOT NULL, 
                        `fileSizeBytes` INTEGER NOT NULL, 
                        `format` TEXT NOT NULL DEFAULT 'mp3'
                    )
                """.trimIndent())

                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `recording_tracks` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, 
                        `recordId` INTEGER NOT NULL, 
                        `trackTitle` TEXT NOT NULL, 
                        `offsetMs` INTEGER NOT NULL, 
                        `timestamp` INTEGER NOT NULL, 
                        FOREIGN KEY(`recordId`) REFERENCES `recordings`(`id`) ON DELETE CASCADE
                    )
                """.trimIndent())

                db.execSQL("CREATE INDEX IF NOT EXISTS `index_recording_tracks_recordId` ON `recording_tracks` (`recordId`)")
            }
        }

        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) = runMigration(7, 8) {
                db.execSQL("DROP TABLE IF EXISTS `recordings`")
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `recordings` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, 
                        `StationUuid` TEXT NOT NULL DEFAULT '', 
                        `Name` TEXT NOT NULL DEFAULT '', 
                        `Url` TEXT NOT NULL DEFAULT '', 
                        `Homepage` TEXT NOT NULL DEFAULT '', 
                        `Favicon` TEXT NOT NULL DEFAULT '', 
                        `Country` TEXT NOT NULL DEFAULT '', 
                        `CountryCode` TEXT NOT NULL DEFAULT '', 
                        `Subcountry` TEXT NOT NULL DEFAULT '', 
                        `Tags` TEXT NOT NULL DEFAULT '', 
                        `Language` TEXT NOT NULL DEFAULT '', 
                        `Codec` TEXT NOT NULL DEFAULT '', 
                        `Bitrate` INTEGER NOT NULL DEFAULT 0, 
                        `Votes` INTEGER NOT NULL DEFAULT 0, 
                        `clickcount` INTEGER NOT NULL DEFAULT 0, 
                        `ClickTrend` INTEGER NOT NULL DEFAULT 0, 
                        `Hls` INTEGER NOT NULL DEFAULT 0, 
                        `LastChangeTime` TEXT NOT NULL DEFAULT '', 
                        `Creation` TEXT NOT NULL DEFAULT '', 
                        `ChangeUuid` TEXT NOT NULL DEFAULT '', 
                        `LastCheckOkTime` TEXT NOT NULL DEFAULT '', 
                        `fileUri` TEXT NOT NULL DEFAULT '', 
                        `timestamp` INTEGER NOT NULL DEFAULT 0, 
                        `durationMs` INTEGER NOT NULL DEFAULT 0, 
                        `fileSizeBytes` INTEGER NOT NULL DEFAULT 0, 
                        `format` TEXT NOT NULL DEFAULT 'mp3'
                    )
                """.trimIndent())
            }
        }

        private val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) = runMigration(8, 9) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `favorite_list` (
                        `id` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `displayOrder` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                """.trimIndent())

                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `favorite_list_item` (
                        `listId` TEXT NOT NULL,
                        `stationUuid` TEXT NOT NULL,
                        `displayOrder` INTEGER NOT NULL,
                        `addedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`listId`, `stationUuid`),
                        FOREIGN KEY(`listId`) REFERENCES `favorite_list`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                """.trimIndent())

                db.execSQL("CREATE INDEX IF NOT EXISTS `index_favorite_list_item_listId` ON `favorite_list_item` (`listId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_favorite_list_item_stationUuid` ON `favorite_list_item` (`stationUuid`)")
            }
        }

        private val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) = runMigration(9, 10) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `station_audio_settings` (
                        `stationUuid` TEXT NOT NULL,
                        `manualGainDb` REAL NOT NULL DEFAULT 0.0,
                        `learnedGainDb` REAL,
                        `updatedAt` INTEGER NOT NULL DEFAULT 0,
                        PRIMARY KEY(`stationUuid`)
                    )
                """.trimIndent())
            }
        }

        private val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) = runMigration(10, 11) {
                addColumnIfMissing(db, "station_audio_settings", "eqEnabled", "INTEGER")
                addColumnIfMissing(db, "station_audio_settings", "eqPresetIndex", "INTEGER")
                addColumnIfMissing(db, "station_audio_settings", "eqBands", "TEXT")
            }
        }

        private val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) = runMigration(11, 12) {
                addColumnIfMissing(db, "station_audio_settings", "drcMode", "TEXT")
            }
        }

        fun getDatabase(context: Context): AMARadioUserDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: try {
                    val appContext = context.applicationContext ?: context
                    val instance = Room.databaseBuilder(
                        appContext,
                        AMARadioUserDatabase::class.java,
                        "user_data.db"
                    )
                        .addMigrations(
                            MIGRATION_1_2,
                            MIGRATION_2_3,
                            MIGRATION_3_4,
                            MIGRATION_4_5,
                            MIGRATION_5_6,
                            MIGRATION_6_7,
                            MIGRATION_7_8,
                            MIGRATION_8_9,
                            MIGRATION_9_10,
                            MIGRATION_10_11,
                            MIGRATION_11_12
                        )
                        .fallbackToDestructiveMigrationFrom(true, 13) // Nur bei künftigen Fehlern ab v13 zerstörerisch
                        .addCallback(CALLBACK)
                        .build()
                    INSTANCE = instance
                    instance
                } catch (t: Throwable) {
                    Log.e(TAG, "Failed to initialize AMARadioUserDatabase", t)
                    throw t
                }
            }
        }

        private val CALLBACK: Callback = object : Callback() {
            override fun onOpen(db: SupportSQLiteDatabase) {
                try {
                    super.onOpen(db)
                    INSTANCE?.databaseExecutor?.execute {
                        try {
                            INSTANCE?.songHistoryDao()?.setLastHistoryItemEndTimeRelative(TrackHistoryEntry.MAX_UNKNOWN_TRACK_DURATION)
                        } catch (t: Throwable) {
                            Log.e(TAG, "Failed to finalize last song history item end time on DB open", t)
                        }
                    }
                } catch (t: Throwable) {
                    Log.e(TAG, "onOpen callback failed", t)
                }
            }
        }
    }
}
