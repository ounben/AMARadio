package com.ounben.amaradio.service

import android.content.Context
import android.util.Log
import androidx.preference.PreferenceManager
import com.ounben.amaradio.AMARadioApp
import com.ounben.amaradio.InMemoryStationQueue
import com.ounben.amaradio.StationSaveManager
import com.ounben.amaradio.station.DataRadioStation

/**
 * Remembers which list (favorites / history / custom stations) the last station
 * was played from, so that previous/next keep that list's order after the app or
 * service was restarted.
 *
 * Without this, the station restored on a cold start is the first history entry,
 * whose queue is the HistoryManager. Previous/next from the notification, media
 * keys or Android Auto then walked the play history, even if the station had been
 * started from the favorites, until a station was tapped in the favorites again.
 *
 * Ported from the RadioDroid fork by xueshi86 (Issue #57 there).
 */
object PlaybackSource {
    private const val TAG = "PlaybackSource"

    private const val PREF_LAST_STATION_UUID = "last_played_station_uuid"
    private const val PREF_LAST_QUEUE_SOURCE = "last_played_queue_source"

    const val SOURCE_FAVORITES = "favorites"
    const val SOURCE_HISTORY = "history"
    const val SOURCE_CUSTOM = "custom"
    const val SOURCE_OTHER = "other"

    /** Saves the station that is actually being played and the list it belongs to. */
    fun record(context: Context, station: DataRadioStation?) {
        if (station == null || station.StationUuid.isEmpty()) return
        val app = context.applicationContext as? AMARadioApp ?: return
        try {
            val queue = station.queue
            val source = when {
                queue == null -> SOURCE_OTHER
                queue === app.favouriteManager -> SOURCE_FAVORITES
                queue === app.historyManager -> SOURCE_HISTORY
                queue === app.customStationManager -> SOURCE_CUSTOM
                // Displayed lists, favorite playlists, Android Auto folders
                queue is InMemoryStationQueue -> queue.source ?: SOURCE_OTHER
                else -> SOURCE_OTHER
            }
            PreferenceManager.getDefaultSharedPreferences(app).edit()
                .putString(PREF_LAST_STATION_UUID, station.StationUuid)
                .putString(PREF_LAST_QUEUE_SOURCE, source)
                .apply()
        } catch (t: Throwable) {
            Log.w(TAG, "record failed for ${station.StationUuid}", t)
        }
    }

    /**
     * The station to restore when nothing is playing, bound to the list it was last
     * played from. Replaces the plain `historyManager.first` fallbacks.
     *
     * Returns a copy with an explicit queue: the managed list objects are shared with
     * the UI, which may have assigned a different queue to them.
     */
    fun getLastPlayedStation(app: AMARadioApp): DataRadioStation? {
        return try {
            val prefs = PreferenceManager.getDefaultSharedPreferences(app)
            val lastUuid = prefs.getString(PREF_LAST_STATION_UUID, null)
            val lastSource = prefs.getString(PREF_LAST_QUEUE_SOURCE, SOURCE_OTHER)

            if (!lastUuid.isNullOrEmpty()) {
                // Favorites / custom stations only when recorded explicitly; everything else
                // (history, search results, ...) keeps the previous behavior: play history.
                val candidates = listOfNotNull(managerFor(app, lastSource), app.historyManager,
                    app.favouriteManager, app.customStationManager)
                for (queue in candidates) {
                    queue.getById(lastUuid)?.let { return withQueue(it, queue) }
                }
            }

            // Nothing recorded yet (first start after the update or after clearing storage):
            // previous behavior
            app.historyManager.first?.let { return withQueue(it, app.historyManager) }
            app.favouriteManager.first?.let { return withQueue(it, app.favouriteManager) }
            app.customStationManager.first?.let { withQueue(it, app.customStationManager) }
        } catch (t: Throwable) {
            Log.w(TAG, "getLastPlayedStation failed", t)
            null
        }
    }

    /**
     * The list previous/next should walk for a station without queue (e.g. started from
     * a search result): favorites first, then history, then custom stations.
     */
    fun containingQueue(app: AMARadioApp, stationUuid: String): StationSaveManager? {
        if (stationUuid.isEmpty()) return null
        return listOf<StationSaveManager>(app.favouriteManager, app.historyManager, app.customStationManager)
            .firstOrNull { it.getById(stationUuid) != null }
    }

    private fun managerFor(app: AMARadioApp, source: String?): StationSaveManager? = when (source) {
        SOURCE_FAVORITES -> app.favouriteManager
        SOURCE_HISTORY -> app.historyManager
        SOURCE_CUSTOM -> app.customStationManager
        else -> null
    }

    private fun withQueue(station: DataRadioStation, queue: StationSaveManager?): DataRadioStation =
        station.copy().apply {
            playableUrl = station.playableUrl
            this.queue = queue
        }
}
