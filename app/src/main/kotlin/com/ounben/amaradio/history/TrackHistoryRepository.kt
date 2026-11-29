package com.ounben.amaradio.history

import android.app.Application
import android.util.Log
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import com.ounben.amaradio.database.user.AMARadioUserDatabase
import kotlinx.coroutines.flow.Flow
import java.io.File
import java.util.concurrent.Executor

class TrackHistoryRepository(application: Application) {
    fun interface GetItemCallback {
        fun onItemFetched(trackHistoryEntry: TrackHistoryEntry?, dao: TrackHistoryDao)
    }

    private val dao: TrackHistoryDao
    private val queryExecutor: Executor
    val coverStorage: TrackCoverStorage = TrackCoverStorage(File(application.filesDir, TrackCoverStorage.DIR_NAME))
    val allHistoryPagedFlow: Flow<PagingData<TrackHistoryEntry>>

    private var insertsToTruncateLeft = TRUNCATE_FREQUENCY

    init {
        val db = AMARadioUserDatabase.getDatabase(application)
        dao = db.songHistoryDao()
        queryExecutor = db.databaseExecutor 
        allHistoryPagedFlow = Pager(
            config = PagingConfig(
                pageSize = HISTORY_PAGE_SIZE,
                enablePlaceholders = true
            ),
            pagingSourceFactory = { dao.getAllHistoryPaged() }
        ).flow

        queryExecutor.execute {
            try {
                dao.truncateHistory(TrackHistoryEntry.MAX_HISTORY_ITEMS_IN_TABLE)
                coverStorage.pruneUnused(dao.getAllArtUrls())
            } catch (t: Throwable) {
                Log.w(TAG, "Initial track history prune failed", t)
            }
        }
    }

    fun insert(historyEntry: TrackHistoryEntry) {
        queryExecutor.execute {
            try {
                dao.insert(historyEntry)
                if (insertsToTruncateLeft == 0) {
                    insertsToTruncateLeft = TRUNCATE_FREQUENCY
                    dao.truncateHistory(TrackHistoryEntry.MAX_HISTORY_ITEMS_IN_TABLE)
                    coverStorage.pruneUnused(dao.getAllArtUrls())
                } else {
                    insertsToTruncateLeft--
                }
            } catch (t: Throwable) {
                Log.w(TAG, "Track history insert/prune failed", t)
            }
        }
    }

    fun getLastInsertedHistoryItem(callback: GetItemCallback) {
        queryExecutor.execute {
            try {
                val item = dao.getLastInsertedHistoryItem()
                callback.onItemFetched(item, dao)
            } catch (t: Throwable) {
                Log.w(TAG, "Track history fetch last item failed", t)
            }
        }
    }

    fun setTrackArtUrlForMatchingLatest(stationUuid: String, title: String, artUrl: String) {
        queryExecutor.execute {
            try {
                val latest = dao.getLastInsertedHistoryItem()
                if (latest != null && latest.stationUuid == stationUuid && latest.title == title) {
                    dao.setTrackArtUrl(latest.uid, artUrl)
                }
            } catch (t: Throwable) {
                Log.w(TAG, "Track history artUrl update failed", t)
            }
        }
    }

    fun deleteHistory() {
        queryExecutor.execute {
            try {
                dao.deleteHistory()
                coverStorage.clearAll()
            } catch (t: Throwable) {
                Log.w(TAG, "Track history delete/clear covers failed", t)
            }
        }
    }

    companion object {
        private const val TAG = "TrackHistoryRepository"
        private const val HISTORY_PAGE_SIZE = 15
        private const val TRUNCATE_FREQUENCY = 20
    }
}
