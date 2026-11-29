package com.ounben.amaradio.history

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.cachedIn
import com.ounben.amaradio.AMARadioApp
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

class TrackHistoryViewModel(application: Application) : AndroidViewModel(application) {
    val allHistoryPaged: Flow<PagingData<TrackHistoryEntry>> = try {
        val app = getApplication<AMARadioApp>()
        app.trackHistoryRepository.allHistoryPagedFlow.cachedIn(viewModelScope)
    } catch (t: Throwable) {
        Log.e(TAG, "Failed to initialize track history paging flow", t)
        flowOf(PagingData.empty())
    }

    companion object {
        private const val TAG = "TrackHistoryViewModel"
    }
}
