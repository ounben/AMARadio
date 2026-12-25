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
     * pages without re-querying the database. Uses language-agnostic query clean-up and
     * best-match keyword fallback (see [voiceQueryCandidates] and [selectBestMatchingStations])
     * because Android Auto passes voice queries with leftover app names or assistant verbs.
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
        val appName = resolveAppName()
        for (candidate in voiceQueryCandidates(query, appName)) {
            val results = fetchStationsForQuery(candidate)
            if (results.isNotEmpty()) {
                val items = createMediaItemsFromStations(results, listId = MEDIA_ID_SEARCH_PREFIX + candidate)
                searchResultCache[cacheKey] = CachedSearchResult(items, now)
                return@withContext items
            }
        }
        val fallbackResults = searchBestMatchStations(query, appName)
        if (fallbackResults.isNotEmpty()) {
            val items = createMediaItemsFromStations(fallbackResults, listId = MEDIA_ID_SEARCH_PREFIX + cacheKey)
            searchResultCache[cacheKey] = CachedSearchResult(items, now)
            return@withContext items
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
     * language-agnostic cleaned variants (see [voiceQueryCandidates]), and finally a
     * language-agnostic best-match token scoring fallback across user lists and the global DB.
     */
    suspend fun resolvePlaybackByKeywords(query: String): ResolvedMedia? = withContext(Dispatchers.IO) {
        val appName = resolveAppName()
        val candidates = voiceQueryCandidates(query, appName)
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
        resolveBestMatchFallback(query, appName)
    }

    private fun resolveAppName(): String {
        return try {
            app.getString(R.string.app_name)
        } catch (_: Throwable) {
            DEFAULT_APP_NAME
        }
    }

    private suspend fun resolveBestMatchFallback(query: String, appName: String): ResolvedMedia? {
        return try {
            val tokens = extractBestMatchTokens(query, appName)
            if (tokens.size < 2) return null

            // Check user lists first (favorites, history, custom stations)
            selectBestMatchingStations(tokens, app.favouriteManager.getList()) { it.Name }
                .firstOrNull()
                ?.let { return ResolvedMedia(it.StationUuid, listId = MEDIA_ID_MUSICS_FAVORITE) }

            selectBestMatchingStations(tokens, app.historyManager.getList()) { it.Name }
                .firstOrNull()
                ?.let { return ResolvedMedia(it.StationUuid, listId = MEDIA_ID_MUSICS_HISTORY) }

            selectBestMatchingStations(tokens, app.customStationManager.getList()) { it.Name }
                .firstOrNull()
                ?.let { return ResolvedMedia(it.StationUuid, listId = MEDIA_ID_MUSICS_CUSTOM) }

            // Fall back to global station DB ranked by token coverage & clickcount
            val bestGlobal = searchBestMatchStations(query, appName).firstOrNull()
            bestGlobal?.let { station ->
                if (station.StationUuid.isEmpty()) return null
                stationIdToStation[station.StationUuid] = station
                ResolvedMedia(station.StationUuid)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.e(TAG, "resolveBestMatchFallback failed for query='$query'", t)
            null
        }
    }

    private suspend fun searchBestMatchStations(query: String, appName: String): List<DataRadioStation> {
        return try {
            val tokens = extractBestMatchTokens(query, appName)
            if (tokens.size < 2) return emptyList()
            val lookupTokens = selectLookupTokens(tokens)
            if (lookupTokens.isEmpty()) return emptyList()

            val seen = LinkedHashMap<String, DataRadioStation>()
            for (token in lookupTokens) {
                val hits = stationDao.searchStations(token)
                for (entity in hits) {
                    if (entity.stationUuid.isNotEmpty() && !seen.containsKey(entity.stationUuid)) {
                        seen[entity.stationUuid] = entity.toDataStation()
                    }
                }
            }
            if (seen.isEmpty()) return emptyList()
            selectBestMatchingStations(tokens, seen.values.toList()) { it.Name }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.e(TAG, "searchBestMatchStations failed for query='$query'", t)
            emptyList()
        }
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
        private const val DEFAULT_APP_NAME = "AMARadio"
        private const val MAX_QUERY_STRIP_STEPS = 2
        private const val MAX_BEST_MATCH_LOOKUP_TOKENS = 3

        private val WHITESPACE_REGEX = Regex("\\s+")
        private val LETTER_DIGIT_BOUNDARY = Regex("(?<=\\p{L})(?=\\d)|(?<=\\d)(?=\\p{L})")
        private val CAMEL_SPLIT_BOUNDARY = Regex("(?<=\\p{Lu})(?=\\p{Lu}\\p{Ll})|(?<=\\p{Ll})(?=\\p{Lu})")
        private val NON_WORD_SPLIT = Regex("[^\\p{L}\\p{Nd}]+")
        private val EDGE_PUNCTUATION = Regex("^[\\p{Punct}\\s]+|[\\p{Punct}\\s]+$")
        private val TRAILING_APP_CLAUSE = Regex(
            "\\s+(mit|auf|über|ueber|bei|in|von|on|with|using|from|via|avec|sur|dans|par|con|en|por|su|nel|nella|met|op|com|no|na|pelo|pela|med|på|przez|přes|pres)(\\s+\\S+){1,2}$",
            RegexOption.IGNORE_CASE
        )
        private val GENERIC_MEDIA_WORDS = setOf(
            "radio", "fm", "am", "hd", "tv", "live", "music",
            "stream", "online", "web", "app", "station", "channel", "audio", "sound"
        )

        /**
         * Builds search variants for a voice query, most specific first:
         * 1. Spelled-out letters joined ("W C R B" -> "WCRB"), query as spoken, and
         *    letters/digits separated ("bbc3" -> "bbc 3").
         * 2. Language-agnostic dynamic removal of the app name (e.g. "AMARadio" / "AMA Radio",
         *    leading or trailing, with attached particles like "AMARadioで" / "AMARadio에서" /
         *    "AMARadio'da") and any single adjacent connector word in any language.
         * 3. Trailing preposition clause fallback ([TRAILING_APP_CLAUSE]) for cases where the
         *    assistant truncated or replaced the app name (e.g. "BBC 3 mit Test", "Jazz on radio app").
         */
        @JvmOverloads
        @JvmStatic
        fun voiceQueryCandidates(query: String, appName: String? = null): List<String> {
            val base = query.trim().replace(WHITESPACE_REGEX, " ")
            if (base.isEmpty()) return emptyList()
            val candidates = LinkedHashSet<String>()
            addQueryVariants(base, candidates)

            // Stage 2: Dynamic app-name stripping (language-agnostic, leading or trailing)
            val scriptSplit = splitLatinScriptTransitions(base).replace(WHITESPACE_REGEX, " ").trim()
            val appRegex = buildAppNamePattern(appName)
            val appMatch = appRegex.find(scriptSplit)
            if (appMatch != null) {
                val beforeRaw = scriptSplit.substring(0, appMatch.range.first).replace(EDGE_PUNCTUATION, "").trim()
                val afterRaw = scriptSplit.substring(appMatch.range.last + 1).replace(EDGE_PUNCTUATION, "").trim()
                val beforeTokens = if (beforeRaw.isEmpty()) emptyList() else beforeRaw.split(' ')
                val afterTokens = if (afterRaw.isEmpty()) emptyList() else afterRaw.split(' ')

                // App name near the end (e.g. "BBC 3 on AMA Radio", "BBC 3 على AMARadio", "BBC 3 AMARadio ile")
                if (beforeTokens.isNotEmpty() && afterTokens.size <= 1) {
                    addQueryVariants(beforeRaw, candidates)
                    if (beforeTokens.size >= 2 && !beforeTokens.last().all { it.isDigit() }) {
                        val withoutConnector = beforeTokens.dropLast(1).joinToString(" ").replace(EDGE_PUNCTUATION, "").trim()
                        if (hasMeaningfulStationToken(joinSpelledLetters(withoutConnector))) {
                            addQueryVariants(withoutConnector, candidates)
                        }
                    }
                }

                // App name near the start (e.g. "AMARadio で BBC 3", "AMARadio에서 BBC 3", "AMARadio'da BBC 3")
                if (afterTokens.isNotEmpty() && beforeTokens.size <= 1) {
                    addQueryVariants(afterRaw, candidates)
                    if (afterTokens.size >= 2 && !afterTokens.first().all { it.isDigit() }) {
                        val withoutConnector = afterTokens.drop(1).joinToString(" ").replace(EDGE_PUNCTUATION, "").trim()
                        if (hasMeaningfulStationToken(joinSpelledLetters(withoutConnector))) {
                            addQueryVariants(withoutConnector, candidates)
                        }
                    }
                }
            }

            // Stage 3: Fallback trailing preposition clause stripping when app name was truncated/replaced
            var current = base
            repeat(MAX_QUERY_STRIP_STEPS) {
                val stripped = current.replace(TRAILING_APP_CLAUSE, "").trim()
                if (stripped.isEmpty() || stripped == current) return candidates.toList()
                addQueryVariants(stripped, candidates)
                current = stripped
            }

            return candidates.toList()
        }

        /**
         * Extracts normalized tokens for language-agnostic best-match scoring by removing the
         * app name, separating script/digit transitions, and joining spelled-out single letters.
         */
        @JvmOverloads
        @JvmStatic
        fun extractBestMatchTokens(query: String, appName: String? = null): List<String> {
            val scriptSplit = splitLatinScriptTransitions(query).replace(WHITESPACE_REGEX, " ").trim()
            if (scriptSplit.isEmpty()) return emptyList()
            val withoutApp = buildAppNamePattern(appName).replace(scriptSplit, " ")
                .replace(WHITESPACE_REGEX, " ")
                .trim()
            if (withoutApp.isEmpty()) return emptyList()
            val joined = joinSpelledLetters(withoutApp)
            val expanded = joined.replace(LETTER_DIGIT_BOUNDARY, " ")
            val tokens = LinkedHashSet<String>()
            for (raw in expanded.lowercase(Locale.ROOT).split(NON_WORD_SPLIT)) {
                if (raw.isNotEmpty()) tokens.add(raw)
            }
            return tokens.toList()
        }

        /**
         * Selects the most informative tokens (up to [MAX_BEST_MATCH_LOOKUP_TOKENS]) to query
         * the station database during best-match fallback, excluding generic words like "radio".
         */
        @JvmStatic
        fun selectLookupTokens(tokens: List<String>): List<String> {
            val letterTokens = tokens.filter { token ->
                token.length >= 2 && token !in GENERIC_MEDIA_WORDS && token.any { it.isLetter() }
            }
            if (letterTokens.isNotEmpty()) {
                return letterTokens.sortedByDescending { it.length }.take(MAX_BEST_MATCH_LOOKUP_TOKENS)
            }
            return tokens.filter { it.length >= 2 && it !in GENERIC_MEDIA_WORDS }
                .sortedByDescending { it.length }
                .take(MAX_BEST_MATCH_LOOKUP_TOKENS)
        }

        /**
         * Ranks candidate stations by how many query tokens match their name, independent of the
         * spoken language. Foreign verbs, particles, or leftover app words simply score 0 and are
         * ignored, while strict anti-false-positive guards reject generic or coincidental matches.
         */
        @JvmStatic
        fun <T> selectBestMatchingStations(
            queryTokens: List<String>,
            candidates: List<T>,
            nameExtractor: (T) -> String
        ): List<T> {
            if (queryTokens.isEmpty() || candidates.isEmpty()) return emptyList()
            val meaningfulQueryTokens = queryTokens.filter { token ->
                token.length >= 2 || token.all { it.isDigit() }
            }
            if (meaningfulQueryTokens.isEmpty()) return emptyList()

            data class ScoredCandidate(
                val item: T,
                val originalIndex: Int,
                val matchedTokens: Int,
                val wholeWordMatches: Int,
                val nonGenericMatches: Int
            )

            val scored = ArrayList<ScoredCandidate>()
            candidates.forEachIndexed { index, candidate ->
                val rawName = nameExtractor(candidate).trim()
                if (rawName.isEmpty()) return@forEachIndexed
                val nameLower = rawName.lowercase(Locale.ROOT)
                val expandedName = splitLatinScriptTransitions(rawName)
                    .replace(LETTER_DIGIT_BOUNDARY, " ")
                    .lowercase(Locale.ROOT)
                val stationWords = HashSet<String>()
                for (w in nameLower.split(NON_WORD_SPLIT)) {
                    if (w.isNotEmpty()) stationWords.add(w)
                }
                for (w in expandedName.split(NON_WORD_SPLIT)) {
                    if (w.isNotEmpty()) stationWords.add(w)
                }

                var matched = 0
                var wholeWord = 0
                var nonGeneric = 0
                var strongSingleWholeWord = false

                for (token in meaningfulQueryTokens) {
                    val isGeneric = token in GENERIC_MEDIA_WORDS
                    if (token in stationWords) {
                        matched++
                        wholeWord++
                        if (!isGeneric) {
                            nonGeneric++
                            if (token.length >= 3 && token.any { it.isLetter() }) {
                                strongSingleWholeWord = true
                            }
                        }
                    } else if (token.length >= 3 && token.any { it.isLetter() } && nameLower.contains(token)) {
                        matched++
                        if (!isGeneric) nonGeneric++
                    }
                }

                // Anti-false-positive guard:
                // - Must match at least one non-generic token (never match only "radio"/"fm").
                // - Either >= 2 tokens match, or a single strong whole-word match (len >= 3) on a short query.
                val accepted = nonGeneric >= 1 && (
                    matched >= 2 || (matched == 1 && strongSingleWholeWord && queryTokens.size <= 3)
                )
                if (accepted) {
                    scored.add(ScoredCandidate(candidate, index, matched, wholeWord, nonGeneric))
                }
            }

            if (scored.isEmpty()) return emptyList()
            val bestMatched = scored.maxOf { it.matchedTokens }
            return scored
                .filter { it.matchedTokens >= maxOf(1, bestMatched - 1) }
                .sortedWith(
                    compareByDescending<ScoredCandidate> { it.matchedTokens }
                        .thenByDescending { it.nonGenericMatches }
                        .thenByDescending { it.wholeWordMatches }
                        .thenBy { it.originalIndex }
                )
                .map { it.item }
        }

        private fun buildAppNamePattern(appName: String?): Regex {
            val effective = appName?.trim()?.takeIf { it.isNotEmpty() } ?: DEFAULT_APP_NAME
            val variants = LinkedHashSet<String>()
            variants.add(effective)
            val camelSpaced = effective.replace(CAMEL_SPLIT_BOUNDARY, " ").replace(WHITESPACE_REGEX, " ").trim()
            if (camelSpaced.isNotEmpty()) variants.add(camelSpaced)
            val compact = effective.replace(WHITESPACE_REGEX, "")
            if (compact.isNotEmpty()) variants.add(compact)
            if (compact.length > 5 && compact.endsWith("radio", ignoreCase = true)) {
                val prefix = compact.dropLast(5)
                if (prefix.isNotEmpty()) variants.add("$prefix Radio")
            }
            val patternBody = variants
                .sortedByDescending { it.length }
                .joinToString("|") { variant ->
                    variant.split(WHITESPACE_REGEX)
                        .filter { it.isNotBlank() }
                        .joinToString("\\s+") { Regex.escape(it) }
                }
            return Regex(
                "(?<![\\p{L}\\p{Nd}])(?:$patternBody)(?:['’][\\p{L}]+)?(?![\\p{L}\\p{Nd}])",
                RegexOption.IGNORE_CASE
            )
        }

        /**
         * Inserts a space at transitions between Latin letters and non-Latin letter scripts
         * (e.g. "AMARadioでBBC 3を再生" -> "AMARadio で BBC 3 を再生") while preserving accented
         * Latin words like "Münster" or "Café" untouched.
         */
        private fun splitLatinScriptTransitions(text: String): String {
            if (text.length < 2) return text
            val out = StringBuilder(text.length + 4)
            var prevScript: Character.UnicodeScript? = null
            var i = 0
            while (i < text.length) {
                val cp = text.codePointAt(i)
                val charCount = Character.charCount(cp)
                val script = Character.UnicodeScript.of(cp)
                val isLetter = Character.isLetter(cp)
                if (isLetter && prevScript != null) {
                    val prevIsLatin = prevScript == Character.UnicodeScript.LATIN
                    val currIsLatin = script == Character.UnicodeScript.LATIN
                    if (prevIsLatin != currIsLatin &&
                        prevScript != Character.UnicodeScript.COMMON &&
                        prevScript != Character.UnicodeScript.INHERITED &&
                        script != Character.UnicodeScript.COMMON &&
                        script != Character.UnicodeScript.INHERITED
                    ) {
                        out.append(' ')
                    }
                }
                out.appendCodePoint(cp)
                prevScript = if (isLetter) script else null
                i += charCount
            }
            return out.toString()
        }

        private fun hasMeaningfulStationToken(text: String): Boolean {
            if (text.isBlank()) return false
            return text.split(NON_WORD_SPLIT).any { token ->
                token.length >= 2 && token.any { it.isLetter() }
            }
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
