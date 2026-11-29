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
import java.io.Reader
import java.io.Writer
import java.util.Date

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
        private const val MAX_M3U_LINES = 50_000
        private const val MAX_M3U_CHARS = 10_000_000L
    }

    init {
        @Suppress("LeakingThis")
        loadFromDb()
    }

    suspend fun awaitLoaded() {
        initialLoadDone.await()
    }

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

    private fun updateInMem(stations: List<DataRadioStation>) = synchronized(this) {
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

    fun exportM3U(writer: Writer): Boolean {
        val stations = getList()
        return try {
            writer.write("#EXTM3U\n")
            stations.forEach {
                writer.write("#RADIOBROWSERUUID:${it.StationUuid}\n")
                writer.write("#EXTINF:-1,${it.Name}\n")
                writer.write("${it.StreamUrl}\n\n")
            }
            writer.flush()
            true
        } catch (t: Throwable) {
            Log.e(TAG, "M3U export failed", t)
            false
        }
    }

    suspend fun importM3U(reader: Reader): List<DataRadioStation>? = withContext(Dispatchers.IO) {
        try {
            val app = context.applicationContext as? AMARadioApp
            val catalogDao = AMARadioDatabase.getDatabase(context).stationDao()
            val resultStations = mutableListOf<DataRadioStation>()

            var currentUuid: String? = null
            var currentTitle: String? = null
            var lineCount = 0
            var totalChars = 0L

            val buffered = if (reader is java.io.BufferedReader) reader else java.io.BufferedReader(reader)
            while (true) {
                val rawLine = buffered.readLine() ?: break
                lineCount++
                totalChars += rawLine.length
                if (lineCount > MAX_M3U_LINES || totalChars > MAX_M3U_CHARS) {
                    Log.w(TAG, "M3U import truncated after reaching safety limit (lines=$lineCount, chars=$totalChars)")
                    break
                }

                val line = rawLine.trim()
                if (line.isEmpty()) continue

                if (line.startsWith("#RADIOBROWSERUUID:", ignoreCase = true)) {
                    val uuid = line.substringAfter("#RADIOBROWSERUUID:").trim()
                    if (uuid.isNotEmpty()) {
                        currentUuid = uuid
                    }
                } else if (line.startsWith("#EXTINF:", ignoreCase = true)) {
                    val commaIndex = line.indexOf(",")
                    if (commaIndex != -1) {
                        currentTitle = line.substring(commaIndex + 1).trim()
                    }
                } else if (!line.startsWith("#")) {
                    val streamUrl = line
                    var station: DataRadioStation? = null

                    // 1. If UUID is present, try local databases first
                    val uuid = currentUuid
                    if (!uuid.isNullOrEmpty()) {
                        try {
                            // Check local catalog DB
                            val catalogEntity = catalogDao.getStationByUuid(uuid)
                            if (catalogEntity != null) {
                                station = catalogEntity.toDataStation()
                            } else {
                                // Check custom stations DB
                                val customEntity = userDb.customStationDao().getByUuid(uuid)
                                if (customEntity != null) {
                                    station = customEntity.toDataStation()
                                } else {
                                    // Check favorites DB
                                    val favEntity = userDb.favoriteDao().getByUuid(uuid)
                                    if (favEntity != null) {
                                        station = favEntity.toDataStation()
                                    } else {
                                        // Check history DB
                                        val histEntity = userDb.historyDao().getByUuid(uuid)
                                        if (histEntity != null) {
                                            station = histEntity.toDataStation()
                                        } else if (app != null) {
                                            // Try online API for RadioBrowser UUIDs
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

                    // Reset for next entry
                    currentUuid = null
                    currentTitle = null
                }
            }

            resultStations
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

class InMemoryStationQueue(context: Context, stations: List<DataRadioStation>) : StationSaveManager(context) {
    init {
        updateInMem(stations)
    }

    fun updateInMem(stations: List<DataRadioStation>) = synchronized(this) {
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
