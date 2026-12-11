package com.ounben.amaradio.service

import android.content.Context
import android.util.Log
import androidx.preference.PreferenceManager
import com.ounben.amaradio.AMARadioApp
import com.ounben.amaradio.InMemoryStationQueue
import com.ounben.amaradio.StationSaveManager
import com.ounben.amaradio.station.DataRadioStation

/**
 * Which list previous/next walk after the app or PlayerService was restarted.
 *
 * - [MODE_HISTORY] (default, classic behavior): the last station is restored from the
 *   playback history and previous/next cycle through the history.
 * - [MODE_SOURCE]: the station is restored together with the list it was last played
 *   from (favorites, a favorite playlist, history or custom stations).
 *
 * In history mode all callers keep their original `historyManager.first` fallback:
 * [getLastPlayedStation] returns null there, see the call sites.
 *
 * Source mode is ported from the RadioDroid fork by xueshi86 (Issue #57 there).
 */
object PlaybackSource {
    private const val TAG = "PlaybackSource"

    const val PREF_KEY_MODE = "settings_skip_queue_after_restart"
    const val MODE_HISTORY = "history"
    const val MODE_SOURCE = "source"

    private const val PREF_LAST_STATION_UUID = "last_played_station_uuid"
    private const val PREF_LAST_QUEUE_SOURCE = "last_played_queue_source"
    private const val PREF_LAST_PLAYLIST_ID = "last_played_playlist_id"

    const val SOURCE_FAVORITES = "favorites"
    const val SOURCE_PLAYLIST = "playlist"
    const val SOURCE_HISTORY = "history"
    const val SOURCE_CUSTOM = "custom"
    const val SOURCE_OTHER = "other"

    fun isSourceMode(context: Context): Boolean =
        PreferenceManager.getDefaultSharedPreferences(context)
            .getString(PREF_KEY_MODE, MODE_HISTORY) == MODE_SOURCE

    /**
     * Source mode, but favorites/history/custom stations aren't loaded yet: restoring now
     * could pick the history copy of a favorite. Callers restore after awaitLoaded().
     */
    fun needsDeferredRestore(app: AMARadioApp): Boolean =
        isSourceMode(app) && !(app.favouriteManager.isLoaded && app.historyManager.isLoaded &&
            app.customStationManager.isLoaded)

    /** Saves the station that is being played (or selected) and the list it belongs to. */
    fun record(context: Context, station: DataRadioStation?) {
        if (station == null || station.StationUuid.isEmpty()) return
        val app = context.applicationContext as? AMARadioApp ?: return
        try {
            val queue = station.queue
            var playlistId: String? = null
            val source = when {
                queue == null -> SOURCE_OTHER
                queue === app.favouriteManager -> SOURCE_FAVORITES
                queue === app.historyManager -> SOURCE_HISTORY
                queue === app.customStationManager -> SOURCE_CUSTOM
                // Displayed lists, favorite playlists, Android Auto folders
                queue is InMemoryStationQueue -> {
                    playlistId = queue.playlistId
                    if (playlistId != null) SOURCE_PLAYLIST else queue.source ?: SOURCE_OTHER
                }
                else -> SOURCE_OTHER
            }
            PreferenceManager.getDefaultSharedPreferences(app).edit()
                .putString(PREF_LAST_STATION_UUID, station.StationUuid)
                .putString(PREF_LAST_QUEUE_SOURCE, source)
                .putString(PREF_LAST_PLAYLIST_ID, playlistId)
                .apply()
        } catch (t: Throwable) {
            Log.w(TAG, "record failed for ${station.StationUuid}", t)
        }
    }

    /**
     * Source mode only: the last played station bound to the list it was played from.
     * Returns null in history mode or if nothing usable was recorded; callers then use
     * their original history fallback.
     *
     * Returns a copy with an explicit queue: the managed list objects are shared with
     * the UI, which may have assigned a different queue to them.
     */
    fun getLastPlayedStation(app: AMARadioApp): DataRadioStation? {
        return try {
            if (!isSourceMode(app) || needsDeferredRestore(app)) return null
            val prefs = PreferenceManager.getDefaultSharedPreferences(app)
            val lastUuid = prefs.getString(PREF_LAST_STATION_UUID, null)
            if (lastUuid.isNullOrEmpty()) return null
            val lastSource = prefs.getString(PREF_LAST_QUEUE_SOURCE, SOURCE_OTHER)

            if (lastSource == SOURCE_PLAYLIST) {
                val playlistId = prefs.getString(PREF_LAST_PLAYLIST_ID, null)
                val favourite = app.favouriteManager.getById(lastUuid)
                if (playlistId != null && favourite != null) {
                    // May still be empty right after a cold start (playlists load
                    // asynchronously); queueForSkip() fills it on the first skip.
                    val queue = InMemoryStationQueue(app, playlistStations(app, playlistId),
                        SOURCE_FAVORITES, playlistId)
                    return withQueue(favourite, queue)
                }
            }

            // Favorites / custom stations only when recorded explicitly; everything else
            // (history, search results, ...) is restored from the history.
            val candidates = listOfNotNull(managerFor(app, lastSource), app.historyManager,
                app.favouriteManager, app.customStationManager)
            for (queue in candidates) {
                queue.getById(lastUuid)?.let { return withQueue(it, queue) }
            }
            null
        } catch (t: Throwable) {
            Log.w(TAG, "getLastPlayedStation failed", t)
            null
        }
    }

    /**
     * The list previous/next walk for [station]. Fills a restored playlist queue that was
     * still empty at restore time. For a station without queue (e.g. from search):
     * history mode keeps the classic fallback (history, or favorites if the history is
     * empty); source mode uses the list containing the station.
     */
    fun queueForSkip(app: AMARadioApp, station: DataRadioStation): StationSaveManager {
        val queue = station.queue
        if (queue is InMemoryStationQueue && queue.playlistId != null && queue.isEmpty()) {
            val stations = playlistStations(app, queue.playlistId)
            if (stations.isNotEmpty()) queue.updateInMem(stations) else return app.favouriteManager
        }
        if (queue != null) return queue

        val classic = if (!app.historyManager.isEmpty()) app.historyManager else app.favouriteManager
        if (!isSourceMode(app)) return classic
        return listOf<StationSaveManager>(app.favouriteManager, app.historyManager, app.customStationManager)
            .firstOrNull { it.getById(station.StationUuid) != null } ?: classic
    }

    /** Copies of the playlist's stations in playlist order (empty if not loaded yet). */
    private fun playlistStations(app: AMARadioApp, playlistId: String): List<DataRadioStation> =
        app.favoriteListManager.getOrderedStationsForListSync(playlistId, app.favouriteManager.getList())
            .map { s -> s.copy().apply { playableUrl = s.playableUrl } }

    private fun managerFor(app: AMARadioApp, source: String?): StationSaveManager? = when (source) {
        SOURCE_FAVORITES -> app.favouriteManager
        SOURCE_HISTORY -> app.historyManager
        SOURCE_CUSTOM -> app.customStationManager
        else -> null
    }

    private fun withQueue(station: DataRadioStation, queue: StationSaveManager): DataRadioStation =
        station.copy().apply {
            playableUrl = station.playableUrl
            this.queue = queue
        }
}
