package com.ounben.amaradio

import android.content.Context
import android.util.Log
import com.ounben.amaradio.database.AMARadioDatabase
import com.ounben.amaradio.database.toCustomEntity
import com.ounben.amaradio.database.toDataStation
import com.ounben.amaradio.database.user.AMARadioUserDatabase
import com.ounben.amaradio.database.user.FavoriteEntity
import com.ounben.amaradio.database.user.HistoryEntity
import com.ounben.amaradio.station.DataRadioStation
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.Reader
import java.io.Writer
import java.util.Date

/**
 * Serializes asynchronous order persistence so out-of-order IO completions can never overwrite
 * a newer order with an older one. If multiple snapshots arrive while a write is in progress,
 * intermediate snapshots are conflated and only the latest snapshot is persisted next.
 */
internal class SerializedOrderPersister<T>(
    private val scope: CoroutineScope,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val onError: (Throwable) -> Unit = {},
    private val persist: suspend (T) -> Unit
) {
    private val lock = Any()
    private val mutex = Mutex()
    private var latestPending: T? = null
    private var hasPending: Boolean = false
    private var activeJob: Job? = null

    fun submit(snapshot: T) {
        synchronized(lock) {
            latestPending = snapshot
            hasPending = true
            if (activeJob?.isActive == true) {
                return
            }
            activeJob = scope.launch(dispatcher) {
                drainLoop()
            }
        }
    }

    private suspend fun drainLoop() {
        try {
            while (true) {
                val next: T = synchronized(lock) {
                    if (!hasPending) {
                        activeJob = null
                        return
                    }
                    val value = latestPending
                    latestPending = null
                    hasPending = false
                    @Suppress("UNCHECKED_CAST")
                    value as T
                }
                try {
                    mutex.withLock {
                        persist(next)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    onError(t)
                }
            }
        } catch (e: CancellationException) {
            synchronized(lock) {
                hasPending = false
                latestPending = null
                activeJob = null
            }
            throw e
        }
    }

    suspend fun awaitIdle() {
        while (true) {
            val job = synchronized(lock) { activeJob } ?: break
            job.join()
        }
        mutex.withLock { }
    }
}

open class StationSaveManager(protected val context: Context) {
    interface StationStatusListener {
        fun onStationStatusChanged(station: DataRadioStation, favourite: Boolean)
    }

    protected var listStations: MutableList<DataRadioStation> = ArrayList()
    protected val stationsSet = HashSet<String>()
    
    protected var stationStatusListener: StationStatusListener? = null

    protected val userDb by lazy { AMARadioUserDatabase.getDatabase(context) }
    
    private val _stationsFlow = MutableStateFlow<List<DataRadioStation>>(emptyList())
    val stationsFlow: StateFlow<List<DataRadioStation>> = _stationsFlow.asStateFlow()

    private val initialLoadDone = CompletableDeferred<Unit>()

    protected val scope = CoroutineScope(
        Dispatchers.Main + SupervisorJob() + CoroutineExceptionHandler { _, throwable ->
            Log.e(TAG, "Uncaught coroutine exception in StationSaveManager(${getSaveId()})", throwable)
        }
    )

    companion object {
        private const val TAG = "StationSaveManager"
    }

    init {
        @Suppress("LeakingThis")
        loadFromDb()
    }

    suspend fun awaitLoaded() {
        initialLoadDone.await()
    }

    val isLoaded: Boolean get() = initialLoadDone.isCompleted

    protected open fun getSaveId(): String = "default"

    protected fun loadFromDb() {
        scope.launch {
            try {
                val saveId = getSaveId()
                if (saveId != "favourites" && saveId != "history" && saveId != "custom") {
                    initialLoadDone.complete(Unit)
                    return@launch
                }

                (context.applicationContext as? AMARadioApp)?.userDbMigrationJob?.join()

                when (saveId) {
                    "favourites" -> {
                        userDb.favoriteDao().getAllFavoritesFlow().collect { entities ->
                            val stations = entities.map { it.toDataStation() }
                            updateInMem(stations)
                        }
                    }
                    "history" -> {
                        userDb.historyDao().getAllHistoryFlow().collect { entities ->
                            val stations = entities.map { it.toDataStation() }
                            updateInMem(stations)
                        }
                    }
                    "custom" -> {
                        userDb.customStationDao().getAllCustomStationsFlow().collect { entities ->
                            val stations = entities.map { it.toDataStation() }
                            updateInMem(stations)
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to load stations from DB (${getSaveId()})", t)
            } finally {
                initialLoadDone.complete(Unit)
            }
        }
    }

    protected open fun updateInMem(stations: List<DataRadioStation>) = synchronized(this) {
        listStations.clear()
        stationsSet.clear()
        stations.forEach { 
            it.queue = this
            listStations.add(it)
            stationsSet.add(it.StationUuid)
        }
        _stationsFlow.value = listStations.toList()
        initialLoadDone.complete(Unit)
        try {
            onDataChanged()
        } catch (t: Throwable) {
            Log.w(TAG, "onDataChanged failed (${getSaveId()})", t)
        }
    }

    protected open fun onDataChanged() {
        // Override in subclasses
    }

    open fun add(station: DataRadioStation) {
        if (station.queue == null) station.queue = this
        addInternal(station)
    }

    fun addFront(station: DataRadioStation) {
        if (station.queue == null) station.queue = this
        addInternal(station)
    }

    private fun addInternal(station: DataRadioStation) {
        scope.launch(Dispatchers.IO) {
            try {
                if (getSaveId() == "favourites") {
                    val maxOrder = userDb.favoriteDao().getMaxOrder() ?: -1
                    userDb.favoriteDao().insert(station.toFavoriteEntity(maxOrder + 1))
                } else if (getSaveId() == "history") {
                    userDb.historyDao().addStation(station.toHistoryEntity())
                } else if (getSaveId() == "custom") {
                    val maxOrder = userDb.customStationDao().getMaxOrder() ?: -1
                    userDb.customStationDao().insert(station.toCustomEntity(maxOrder + 1))
                }
                withContext(Dispatchers.Main) {
                    stationStatusListener?.onStationStatusChanged(station, favourite = true)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to add station ${station.StationUuid} (${getSaveId()})", t)
            }
        }
    }

    open fun addMultiple(stations: List<DataRadioStation>) {
        scope.launch(Dispatchers.IO) {
            try {
                var maxFavOrder = userDb.favoriteDao().getMaxOrder() ?: -1
                var maxCustomOrder = userDb.customStationDao().getMaxOrder() ?: -1

                stations.forEach { station ->
                    try {
                        if (station.queue == null) station.queue = this@StationSaveManager
                        if (getSaveId() == "favourites") {
                            maxFavOrder++
                            userDb.favoriteDao().insert(station.toFavoriteEntity(maxFavOrder))
                        } else if (getSaveId() == "history") {
                            userDb.historyDao().insert(station.toHistoryEntity())
                        } else if (getSaveId() == "custom") {
                            maxCustomOrder++
                            userDb.customStationDao().insert(station.toCustomEntity(maxCustomOrder))
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (t: Throwable) {
                        Log.e(TAG, "Failed to insert station ${station.StationUuid} in addMultiple (${getSaveId()})", t)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.e(TAG, "addMultiple failed (${getSaveId()})", t)
            }
        }
    }

    open fun addAll(stations: List<DataRadioStation>?) {
        if (stations == null) return
        addMultiple(stations)
    }

    val first: DataRadioStation? get() = synchronized(this) { listStations.firstOrNull() }

    fun getById(id: String): DataRadioStation? = synchronized(this) { listStations.find { it.StationUuid == id } }

    fun getNextById(id: String): DataRadioStation? = synchronized(this) {
        if (listStations.isEmpty()) return null
        val idx = listStations.indexOfFirst { it.StationUuid == id }
        if (idx == -1 || idx == listStations.size - 1) return listStations[0]
        return listStations[idx + 1]
    }

    fun getPreviousById(id: String): DataRadioStation? = synchronized(this) {
        if (listStations.isEmpty()) return null
        val idx = listStations.indexOfFirst { it.StationUuid == id }
        if (idx == -1 || idx == 0) return listStations.last()
        return listStations[idx - 1]
    }

    open fun remove(id: String): Int = synchronized(this) {
        val idx = listStations.indexOfFirst { it.StationUuid == id }
        if (idx != -1) {
            val station = listStations[idx]
            scope.launch(Dispatchers.IO) {
                try {
                    if (getSaveId() == "favourites") {
                        userDb.favoriteDao().deleteByUuid(id)
                        userDb.favoriteListDao().removeStationFromAllLists(id)
                    } else if (getSaveId() == "history") {
                        userDb.historyDao().deleteByUuid(id)
                    } else if (getSaveId() == "custom") {
                        userDb.customStationDao().deleteByUuid(id)
                    }
                    withContext(Dispatchers.Main) {
                        stationStatusListener?.onStationStatusChanged(station, favourite = false)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    Log.e(TAG, "Failed to remove station $id (${getSaveId()})", t)
                }
            }
            return idx
        }
        return -1
    }

    open fun restore(station: DataRadioStation, pos: Int) {
        add(station)
    }

    open fun reorder(fromIndex: Int, toIndex: Int) {
        // Implement in subclasses
    }

    open fun persistOrder(stations: List<DataRadioStation>) {
        // Implement in subclasses
    }

    fun clear() {
        scope.launch(Dispatchers.IO) {
            try {
                if (getSaveId() == "favourites") {
                    val list = userDb.favoriteDao().getAllFavorites()
                    list.forEach { userDb.favoriteDao().delete(it) }
                    userDb.favoriteListDao().deleteAllItems()
                } else if (getSaveId() == "history") {
                    userDb.historyDao().clearAll()
                } else if (getSaveId() == "custom") {
                    userDb.customStationDao().deleteAll()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to clear stations (${getSaveId()})", t)
            }
        }
    }

    fun size(): Int = synchronized(this) { listStations.size }
    fun isEmpty(): Boolean = synchronized(this) { listStations.isEmpty() }
    fun has(id: String): Boolean = synchronized(this) { stationsSet.contains(id) }

    fun getList(): List<DataRadioStation> = synchronized(this) { listStations.toList() }

    open fun load() {}
    open fun save() {}

    data class ImportedM3UPlaylist(
        val amaradioPlaylistId: String?,
        val playlistName: String?,
        val stations: List<DataRadioStation>
    )

    open suspend fun awaitPendingPersistence() {}

    open suspend fun getOrderedStationsFromDb(): List<DataRadioStation> {
        awaitLoaded()
        awaitPendingPersistence()
        return getList()
    }

    suspend fun exportM3UFromDb(writer: Writer): Boolean {
        return try {
            val stations = getOrderedStationsFromDb()
            Log.i(TAG, "Exporting ${stations.size} stations from DB to M3U (saveId=${getSaveId()})")
            exportM3U(writer, stations)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.e(TAG, "DB-backed M3U export failed (saveId=${getSaveId()})", t)
            false
        }
    }

    fun exportM3U(writer: Writer): Boolean = exportM3U(writer, getList())

    fun exportM3U(
        writer: Writer,
        stations: List<DataRadioStation>,
        playlistId: String? = null,
        playlistName: String? = null
    ): Boolean {
        return try {
            Log.d(
                TAG,
                "Writing M3U: count=${stations.size}, playlistId=${playlistId ?: "ALL"}, playlistName=${playlistName ?: "<none>"}"
            )
            com.ounben.amaradio.favorites.FavoritePlaylistM3U.writeM3U(
                writer = writer,
                stations = stations,
                playlistId = playlistId,
                playlistName = playlistName
            )
            true
        } catch (t: Throwable) {
            Log.e(
                TAG,
                "M3U export failed (count=${stations.size}, playlistId=${playlistId ?: "ALL"})",
                t
            )
            false
        }
    }

    suspend fun importM3U(reader: Reader): List<DataRadioStation>? =
        importM3UWithMetadata(reader)?.stations

    suspend fun importM3UWithMetadata(reader: Reader): ImportedM3UPlaylist? = withContext(Dispatchers.IO) {
        try {
            val app = context.applicationContext as? AMARadioApp
            val catalogDao = AMARadioDatabase.getDatabase(context).stationDao()
            val parsed = com.ounben.amaradio.favorites.FavoritePlaylistM3U.parseM3UOrPLS(reader)
            val resultStations = mutableListOf<DataRadioStation>()

            for (entry in parsed.entries) {
                val streamUrl = entry.streamUrl
                val uuid = entry.uuid
                val currentTitle = entry.title
                var station: DataRadioStation? = null

                // 1. If UUID is present, try local databases first
                if (!uuid.isNullOrEmpty()) {
                    try {
                        val catalogEntity = catalogDao.getStationByUuid(uuid)
                        if (catalogEntity != null) {
                            station = catalogEntity.toDataStation()
                        } else {
                            val customEntity = userDb.customStationDao().getByUuid(uuid)
                            if (customEntity != null) {
                                station = customEntity.toDataStation()
                            } else {
                                val favEntity = userDb.favoriteDao().getByUuid(uuid)
                                if (favEntity != null) {
                                    station = favEntity.toDataStation()
                                } else {
                                    val histEntity = userDb.historyDao().getByUuid(uuid)
                                    if (histEntity != null) {
                                        station = histEntity.toDataStation()
                                    } else if (app != null) {
                                        try {
                                            station = Utils.getStationByUuid(app.httpClient, context, uuid)
                                        } catch (e: CancellationException) {
                                            throw e
                                        } catch (t: Throwable) {
                                            Log.w(TAG, "Failed to fetch station by UUID: $uuid", t)
                                        }
                                    }
                                }
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (t: Throwable) {
                        Log.w(TAG, "UUID lookup failed during M3U import for uuid=$uuid", t)
                    }
                }

                // 2. If station not found by UUID, try lookup by Stream URL in local DB
                if (station == null) {
                    try {
                        val catalogEntity = catalogDao.getStationByUrl(streamUrl)
                        if (catalogEntity != null) {
                            station = catalogEntity.toDataStation()
                        } else {
                            val customEntity = userDb.customStationDao().getByUrl(streamUrl)
                            if (customEntity != null) {
                                station = customEntity.toDataStation()
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (t: Throwable) {
                        Log.w(TAG, "Stream URL lookup failed during M3U import", t)
                    }
                }

                // 3. Fallback: Create station object directly from M3U metadata
                if (station == null) {
                    val fallbackName = currentTitle?.ifBlank { null }
                        ?: streamUrl.substringAfterLast("/").substringBefore("?").ifBlank { null }
                        ?: "Radio Station"
                    val fallbackUuid = uuid?.ifBlank { null }
                        ?: CustomStationManager.generateUuidFromUrl(streamUrl)

                    station = DataRadioStation(
                        Name = fallbackName,
                        StationUuid = fallbackUuid,
                        StreamUrl = streamUrl
                    )
                }

                resultStations.add(station)
            }

            ImportedM3UPlaylist(
                amaradioPlaylistId = parsed.amaradioPlaylistId,
                playlistName = parsed.playlistName,
                stations = resultStations.distinctBy { it.StationUuid }
            )
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.e(TAG, "M3U import failed", t)
            null
        }
    }
    
    private fun FavoriteEntity.toDataStation() = DataRadioStation(
        Name = Name, StationUuid = StationUuid, StreamUrl = Url, IconUrl = Favicon,
        HomePageUrl = Homepage, Country = Country, CountryCode = CountryCode, 
        TagsAll = Tags, Language = Language, Codec = Codec, Bitrate = Bitrate,
        Votes = Votes, State = Subcountry, ClickCount = clickcount, 
        ClickTrend = ClickTrend, LastChangeTime = LastChangeTime, 
        Creation = Creation, ChangeUuid = ChangeUuid, LastCheckOkTime = LastCheckOkTime
    )

    private fun HistoryEntity.toDataStation() = DataRadioStation(
        Name = Name, StationUuid = StationUuid, StreamUrl = Url, IconUrl = Favicon,
        HomePageUrl = Homepage, Country = Country, CountryCode = CountryCode, 
        TagsAll = Tags, Language = Language, Codec = Codec, Bitrate = Bitrate,
        Votes = Votes, State = Subcountry, ClickCount = clickcount, 
        ClickTrend = ClickTrend, LastChangeTime = LastChangeTime, 
        Creation = Creation, ChangeUuid = ChangeUuid, LastCheckOkTime = LastCheckOkTime
    )

    private fun DataRadioStation.toFavoriteEntity(order: Int = 0) = FavoriteEntity(
        StationUuid = StationUuid, Name = Name, Url = StreamUrl, Favicon = IconUrl,
        Homepage = HomePageUrl, Country = Country, CountryCode = CountryCode, 
        Tags = TagsAll, Language = Language, Codec = Codec, Bitrate = Bitrate,
        Votes = Votes, Subcountry = State, clickcount = ClickCount, 
        ClickTrend = ClickTrend, LastChangeTime = LastChangeTime, 
        Creation = Creation, ChangeUuid = ChangeUuid, LastCheckOkTime = LastCheckOkTime,
        addedAt = Date(), displayOrder = order
    )

    private fun DataRadioStation.toHistoryEntity() = HistoryEntity(
        StationUuid = StationUuid, Name = Name, Url = StreamUrl, Favicon = IconUrl,
        Homepage = HomePageUrl, Country = Country, CountryCode = CountryCode, 
        Tags = TagsAll, Language = Language, Codec = Codec, Bitrate = Bitrate,
        Votes = Votes, Subcountry = State, clickcount = ClickCount, 
        ClickTrend = ClickTrend, LastChangeTime = LastChangeTime, 
        Creation = Creation, ChangeUuid = ChangeUuid, LastCheckOkTime = LastCheckOkTime,
        lastPlayedAt = Date()
    )
}

/**
 * Temporary queue for a displayed list. [source] tells which persistent list it was
 * built from (PlaybackSource.SOURCE_*), [playlistId] which favorite playlist, and
 * [filterId] which filter tab (or [PlaybackSource.FILTER_ID_LOCAL]), so it can be
 * restored after a restart (PlaybackSource).
 */
class InMemoryStationQueue(
    context: Context,
    stations: List<DataRadioStation>,
    val source: String? = null,
    val playlistId: String? = null,
    val filterId: String? = null
) : StationSaveManager(context) {
    init {
        updateInMem(stations)
    }

    public override fun updateInMem(stations: List<DataRadioStation>) = synchronized(this) {
        listStations.clear()
        stationsSet.clear()
        stations.forEach {
            it.queue = this
            listStations.add(it)
            stationsSet.add(it.StationUuid)
        }
    }

    override fun getSaveId(): String = "in_memory"
}
