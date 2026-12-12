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

    internal data class RecordedSource(
        val source: String,
        val playlistId: String? = null
    )

    internal enum class SkipSource {
        FAVORITES,
        HISTORY,
        CUSTOM
    }

    internal sealed class RestoreDecision {
        data class Playlist(val station: DataRadioStation, val playlistId: String) : RestoreDecision()
        data class ManagedList(val station: DataRadioStation, val source: SkipSource) : RestoreDecision()
    }

    fun isSourceMode(context: Context): Boolean =
        PreferenceManager.getDefaultSharedPreferences(context)
            .getString(PREF_KEY_MODE, MODE_HISTORY) == MODE_SOURCE

    /**
     * Source mode, but favorites/history/custom stations/playlists aren't loaded yet:
     * restoring now could pick the history copy of a favorite or an empty playlist.
     * Callers restore after awaitLoaded().
     */
    fun needsDeferredRestore(app: AMARadioApp): Boolean =
        isSourceMode(app) && !(app.favouriteManager.isLoaded &&
            app.historyManager.isLoaded &&
            app.customStationManager.isLoaded &&
            app.favoriteListManager.isLoaded)

    /**
     * Source mode only: waits until user station lists and playlists are loaded, then
     * returns the last played station bound to its recorded list. Returns null immediately
     * in classic history mode.
     */
    suspend fun awaitAndGetLastPlayedStation(app: AMARadioApp): DataRadioStation? {
        if (!isSourceMode(app)) return null
        app.userDbMigrationJob?.join()
        app.historyManager.awaitLoaded()
        app.favouriteManager.awaitLoaded()
        app.customStationManager.awaitLoaded()
        app.favoriteListManager.awaitLoaded()
        return getLastPlayedStation(app)
    }

    /** Saves the station that is being played (or selected) and the list it belongs to. */
    fun record(context: Context, station: DataRadioStation?) {
        if (station == null || station.StationUuid.isEmpty()) return
        val app = context.applicationContext as? AMARadioApp ?: return
        try {
            val recorded = classifyQueue(
                queue = station.queue,
                favouriteManager = app.favouriteManager,
                historyManager = app.historyManager,
                customStationManager = app.customStationManager
            )
            PreferenceManager.getDefaultSharedPreferences(app).edit()
                .putString(PREF_LAST_STATION_UUID, station.StationUuid)
                .putString(PREF_LAST_QUEUE_SOURCE, recorded.source)
                .putString(PREF_LAST_PLAYLIST_ID, recorded.playlistId)
                .apply()
        } catch (t: Throwable) {
            Log.w(TAG, "record failed for ${station.StationUuid}", t)
        }
    }

    internal fun classifyQueue(
        queue: StationSaveManager?,
        favouriteManager: StationSaveManager,
        historyManager: StationSaveManager,
        customStationManager: StationSaveManager
    ): RecordedSource {
        return when {
            queue == null -> RecordedSource(SOURCE_OTHER)
            queue === favouriteManager -> RecordedSource(SOURCE_FAVORITES)
            queue === historyManager -> RecordedSource(SOURCE_HISTORY)
            queue === customStationManager -> RecordedSource(SOURCE_CUSTOM)
            // Displayed lists, favorite playlists, Android Auto folders
            queue is InMemoryStationQueue -> {
                val playlistId = queue.playlistId
                if (playlistId != null) {
                    RecordedSource(SOURCE_PLAYLIST, playlistId)
                } else {
                    RecordedSource(queue.source ?: SOURCE_OTHER)
                }
            }
            else -> RecordedSource(SOURCE_OTHER)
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
            val lastPlaylistId = prefs.getString(PREF_LAST_PLAYLIST_ID, null)

            val decision = resolveRestoreDecision(
                isSourceMode = true,
                lastUuid = lastUuid,
                lastSource = lastSource,
                lastPlaylistId = lastPlaylistId,
                findFavorite = { app.favouriteManager.getById(it) },
                findHistory = { app.historyManager.getById(it) },
                findCustom = { app.customStationManager.getById(it) }
            ) ?: return null

            when (decision) {
                is RestoreDecision.Playlist -> {
                    // Playlists should already be loaded via needsDeferredRestore/awaitLoaded;
                    // if empty (e.g. playlist deleted), queueForSkip falls back to favorites.
                    val queue = InMemoryStationQueue(
                        app,
                        playlistStations(app, decision.playlistId),
                        SOURCE_FAVORITES,
                        decision.playlistId
                    )
                    withQueue(decision.station, queue)
                }
                is RestoreDecision.ManagedList -> {
                    val manager = when (decision.source) {
                        SkipSource.FAVORITES -> app.favouriteManager
                        SkipSource.HISTORY -> app.historyManager
                        SkipSource.CUSTOM -> app.customStationManager
                    }
                    withQueue(decision.station, manager)
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "getLastPlayedStation failed", t)
            null
        }
    }

    internal fun resolveRestoreDecision(
        isSourceMode: Boolean,
        lastUuid: String?,
        lastSource: String?,
        lastPlaylistId: String?,
        findFavorite: (String) -> DataRadioStation?,
        findHistory: (String) -> DataRadioStation?,
        findCustom: (String) -> DataRadioStation?
    ): RestoreDecision? {
        if (!isSourceMode || lastUuid.isNullOrEmpty()) return null

        if (lastSource == SOURCE_PLAYLIST && !lastPlaylistId.isNullOrEmpty()) {
            val favourite = findFavorite(lastUuid)
            if (favourite != null) {
                return RestoreDecision.Playlist(favourite, lastPlaylistId)
            }
        }

        val preferred = when (lastSource) {
            SOURCE_FAVORITES -> SkipSource.FAVORITES
            SOURCE_HISTORY -> SkipSource.HISTORY
            SOURCE_CUSTOM -> SkipSource.CUSTOM
            else -> null
        }

        // Favorites / custom stations only when recorded explicitly; everything else
        // (history, search results, ...) is restored from the history first.
        val candidates = listOfNotNull(
            preferred,
            SkipSource.HISTORY,
            SkipSource.FAVORITES,
            SkipSource.CUSTOM
        ).distinct()

        for (source in candidates) {
            val station = when (source) {
                SkipSource.FAVORITES -> findFavorite(lastUuid)
                SkipSource.HISTORY -> findHistory(lastUuid)
                SkipSource.CUSTOM -> findCustom(lastUuid)
            }
            if (station != null) {
                return RestoreDecision.ManagedList(station, source)
            }
        }
        return null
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

        return when (
            resolveFallbackSkipSource(
                isSourceMode = isSourceMode(app),
                inFavorites = app.favouriteManager.getById(station.StationUuid) != null,
                inHistory = app.historyManager.getById(station.StationUuid) != null,
                inCustom = app.customStationManager.getById(station.StationUuid) != null,
                historyNotEmpty = !app.historyManager.isEmpty()
            )
        ) {
            SkipSource.FAVORITES -> app.favouriteManager
            SkipSource.HISTORY -> app.historyManager
            SkipSource.CUSTOM -> app.customStationManager
        }
    }

    internal fun resolveFallbackSkipSource(
        isSourceMode: Boolean,
        inFavorites: Boolean,
        inHistory: Boolean,
        inCustom: Boolean,
        historyNotEmpty: Boolean
    ): SkipSource {
        val classic = if (historyNotEmpty) SkipSource.HISTORY else SkipSource.FAVORITES
        if (!isSourceMode) return classic
        return when {
            inFavorites -> SkipSource.FAVORITES
            inHistory -> SkipSource.HISTORY
            inCustom -> SkipSource.CUSTOM
            else -> classic
        }
    }

    /** Copies of the playlist's stations in playlist order (empty if not loaded yet). */
    private fun playlistStations(app: AMARadioApp, playlistId: String): List<DataRadioStation> =
        app.favoriteListManager.getOrderedStationsForListSync(playlistId, app.favouriteManager.getList())
            .map { s -> s.copy().apply { playableUrl = s.playableUrl } }

    private fun withQueue(station: DataRadioStation, queue: StationSaveManager): DataRadioStation =
        station.copy().apply {
            playableUrl = station.playableUrl
            this.queue = queue
        }
}
