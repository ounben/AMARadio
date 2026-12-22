package com.ounben.amaradio.ui

import android.app.Application
import android.content.SharedPreferences
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.preference.PreferenceManager
import com.ounben.amaradio.AMARadioApp
import com.ounben.amaradio.database.user.FavoriteListEntity
import com.ounben.amaradio.favorites.FavoriteListHelper
import com.ounben.amaradio.station.DataRadioStation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class LocalManagerType {
    HISTORY, FAVOURITES, CUSTOM
}

class LocalStationsViewModel(application: Application, private val type: LocalManagerType) : AndroidViewModel(application) {

    companion object {
        private const val TAG = "LocalStationsViewModel"
    }

    data class LocalStationsUiState(
        val stations: List<DataRadioStation> = emptyList(),
        val filteredStations: List<DataRadioStation> = emptyList(),
        val isGrid: Boolean = false,
        val query: String = "",
        val favoriteLists: List<FavoriteListEntity> = emptyList(),
        val selectedListId: String? = null,
        val listItemCounts: Map<String, Int> = emptyMap()
    )

    private val _uiState = MutableStateFlow(LocalStationsUiState())
    val uiState: StateFlow<LocalStationsUiState> = _uiState.asStateFlow()

    private val _query = MutableStateFlow("")
    private val _selectedListId = MutableStateFlow<String?>(null)

    private val app = application as AMARadioApp
    private val manager = when (type) {
        LocalManagerType.HISTORY -> app.historyManager
        LocalManagerType.FAVOURITES -> app.favouriteManager
        LocalManagerType.CUSTOM -> app.customStationManager
    }
    private val sharedPref = PreferenceManager.getDefaultSharedPreferences(application)

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == "icons_only_favorites_style") {
            refreshGridMode()
        }
    }

    init {
        refreshGridMode()
        try {
            sharedPref.registerOnSharedPreferenceChangeListener(prefListener)
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to register SharedPreferences listener", t)
        }

        if (type == LocalManagerType.FAVOURITES) {
            viewModelScope.launch {
                try {
                    combine(
                        manager.stationsFlow,
                        app.favoriteListManager.listsFlow,
                        app.favoriteListManager.allItemsFlow,
                        _selectedListId,
                        _query
                    ) { stations, lists, allItems, selectedListId, query ->
                        val effectiveListId = if (selectedListId != null && lists.none { it.id == selectedListId }) {
                            null
                        } else {
                            selectedListId
                        }
                        val counts = FavoriteListHelper.computeListCounts(stations, allItems)
                        val baseStations = FavoriteListHelper.filterStationsForList(stations, allItems, effectiveListId)
                        val filtered = withContext(Dispatchers.Default) {
                            if (query.isEmpty()) baseStations
                            else baseStations.filter {
                                it.Name.contains(query, ignoreCase = true) || it.TagsAll.contains(query, ignoreCase = true)
                            }
                        }
                        if (effectiveListId != selectedListId) {
                            _selectedListId.value = null
                        }
                        LocalStationsUiState(
                            stations = stations,
                            filteredStations = filtered,
                            isGrid = _uiState.value.isGrid,
                            query = query,
                            favoriteLists = lists,
                            selectedListId = effectiveListId,
                            listItemCounts = counts
                        )
                    }.collectLatest { newState ->
                        _uiState.value = newState
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    Log.e(TAG, "Favorites combine flow failed", t)
                }
            }
        } else {
            viewModelScope.launch {
                try {
                    combine(manager.stationsFlow, _query) { stations, query ->
                        val filtered = withContext(Dispatchers.Default) {
                            if (query.isEmpty()) stations
                            else stations.filter {
                                it.Name.contains(query, ignoreCase = true) || it.TagsAll.contains(query, ignoreCase = true)
                            }
                        }
                        stations to (query to filtered)
                    }.collectLatest { (stations, queryAndFiltered) ->
                        val (query, filtered) = queryAndFiltered
                        _uiState.update { state ->
                            state.copy(stations = stations, query = query, filteredStations = filtered)
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    Log.e(TAG, "Local stations combine flow failed (type=$type)", t)
                }
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        try {
            sharedPref.unregisterOnSharedPreferenceChangeListener(prefListener)
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to unregister SharedPreferences listener", t)
        }
    }

    fun refreshGridMode() {
        val isGrid = try {
            sharedPref.getBoolean("icons_only_favorites_style", false)
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to read grid mode preference", t)
            false
        }
        _uiState.update { it.copy(isGrid = isGrid) }
    }

    fun search(query: String) {
        _query.value = query
    }

    fun selectFavoriteList(listId: String?) {
        _selectedListId.value = listId
    }

    fun createFavoriteList(name: String, selectAfterCreate: Boolean = true) {
        try {
            app.favoriteListManager.createList(name) { newId ->
                if (selectAfterCreate) {
                    _selectedListId.value = newId
                }
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to create favorite list '$name'", t)
        }
    }

    fun renameFavoriteList(listId: String, newName: String) {
        try {
            app.favoriteListManager.renameList(listId, newName)
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to rename favorite list $listId", t)
        }
    }

    fun deleteFavoriteList(listId: String) {
        try {
            if (_selectedListId.value == listId) {
                _selectedListId.value = null
            }
            app.favoriteListManager.deleteList(listId)
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to delete favorite list $listId", t)
        }
    }

    fun moveFavoriteList(listId: String, delta: Int) {
        try {
            app.favoriteListManager.moveList(listId, delta)
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to move favorite list $listId", t)
        }
    }

    fun updateFavoriteListsOrder(orderedLists: List<FavoriteListEntity>) {
        try {
            app.favoriteListManager.persistListsOrder(orderedLists)
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to persist favorite lists order", t)
        }
    }

    fun setStationsForList(listId: String, selectedUuids: Set<String>) {
        try {
            app.favoriteListManager.setListStations(listId, _uiState.value.stations, selectedUuids)
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to update stations for list $listId", t)
        }
    }

    fun removeStationFromSelectedList(stationUuid: String) {
        try {
            val listId = _selectedListId.value ?: return
            app.favoriteListManager.removeStationFromList(listId, stationUuid)
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to remove station $stationUuid from selected list", t)
        }
    }

    fun getStationUuidsForList(listId: String): Set<String> {
        return try {
            app.favoriteListManager.getStationUuidsForListSync(listId)
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to read station UUIDs for list $listId", t)
            emptySet()
        }
    }

    fun reorder(fromIndex: Int, toIndex: Int) {
        try {
            manager.reorder(fromIndex, toIndex)
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to reorder stations ($fromIndex -> $toIndex)", t)
        }
    }

    fun updateAllOrder(stations: List<DataRadioStation>) {
        if (_query.value.isNotEmpty()) {
            Log.d(TAG, "Ignoring reorder while search filter is active (queryLength=${_query.value.length})")
            return
        }
        try {
            val activeListId = if (type == LocalManagerType.FAVOURITES) _selectedListId.value else null
            if (activeListId != null) {
                app.favoriteListManager.persistListOrder(activeListId, stations)
            } else {
                manager.persistOrder(stations)
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to persist station order (type=$type, count=${stations.size})", t)
        }
    }
}

class LocalStationsViewModelFactory(private val app: AMARadioApp, private val type: LocalManagerType) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        return LocalStationsViewModel(app, type) as T
    }
}
