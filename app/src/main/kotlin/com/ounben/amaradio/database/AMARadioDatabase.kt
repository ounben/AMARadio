package com.ounben.amaradio.database

import android.content.Context
import android.util.Log
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.sqlite.db.SupportSQLiteDatabase
import com.ounben.amaradio.AMARadioApp
import com.ounben.amaradio.history.TrackHistoryDao

@Database(entities = [StationEntity::class, TagCacheEntity::class, LanguageCacheEntity::class], version = 7)
@TypeConverters(Converters::class)
abstract class AMARadioDatabase : RoomDatabase() {
    abstract fun stationDao(): StationDao
    abstract fun tagCacheDao(): TagCacheDao
    abstract fun languageCacheDao(): LanguageCacheDao

    // DEPRECATED: Song history moved to UserDatabase
    fun songHistoryDao(): TrackHistoryDao {
        return com.ounben.amaradio.database.user.AMARadioUserDatabase.getDatabase(AMARadioApp.instance).songHistoryDao()
    }

    companion object {
        private const val TAG = "AMARadioDatabase"

        @Volatile
        private var INSTANCE: AMARadioDatabase? = null

        @JvmStatic
        fun getDatabase(context: Context): AMARadioDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: try {
                    val appContext = context.applicationContext ?: context
                    val dbFile = appContext.getDatabasePath("radio_browser_database")

                    // Ensure initial asset DB is extracted on first launch if database file does not exist
                    if (!dbFile.exists()) {
                        try {
                            dbFile.parentFile?.mkdirs()
                            appContext.assets.open("databases/radio_browser_database.db").use { input ->
                                java.io.FileOutputStream(dbFile).use { output ->
                                    input.copyTo(output)
                                }
                            }
                        } catch (t: Throwable) {
                            Log.w(TAG, "Failed to copy initial database asset", t)
                        }
                    }

                    val instance = Room.databaseBuilder(
                        appContext,
                        AMARadioDatabase::class.java,
                        "radio_browser_database"
                    )
                        .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                        .addCallback(CALLBACK)
                        .fallbackToDestructiveMigration(true)
                        .build()
                    INSTANCE = instance
                    instance
                } catch (t: Throwable) {
                    Log.e(TAG, "Failed to initialize AMARadioDatabase", t)
                    throw t
                }
            }
        }

        @JvmStatic
        fun closeAndResetInstance() {
            synchronized(this) {
                try {
                    INSTANCE?.close()
                } catch (t: Throwable) {
                    Log.w(TAG, "Error closing AMARadioDatabase instance", t)
                } finally {
                    INSTANCE = null
                }
            }
        }

        private val CALLBACK: Callback = object : Callback() {
            override fun onOpen(db: SupportSQLiteDatabase) {
                try {
                    super.onOpen(db)
                    // Cleanup logic moved to UserDatabase where the table now resides
                } catch (t: Throwable) {
                    Log.e(TAG, "onOpen callback failed", t)
                }
            }
        }
    }
}
