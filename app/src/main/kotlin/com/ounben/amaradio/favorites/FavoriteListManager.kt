package com.ounben.amaradio.favorites

import android.content.Context
import android.util.Log
import com.ounben.amaradio.AMARadioApp
import com.ounben.amaradio.SerializedOrderPersister
import com.ounben.amaradio.database.toDataStation
import com.ounben.amaradio.database.user.AMARadioUserDatabase
import com.ounben.amaradio.database.user.FavoriteListEntity
import com.ounben.amaradio.database.user.FavoriteListItemEntity
import com.ounben.amaradio.station.DataRadioStation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

object FavoriteListHelper {

    fun filterStationsForList(
        allFavorites: List<DataRadioStation>,
        allItems: List<FavoriteListItemEntity>,
        selectedListId: String?
    ): List<DataRadioStation> {
        if (selectedListId == null) return allFavorites

        val favoritesByUuid = allFavorites.associateBy { it.StationUuid }
        return allItems
            .asSequence()
            .filter { it.listId == selectedListId }
            .sortedWith(compareBy<FavoriteListItemEntity> { it.displayOrder }.thenBy { it.addedAt })
            .mapNotNull { favoritesByUuid[it.stationUuid] }
            .toList()
    }

    fun computeListCounts(
        allFavorites: List<DataRadioStation>,
        allItems: List<FavoriteListItemEntity>
    ): Map<String, Int> {
        val validUuids = allFavorites.mapTo(HashSet()) { it.StationUuid }
        val counts = HashMap<String, Int>()
        for (item in allItems) {
            if (item.stationUuid in validUuids) {
                counts[item.listId] = (counts[item.listId] ?: 0) + 1
            }
        }
        return counts
    }

    fun computeMovedList(
        lists: List<FavoriteListEntity>,
        fromIndex: Int,
        toIndex: Int
    ): List<FavoriteListEntity>? {
        if (fromIndex !in lists.indices || toIndex !in lists.indices || fromIndex == toIndex) return null
        val mutable = lists.toMutableList()
        val moved = mutable.removeAt(fromIndex)
        mutable.add(toIndex, moved)
        return mutable.mapIndexed { index, entity -> entity.copy(displayOrder = index) }
    }

    fun computeReorderedLists(
        lists: List<FavoriteListEntity>,
        listId: String,
        delta: Int
    ): List<FavoriteListEntity>? {
        val currentIndex = lists.indexOfFirst { it.id == listId }
        if (currentIndex == -1) return null
        return computeMovedList(lists, currentIndex, currentIndex + delta)
    }

    fun computeUpdatedListItems(
        listId: String,
        existingItems: List<FavoriteListItemEntity>,
        allFavoritesOrdered: List<DataRadioStation>,
        selectedUuids: Set<String>,
        now: Long = System.currentTimeMillis()
    ): List<FavoriteListItemEntity> {
        val kept = existingItems
            .filter { it.stationUuid in selectedUuids }
            .sortedWith(compareBy<FavoriteListItemEntity> { it.displayOrder }.thenBy { it.addedAt })
        val keptUuids = kept.mapTo(HashSet()) { it.stationUuid }

        val added = allFavoritesOrdered
            .asSequence()
            .map { it.StationUuid }
            .filter { it in selectedUuids && it !in keptUuids }
            .map { uuid ->
                FavoriteListItemEntity(
                    listId = listId,
                    stationUuid = uuid,
                    displayOrder = 0,
                    addedAt = now
                )
            }
            .toList()

        return (kept + added).mapIndexed { index, item ->
            item.copy(displayOrder = index)
        }
    }
}

class FavoriteListManager(private val context: Context) {

    companion object {
        private const val TAG = "FavoriteListManager"
    }

    private val userDb by lazy { AMARadioUserDatabase.getDatabase(context) }
    private val dao by lazy { userDb.favoriteListDao() }
    private val scope = CoroutineScope(
        Dispatchers.Main + SupervisorJob() + CoroutineExceptionHandler { _, throwable ->
            Log.e(TAG, "Uncaught coroutine exception in FavoriteListManager", throwable)
        }
    )

    private val listsOrderPersister = SerializedOrderPersister<List<FavoriteListEntity>>(
        scope = scope,
        dispatcher = Dispatchers.IO,
        onError = { t -> Log.e(TAG, "Failed persisting favorite lists order", t) }
    ) { orderedLists ->
        val updated = orderedLists.mapIndexed { index, list ->
            list.copy(displayOrder = index)
        }
        if (updated.isNotEmpty()) {
            dao.updateLists(updated)
            Log.d(TAG, "Persisted favorite lists order to Room (count=${updated.size})")
        }
    }

    private val listItemPersisters =
        ConcurrentHashMap<String, SerializedOrderPersister<List<DataRadioStation>>>()

    private fun persisterForList(listId: String): SerializedOrderPersister<List<DataRadioStation>> {
        return listItemPersisters.computeIfAbsent(listId) { id ->
            SerializedOrderPersister(
                scope = scope,
                dispatcher = Dispatchers.IO,
                onError = { t -> Log.e(TAG, "Failed persisting order for playlist $id", t) }
            ) { orderedStations ->
                val existingItems = dao.getItemsForList(id)
                val existingByUuid = existingItems.associateBy { it.stationUuid }
                val now = System.currentTimeMillis()
                val seen = HashSet<String>(orderedStations.size)
                val items = ArrayList<FavoriteListItemEntity>(
                    maxOf(orderedStations.size, existingItems.size)
                )
                for (station in orderedStations) {
                    if (!seen.add(station.StationUuid)) continue
                    val existing = existingByUuid[station.StationUuid]
                    items.add(
                        FavoriteListItemEntity(
                            listId = id,
                            stationUuid = station.StationUuid,
                            displayOrder = items.size,
                            addedAt = existing?.addedAt ?: now
                        )
                    )
                }
                // Preserve any items in this playlist not present in orderedStations (e.g. filtered view)
                for (existing in existingItems) {
                    if (seen.add(existing.stationUuid)) {
                        items.add(existing.copy(displayOrder = items.size))
                    }
                }
                if (items.size > orderedStations.size) {
                    Log.w(
                        TAG,
                        "Preserved ${items.size - orderedStations.size} playlist item(s) omitted from reorder snapshot (listId=$id, requested=${orderedStations.size}, existing=${existingItems.size})"
                    )
                }
                dao.replaceListItems(id, items)
                Log.d(TAG, "Persisted playlist station order to Room (listId=$id, count=${items.size})")
            }
        }
    }

    private val _listsFlow = MutableStateFlow<List<FavoriteListEntity>>(emptyList())
    val listsFlow: StateFlow<List<FavoriteListEntity>> = _listsFlow.asStateFlow()

    private val _allItemsFlow = MutableStateFlow<List<FavoriteListItemEntity>>(emptyList())
    val allItemsFlow: StateFlow<List<FavoriteListItemEntity>> = _allItemsFlow.asStateFlow()

    private val listsLoaded = CompletableDeferred<Unit>()
    private val itemsLoaded = CompletableDeferred<Unit>()

    val isLoaded: Boolean get() = listsLoaded.isCompleted && itemsLoaded.isCompleted

    suspend fun awaitLoaded() {
        listsLoaded.await()
        itemsLoaded.await()
    }

    init {
        scope.launch {
            try {
                (context.applicationContext as? AMARadioApp)?.userDbMigrationJob?.join()
                launch {
                    try {
                        dao.getAllListsFlow().collect { lists ->
                            _listsFlow.value = lists
                            listsLoaded.complete(Unit)
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (t: Throwable) {
                        Log.e("FavoriteListManager", "Failed loading favorite lists", t)
                    } finally {
                        listsLoaded.complete(Unit)
                    }
                }
                launch {
                    try {
                        dao.getAllItemsFlow().collect { items ->
                            _allItemsFlow.value = items
                            itemsLoaded.complete(Unit)
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (t: Throwable) {
                        Log.e("FavoriteListManager", "Failed loading favorite list items", t)
                    } finally {
                        itemsLoaded.complete(Unit)
                    }
                }
            } catch (e: CancellationException) {
                listsLoaded.complete(Unit)
                itemsLoaded.complete(Unit)
                throw e
            } catch (t: Throwable) {
                Log.e("FavoriteListManager", "Failed initializing FavoriteListManager", t)
                listsLoaded.complete(Unit)
                itemsLoaded.complete(Unit)
            }
        }
    }

    fun getListIdsForStationSync(stationUuid: String): Set<String> {
        return _allItemsFlow.value
            .asSequence()
            .filter { it.stationUuid == stationUuid }
            .map { it.listId }
            .toSet()
    }

    fun getStationUuidsForListSync(listId: String): Set<String> {
        return _allItemsFlow.value
            .asSequence()
            .filter { it.listId == listId }
            .map { it.stationUuid }
            .toSet()
    }

    fun createList(name: String, onCreated: ((String) -> Unit)? = null) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        val newId = UUID.randomUUID().toString()
        scope.launch(Dispatchers.IO) {
            val nextOrder = (dao.getMaxListOrder() ?: -1) + 1
            dao.insertList(
                FavoriteListEntity(
                    id = newId,
                    name = trimmed,
                    displayOrder = nextOrder,
                    createdAt = System.currentTimeMillis()
                )
            )
            if (onCreated != null) {
                scope.launch(Dispatchers.Main) {
                    onCreated(newId)
                }
            }
        }
    }

    fun renameList(listId: String, newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return
        scope.launch(Dispatchers.IO) {
            dao.renameList(listId, trimmed)
        }
    }

    fun deleteList(listId: String) {
        scope.launch(Dispatchers.IO) {
            dao.deleteListById(listId)
            val remaining = dao.getAllLists().mapIndexed { index, list ->
                list.copy(displayOrder = index)
            }
            if (remaining.isNotEmpty()) {
                dao.updateLists(remaining)
            }
        }
    }

    fun moveList(listId: String, delta: Int) {
        scope.launch(Dispatchers.IO) {
            val currentLists = dao.getAllLists()
            val updated = FavoriteListHelper.computeReorderedLists(currentLists, listId, delta) ?: return@launch
            dao.updateLists(updated)
        }
    }

    fun persistListsOrder(orderedLists: List<FavoriteListEntity>) {
        try {
            val snapshot = orderedLists.mapIndexed { index, list ->
                list.copy(displayOrder = index)
            }
            if (snapshot.isEmpty()) return
            _listsFlow.value = snapshot
            listsOrderPersister.submit(snapshot)
            Log.d(TAG, "Queued favorite lists order persistence (count=${snapshot.size})")
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to queue favorite lists order persistence (count=${orderedLists.size})", t)
        }
    }

    fun setStationLists(station: DataRadioStation, selectedListIds: Set<String>) {
        val app = context.applicationContext as? AMARadioApp
        if (selectedListIds.isNotEmpty() && app != null && !app.favouriteManager.has(station.StationUuid)) {
            app.favouriteManager.add(station)
        }

        scope.launch(Dispatchers.IO) {
            val currentIds = dao.getListIdsForStation(station.StationUuid).toSet()
            val toAdd = selectedListIds - currentIds
            val toRemove = currentIds - selectedListIds
            val now = System.currentTimeMillis()

            for (listId in toRemove) {
                dao.removeStationFromList(listId, station.StationUuid)
            }
            for (listId in toAdd) {
                val nextOrder = (dao.getMaxItemOrder(listId) ?: -1) + 1
                dao.insertItem(
                    FavoriteListItemEntity(
                        listId = listId,
                        stationUuid = station.StationUuid,
                        displayOrder = nextOrder,
                        addedAt = now
                    )
                )
            }
        }
    }

    /**
     * Adds [station] to the target playlist [listId] (and to Favorites if not yet starred),
     * preserving all other playlist assignments (used by Drag & Drop onto playlist targets).
     */
    fun addStationToList(station: DataRadioStation, listId: String) {
        val app = context.applicationContext as? AMARadioApp
        if (app != null && !app.favouriteManager.has(station.StationUuid)) {
            app.favouriteManager.add(station)
        }
        scope.launch(Dispatchers.IO) {
            val currentIds = dao.getListIdsForStation(station.StationUuid)
            if (listId !in currentIds) {
                val nextOrder = (dao.getMaxItemOrder(listId) ?: -1) + 1
                dao.insertItem(
                    FavoriteListItemEntity(
                        listId = listId,
                        stationUuid = station.StationUuid,
                        displayOrder = nextOrder,
                        addedAt = System.currentTimeMillis()
                    )
                )
            }
        }
    }

    fun setListStations(
        listId: String,
        allFavoritesOrdered: List<DataRadioStation>,
        selectedStationUuids: Set<String>
    ) {
        scope.launch(Dispatchers.IO) {
            val existing = dao.getItemsForList(listId)
            val updated = FavoriteListHelper.computeUpdatedListItems(
                listId = listId,
                existingItems = existing,
                allFavoritesOrdered = allFavoritesOrdered,
                selectedUuids = selectedStationUuids
            )
            dao.replaceListItems(listId, updated)
        }
    }

    fun removeStationFromList(listId: String, stationUuid: String) {
        scope.launch(Dispatchers.IO) {
            dao.removeStationFromList(listId, stationUuid)
        }
    }

    fun persistListOrder(listId: String, orderedStations: List<DataRadioStation>) {
        try {
            val snapshot = orderedStations.toList()
            // Optimistically update in-memory items for this playlist so UI/sync reads stay consistent
            val currentItems = _allItemsFlow.value
            val existingForList = currentItems.filter { it.listId == listId }
            val existingByUuid = existingForList.associateBy { it.stationUuid }
            val otherItems = currentItems.filter { it.listId != listId }
            val now = System.currentTimeMillis()
            val seen = HashSet<String>(snapshot.size)
            val reorderedForList = ArrayList<FavoriteListItemEntity>(
                maxOf(snapshot.size, existingForList.size)
            )
            for (station in snapshot) {
                if (!seen.add(station.StationUuid)) continue
                val existing = existingByUuid[station.StationUuid]
                reorderedForList.add(
                    FavoriteListItemEntity(
                        listId = listId,
                        stationUuid = station.StationUuid,
                        displayOrder = reorderedForList.size,
                        addedAt = existing?.addedAt ?: now
                    )
                )
            }
            for (existing in existingForList) {
                if (seen.add(existing.stationUuid)) {
                    reorderedForList.add(existing.copy(displayOrder = reorderedForList.size))
                }
            }
            _allItemsFlow.value = otherItems + reorderedForList
            persisterForList(listId).submit(snapshot)
            Log.d(TAG, "Queued playlist order persistence (listId=$listId, count=${snapshot.size})")
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to queue playlist order persistence (listId=$listId, count=${orderedStations.size})", t)
        }
    }

    suspend fun awaitPendingPersistence(listId: String? = null) {
        try {
            listsOrderPersister.awaitIdle()
            if (listId != null) {
                listItemPersisters[listId]?.awaitIdle()
            } else {
                for (persister in listItemPersisters.values) {
                    persister.awaitIdle()
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.w(TAG, "Failed awaiting pending playlist order persistence (listId=${listId ?: "ALL"})", t)
        }
    }

    suspend fun getOrderedStationsForListFromDb(listId: String): List<DataRadioStation> =
        withContext(Dispatchers.IO) {
            try {
                awaitLoaded()
                (context.applicationContext as? AMARadioApp)?.favouriteManager?.let { favMgr ->
                    favMgr.awaitLoaded()
                    favMgr.awaitPendingPersistence()
                }
                awaitPendingPersistence(listId)
                val allFavorites = userDb.favoriteDao().getAllFavorites().map { it.toDataStation() }
                val listItems = dao.getItemsForList(listId)
                val ordered = FavoriteListHelper.filterStationsForList(allFavorites, listItems, listId)
                Log.d(TAG, "Loaded ${ordered.size} ordered stations from Room for playlist=$listId")
                ordered
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.e(TAG, "Failed reading ordered stations for playlist=$listId from Room, falling back to in-memory cache", t)
                val allFavorites = (context.applicationContext as? AMARadioApp)?.favouriteManager?.getList().orEmpty()
                getOrderedStationsForListSync(listId, allFavorites)
            }
        }

    fun getOrderedStationsForListSync(listId: String, allFavorites: List<DataRadioStation>): List<DataRadioStation> {
        return FavoriteListHelper.filterStationsForList(allFavorites, _allItemsFlow.value, listId)
    }

    fun findListByIdSync(listId: String): FavoriteListEntity? {
        return _listsFlow.value.find { it.id == listId }
    }

    suspend fun addStationsToFavoritesPreservingOrder(stations: List<DataRadioStation>) =
        withContext(Dispatchers.IO) {
            val distinctStations = stations.distinctBy { it.StationUuid }
            val favDao = userDb.favoriteDao()
            var maxFavOrder = favDao.getMaxOrder() ?: -1
            for (station in distinctStations) {
                if (favDao.getByUuid(station.StationUuid) == null) {
                    maxFavOrder++
                    favDao.insert(
                        com.ounben.amaradio.database.user.FavoriteEntity(
                            StationUuid = station.StationUuid,
                            Name = station.Name,
                            Url = station.StreamUrl,
                            Favicon = station.IconUrl,
                            Homepage = station.HomePageUrl,
                            Country = station.Country,
                            CountryCode = station.CountryCode,
                            Tags = station.TagsAll,
                            Language = station.Language,
                            Codec = station.Codec,
                            Bitrate = station.Bitrate,
                            Votes = station.Votes,
                            Subcountry = station.State,
                            clickcount = station.ClickCount,
                            ClickTrend = station.ClickTrend,
                            LastChangeTime = station.LastChangeTime,
                            Creation = station.Creation,
                            ChangeUuid = station.ChangeUuid,
                            LastCheckOkTime = station.LastCheckOkTime,
                            displayOrder = maxFavOrder
                        )
                    )
                }
            }
        }

    /**
     * Persists an imported playlist and ensures all referenced stations exist in Favorites
     * (preserving the displayOrder of already-favorited stations).
     *
     * @param requestedListId AMARadio playlist UUID from M3U, or null to generate a new UUID.
     * @param replaceExisting When true and [requestedListId] already exists in DB, updates that
     *   playlist's name and replaces its items; when false, creates a new playlist with a fresh UUID.
     * @return Pair of (finalListId, finalListName).
     */
    suspend fun importPlaylist(
        requestedListId: String?,
        playlistName: String,
        stations: List<DataRadioStation>,
        replaceExisting: Boolean
    ): Pair<String, String> = kotlinx.coroutines.withContext(Dispatchers.IO) {
        val cleanName = playlistName.trim().ifEmpty { "Playlist" }
        val distinctStations = stations.distinctBy { it.StationUuid }

        // 1. Ensure all stations exist in Favorites without changing the order of existing favorites
        addStationsToFavoritesPreservingOrder(distinctStations)

        // 2. Create or update the playlist entity
        val existingList = if (!requestedListId.isNullOrBlank()) {
            dao.getAllLists().find { it.id == requestedListId }
        } else {
            null
        }

        val now = System.currentTimeMillis()
        val finalListId: String
        val existingItemsByUuid: Map<String, FavoriteListItemEntity>

        if (existingList != null && replaceExisting) {
            finalListId = existingList.id
            dao.renameList(finalListId, cleanName)
            existingItemsByUuid = dao.getItemsForList(finalListId).associateBy { it.stationUuid }
        } else {
            finalListId = if (existingList == null && !requestedListId.isNullOrBlank()) {
                requestedListId
            } else {
                UUID.randomUUID().toString()
            }
            val nextOrder = (dao.getMaxListOrder() ?: -1) + 1
            dao.insertList(
                FavoriteListEntity(
                    id = finalListId,
                    name = cleanName,
                    displayOrder = nextOrder,
                    createdAt = now
                )
            )
            existingItemsByUuid = emptyMap()
        }

        // 3. Persist playlist station items in exact M3U order
        val items = distinctStations.mapIndexed { index, station ->
            FavoriteListItemEntity(
                listId = finalListId,
                stationUuid = station.StationUuid,
                displayOrder = index,
                addedAt = existingItemsByUuid[station.StationUuid]?.addedAt ?: now
            )
        }
        dao.replaceListItems(finalListId, items)

        finalListId to cleanName
    }
}
