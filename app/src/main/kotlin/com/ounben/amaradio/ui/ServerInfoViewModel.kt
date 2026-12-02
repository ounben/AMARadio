package com.ounben.amaradio.ui

import android.app.Application
import android.content.SharedPreferences
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.ounben.amaradio.AMARadioApp
import com.ounben.amaradio.R
import com.ounben.amaradio.Utils
import com.ounben.amaradio.data.DataStatistics
import com.ounben.amaradio.database.AMARadioDatabase
import com.ounben.amaradio.database.toDataStation
import com.ounben.amaradio.station.DataRadioStation
import com.ounben.amaradio.sync.DatabaseSync
import com.ounben.amaradio.sync.DatabaseSyncState
import com.ounben.amaradio.sync.DatabaseUpdate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ServerInfoViewModel(application: Application) : AndroidViewModel(application) {

    companion object {
        private const val TAG = "ServerInfoViewModel"
    }

    data class ServerInfoUiState(
        val statistics: List<DataStatistics> = emptyList(),
        val localStationCount: Int = 0,
        val lastSyncTime: String = "Never",
        val recentChanges: List<DataRadioStation> = emptyList(),
        val favoriteIds: Set<String> = emptySet(),
        val isLoading: Boolean = false,
        val isSyncing: Boolean = false,
        val syncProgressText: String = "",
        val currentSyncMode: String = "",
        val error: String? = null
    )

    private val _uiState = MutableStateFlow(ServerInfoUiState())
    val uiState: StateFlow<ServerInfoUiState> = _uiState.asStateFlow()

    private val app = application as AMARadioApp
    private val database get() = AMARadioDatabase.getDatabase(app)
    private val sharedPref = androidx.preference.PreferenceManager.getDefaultSharedPreferences(app)

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
        if (key == "last_db_sync_time") {
            val lastSync = try {
                prefs.getString("last_db_sync_time", "Never") ?: "Never"
            } catch (t: Throwable) {
                Log.w(TAG, "Failed to read last_db_sync_time preference", t)
                "Never"
            }
            _uiState.update { it.copy(lastSyncTime = lastSync) }
            loadLocalDbInfo()
        }
    }

    init {
        val autoFetch = try {
            app.resources.getBoolean(R.bool.auto_fetch_server_stats)
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to read auto_fetch_server_stats resource", t)
            false
        }
        if (autoFetch) {
            loadStatistics()
        }
        loadLocalDbInfo()

        try {
            sharedPref.registerOnSharedPreferenceChangeListener(prefListener)
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to register SharedPreferences listener", t)
        }

        viewModelScope.launch {
            try {
                app.favouriteManager.stationsFlow.collect { favorites ->
                    val ids = favorites.map { it.StationUuid }.toSet()
                    _uiState.update { it.copy(favoriteIds = ids) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.e(TAG, "Failed observing favorites flow", t)
            }
        }

        // Observe live Sync Progress Flow
        viewModelScope.launch {
            try {
                DatabaseSync.progressFlow.collect { state ->
                    when (state) {
                        is DatabaseSyncState.Idle -> {
                            _uiState.update { it.copy(isSyncing = false, syncProgressText = "") }
                        }
                        is DatabaseSyncState.Running -> {
                            _uiState.update {
                                it.copy(
                                    isSyncing = true,
                                    syncProgressText = state.formattedProgress,
                                    currentSyncMode = state.mode
                                )
                            }
                        }
                        is DatabaseSyncState.Success -> {
                            _uiState.update {
                                it.copy(
                                    isSyncing = false,
                                    syncProgressText = "",
                                    lastSyncTime = state.lastSyncTime
                                )
                            }
                            loadLocalDbInfo()
                        }
                        is DatabaseSyncState.Error -> {
                            _uiState.update {
                                it.copy(
                                    isSyncing = false,
                                    syncProgressText = "",
                                    error = state.message
                                )
                            }
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.e(TAG, "Failed observing DatabaseSync.progressFlow", t)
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

    fun loadStatistics(forceUpdate: Boolean = false) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            try {
                val result = withContext(Dispatchers.IO) {
                    Utils.downloadFeedRelative(app.httpClient, app, "json/stats", forceUpdate, null)
                }

                if (result != null) {
                    val items = withContext(Dispatchers.Default) {
                        DataStatistics.DecodeJson(result).toList()
                    }
                    _uiState.update { it.copy(statistics = items, isLoading = false, error = null) }
                } else {
                    Log.w(TAG, "radio-browser.info is unreachable")
                    val errorMsg = app.getString(R.string.radio_browser_unreachable)
                    _uiState.update { it.copy(isLoading = false, error = errorMsg) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to load server statistics", t)
                val errorMsg = app.getString(R.string.radio_browser_unreachable)
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        error = errorMsg
                    )
                }
            }
        }
    }

    fun loadLocalDbInfo() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val count = database.stationDao().getStationCount()
                val lastSync = try {
                    sharedPref.getString("last_db_sync_time", "Never") ?: "Never"
                } catch (t: Throwable) {
                    Log.w(TAG, "Failed to read last_db_sync_time", t)
                    "Never"
                }
                val entities = database.stationDao().getRecentlyChangedStations()
                val stations = entities.map { it.toDataStation() }

                _uiState.update {
                    it.copy(
                        localStationCount = count,
                        lastSyncTime = lastSync,
                        recentChanges = stations
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to load local DB info", t)
            }
        }
    }

    fun triggerFullUpdate() {
        startSyncWorker("full")
    }

    fun triggerIncrementalUpdate() {
        startSyncWorker("incremental")
    }

    fun triggerManualSync() {
        triggerIncrementalUpdate()
    }

    private fun startSyncWorker(mode: String) {
        viewModelScope.launch {
            try {
                if (!Utils.hasAnyConnection(app)) {
                    val errorMsg = app.getString(R.string.database_error_no_connection)
                    Log.w(TAG, "Manual sync skipped (mode=$mode): no network connection")
                    _uiState.update { it.copy(isSyncing = false, error = errorMsg) }
                    return@launch
                }

                _uiState.update { it.copy(isSyncing = true, currentSyncMode = mode, error = null) }

                val syncRequest = OneTimeWorkRequestBuilder<DatabaseUpdate>()
                    .setInputData(workDataOf(DatabaseUpdate.KEY_MODE to mode))
                    .build()

                val workManager = WorkManager.getInstance(app)
                workManager.enqueueUniqueWork(
                    "radio_database_sync_manual",
                    androidx.work.ExistingWorkPolicy.KEEP,
                    syncRequest
                )

                workManager.getWorkInfoByIdFlow(syncRequest.id).collect { workInfo ->
                    if (workInfo != null && workInfo.state.isFinished) {
                        when (workInfo.state) {
                            WorkInfo.State.FAILED -> {
                                val errorText = workInfo.outputData.getString("error")
                                    ?: app.getString(R.string.database_error_failed)
                                Log.w(TAG, "Manual sync worker failed (mode=$mode): $errorText")
                                _uiState.update { it.copy(isSyncing = false, error = errorText) }
                            }
                            WorkInfo.State.CANCELLED -> {
                                Log.i(TAG, "Manual sync worker cancelled (mode=$mode)")
                                _uiState.update { it.copy(isSyncing = false, syncProgressText = "") }
                            }
                            else -> Unit
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to start or observe sync worker (mode=$mode)", t)
                val errorText = t.localizedMessage ?: app.getString(R.string.database_error_failed)
                _uiState.update { it.copy(isSyncing = false, syncProgressText = "", error = errorText) }
            }
        }
    }
}
