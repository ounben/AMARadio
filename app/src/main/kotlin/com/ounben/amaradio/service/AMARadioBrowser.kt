package com.ounben.amaradio.service

import android.net.Uri
import android.os.Bundle
import android.util.Log
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaConstants
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionError
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.ounben.amaradio.AMARadioApp
import com.ounben.amaradio.R
import com.ounben.amaradio.database.AMARadioDatabase
import com.ounben.amaradio.database.toDataStation
import com.ounben.amaradio.database.user.AMARadioUserDatabase
import com.ounben.amaradio.favorites.FavoriteListHelper
import com.ounben.amaradio.station.DataRadioStation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.guava.future
import kotlinx.coroutines.withContext
import java.util.Locale

class AMARadioBrowser(private val app: AMARadioApp) {
    private val stationIdToStation = java.util.concurrent.ConcurrentHashMap<String, DataRadioStation>()
    private data class CachedSearchResult(
        val items: List<MediaItem>,
        val timestampMs: Long
    )
    private val searchResultCache: MutableMap<String, CachedSearchResult> =
        java.util.Collections.synchronizedMap(
            object : LinkedHashMap<String, CachedSearchResult>(8, 0.75f, true) {
                override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedSearchResult>?): Boolean {
                    return size > 10
                }
            }
        )
    private val listIdToStations: MutableMap<String, List<DataRadioStation>> =
        java.util.Collections.synchronizedMap(
            object : LinkedHashMap<String, List<DataRadioStation>>(16, 0.75f, true) {
                override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<DataRadioStation>>?): Boolean {
                    return size > 20
                }
            }
        )
    private val scope = CoroutineScope(
        Dispatchers.IO + SupervisorJob() + CoroutineExceptionHandler { _, throwable ->
            Log.e(TAG, "Uncaught coroutine exception in AMARadioBrowser", throwable)
        }
    )

    // Lazy init databases to prevent blocking service startup
    private val stationDao by lazy { AMARadioDatabase.getDatabase(app).stationDao() }
    private val userDb by lazy { AMARadioUserDatabase.getDatabase(app) }

    @androidx.annotation.OptIn(UnstableApi::class)
    fun onGetLibraryRoot(browser: MediaSession.ControllerInfo, params: LibraryParams?): ListenableFuture<LibraryResult<MediaItem>> {
        return try {
            val playableStyle = try {
                val sp = androidx.preference.PreferenceManager.getDefaultSharedPreferences(app)
                resolvePlayableContentStyle(
                    sp.getString(PREF_KEY_ANDROID_AUTO_LAYOUT, ANDROID_AUTO_LAYOUT_GRID)
                )
            } catch (t: Throwable) {
                Log.w(TAG, "Failed to read Android Auto layout preference, defaulting to grid", t)
                MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM
            }

            val rootExtras = Bundle(params?.extras ?: Bundle.EMPTY).apply {
                putBoolean("android.media.browse.CONTENT_STYLE_SUPPORTED", true)
                // Enables the search entry (magnifier) for AMARadio in Android Auto
                putBoolean(EXTRAS_KEY_SEARCH_SUPPORTED, true)
                putInt(
                    MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE,
                    MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_CATEGORY_LIST_ITEM
                )
                putInt(
                    MediaConstants.EXTRAS_KEY_CONTENT_STYLE_PLAYABLE,
                    playableStyle
                )
            }
            val rootParams = LibraryParams.Builder()
                .setRecent(params?.isRecent ?: false)
                .setOffline(params?.isOffline ?: false)
                .setSuggested(params?.isSuggested ?: false)
                .setExtras(rootExtras)
                .build()

            val rootItem = MediaItem.Builder()
                .setMediaId(MEDIA_ID_ROOT)
                .setMediaMetadata(MediaMetadata.Builder()
                    .setIsBrowsable(true)
                    .setIsPlayable(false)
                    .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
                    .setTitle(app.resources.getString(R.string.app_name))
                    .setExtras(Bundle().apply {
                        putInt("androidx.media.utils.extras.CONTENT_TYPE", 1) // Music
                        putInt(
                            MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE,
                            MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_CATEGORY_LIST_ITEM
                        )
                        putInt(
                            MediaConstants.EXTRAS_KEY_CONTENT_STYLE_PLAYABLE,
                            playableStyle
                        )
                    })
                    .build())
                .build()
            Futures.immediateFuture(LibraryResult.ofItem(rootItem, rootParams))
        } catch (t: Throwable) {
            Log.e(TAG, "onGetLibraryRoot failed", t)
            Futures.immediateFuture(LibraryResult.ofError(SessionError.ERROR_UNKNOWN))
        }
    }

    fun onGetChildren(browser: MediaSession.ControllerInfo, parentId: String, page: Int, pageSize: Int, params: LibraryParams?): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
        Log.d(TAG, "onGetChildren for: $parentId, page: $page, size: $pageSize")

        return when (parentId) {
            MEDIA_ID_ROOT -> {
                try {
                    val rootChildren = createBrowsableMediaItemsForRoot()
                    Futures.immediateFuture(LibraryResult.ofItemList(paginate(rootChildren, page, pageSize), params))
                } catch (t: Throwable) {
                    Log.e(TAG, "onGetChildren failed for root", t)
                    Futures.immediateFuture(LibraryResult.ofError(SessionError.ERROR_UNKNOWN))
                }
            }
            MEDIA_ID_FILTERS_GROUP -> {
                safeChildrenFuture(parentId, page, pageSize, params) {
                    createFilterGroupMediaItems()
                }
            }
            MEDIA_ID_MUSICS_FAVORITE -> {
                safeChildrenFuture(parentId, page, pageSize, params) {
                    createFavoriteAndPlaylistMediaItems()
                }
            }
            MEDIA_ID_MUSICS_HISTORY -> {
                safeChildrenFuture(parentId, page, pageSize, params) {
                    val stations = app.historyManager.getList()
                    createMediaItemsFromStations(stations, listId = MEDIA_ID_MUSICS_HISTORY)
                }
            }
            MEDIA_ID_MUSICS_CUSTOM -> {
                safeChildrenFuture(parentId, page, pageSize, params) {
                    val stations = app.customStationManager.getList()
                    createMediaItemsFromStations(stations, listId = MEDIA_ID_MUSICS_CUSTOM)
                }
            }
            else -> {
                if (parentId.startsWith(MEDIA_ID_PLAYLIST_PREFIX)) {
                    val playlistId = parentId.substring(MEDIA_ID_PLAYLIST_PREFIX.length)
                    safeChildrenFuture(parentId, page, pageSize, params) {
                        val stations = fetchStationsForPlaylist(playlistId)
                        createMediaItemsFromStations(stations, playlistId = playlistId)
                    }
                } else if (parentId.startsWith(MEDIA_ID_FILTER_PREFIX)) {
                    val filterId = parentId.substring(MEDIA_ID_FILTER_PREFIX.length)
                    safeChildrenFuture(parentId, page, pageSize, params) {
                        val stations = if (filterId == "local") fetchLocalStations() else fetchStationsForFilter(filterId)
                        createMediaItemsFromStations(stations, listId = parentId)
                    }
                } else {
                    safeChildrenFuture(parentId, page, pageSize, params) {
                        val results = fetchStationsForQuery(parentId)
                        createMediaItemsFromStations(
                            results,
                            listId = MEDIA_ID_SEARCH_PREFIX + parentId.trim()
                        )
                    }
                }
            }
        }
    }

    private fun safeChildrenFuture(
        parentId: String,
        page: Int,
        pageSize: Int,
        params: LibraryParams?,
        loader: suspend () -> List<MediaItem>
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
        return scope.future {
            try {
                val items = loader()
                LibraryResult.ofItemList(paginate(items, page, pageSize), params)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.e(TAG, "onGetChildren failed for parentId=$parentId", t)
                LibraryResult.ofError(SessionError.ERROR_UNKNOWN)
            }
        }
    }

    private fun paginate(items: List<MediaItem>, page: Int, pageSize: Int): ImmutableList<MediaItem> {
        if (page < 0) return ImmutableList.of()
        if (pageSize <= 0 || pageSize == Int.MAX_VALUE) return ImmutableList.copyOf(items)
        val sizeLong = items.size.toLong()
        val startLong = (page.toLong() * pageSize.toLong()).coerceAtMost(sizeLong)
        val endLong = (startLong + pageSize.toLong()).coerceAtMost(sizeLong)
        return if (startLong < endLong) {
            ImmutableList.copyOf(items.subList(startLong.toInt(), endLong.toInt()))
        } else {
            ImmutableList.of()
        }
    }

    private fun createMediaItemsFromStations(
        stations: List<DataRadioStation>,
        playlistId: String? = null,
        listId: String? = null,
        groupTitle: String? = null
    ): List<MediaItem> {
        if (!listId.isNullOrEmpty()) {
            listIdToStations[listId] = stations.toList()
        }
        val mediaItems = ArrayList<MediaItem>(stations.size)
        for (station in stations) {
            try {
                stationIdToStation[station.StationUuid] = station
                val metadata = com.ounben.amaradio.players.exoplayer.Media3Utils.buildMetadata(
                    station = station,
                    groupTitle = groupTitle
                )
                val mediaId = when {
                    !playlistId.isNullOrEmpty() -> buildPlaylistStationMediaId(playlistId, station.StationUuid)
                    !listId.isNullOrEmpty() -> buildListStationMediaId(listId, station.StationUuid)
                    else -> LEAF_PREFIX + station.StationUuid
                }
                mediaItems.add(MediaItem.Builder()
                    .setMediaId(mediaId)
                    .setMediaMetadata(metadata)
                    .build())
            } catch (t: Throwable) {
                Log.w(TAG, "Failed to build MediaItem for station ${station.StationUuid}", t)
            }
        }
        return mediaItems
    }

    private suspend fun createFavoriteAndPlaylistMediaItems(): List<MediaItem> {
        app.userDbMigrationJob?.join()
        app.favouriteManager.awaitLoaded()

        val allFavorites = app.favouriteManager.getList()
        val lists = try {
            userDb.favoriteListDao().getAllLists()
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to load favorite playlists for browser", t)
            emptyList()
        }
        if (lists.isEmpty()) {
            return createMediaItemsFromStations(allFavorites, listId = MEDIA_ID_MUSICS_FAVORITE)
        }

        val allItems = try {
            userDb.favoriteListDao().getAllItems()
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to load favorite playlist items for browser", t)
            emptyList()
        }
        val counts = FavoriteListHelper.computeListCounts(allFavorites, allItems)
        val playlistIconUri = Uri.parse("android.resource://${app.packageName}/drawable/ic_playlist_white_24dp")

        val mediaItems = ArrayList<MediaItem>(lists.size + allFavorites.size)
        for (list in lists) {
            val count = counts[list.id] ?: 0
            mediaItems.add(
                MediaItem.Builder()
                    .setMediaId(MEDIA_ID_PLAYLIST_PREFIX + list.id)
                    .setMediaMetadata(
                        com.ounben.amaradio.players.exoplayer.Media3Utils.buildFolderMetadata(
                            title = "${list.name} ($count)",
                            iconUri = playlistIconUri,
                            mediaType = MediaMetadata.MEDIA_TYPE_PLAYLIST
                        )
                    )
                    .build()
            )
        }

        val allSectionTitle = app.getString(R.string.favorite_list_all)
        mediaItems.addAll(
            createMediaItemsFromStations(
                allFavorites,
                listId = MEDIA_ID_MUSICS_FAVORITE,
                groupTitle = allSectionTitle
            )
        )
        return mediaItems
    }

    private suspend fun fetchStationsForPlaylist(playlistId: String): List<DataRadioStation> {
        return try {
            app.userDbMigrationJob?.join()
            app.favouriteManager.awaitLoaded()

            val allFavorites = app.favouriteManager.getList()
            val allItems = userDb.favoriteListDao().getAllItems()
            FavoriteListHelper.filterStationsForList(allFavorites, allItems, playlistId)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to fetch stations for playlist $playlistId", t)
            emptyList()
        }
    }

    private suspend fun fetchStationsForFilter(filterId: String): List<DataRadioStation> =
        PlaybackSource.loadFilterStations(app, filterId)

    private suspend fun fetchLocalStations(): List<DataRadioStation> =
        PlaybackSource.loadFilterStations(app, PlaybackSource.FILTER_ID_LOCAL)

    private suspend fun fetchStationsForQuery(query: String): List<DataRadioStation> {
        return try {
            val words = query.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
            stationDao.getStationsFiltered(
                w1 = words.getOrNull(0),
                w2 = words.getOrNull(1),
                w3 = words.getOrNull(2),
                countryCode = null,
                language = null,
                tag1 = null,
                tag2 = null,
                tag3 = null,
                tagOperator = "AND",
                codec = null,
                bitrate = 0,
                bitrateOperator = ">=",
                orderBy = "clickcount",
                reverse = 1
            ).map { it.toDataStation() }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to fetch stations for query '$query'", t)
            emptyList()
        }
    }

    suspend fun getStationsForList(listId: String): List<DataRadioStation> {
        return try {
            when {
                listId == MEDIA_ID_MUSICS_FAVORITE -> {
                    app.userDbMigrationJob?.join()
                    app.favouriteManager.awaitLoaded()
                    app.favouriteManager.getList()
                }
                listId == MEDIA_ID_MUSICS_HISTORY -> app.historyManager.getList()
                listId == MEDIA_ID_MUSICS_CUSTOM -> app.customStationManager.getList()
                listId.startsWith(MEDIA_ID_PLAYLIST_PREFIX) -> {
                    val playlistId = listId.substring(MEDIA_ID_PLAYLIST_PREFIX.length)
                    fetchStationsForPlaylist(playlistId)
                }
                listId.startsWith(MEDIA_ID_FILTER_PREFIX) -> {
                    listIdToStations[listId]?.takeIf { it.isNotEmpty() } ?: run {
                        val filterId = listId.substring(MEDIA_ID_FILTER_PREFIX.length)
                        val loaded = if (filterId == "local") fetchLocalStations() else fetchStationsForFilter(filterId)
                        if (loaded.isNotEmpty()) {
                            listIdToStations[listId] = loaded
                        }
                        loaded
                    }
                }
                listId.startsWith(MEDIA_ID_SEARCH_PREFIX) -> {
                    listIdToStations[listId]?.takeIf { it.isNotEmpty() } ?: run {
                        val query = listId.substring(MEDIA_ID_SEARCH_PREFIX.length)
                        val loaded = fetchStationsForQuery(query)
                        if (loaded.isNotEmpty()) {
                            listIdToStations[listId] = loaded
                        }
                        loaded
                    }
                }
                else -> listIdToStations[listId].orEmpty()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.e(TAG, "getStationsForList failed for listId=$listId", t)
            emptyList()
        }
    }

    fun onGetItem(browser: MediaSession.ControllerInfo, mediaId: String): ListenableFuture<LibraryResult<MediaItem>> {
        if (mediaId.startsWith(MEDIA_ID_PLAYLIST_PREFIX)) {
            val playlistId = mediaId.substring(MEDIA_ID_PLAYLIST_PREFIX.length)
            return scope.future {
                try {
                    val list = userDb.favoriteListDao().getAllLists().find { it.id == playlistId }
                        ?: return@future LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
                    val allFavorites = app.favouriteManager.getList()
                    val allItems = userDb.favoriteListDao().getAllItems()
                    val count = FavoriteListHelper.computeListCounts(allFavorites, allItems)[list.id] ?: 0
                    val playlistIconUri = Uri.parse("android.resource://${app.packageName}/drawable/ic_playlist_white_24dp")
                    val item = MediaItem.Builder()
                        .setMediaId(mediaId)
                        .setMediaMetadata(
                            com.ounben.amaradio.players.exoplayer.Media3Utils.buildFolderMetadata(
                                title = "${list.name} ($count)",
                                iconUri = playlistIconUri,
                                mediaType = MediaMetadata.MEDIA_TYPE_PLAYLIST
                            )
                        )
                        .build()
                    LibraryResult.ofItem(item, null)
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    Log.e(TAG, "onGetItem failed for playlist mediaId=$mediaId", t)
                    LibraryResult.ofError(SessionError.ERROR_UNKNOWN)
                }
            }
        }

        return try {
            val stationId = stationIdFromMediaId(mediaId)
            val station = getStationById(stationId)

            if (station != null) {
                val metadata = com.ounben.amaradio.players.exoplayer.Media3Utils.buildMetadata(station)
                val item = MediaItem.Builder()
                    .setMediaId(mediaId)
                    .setMediaMetadata(metadata)
                    .build()
                Futures.immediateFuture(LibraryResult.ofItem(item, null))
            } else {
                Futures.immediateFuture(LibraryResult.ofError(SessionError.ERROR_BAD_VALUE))
            }
        } catch (t: Throwable) {
            Log.e(TAG, "onGetItem failed for mediaId=$mediaId", t)
            Futures.immediateFuture(LibraryResult.ofError(SessionError.ERROR_UNKNOWN))
        }
    }

    /**
     * Runs a station search and caches the results briefly so [onGetSearchResult] can serve
     * pages without re-querying the database. Uses the same query clean-up as voice playback
     * (see [voiceQueryCandidates]), because Android Auto passes voice queries like
     * "BBC 3 mit AMARadio" to the search as well.
     */
    suspend fun search(query: String): List<MediaItem> = withContext(Dispatchers.IO) {
        val cacheKey = query.trim().lowercase(Locale.ROOT)
        if (cacheKey.isEmpty()) return@withContext emptyList()
        val now = System.currentTimeMillis()
        searchResultCache[cacheKey]?.let { cached ->
            if (now - cached.timestampMs <= SEARCH_CACHE_TTL_MS) {
                return@withContext cached.items
            }
        }
        for (candidate in voiceQueryCandidates(query)) {
            val results = fetchStationsForQuery(candidate)
            if (results.isNotEmpty()) {
                val items = createMediaItemsFromStations(results, listId = MEDIA_ID_SEARCH_PREFIX + candidate)
                searchResultCache[cacheKey] = CachedSearchResult(items, now)
                return@withContext items
            }
        }
        searchResultCache[cacheKey] = CachedSearchResult(emptyList(), now)
        emptyList()
    }

    fun onGetSearchResult(
        browser: MediaSession.ControllerInfo,
        query: String,
        page: Int,
        pageSize: Int,
        params: LibraryParams?
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
        return scope.future {
            try {
                LibraryResult.ofItemList(paginate(search(query), page, pageSize), params)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.e(TAG, "onGetSearchResult failed for query='$query'", t)
                LibraryResult.ofError(SessionError.ERROR_UNKNOWN)
            }
        }
    }

    data class ResolvedMedia(
        val stationId: String,
        val playlistId: String? = null,
        val listId: String? = null
    )

    suspend fun resolveStationByKeywords(query: String): String? = resolvePlaybackByKeywords(query)?.stationId

    /**
     * Resolves a voice search query to a station. Tries the query as spoken first, then
     * cleaned-up variants (see [voiceQueryCandidates]), e.g. "BBC 3 mit Test" -> "BBC 3".
     */
    suspend fun resolvePlaybackByKeywords(query: String): ResolvedMedia? = withContext(Dispatchers.IO) {
        val candidates = voiceQueryCandidates(query)
        if (candidates.isEmpty()) return@withContext null
        try {
            app.userDbMigrationJob?.join()
            app.favouriteManager.awaitLoaded()
            app.historyManager.awaitLoaded()
            app.customStationManager.awaitLoaded()
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.w(TAG, "Failed awaiting user station managers before voice resolution", t)
        }
        for (candidate in candidates) {
            resolveSingleQuery(candidate)?.let { return@withContext it }
        }
        null
    }

    private suspend fun resolveSingleQuery(query: String): ResolvedMedia? {
        return try {
            val trimmed = query.trim()
            val keywords = trimmed.lowercase(Locale.ROOT).split(Regex("\\s+")).filter { it.isNotBlank() }
            if (keywords.isEmpty()) return null

            // 1. Exact favorite playlist name match (e.g. "Play Jazz on AMARadio")
            val favoriteLists = try {
                userDb.favoriteListDao().getAllLists()
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.w(TAG, "Failed to query favorite playlists during keyword resolution", t)
                emptyList()
            }
            val exactPlaylist = favoriteLists.find { it.name.equals(trimmed, ignoreCase = true) }
            if (exactPlaylist != null) {
                val playlistStations = fetchStationsForPlaylist(exactPlaylist.id)
                playlistStations.firstOrNull()?.let { first ->
                    stationIdToStation[first.StationUuid] = first
                    return ResolvedMedia(first.StationUuid, playlistId = exactPlaylist.id)
                }
            }

            val favorites = app.favouriteManager.getList()
            favorites.find { station ->
                val name = station.Name.lowercase(Locale.ROOT)
                keywords.all { name.contains(it) }
            }?.let { return ResolvedMedia(it.StationUuid, listId = MEDIA_ID_MUSICS_FAVORITE) }

            val history = app.historyManager.getList()
            history.find { station ->
                val name = station.Name.lowercase(Locale.ROOT)
                keywords.all { name.contains(it) }
            }?.let { return ResolvedMedia(it.StationUuid, listId = MEDIA_ID_MUSICS_HISTORY) }

            val customs = app.customStationManager.getList()
            customs.find { station ->
                val name = station.Name.lowercase(Locale.ROOT)
                keywords.all { name.contains(it) }
            }?.let { return ResolvedMedia(it.StationUuid, listId = MEDIA_ID_MUSICS_CUSTOM) }

            // 2. Partial favorite playlist keyword match before global station DB fallback
            val keywordPlaylist = favoriteLists.find { list ->
                val name = list.name.lowercase(Locale.ROOT)
                keywords.all { name.contains(it) }
            }
            if (keywordPlaylist != null) {
                val playlistStations = fetchStationsForPlaylist(keywordPlaylist.id)
                playlistStations.firstOrNull()?.let { first ->
                    stationIdToStation[first.StationUuid] = first
                    return ResolvedMedia(first.StationUuid, keywordPlaylist.id)
                }
            }

            val results = stationDao.getStationsFiltered(
                w1 = keywords.getOrNull(0),
                w2 = keywords.getOrNull(1),
                w3 = keywords.getOrNull(2),
                countryCode = null,
                language = null,
                tag1 = null,
                tag2 = null,
                tag3 = null,
                tagOperator = "AND",
                codec = null,
                bitrate = 0,
                bitrateOperator = ">=",
                orderBy = "clickcount",
                reverse = 1
            )
            val match = results.find { entity ->
                val name = entity.name?.lowercase(Locale.ROOT) ?: ""
                keywords.all { name.contains(it) }
            } ?: results.firstOrNull()
            match?.let { entity ->
                // Cache the station so getStationById() can resolve it for playback.
                // Stations from the global DB are not in favorites/history/custom lists.
                val station = entity.toDataStation()
                if (station.StationUuid.isEmpty()) return null
                stationIdToStation[station.StationUuid] = station
                ResolvedMedia(station.StationUuid)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.e(TAG, "resolvePlaybackByKeywords failed for query='$query'", t)
            null
        }
    }

    fun getStationById(stationId: String): DataRadioStation? {
        if (stationId.isEmpty()) return null
        return try {
            stationIdToStation[stationId]
                ?: app.favouriteManager.getById(stationId)
                ?: app.historyManager.getById(stationId)
                ?: app.customStationManager.getById(stationId)
        } catch (t: Throwable) {
            Log.w(TAG, "getStationById failed for stationId=$stationId", t)
            null
        }
    }

    private fun createBrowsableMediaItemsForRoot(): List<MediaItem> {
        val resources = app.resources
        val mediaItems = ArrayList<MediaItem>()
        val packageName = app.packageName

        // 1. Lokal (Matches the Local tab in AMARadio station list)
        val manualCountry = try {
            val sp = androidx.preference.PreferenceManager.getDefaultSharedPreferences(app)
            sp.getString("settings_manual_country_code", "SYSTEM")
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to read manual country code preference", t)
            "SYSTEM"
        }
        val localTitle = if (!manualCountry.isNullOrEmpty() && manualCountry != "SYSTEM") {
            val upper = manualCountry.uppercase(Locale.ROOT)
            val flag = com.ounben.amaradio.utils.EmojiUtils.getFlagEmoji(upper) ?: ""
            if (flag.isNotEmpty()) "$flag $upper" else upper
        } else {
            resources.getString(R.string.action_local)
        }

        val localIconUri = Uri.parse("android.resource://$packageName/drawable/ic_radio_white_24dp")
        mediaItems.add(MediaItem.Builder()
            .setMediaId(MEDIA_ID_FILTER_PREFIX + "local")
            .setMediaMetadata(com.ounben.amaradio.players.exoplayer.Media3Utils.buildFolderMetadata(
                localTitle,
                localIconUri
            ))
            .build())

        // 2. Favorit
        val favoriteIconUri = Uri.parse("android.resource://$packageName/drawable/ic_star_white_24")
        mediaItems.add(MediaItem.Builder()
            .setMediaId(MEDIA_ID_MUSICS_FAVORITE)
            .setMediaMetadata(com.ounben.amaradio.players.exoplayer.Media3Utils.buildFolderMetadata(
                resources.getString(R.string.nav_item_starred),
                favoriteIconUri
            ))
            .build())

        // 3. History
        val historyIconUri = Uri.parse("android.resource://$packageName/drawable/ic_restore_white_24")
        mediaItems.add(MediaItem.Builder()
            .setMediaId(MEDIA_ID_MUSICS_HISTORY)
            .setMediaMetadata(com.ounben.amaradio.players.exoplayer.Media3Utils.buildFolderMetadata(
                resources.getString(R.string.nav_item_history),
                historyIconUri
            ))
            .build())

        // 4. Filter
        val filterIconUri = Uri.parse("android.resource://$packageName/drawable/ic_list_white_24dp")
        mediaItems.add(MediaItem.Builder()
            .setMediaId(MEDIA_ID_FILTERS_GROUP)
            .setMediaMetadata(com.ounben.amaradio.players.exoplayer.Media3Utils.buildFolderMetadata(
                app.getString(R.string.action_filter),
                filterIconUri
            ))
            .build())

        return mediaItems
    }

    private suspend fun createFilterGroupMediaItems(): List<MediaItem> {
        val mediaItems = ArrayList<MediaItem>()
        val packageName = app.packageName

        val localIconUri = Uri.parse("android.resource://$packageName/drawable/ic_radio_white_24dp")
        mediaItems.add(MediaItem.Builder()
            .setMediaId(MEDIA_ID_FILTER_PREFIX + "local")
            .setMediaMetadata(com.ounben.amaradio.players.exoplayer.Media3Utils.buildFolderMetadata(
                app.getString(R.string.action_local),
                localIconUri
            ))
            .build())

        val tabs = try {
            userDb.filterTabDao().getAllTabs()
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to load filter tabs for browser", t)
            emptyList()
        }
        for (tab in tabs) {
            if (tab.label.isNotEmpty()) {
                val tabIconUri = Uri.parse("android.resource://$packageName/drawable/ic_list_white_24dp")
                mediaItems.add(MediaItem.Builder()
                    .setMediaId(MEDIA_ID_FILTER_PREFIX + tab.id)
                    .setMediaMetadata(com.ounben.amaradio.players.exoplayer.Media3Utils.buildFolderMetadata(
                        tab.label,
                        tabIconUri
                    ))
                    .build())
            }
        }
        return mediaItems
    }

    /**
     * Like [getStationById], but falls back to the global station database
     * (and caches the result) when the station is not known in memory.
     */
    suspend fun getOrLoadStationById(stationId: String): DataRadioStation? {
        getStationById(stationId)?.let { return it }
        if (stationId.isEmpty()) return null
        return withContext(Dispatchers.IO) {
            try {
                stationDao.getStationByUuid(stationId)?.toDataStation()?.also {
                    stationIdToStation[stationId] = it
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.w(TAG, "getOrLoadStationById failed for stationId=$stationId", t)
                null
            }
        }
    }

    companion object {
        private const val TAG = "AMARadioBrowser"
        const val PREF_KEY_ANDROID_AUTO_LAYOUT = "settings_android_auto_layout"
        const val ANDROID_AUTO_LAYOUT_LIST = "list"
        const val ANDROID_AUTO_LAYOUT_GRID = "grid"
        const val EXTRAS_KEY_SEARCH_SUPPORTED = "android.media.browse.SEARCH_SUPPORTED"
        const val MEDIA_ID_ROOT = "root_id"
        const val MEDIA_ID_FILTERS_GROUP = "filters_group_id"
        const val MEDIA_ID_MUSICS_FAVORITE = "favorites_id"
        const val MEDIA_ID_MUSICS_CUSTOM = "custom_id"
        const val MEDIA_ID_MUSICS_HISTORY = "history_id"
        const val MEDIA_ID_FILTER_PREFIX = "filter_"
        const val MEDIA_ID_PLAYLIST_PREFIX = "playlist_"
        const val MEDIA_ID_SEARCH_PREFIX = "search_"
        const val LEAF_PREFIX = "station_"
        const val PLAYLIST_LEAF_PREFIX = "plstation_"
        const val PLAYLIST_MEDIA_ID_SEPARATOR = "|"
        const val LIST_LEAF_PREFIX = "lststation_"
        const val LIST_MEDIA_ID_SEPARATOR = "|"

        private const val SEARCH_CACHE_TTL_MS = 30_000L
        private const val MAX_QUERY_STRIP_STEPS = 2
        private val TRAILING_APP_CLAUSE = Regex(
            "\\s+(mit|auf|über|ueber|bei|in|von|on|with|using|from|via|avec|sur|dans|par|con|en|por|su|nel|nella|met|op|com|no|na|pelo|pela|med|på|przez|přes|pres)(\\s+\\S+){1,2}$",
            RegexOption.IGNORE_CASE
        )

        private val LETTER_DIGIT_BOUNDARY = Regex("(?<=\\p{L})(?=\\d)|(?<=\\d)(?=\\p{L})")

        /**
         * Builds the search variants for a voice query, most specific first:
         * - spelled-out letters joined ("W C R B" -> "WCRB"), tried before the query itself,
         *   because single letters would match almost any station name,
         * - the query as spoken,
         * - letters and digits separated ("bbc3" -> "bbc 3", matches "BBC Radio 3"),
         * and the same again with a trailing "mit/auf/with/on ..." clause removed, because
         * voice assistants sometimes leave (parts of) the app name in the query
         * ("BBC 3 mit Test" for "Spiele BBC 3 mit Testradio").
         */
        @JvmStatic
        fun voiceQueryCandidates(query: String): List<String> {
            var current = query.trim().replace(Regex("\\s+"), " ")
            if (current.isEmpty()) return emptyList()
            val candidates = LinkedHashSet<String>()
            addQueryVariants(current, candidates)
            repeat(MAX_QUERY_STRIP_STEPS) {
                val stripped = current.replace(TRAILING_APP_CLAUSE, "").trim()
                if (stripped.isEmpty() || stripped == current) return candidates.toList()
                addQueryVariants(stripped, candidates)
                current = stripped
            }
            return candidates.toList()
        }

        private fun addQueryVariants(query: String, out: MutableSet<String>) {
            val joined = joinSpelledLetters(query)
            if (joined != query) out.add(joined)
            out.add(query)
            val split = query.replace(LETTER_DIGIT_BOUNDARY, " ")
            if (split != query) out.add(split)
        }

        /** Joins runs of two or more single-letter words: "W C R B 99" -> "WCRB 99". */
        private fun joinSpelledLetters(query: String): String {
            val result = ArrayList<String>()
            val run = StringBuilder()
            fun flushRun() {
                if (run.isNotEmpty()) result.add(run.toString())
                run.clear()
            }
            for (token in query.split(' ')) {
                if (token.length == 1 && token[0].isLetter()) {
                    run.append(token)
                } else {
                    flushRun()
                    result.add(token)
                }
            }
            flushRun()
            return result.joinToString(" ")
        }

        @JvmStatic
        fun resolvePlayableContentStyle(prefValue: String?): Int {
            return if (prefValue == ANDROID_AUTO_LAYOUT_GRID) {
                MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM
            } else {
                MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM
            }
        }

        @JvmStatic
        fun buildPlaylistStationMediaId(playlistId: String, stationUuid: String): String {
            return "$PLAYLIST_LEAF_PREFIX$playlistId$PLAYLIST_MEDIA_ID_SEPARATOR$stationUuid"
        }

        @JvmStatic
        fun playlistIdFromMediaId(mediaId: String?): String? {
            if (mediaId == null || !mediaId.startsWith(PLAYLIST_LEAF_PREFIX)) return null
            val payload = mediaId.substring(PLAYLIST_LEAF_PREFIX.length)
            val sepIndex = payload.indexOf(PLAYLIST_MEDIA_ID_SEPARATOR)
            if (sepIndex <= 0) return null
            return payload.substring(0, sepIndex)
        }

        @JvmStatic
        fun buildListStationMediaId(listId: String, stationUuid: String): String {
            return "$LIST_LEAF_PREFIX$listId$LIST_MEDIA_ID_SEPARATOR$stationUuid"
        }

        @JvmStatic
        fun listIdFromMediaId(mediaId: String?): String? {
            if (mediaId == null || !mediaId.startsWith(LIST_LEAF_PREFIX)) return null
            val payload = mediaId.substring(LIST_LEAF_PREFIX.length)
            val sepIndex = payload.lastIndexOf(LIST_MEDIA_ID_SEPARATOR)
            if (sepIndex <= 0) return null
            return payload.substring(0, sepIndex)
        }

        @JvmStatic
        fun stationIdFromMediaId(mediaId: String?): String {
            if (mediaId == null) return ""
            if (mediaId.startsWith(PLAYLIST_LEAF_PREFIX)) {
                val sepIndex = mediaId.indexOf(PLAYLIST_MEDIA_ID_SEPARATOR, PLAYLIST_LEAF_PREFIX.length)
                if (sepIndex >= 0 && sepIndex + 1 < mediaId.length) {
                    return mediaId.substring(sepIndex + 1)
                }
            }
            if (mediaId.startsWith(LIST_LEAF_PREFIX)) {
                val sepIndex = mediaId.lastIndexOf(LIST_MEDIA_ID_SEPARATOR)
                if (sepIndex > LIST_LEAF_PREFIX.length && sepIndex + 1 < mediaId.length) {
                    return mediaId.substring(sepIndex + 1)
                }
            }
            return if (mediaId.startsWith(LEAF_PREFIX)) {
                mediaId.substring(LEAF_PREFIX.length)
            } else if (mediaId.contains("_")) {
                mediaId.substring(mediaId.lastIndexOf("_") + 1)
            } else {
                mediaId
            }
        }
    }
}
