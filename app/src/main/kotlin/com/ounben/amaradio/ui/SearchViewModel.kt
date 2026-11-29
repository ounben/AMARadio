package com.ounben.amaradio.ui

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ounben.amaradio.AMARadioApp
import com.ounben.amaradio.database.AMARadioDatabase
import com.ounben.amaradio.database.toDataStation
import com.ounben.amaradio.station.DataRadioStation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SearchViewModel(application: Application) : AndroidViewModel(application) {

    companion object {
        private const val TAG = "SearchViewModel"
    }

    data class SearchUiState(
        val results: List<DataRadioStation> = emptyList(),
        val favoriteIds: Set<String> = emptySet(),
        val isSearching: Boolean = false,
        val error: String? = null
    )

    private val _uiState = MutableStateFlow(SearchUiState())
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

    private val app = application as AMARadioApp
    private var searchJob: Job? = null

    init {
        viewModelScope.launch {
            try {
                app.favouriteManager.stationsFlow.collect { favorites ->
                    try {
                        val ids = favorites.map { it.StationUuid }.toSet()
                        _uiState.update { it.copy(favoriteIds = ids) }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (t: Throwable) {
                        Log.w(TAG, "Failed to update favorite IDs in SearchViewModel", t)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.e(TAG, "Favorites flow collection failed", t)
            }
        }
    }

    fun search(query: String) {
        searchJob?.cancel()

        val cleanedQuery = query.trim()
        if (cleanedQuery.length < 2) {
            _uiState.update { it.copy(results = emptyList(), isSearching = false, error = null) }
            return
        }

        searchJob = viewModelScope.launch {
            try {
                delay(300)
                _uiState.update { it.copy(isSearching = true, error = null) }

                val queryWords = cleanedQuery.split(Regex("\\s+")).filter { it.isNotBlank() }

                // STRICT OFFLINE SEARCH: Only use local SQL database
                val localResults = withContext(Dispatchers.IO) {
                    val dao = AMARadioDatabase.getDatabase(app).stationDao()
                    if (queryWords.size > 1) {
                        dao.searchStationsMulti(
                            queryWords.getOrNull(0),
                            queryWords.getOrNull(1),
                            queryWords.getOrNull(2)
                        )
                    } else {
                        dao.searchStations(cleanedQuery)
                    }
                }

                val prioritized = withContext(Dispatchers.Default) {
                    val decoded = localResults.map { it.toDataStation() }
                    decoded.sortedWith(compareByDescending<DataRadioStation> { station ->
                        SearchUtils.calculateMultiWordScore(station.Name, queryWords)
                    }.thenByDescending { it.ClickCount })
                }

                _uiState.update { it.copy(results = prioritized, isSearching = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.e(TAG, "Offline search failed for query='$cleanedQuery'", t)
                _uiState.update {
                    it.copy(
                        results = emptyList(),
                        isSearching = false,
                        error = t.localizedMessage ?: "Search failed"
                    )
                }
            }
        }
    }

    fun clearResults() {
        searchJob?.cancel()
        _uiState.update { it.copy(results = emptyList(), isSearching = false, error = null) }
    }
}
