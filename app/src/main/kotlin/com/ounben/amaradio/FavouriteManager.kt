package com.ounben.amaradio

import android.annotation.TargetApi
import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.os.Build
import android.util.Log
import com.ounben.amaradio.database.toDataStation
import com.ounben.amaradio.database.user.FavoriteEntity
import com.ounben.amaradio.station.DataRadioStation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Date
import kotlin.math.min

internal fun buildReorderedFavoriteEntities(
    orderedStations: List<DataRadioStation>,
    existingEntities: List<FavoriteEntity>,
    fallbackAddedAt: Date = Date()
): List<FavoriteEntity> {
    val existingByUuid = existingEntities.associateBy { it.StationUuid }
    val seen = HashSet<String>(orderedStations.size)
    val merged = ArrayList<FavoriteEntity>(maxOf(orderedStations.size, existingEntities.size))

    for (station in orderedStations) {
        if (!seen.add(station.StationUuid)) continue
        val existing = existingByUuid[station.StationUuid]
        merged.add(
            FavoriteEntity(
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
                addedAt = existing?.addedAt ?: fallbackAddedAt,
                displayOrder = merged.size
            )
        )
    }

    // Preserve any existing favorites not in orderedStations (e.g. concurrent add or filtered view)
    for (existing in existingEntities) {
        if (seen.add(existing.StationUuid)) {
            merged.add(existing.copy(displayOrder = merged.size))
        }
    }

    return merged
}

internal fun mergeOptimisticStationOrder(
    orderedStations: List<DataRadioStation>,
    currentStations: List<DataRadioStation>
): List<DataRadioStation> {
    val seen = HashSet<String>(orderedStations.size)
    val merged = ArrayList<DataRadioStation>(maxOf(orderedStations.size, currentStations.size))
    for (station in orderedStations) {
        if (seen.add(station.StationUuid)) {
            merged.add(station)
        }
    }
    for (existing in currentStations) {
        if (seen.add(existing.StationUuid)) {
            merged.add(existing)
        }
    }
    return merged
}

class FavouriteManager(ctx: Context) : StationSaveManager(ctx) {

    companion object {
        private const val TAG = "FavouriteManager"
    }

    private val orderPersister = SerializedOrderPersister<List<DataRadioStation>>(
        scope = scope,
        dispatcher = Dispatchers.IO,
        onError = { t -> Log.e(TAG, "Failed to persist favourites order", t) }
    ) { orderedStations ->
        val existing = userDb.favoriteDao().getAllFavorites()
        val entities = buildReorderedFavoriteEntities(orderedStations, existing)
        if (entities.size > orderedStations.size) {
            Log.w(
                TAG,
                "Preserved ${entities.size - orderedStations.size} existing favourite(s) omitted from reorder snapshot (requested=${orderedStations.size}, existing=${existing.size})"
            )
        }
        userDb.favoriteDao().updateAll(entities)
        Log.d(TAG, "Persisted favourites order to Room (count=${entities.size})")
    }

    override fun getSaveId(): String {
        return "favourites"
    }

    override fun reorder(fromIndex: Int, toIndex: Int) {
        scope.launch(Dispatchers.IO) {
            try {
                val newList = getList().toMutableList()
                if (fromIndex !in newList.indices || toIndex !in newList.indices) {
                    Log.w(TAG, "Ignored out-of-bounds favourite reorder ($fromIndex -> $toIndex, size=${newList.size})")
                    return@launch
                }
                
                val item = newList.removeAt(fromIndex)
                newList.add(toIndex, item)
                
                persistOrder(newList)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to reorder favourites ($fromIndex -> $toIndex)", t)
            }
        }
    }

    override fun persistOrder(stations: List<DataRadioStation>) {
        try {
            val snapshot = stations.toList()
            val mergedOptimistic = mergeOptimisticStationOrder(snapshot, getList())
            updateInMem(mergedOptimistic)
            orderPersister.submit(snapshot)
            Log.d(TAG, "Queued favourites order persistence (count=${snapshot.size}, optimistic=${mergedOptimistic.size})")
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to queue favourites order persistence (count=${stations.size})", t)
        }
    }

    override suspend fun awaitPendingPersistence() {
        try {
            orderPersister.awaitIdle()
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.w(TAG, "Failed awaiting pending favourites order persistence", t)
        }
    }

    override suspend fun getOrderedStationsFromDb(): List<DataRadioStation> =
        withContext(Dispatchers.IO) {
            try {
                awaitLoaded()
                awaitPendingPersistence()
                val stations = userDb.favoriteDao().getAllFavorites().map { it.toDataStation() }
                Log.d(TAG, "Loaded ${stations.size} ordered favourites from Room for export")
                stations
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.e(TAG, "Failed reading ordered favourites from Room, falling back to in-memory cache", t)
                getList()
            }
        }

    init {
        stationStatusListener = object : StationStatusListener {
            override fun onStationStatusChanged(station: DataRadioStation, favourite: Boolean) {
                val local = Intent()
                local.action = DataRadioStation.RADIO_STATION_LOCAL_INFO_CHAGED
                local.putExtra(DataRadioStation.RADIO_STATION_UUID, station.StationUuid)
                AppEventManager.sendEvent(local)
            }
        }
    }

    override fun add(station: DataRadioStation) {
        if (!has(station.StationUuid)) {
            super.add(station)
            try {
                (context.applicationContext as? AMARadioApp)?.reviewManager?.incrementActionCount()
            } catch (t: Throwable) {
                Log.w(TAG, "Failed to increment review action count", t)
            }
        }
    }

    override fun onDataChanged() {
        updateShortcuts()
    }

    fun updateShortcuts() {
        if (Build.VERSION.SDK_INT >= 25 && !Utils.isTesting()) {
            try {
                val snapshot = getList()
                val number = min(snapshot.size, ActivityMain.MAX_DYNAMIC_LAUNCHER_SHORTCUTS)
                if (number <= 0) {
                    try {
                        val shortcutManager = context.applicationContext.getSystemService(ShortcutManager::class.java)
                        shortcutManager?.removeAllDynamicShortcuts()
                    } catch (t: Throwable) {
                        Log.w(TAG, "Failed to clear dynamic shortcuts", t)
                    }
                    return
                }
                val setDynamicAppLauncherShortcuts = SetDynamicAppLauncherShortcuts(number)
                for (i in 0 until number) {
                    try {
                        snapshot[i].prepareShortcut(context, setDynamicAppLauncherShortcuts)
                    } catch (t: Throwable) {
                        Log.w(TAG, "Failed to prepare shortcut for station ${snapshot[i].StationUuid}", t)
                    }
                }
            } catch (t: Throwable) {
                Log.w(TAG, "Failed to update dynamic shortcuts", t)
            }
        }
    }

    @TargetApi(25)
    inner class SetDynamicAppLauncherShortcuts(private val expectedNumber: Int) : DataRadioStation.ShortcutReadyListener {
        private val shortcuts: MutableList<ShortcutInfo> = ArrayList(expectedNumber)
        private var applied = false

        @Synchronized
        override fun onShortcutReadyListener(shortcut: ShortcutInfo) {
            if (applied) return
            shortcuts.add(shortcut)
            if (shortcuts.size >= expectedNumber) {
                applied = true
                try {
                    val shortcutManager = context.applicationContext.getSystemService(ShortcutManager::class.java)
                    shortcutManager?.let { manager ->
                        val maxAllowed = manager.maxShortcutCountPerActivity
                        val toPublish = if (maxAllowed > 0) {
                            shortcuts.distinctBy { it.id }.take(maxAllowed)
                        } else {
                            shortcuts.distinctBy { it.id }
                        }
                        manager.removeAllDynamicShortcuts()
                        manager.dynamicShortcuts = toPublish
                    }
                } catch (t: Throwable) {
                    Log.w(TAG, "Failed to publish dynamic shortcuts", t)
                }
            }
        }
    }
}
