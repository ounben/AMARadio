package com.ounben.amaradio.sync

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteFullException
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import androidx.preference.PreferenceManager
import androidx.room.withTransaction
import com.ounben.amaradio.AMARadioApp
import com.ounben.amaradio.database.AMARadioDatabase
import com.ounben.amaradio.database.toEntity
import com.ounben.amaradio.station.DataRadioStation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.GZIPInputStream

sealed class DatabaseSyncState {
    object Idle : DatabaseSyncState()
    data class Running(
        val current: Int,
        val total: Int,
        val formattedProgress: String,
        val mode: String
    ) : DatabaseSyncState()
    data class Success(val message: String, val lastSyncTime: String) : DatabaseSyncState()
    data class Error(val message: String) : DatabaseSyncState()
}

class DatabaseSync(context: Context) {

    private val appContext = context.applicationContext ?: context
    private val app = appContext as? AMARadioApp
    private val loader = DatabaseLoader(appContext)
    private val database by lazy { AMARadioDatabase.getDatabase(appContext) }
    private val prefs by lazy { PreferenceManager.getDefaultSharedPreferences(appContext) }

    private val numberFormat = DecimalFormat("#,###")

    companion object {
        private const val TAG = "DatabaseSync"
        private val syncMutex = Mutex()
        private val _progressFlow = MutableStateFlow<DatabaseSyncState>(DatabaseSyncState.Idle)
        val progressFlow: StateFlow<DatabaseSyncState> = _progressFlow.asStateFlow()
    }

    fun isNetworkAvailable(): Boolean {
        return try {
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
            val network = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(network) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to inspect network capabilities", t)
            false
        }
    }

    suspend fun syncDatabase(
        mode: String = "full",
        onProgress: (current: Int, total: Int, formattedText: String) -> Unit = { _, _, _ -> }
    ): Boolean = withContext(Dispatchers.IO) {
        if (syncMutex.isLocked) {
            Log.w(TAG, "A database sync is already in progress. Skipping duplicate execution.")
            return@withContext true
        }

        syncMutex.withLock {
            if (!isNetworkAvailable()) {
                val errorMsg = getStringSafe(com.ounben.amaradio.R.string.database_error_no_connection, "No internet connection")
                Log.w(TAG, "Skipping sync (mode=$mode): no internet connection")
                _progressFlow.value = DatabaseSyncState.Error(errorMsg)
                return@withLock false
            }

            try {
                when (mode) {
                    "background" -> performBackgroundSync(onProgress)
                    "incremental" -> performIncrementalSync(onProgress)
                    else -> performFullSync(onProgress)
                }
            } catch (e: CancellationException) {
                Log.i(TAG, "Database sync cancelled (mode=$mode)")
                _progressFlow.value = DatabaseSyncState.Idle
                throw e
            } catch (e: SQLiteFullException) {
                Log.e(TAG, "Disk full during sync (mode=$mode)", e)
                val errorMsg = getStringSafe(com.ounben.amaradio.R.string.database_error_no_space, "Not enough storage space")
                _progressFlow.value = DatabaseSyncState.Error(errorMsg)
                false
            } catch (t: Throwable) {
                Log.e(TAG, "Sync failed (mode=$mode): ${t.message}", t)
                val errorMsg = t.localizedMessage ?: getStringSafe(com.ounben.amaradio.R.string.database_error_failed, "Database sync failed")
                _progressFlow.value = DatabaseSyncState.Error(errorMsg)
                false
            }
        }
    }

    private suspend fun performBackgroundSync(
        onProgress: (current: Int, total: Int, formattedText: String) -> Unit
    ): Boolean = coroutineScope {
        // 1. Primärversuch im Hintergrund: Snapshot CDN GZIP
        try {
            val snapshotSuccess = performSnapshotSync(onProgress)
            if (snapshotSuccess) return@coroutineScope true
            else Log.w(TAG, "Background snapshot import returned false. Fallback to last 1000 changes...")
        } catch (e: CancellationException) {
            throw e
        } catch (e: SQLiteFullException) {
            throw e
        } catch (t: Throwable) {
            Log.w(TAG, "Background snapshot import failed: ${t.message}. Fallback to last 1000 changes...", t)
        }

        // 2. Fallback bei Fehler im Hintergrund: Die letzten 1000 geänderten Sender laden
        Log.i(TAG, "Background snapshot failed -> Loading last 1,000 changed stations...")
        performIncrementalSync(onProgress)
    }

    private suspend fun performFullSync(
        onProgress: (current: Int, total: Int, formattedText: String) -> Unit
    ): Boolean = coroutineScope {
        // 1. Primärer Versuchsablauf: Snapshot CDN GZIP
        try {
            val snapshotSuccess = performSnapshotSync(onProgress)
            if (snapshotSuccess) return@coroutineScope true
            else Log.w(TAG, "Snapshot import returned false. Fallback to full API pagination...")
        } catch (e: CancellationException) {
            throw e
        } catch (e: SQLiteFullException) {
            throw e
        } catch (t: Throwable) {
            Log.w(TAG, "Snapshot import failed: ${t.message}. Fallback to full API pagination...", t)
        }

        // 2. Fallback bei Fehler: Vollständige Paginierung aller ~48.000 Sender über die Radio-Browser API
        Log.i(TAG, "Snapshot failed -> Starting full API paginated sync...")
        performApiFullSync(onProgress)
    }

    private suspend fun performApiFullSync(
        onProgress: (current: Int, total: Int, formattedText: String) -> Unit
    ): Boolean = coroutineScope {
        val totalCount = loader.getTotalStationCount() ?: 0
        var currentLoaded = 0
        val chunkSize = 1000 // Exakt 1.000 Sender pro Abfrage (wie gewünscht)
        val parallelBatches = 1 // Sequenziell: Immer genau 1 Anfrage nach der anderen

        reportProgress(0, totalCount, mode = "full", onProgress = onProgress)

        while (totalCount == 0 || currentLoaded < totalCount) {
            coroutineContext.ensureActive()

            val tasks = (0 until parallelBatches).mapNotNull { batchIdx ->
                val offset = currentLoaded + (batchIdx * chunkSize)
                if (totalCount == 0 || offset < totalCount) {
                    async(Dispatchers.IO) {
                        loader.getStationsChunk(offset = offset, limit = chunkSize)
                    }
                } else null
            }

            val results = tasks.awaitAll()
            var batchCount = 0

            for (chunk in results) {
                if (!chunk.isNullOrEmpty()) {
                    val entities = chunk.map { it.toEntity() }
                    database.stationDao().syncBatch(entities)
                    batchCount += chunk.size
                }
            }

            if (batchCount == 0) {
                // No more stations returned from API
                break
            }

            currentLoaded += batchCount
            reportProgress(currentLoaded, totalCount, mode = "full", onProgress = onProgress)

            // 200 ms Pause zwischen den API-Abfragen: Entlastet den Radio-Browser API-Server
            delay(200)
        }

        if (currentLoaded == 0) {
            Log.e(TAG, "Full API sync failed: 0 stations received from all endpoints")
            val errorMsg = getStringSafe(com.ounben.amaradio.R.string.database_error_failed, "Database sync failed")
            _progressFlow.value = DatabaseSyncState.Error(errorMsg)
            return@coroutineScope false
        }

        saveLastSyncTimestamp()
        val finalSyncTime = readLastSyncTimestamp()
        _progressFlow.value = DatabaseSyncState.Success("Full sync completed", finalSyncTime)
        Log.i(TAG, "Full API sync completed with $currentLoaded stations")
        true
    }

    private suspend fun performSnapshotSync(
        onProgress: (current: Int, total: Int, formattedText: String) -> Unit
    ): Boolean = withContext(Dispatchers.IO) {
        val httpClient = app?.httpClient
        if (httpClient == null) {
            Log.e(TAG, "Snapshot import aborted: AMARadioApp/httpClient unavailable")
            return@withContext false
        }

        reportProgress(0, 0, mode = "full", onProgress = onProgress)

        // 1. Primär- und Fallback-Versuch: Vorgefertigte, komprimierte SQLite-Datenbank (stations.db.gz) laden (Blitzschnell in ~1-2s)
        val snapshotUrls = listOf(
            "https://radiobrowser-cdn.ounben.com/stations.db.gz",
            "https://radiobrowser-fallback.ounben.com/stations.db.gz"
        )
        val tempDbFile = File(appContext.cacheDir, "downloaded_snapshot_${System.currentTimeMillis()}.db")

        for (dbSnapshotUrl in snapshotUrls) {
            try {
                Log.i(TAG, "Attempting pre-populated SQLite DB snapshot (stations.db.gz) download from $dbSnapshotUrl...")
                val request = Request.Builder()
                    .url(dbSnapshotUrl)
                    .header("Accept-Encoding", "gzip")
                    .build()

                var dbSuccess = false
                var totalStationsInDb = 0

                httpClient.newCall(request).execute().use { response ->
                    if (response.isSuccessful) {
                        val body = response.body
                        if (body != null) {
                            val isGzip = response.header("Content-Encoding")?.contains("gzip", ignoreCase = true) == true ||
                                dbSnapshotUrl.endsWith(".gz")

                            val rawStream = body.byteStream()
                            val decompressedStream: InputStream = if (isGzip) GZIPInputStream(rawStream) else rawStream

                            FileOutputStream(tempDbFile).use { outStream ->
                                decompressedStream.copyTo(outStream, bufferSize = 65536)
                            }

                            // Validate downloaded SQLite DB
                            if (tempDbFile.exists() && tempDbFile.length() > 1_000_000L) {
                                try {
                                    SQLiteDatabase.openDatabase(
                                        tempDbFile.absolutePath,
                                        null,
                                        SQLiteDatabase.OPEN_READONLY
                                    ).use { testDb ->
                                        testDb.rawQuery("SELECT COUNT(*) FROM Station WHERE LastCheckOK = 1", null).use { cursor ->
                                            if (cursor.moveToFirst()) {
                                                totalStationsInDb = cursor.getInt(0)
                                                if (totalStationsInDb > 5000) {
                                                    dbSuccess = true
                                                }
                                            }
                                        }
                                    }
                                } catch (e: Exception) {
                                    Log.w(TAG, "Downloaded temp SQLite DB stations.db.gz validation failed for $dbSnapshotUrl", e)
                                    dbSuccess = false
                                }
                            }
                        }
                    } else {
                        Log.w(TAG, "SQLite DB snapshot stations.db.gz ($dbSnapshotUrl) returned HTTP ${response.code}.")
                    }
                }

                if (dbSuccess && totalStationsInDb > 0) {
                    Log.i(TAG, "SQLite DB snapshot stations.db.gz valid with $totalStationsInDb stations. Swapping database file...")
                    AMARadioDatabase.closeAndResetInstance()

                    val targetDbFile1 = appContext.getDatabasePath("radio_browser_database")
                    val targetDbFile2 = appContext.getDatabasePath("radio_browser_database.db")

                    // Ensure target parent directory exists
                    targetDbFile1.parentFile?.mkdirs()

                    // Overwrite target database files directly WITHOUT deleting them first,
                    // to prevent Room's createFromAsset fallback from re-extracting the APK asset DB
                    tempDbFile.copyTo(targetDbFile1, overwrite = true)
                    try { tempDbFile.copyTo(targetDbFile2, overwrite = true) } catch (_: Exception) {}

                    // Delete old WAL/journal sidecars for both paths
                    listOf(targetDbFile1, targetDbFile2).forEach { dbFile ->
                        val wal = File(dbFile.path + "-wal")
                        val shm = File(dbFile.path + "-shm")
                        val journal = File(dbFile.path + "-journal")
                        try { if (wal.exists()) wal.delete() } catch (_: Exception) {}
                        try { if (shm.exists()) shm.delete() } catch (_: Exception) {}
                        try { if (journal.exists()) journal.delete() } catch (_: Exception) {}
                    }
                    try { if (tempDbFile.exists()) tempDbFile.delete() } catch (_: Exception) {}

                    // Force Room to re-open newly placed DB file and verify
                    val newDb = AMARadioDatabase.getDatabase(appContext)
                    val verifiedCount = newDb.stationDao().getStationCount()

                    reportProgress(verifiedCount, verifiedCount, mode = "full", onProgress = onProgress)
                    saveLastSyncTimestamp()

                    val finalSyncTime = readLastSyncTimestamp()
                    _progressFlow.value = DatabaseSyncState.Success("Database snapshot import completed successfully", finalSyncTime)
                    Log.i(TAG, "Database snapshot (stations.db.gz) import completed with $verifiedCount stations.")
                    return@withContext true
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: SQLiteFullException) {
                throw e
            } catch (t: Throwable) {
                Log.w(TAG, "SQLite DB snapshot stations.db.gz import failed for $dbSnapshotUrl (${t.message}). Trying next URL...", t)
            } finally {
                if (tempDbFile.exists()) {
                    try { tempDbFile.delete() } catch (_: Exception) {}
                }
            }
        }

        // 2. Sekundärversuch: JSON GZIP Snapshot Import (DEAKTIVIERT - Code ist erhalten)
        @Suppress("ConstantConditionIf")
        val enableJsonGzFallback = false
        if (!enableJsonGzFallback) {
            Log.i(TAG, "JSON GZIP snapshot fallback is disabled. Falling back to API sync.")
            return@withContext false
        }

        // 2. Sekundärversuch: JSON GZIP Snapshot Import
        val snapshotUrl = "https://radiobrowser-cdn.ounben.com/stations.json.gz"
        Log.i(TAG, "Starting fallback JSON snapshot download from $snapshotUrl...")

        try {
            // 1. Request mit Accept-Encoding: gzip (ohne manuellen User-Agent Override)
            val request = Request.Builder()
                .url(snapshotUrl)
                .header("Accept-Encoding", "gzip")
                .build()

            var totalProcessed = 0
            val chunkSize = 5000

            httpClient.newCall(request).execute().use { response ->
                Log.i(TAG, "Snapshot HTTP response code: ${response.code}")

                if (!response.isSuccessful) {
                    Log.e(TAG, "Snapshot HTTP response failed with code ${response.code}")
                    return@withContext false
                }

                val body = response.body
                val rawStream = body.byteStream()

                // 2. GZIP Dekomprimierung
                val isGzip = response.header("Content-Encoding")?.contains("gzip", ignoreCase = true) == true ||
                    snapshotUrl.endsWith(".gz")

                val decompressedStream: InputStream = if (isGzip) GZIPInputStream(rawStream) else rawStream

                Log.i(TAG, "Streaming and decoding stations JSON directly from GZIP stream in 5,000-item chunks...")

                // 3. Echte Sequence-Streaming & Chunked Room DB-Inserts mit 200ms Pause zwischen den Blöcken
                decompressedStream.use { stream ->
                    val stationSequence = DataRadioStation.DecodeJsonSequence(stream)

                    stationSequence.chunked(chunkSize).forEach { chunk ->
                        coroutineContext.ensureActive()

                        database.withTransaction {
                            val entities = chunk.map { it.toEntity() }
                            database.stationDao().insertAllInternal(entities)
                        }

                        totalProcessed += chunk.size
                        reportProgress(totalProcessed, 0, mode = "full", onProgress = onProgress)

                        // 200 ms Pause nach jedem 5.000er-Chunk: SQLite-Locks freigeben,
                        // eMMC-Schreibpuffer entlasten und CPU-/GC-Spitzen vermeiden.
                        delay(200)
                    }
                }
            }

            if (totalProcessed == 0) {
                Log.e(TAG, "Snapshot stream returned 0 stations")
                return@withContext false
            }

            reportProgress(totalProcessed, totalProcessed, mode = "full", onProgress = onProgress)
            saveLastSyncTimestamp()

            val finalSyncTime = readLastSyncTimestamp()
            _progressFlow.value = DatabaseSyncState.Success("Snapshot import completed successfully", finalSyncTime)
            Log.i(TAG, "Snapshot import completed successfully with $totalProcessed stations.")
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: SQLiteFullException) {
            throw e
        } catch (t: Throwable) {
            Log.e(TAG, "Snapshot import failed: ${t.message}", t)
            false
        }
    }

    private suspend fun performIncrementalSync(
        onProgress: (current: Int, total: Int, formattedText: String) -> Unit
    ): Boolean = coroutineScope {
        val maxIncrementalLimit = 1000 // Inkrementell: 1.000 neueste Änderungen in einem einzigen Aufruf laden

        reportProgress(0, maxIncrementalLimit, mode = "incremental", onProgress = onProgress)

        coroutineContext.ensureActive()

        val changed = loader.getStationsLastChange(offset = 0, limit = maxIncrementalLimit)
        if (changed == null) {
            Log.e(TAG, "Incremental sync failed: could not load changes from any server")
            val errorMsg = getStringSafe(com.ounben.amaradio.R.string.database_error_failed, "Database sync failed")
            _progressFlow.value = DatabaseSyncState.Error(errorMsg)
            return@coroutineScope false
        }

        if (changed.isNotEmpty()) {
            val entities = changed.map { it.toEntity() }
            database.stationDao().syncBatch(entities)

            reportProgress(entities.size, maxIncrementalLimit, mode = "incremental", onProgress = onProgress)
        } else {
            reportProgress(0, maxIncrementalLimit, mode = "incremental", onProgress = onProgress)
        }

        saveLastSyncTimestamp()
        val finalSyncTime = readLastSyncTimestamp()
        _progressFlow.value = DatabaseSyncState.Success("Incremental sync completed", finalSyncTime)
        Log.i(TAG, "Incremental sync completed (${changed.size} stations updated)")
        true
    }

    private fun reportProgress(
        current: Int,
        total: Int,
        mode: String,
        onProgress: (current: Int, total: Int, formattedText: String) -> Unit
    ) {
        val text = try {
            val formattedCurrent = numberFormat.format(current)
            if (total > 0 && current > 0) {
                val formattedTotal = numberFormat.format(total)
                appContext.getString(com.ounben.amaradio.R.string.database_progress_format, formattedCurrent, formattedTotal)
            } else if (current > 0) {
                appContext.getString(com.ounben.amaradio.R.string.database_stations_loaded, formattedCurrent)
            } else {
                appContext.getString(com.ounben.amaradio.R.string.database_downloading)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to format sync progress text", t)
            "$current"
        }

        _progressFlow.value = DatabaseSyncState.Running(
            current = current,
            total = total,
            formattedProgress = text,
            mode = mode
        )
        try {
            onProgress(current, total, text)
        } catch (t: Throwable) {
            Log.w(TAG, "Progress callback failed", t)
        }
    }

    private fun saveLastSyncTimestamp() {
        try {
            val nowStr = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())
            prefs.edit().putString("last_db_sync_time", nowStr).apply()
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to persist last_db_sync_time", t)
        }
    }

    private fun readLastSyncTimestamp(): String {
        return try {
            prefs.getString("last_db_sync_time", "Just now") ?: "Just now"
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to read last_db_sync_time", t)
            "Just now"
        }
    }

    private fun getStringSafe(resId: Int, fallback: String): String {
        return try {
            appContext.getString(resId)
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to resolve string resource $resId", t)
            fallback
        }
    }
}
