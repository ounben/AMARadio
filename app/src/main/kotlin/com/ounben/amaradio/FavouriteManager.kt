package com.ounben.amaradio

import android.annotation.TargetApi
import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.os.Build
import android.util.Log
import com.ounben.amaradio.database.user.FavoriteEntity
import com.ounben.amaradio.station.DataRadioStation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.Date
import kotlin.math.min

class FavouriteManager(ctx: Context) : StationSaveManager(ctx) {

    companion object {
        private const val TAG = "FavouriteManager"
    }

    override fun getSaveId(): String {
        return "favourites"
    }

    override fun reorder(fromIndex: Int, toIndex: Int) {
        scope.launch(Dispatchers.IO) {
            try {
                val newList = getList().toMutableList()
                if (fromIndex !in newList.indices || toIndex !in newList.indices) return@launch
                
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
        scope.launch(Dispatchers.IO) {
            try {
                val entities = stations.mapIndexed { index, station ->
                    station.toFavoriteEntityInternal(index)
                }
                userDb.favoriteDao().updateAll(entities)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to persist favourites order", t)
            }
        }
    }

    private fun DataRadioStation.toFavoriteEntityInternal(order: Int) = FavoriteEntity(
        StationUuid = StationUuid, Name = Name, Url = StreamUrl, Favicon = IconUrl,
        Homepage = HomePageUrl, Country = Country, CountryCode = CountryCode, 
        Tags = TagsAll, Language = Language, Codec = Codec, Bitrate = Bitrate,
        Votes = Votes, Subcountry = State, clickcount = ClickCount, 
        ClickTrend = ClickTrend, LastChangeTime = LastChangeTime, 
        Creation = Creation, ChangeUuid = ChangeUuid, LastCheckOkTime = LastCheckOkTime,
        addedAt = Date(), displayOrder = order
    )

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
