package com.ounben.amaradio.service

import android.content.Context
import android.util.Log
import androidx.preference.PreferenceManager
import com.ounben.amaradio.AMARadioApp
import com.ounben.amaradio.InMemoryStationQueue
import com.ounben.amaradio.StationSaveManager
import com.ounben.amaradio.Utils
import com.ounben.amaradio.database.AMARadioDatabase
import com.ounben.amaradio.database.toDataStation
import com.ounben.amaradio.database.user.AMARadioUserDatabase
import com.ounben.amaradio.station.DataRadioStation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Which list previous/next walk after the app or PlayerService was restarted.
 *
 * - [MODE_HISTORY] (default, classic behavior): the last station is restored from the
 *   playback history and previous/next cycle through the history.
 * - [MODE_SOURCE]: the station is restored together with the list it was last played
 *   from (favorites, a favorite playlist, a filter/local list, history or custom stations).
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
    private const val PREF_LAST_FILTER_ID = "last_played_filter_id"

    const val SOURCE_FAVORITES = "favorites"
    const val SOURCE_PLAYLIST = "playlist"
    const val SOURCE_FILTER = "filter"
    const val SOURCE_HISTORY = "history"
    const val SOURCE_CUSTOM = "custom"
    const val SOURCE_OTHER = "other"

    const val FILTER_ID_LOCAL = "local"

    private val filterCacheLock = Any()
    private var cachedFilterId: String? = null
    private var cachedFilterStations: List<DataRadioStation>? = null

    internal data class RecordedSource(
        val source: String,
        val playlistId: String? = null,
        val filterId: String? = null
    )

    internal enum class SkipSource {
        FAVORITES,
        HISTORY,
        CUSTOM
    }

    internal sealed class RestoreDecision {
        data class Playlist(val station: DataRadioStation, val playlistId: String) : RestoreDecision()
        data class Filter(
            val station: DataRadioStation,
            val filterId: String,
            val stations: List<DataRadioStation>
        ) : RestoreDecision()
        data class ManagedList(val station: DataRadioStation, val source: SkipSource) : RestoreDecision()
    }

    fun clearFilterCache() {
        synchronized(filterCacheLock) {
            cachedFilterId = null
            cachedFilterStations = null
        }
    }

    private fun getCachedFilterStations(filterId: String): List<DataRadioStation>? =
        synchronized(filterCacheLock) {
            if (cachedFilterId == filterId) cachedFilterStations else null
        }

    private fun setCachedFilterStations(filterId: String, stations: List<DataRadioStation>) {
        val snapshot = stations.map { s -> s.copy().apply { playableUrl = s.playableUrl } }
        synchronized(filterCacheLock) {
            cachedFilterId = filterId
            cachedFilterStations = snapshot
        }
    }

    fun isSourceMode(context: Context): Boolean = try {
        PreferenceManager.getDefaultSharedPreferences(context)
            .getString(PREF_KEY_MODE, MODE_HISTORY) == MODE_SOURCE
    } catch (t: Throwable) {
        Log.w(TAG, "Failed to read $PREF_KEY_MODE preference", t)
        false
    }

    /**
     * Source mode, but favorites/history/custom stations/playlists (or a recorded filter list)
     * aren't loaded yet: restoring now could pick the history copy of a favorite, an empty
     * playlist, or miss a filter list. Callers restore after [awaitAndGetLastPlayedStation].
     */
    fun needsDeferredRestore(app: AMARadioApp): Boolean {
        if (!isSourceMode(app)) return false
        val managersLoaded = app.favouriteManager.isLoaded &&
            app.historyManager.isLoaded &&
            app.customStationManager.isLoaded &&
            app.favoriteListManager.isLoaded
        if (!managersLoaded) return true
        return try {
            val prefs = PreferenceManager.getDefaultSharedPreferences(app)
            val lastSource = prefs.getString(PREF_LAST_QUEUE_SOURCE, SOURCE_OTHER)
            val lastFilterId = prefs.getString(PREF_LAST_FILTER_ID, null)
            lastSource == SOURCE_FILTER && !lastFilterId.isNullOrEmpty() &&
                getCachedFilterStations(lastFilterId) == null
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to check filter restore state", t)
            false
        }
    }

    /**
     * Source mode only: waits until user station lists, playlists, and (if needed) the
     * recorded filter list are loaded, then returns the last played station bound to its
     * recorded list. Returns null immediately in classic history mode.
     */
    suspend fun awaitAndGetLastPlayedStation(app: AMARadioApp): DataRadioStation? {
        if (!isSourceMode(app)) return null
        try {
            app.userDbMigrationJob?.join()
            app.historyManager.awaitLoaded()
            app.favouriteManager.awaitLoaded()
            app.customStationManager.awaitLoaded()
            app.favoriteListManager.awaitLoaded()
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.w(TAG, "Failed awaiting station managers during restore", t)
        }

        var pendingFilterId: String? = null
        try {
            val prefs = PreferenceManager.getDefaultSharedPreferences(app)
            val lastSource = prefs.getString(PREF_LAST_QUEUE_SOURCE, SOURCE_OTHER)
            val lastFilterId = prefs.getString(PREF_LAST_FILTER_ID, null)
            if (lastSource == SOURCE_FILTER && !lastFilterId.isNullOrEmpty() &&
                getCachedFilterStations(lastFilterId) == null
            ) {
                pendingFilterId = lastFilterId
                val loaded = withContext(Dispatchers.IO) { loadFilterStations(app, lastFilterId) }
                setCachedFilterStations(lastFilterId, loaded)
                if (Utils.isDebug) {
                    Log.d(TAG, "awaitAndGetLastPlayedStation: preloaded ${loaded.size} stations for filterId=$lastFilterId")
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to preload filter stations during restore", t)
            pendingFilterId?.let { setCachedFilterStations(it, emptyList()) }
        }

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
            if (recorded.source == SOURCE_FILTER && !recorded.filterId.isNullOrEmpty()) {
                val queue = station.queue
                if (queue is InMemoryStationQueue && !queue.isEmpty()) {
                    setCachedFilterStations(recorded.filterId, queue.getList())
                } else if (getCachedFilterStations(recorded.filterId) == null) {
                    clearFilterCache()
                }
            } else {
                clearFilterCache()
            }
            PreferenceManager.getDefaultSharedPreferences(app).edit()
                .putString(PREF_LAST_STATION_UUID, station.StationUuid)
                .putString(PREF_LAST_QUEUE_SOURCE, recorded.source)
                .putString(PREF_LAST_PLAYLIST_ID, recorded.playlistId)
                .putString(PREF_LAST_FILTER_ID, recorded.filterId)
                .apply()
            if (Utils.isDebug) {
                Log.d(
                    TAG,
                    "record: station='${station.Name}' (${station.StationUuid}), source=${recorded.source}, " +
                        "playlistId=${recorded.playlistId}, filterId=${recorded.filterId}, " +
                        "queueSize=${station.queue?.getList()?.size ?: 0}"
                )
            }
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
            // Displayed lists, favorite playlists, filter tabs, Android Auto folders
            queue is InMemoryStationQueue -> {
                val playlistId = queue.playlistId
                val filterId = queue.filterId
                when {
                    playlistId != null -> RecordedSource(SOURCE_PLAYLIST, playlistId = playlistId)
                    filterId != null -> RecordedSource(SOURCE_FILTER, filterId = filterId)
                    else -> RecordedSource(queue.source ?: SOURCE_OTHER)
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
            val lastFilterId = prefs.getString(PREF_LAST_FILTER_ID, null)

            val decision = resolveRestoreDecision(
                isSourceMode = true,
                lastUuid = lastUuid,
                lastSource = lastSource,
                lastPlaylistId = lastPlaylistId,
                lastFilterId = lastFilterId,
                findFavorite = { app.favouriteManager.getById(it) },
                findHistory = { app.historyManager.getById(it) },
                findCustom = { app.customStationManager.getById(it) },
                findFilterStations = { getCachedFilterStations(it).orEmpty() }
            ) ?: run {
                if (Utils.isDebug) {
                    Log.d(
                        TAG,
                        "getLastPlayedStation: no match for uuid=$lastUuid " +
                            "(source=$lastSource, playlistId=$lastPlaylistId, filterId=$lastFilterId)"
                    )
                }
                return null
            }

            when (decision) {
                is RestoreDecision.Playlist -> {
                    // Playlists should already be loaded via needsDeferredRestore/awaitLoaded;
                    // if empty (e.g. playlist deleted), queueForSkip falls back to favorites.
                    val stations = playlistStations(app, decision.playlistId)
                    val queue = InMemoryStationQueue(
                        app,
                        stations,
                        SOURCE_FAVORITES,
                        decision.playlistId
                    )
                    if (Utils.isDebug) {
                        Log.d(
                            TAG,
                            "getLastPlayedStation: restored Playlist(id=${decision.playlistId}, size=${stations.size}) " +
                                "for '${decision.station.Name}' (${decision.station.StationUuid})"
                        )
                    }
                    withQueue(decision.station, queue)
                }
                is RestoreDecision.Filter -> {
                    val isolatedStations = decision.stations.map { s ->
                        s.copy().apply { playableUrl = s.playableUrl }
                    }
                    val queue = InMemoryStationQueue(
                        app,
                        isolatedStations,
                        source = SOURCE_FILTER,
                        filterId = decision.filterId
                    )
                    if (Utils.isDebug) {
                        Log.d(
                            TAG,
                            "getLastPlayedStation: restored Filter(id=${decision.filterId}, size=${isolatedStations.size}) " +
                                "for '${decision.station.Name}' (${decision.station.StationUuid})"
                        )
                    }
                    isolatedStations.find { it.StationUuid == decision.station.StationUuid }
                        ?: withQueue(decision.station, queue)
                }
                is RestoreDecision.ManagedList -> {
                    val manager = when (decision.source) {
                        SkipSource.FAVORITES -> app.favouriteManager
                        SkipSource.HISTORY -> app.historyManager
                        SkipSource.CUSTOM -> app.customStationManager
                    }
                    if (Utils.isDebug) {
                        Log.d(
                            TAG,
                            "getLastPlayedStation: restored ManagedList(${decision.source}, size=${manager.getList().size}) " +
                                "for '${decision.station.Name}' (${decision.station.StationUuid})"
                        )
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
        findCustom: (String) -> DataRadioStation?,
        lastFilterId: String? = null,
        findFilterStations: (String) -> List<DataRadioStation> = { emptyList() }
    ): RestoreDecision? {
        if (!isSourceMode || lastUuid.isNullOrEmpty()) return null

        if (lastSource == SOURCE_PLAYLIST && !lastPlaylistId.isNullOrEmpty()) {
            val favourite = findFavorite(lastUuid)
            if (favourite != null) {
                return RestoreDecision.Playlist(favourite, lastPlaylistId)
            }
        }

        if (lastSource == SOURCE_FILTER && !lastFilterId.isNullOrEmpty()) {
            val filterStations = findFilterStations(lastFilterId)
            val match = filterStations.find { it.StationUuid == lastUuid }
            if (match != null) {
                return RestoreDecision.Filter(match, lastFilterId, filterStations)
            }
        }

        val preferred = when (lastSource) {
            SOURCE_FAVORITES -> SkipSource.FAVORITES
            SOURCE_HISTORY -> SkipSource.HISTORY
            SOURCE_CUSTOM -> SkipSource.CUSTOM
            else -> null
        }

        // Favorites / custom stations only when recorded explicitly; everything else
        // (history, search results, deleted filter, ...) is restored from history first.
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
     * Loads the stations for a persisted filter tab ID (or [FILTER_ID_LOCAL] for local stations),
     * matching the exact query and sorting used in the Filter / Local UI screens.
     */
    suspend fun loadFilterStations(app: AMARadioApp, filterId: String): List<DataRadioStation> {
        return try {
            val stationDao = AMARadioDatabase.getDatabase(app).stationDao()
            if (filterId == FILTER_ID_LOCAL) {
                val countryCode = Utils.getCountryCode(app).uppercase(Locale.ROOT)
                if (countryCode.isBlank()) return emptyList()
                var results = stationDao.getStationsByCountryCode(countryCode)
                if (results.isEmpty() && countryCode != "US") {
                    results = stationDao.getStationsByCountryCode("US")
                }
                return results.map { it.toDataStation() }
            }

            val userDb = AMARadioUserDatabase.getDatabase(app)
            val tab = userDb.filterTabDao().getAllTabs().find { it.id == filterId }
                ?: return emptyList()
            val words = tab.name.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
            val normalizedSortBy = normalizeFilterSortBy(tab.sortBy)
            val results = stationDao.getStationsFiltered(
                w1 = words.getOrNull(0),
                w2 = words.getOrNull(1),
                w3 = words.getOrNull(2),
                countryCode = tab.countryCode.ifEmpty { null },
                language = tab.languageCode.ifEmpty { null },
                tag1 = tab.tag.ifEmpty { null },
                tag2 = tab.tag2.ifEmpty { null },
                tag3 = tab.tag3.ifEmpty { null },
                tagOperator = tab.tagOperator,
                codec = tab.codec.ifEmpty { null },
                bitrate = tab.bitrate,
                bitrateOperator = tab.bitrateOperator,
                orderBy = normalizedSortBy,
                reverse = if (tab.reverse) 1 else 0
            )
            sortFilterStations(results.map { it.toDataStation() }, normalizedSortBy, tab.reverse)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to load stations for filter $filterId", t)
            emptyList()
        }
    }

    internal fun normalizeFilterSortBy(sortBy: String): String = when (sortBy) {
        "lastchange", "lastchangetime" -> "LastChangeTime"
        "name" -> "Name"
        "votes" -> "Votes"
        else -> sortBy
    }

    internal fun sortFilterStations(
        stations: List<DataRadioStation>,
        sortBy: String,
        reverse: Boolean
    ): List<DataRadioStation> {
        val normalizedSortBy = normalizeFilterSortBy(sortBy)
        val baseComparator = when (normalizedSortBy) {
            "Name" -> compareBy<DataRadioStation> { it.Name.trim().lowercase(Locale.ROOT) }
            "Votes" -> compareBy<DataRadioStation> { it.Votes }
            "clickcount" -> compareBy<DataRadioStation> { it.ClickCount }
            "LastChangeTime" -> compareBy<DataRadioStation> { it.LastChangeTime }
            else -> compareBy<DataRadioStation> { it.ClickCount }
        }
        val userComparator = if (reverse) baseComparator.reversed() else baseComparator
        val finalComparator = if (normalizedSortBy == "Name") {
            userComparator.thenByDescending { it.ClickCount }
        } else {
            userComparator.thenBy { it.Name.trim().lowercase(Locale.ROOT) }
        }
        return stations.sortedWith(finalComparator)
    }

    /**
     * The list previous/next walk for [station]. Fills a restored playlist queue that was
     * still empty at restore time. For a station without queue (e.g. from search):
     * history mode keeps the classic fallback (history, or favorites if the history is
     * empty); source mode uses the list containing the station.
     */
    fun queueForSkip(app: AMARadioApp, station: DataRadioStation): StationSaveManager {
        return try {
            val queue = station.queue
            val resolved: StationSaveManager = when {
                queue is InMemoryStationQueue && queue.playlistId != null && queue.isEmpty() -> {
                    val stations = playlistStations(app, queue.playlistId)
                    if (stations.isNotEmpty()) {
                        queue.updateInMem(stations)
                        queue
                    } else {
                        app.favouriteManager
                    }
                }
                queue != null -> queue
                else -> when (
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
            if (Utils.isDebug) {
                Log.d(
                    TAG,
                    "queueForSkip: station='${station.Name}' (${station.StationUuid}) -> ${describeQueue(resolved, app)}"
                )
            }
            resolved
        } catch (t: Throwable) {
            Log.w(TAG, "queueForSkip failed for ${station.StationUuid}, falling back", t)
            if (!app.historyManager.isEmpty()) app.historyManager else app.favouriteManager
        }
    }

    private fun describeQueue(queue: StationSaveManager, app: AMARadioApp): String = when {
        queue === app.favouriteManager -> "favorites(size=${queue.getList().size})"
        queue === app.historyManager -> "history(size=${queue.getList().size})"
        queue === app.customStationManager -> "custom(size=${queue.getList().size})"
        queue is InMemoryStationQueue ->
            "inMemory(source=${queue.source}, playlistId=${queue.playlistId}, filterId=${queue.filterId}, size=${queue.getList().size})"
        else -> "${queue::class.java.simpleName}(size=${queue.getList().size})"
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
