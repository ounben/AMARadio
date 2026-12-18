package com.ounben.amaradio.ui

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.preference.PreferenceManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainViewModel(application: Application) : AndroidViewModel(application) {
    companion object {
        private const val TAG = "MainViewModel"
    }

    private val sharedPref = PreferenceManager.getDefaultSharedPreferences(application)

    data class MainUiState(
        val isSearching: Boolean = false,
        val searchQuery: String = "",
        val isLoading: Boolean = false,
        val isGridView: Boolean = false,
        val stationsInitialTab: Int = 0,
        val activeStationsSubTab: Int = 0,
        val stationsTabRequest: Pair<Int, Int>? = null,
        val favoriteIds: Set<String> = emptySet()
    )

    private var nextStationsTabRequestId = 0

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private val app = application as com.ounben.amaradio.AMARadioApp

    init {
        val initialGrid = try {
            sharedPref.getBoolean("icons_only_favorites_style", false)
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to read grid view preference", t)
            false
        }
        _uiState.update { it.copy(isGridView = initialGrid) }

        viewModelScope.launch {
            try {
                app.favouriteManager.stationsFlow.collect { favorites ->
                    try {
                        val ids = withContext(Dispatchers.Default) {
                            favorites.map { it.StationUuid }.toSet()
                        }
                        _uiState.update { it.copy(favoriteIds = ids) }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (t: Throwable) {
                        Log.w(TAG, "Failed to update favorite IDs", t)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.e(TAG, "Favorites flow collection failed", t)
            }
        }
    }

    fun setSearchActive(active: Boolean) {
        _uiState.update { it.copy(isSearching = active) }
    }

    fun setSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun setLoading(loading: Boolean) {
        _uiState.update { it.copy(isLoading = loading) }
    }

    fun toggleGridView() {
        val newValue = !_uiState.value.isGridView
        _uiState.update { it.copy(isGridView = newValue) }
        try {
            sharedPref.edit().putBoolean("icons_only_favorites_style", newValue).apply()
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to persist grid view preference", t)
        }
    }

    fun setStationsInitialTab(tabIndex: Int) {
        val requestId = ++nextStationsTabRequestId
        _uiState.update {
            it.copy(
                stationsInitialTab = tabIndex,
                activeStationsSubTab = tabIndex,
                stationsTabRequest = requestId to tabIndex
            )
        }
    }

    fun consumeStationsTabRequest(requestId: Int) {
        _uiState.update { state ->
            if (state.stationsTabRequest?.first == requestId) {
                state.copy(stationsTabRequest = null)
            } else {
                state
            }
        }
    }

    fun setActiveStationsSubTab(tabIndex: Int) {
        _uiState.update { it.copy(activeStationsSubTab = tabIndex) }
    }
}
