package com.ounben.amaradio.widget

import android.content.Context
import android.util.Log
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.state.PreferencesGlanceStateDefinition
import com.ounben.amaradio.database.toDataStation
import com.ounben.amaradio.database.user.AMARadioUserDatabase
import com.ounben.amaradio.favorites.FavoriteListHelper
import com.ounben.amaradio.service.PlayerServiceUtil
import com.ounben.amaradio.station.DataRadioStation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import java.util.concurrent.atomic.AtomicBoolean

object WidgetUpdateHelper {
    private const val TAG = "WidgetUpdate"
    private const val MAX_WIDGET_STATIONS = 30

    private data class PlayerSnapshot(
        val station: DataRadioStation?,
        val isPlaying: Boolean,
        val trackInfo: String?
    )

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
        Log.e(TAG, "Uncaught exception in WidgetUpdateHelper scope", throwable)
    }
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob() + exceptionHandler)
    private val updateMutex = Mutex()
    private val observationStarted = AtomicBoolean(false)

    @OptIn(kotlinx.coroutines.FlowPreview::class)
    fun startDatabaseObservation(context: Context) {
        if (!observationStarted.compareAndSet(false, true)) {
            Log.d(TAG, "Database observation already started")
            return
        }
        val appContext = context.applicationContext ?: context
        try {
            val userDb = AMARadioUserDatabase.getDatabase(appContext)
            scope.launch {
                try {
                    combine(
                        userDb.favoriteDao().getAllFavoritesFlow(),
                        userDb.historyDao().getAllHistoryFlow(),
                        userDb.favoriteListDao().getAllListsFlow(),
                        userDb.favoriteListDao().getAllItemsFlow()
                    ) { _, _, _, _ -> }
                        .debounce(1000)
                        .catch { t ->
                            Log.e(TAG, "Database observation flow failed", t)
                            observationStarted.set(false)
                        }
                        .collect {
                            try {
                                Log.d(TAG, "SQL Database changed -> Updating Widgets")
                                refreshAllWidgets(appContext)
                            } catch (e: CancellationException) {
                                throw e
                            } catch (t: Throwable) {
                                Log.e(TAG, "Failed to refresh widgets after DB change", t)
                            }
                        }
                } catch (e: CancellationException) {
                    observationStarted.set(false)
                    throw e
                } catch (t: Throwable) {
                    observationStarted.set(false)
                    Log.e(TAG, "Database observation collector crashed", t)
                }
            }
        } catch (t: Throwable) {
            observationStarted.set(false)
            Log.e(TAG, "Failed to start database observation", t)
        }
    }

    fun updateAllWidgets(context: Context, station: DataRadioStation?, isPlaying: Boolean, trackInfo: String? = null) {
        val appContext = context.applicationContext ?: context
        scope.launch {
            updateMutex.withLock {
                try {
                    // 1. Fetch fresh data from Room
                    val userDb = AMARadioUserDatabase.getDatabase(appContext)
                    val allFavorites = userDb.favoriteDao().getAllFavorites().map { it.toDataStation() }
                    val history = userDb.historyDao().getAllHistory().take(MAX_WIDGET_STATIONS).map { it.toDataStation() }
                    val favoriteLists = userDb.favoriteListDao().getAllLists()
                    val favoriteListItems = userDb.favoriteListDao().getAllItems()

                    val listCounts = FavoriteListHelper.computeListCounts(allFavorites, favoriteListItems)
                    val validListIds = favoriteLists.mapTo(HashSet()) { it.id }
                    val playlistSummaries = favoriteLists.map { list ->
                        WidgetPlaylistSummary(
                            id = list.id,
                            name = list.name,
                            count = listCounts[list.id] ?: 0
                        )
                    }

                    // 2. Serialize shared lists to JSON for Glance Preferences
                    val historyJson = json.encodeToString(history)
                    val playlistsJson = json.encodeToString(playlistSummaries)

                    val manager = GlanceAppWidgetManager(appContext)

                    // 3. Update Small Widgets
                    val smallWidget = AMARadioSmallWidget()
                    val smallIds = try {
                        manager.getGlanceIds(AMARadioSmallWidget::class.java)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (t: Throwable) {
                        Log.e(TAG, "Failed to query small widget IDs", t)
                        emptyList()
                    }
                    smallIds.forEach { id ->
                        try {
                            updateAppWidgetState(appContext, PreferencesGlanceStateDefinition, id) { prefs ->
                                val m = prefs.toMutablePreferences()
                                station?.let {
                                    m[WidgetState.stationNameKey] = it.Name
                                    m[WidgetState.stationDetailsKey] = it.TagsAll
                                    m[WidgetState.stationUuidKey] = it.StationUuid
                                    m[WidgetState.stationIconUrlKey] = it.IconUrl
                                }
                                m[WidgetState.isPlayingKey] = isPlaying
                                m[WidgetState.currentTrackKey] = trackInfo ?: ""

                                val current = m[WidgetState.updateCounterKey] ?: 0
                                m[WidgetState.updateCounterKey] = current + 1
                                m
                            }
                            smallWidget.update(appContext, id)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (t: Throwable) {
                            Log.e(TAG, "Failed to update small widget $id", t)
                        }
                    }

                    // 4. Update Full Widgets (each instance keeps its own selected playlist filter)
                    val fullWidget = AMARadioFullWidget()
                    val fullIds = try {
                        manager.getGlanceIds(AMARadioFullWidget::class.java)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (t: Throwable) {
                        Log.e(TAG, "Failed to query full widget IDs", t)
                        emptyList()
                    }
                    fullIds.forEach { id ->
                        try {
                            updateAppWidgetState(appContext, PreferencesGlanceStateDefinition, id) { prefs ->
                                val m = prefs.toMutablePreferences()
                                station?.let {
                                    m[WidgetState.stationNameKey] = it.Name
                                    m[WidgetState.stationDetailsKey] = it.TagsAll
                                    m[WidgetState.stationUuidKey] = it.StationUuid
                                    m[WidgetState.stationIconUrlKey] = it.IconUrl
                                }
                                m[WidgetState.isPlayingKey] = isPlaying
                                m[WidgetState.currentTrackKey] = trackInfo ?: ""

                                val currentSelectedId = m[WidgetState.selectedPlaylistIdKey] ?: ""
                                val effectiveListId = if (currentSelectedId.isNotEmpty() && currentSelectedId in validListIds) {
                                    currentSelectedId
                                } else {
                                    ""
                                }
                                if (effectiveListId != currentSelectedId) {
                                    m[WidgetState.selectedPlaylistIdKey] = effectiveListId
                                    m[WidgetState.playlistPickerOpenKey] = false
                                }

                                val visibleFavorites = FavoriteListHelper
                                    .filterStationsForList(allFavorites, favoriteListItems, effectiveListId.ifEmpty { null })
                                    .take(MAX_WIDGET_STATIONS)

                                m[WidgetState.favoritesJsonKey] = json.encodeToString(visibleFavorites)
                                m[WidgetState.historyJsonKey] = historyJson
                                m[WidgetState.playlistsJsonKey] = playlistsJson
                                m[WidgetState.totalFavoritesCountKey] = allFavorites.size

                                val current = m[WidgetState.updateCounterKey] ?: 0
                                m[WidgetState.updateCounterKey] = current + 1
                                m
                            }
                            fullWidget.update(appContext, id)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (t: Throwable) {
                            Log.e(TAG, "Failed to update full widget $id", t)
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    Log.e(TAG, "Update failed", t)
                }
            }
        }
    }

    /**
     * Immediately refreshes a single [AMARadioFullWidget] instance after an interactive tab or
     * playlist filter change, preserving player state and recomputing only that widget's filtered list.
     */
    suspend fun updateFullWidget(context: Context, glanceId: GlanceId) {
        val appContext = context.applicationContext ?: context
        updateMutex.withLock {
            try {
                val userDb = AMARadioUserDatabase.getDatabase(appContext)
                val allFavorites = userDb.favoriteDao().getAllFavorites().map { it.toDataStation() }
                val history = userDb.historyDao().getAllHistory().take(MAX_WIDGET_STATIONS).map { it.toDataStation() }
                val favoriteLists = userDb.favoriteListDao().getAllLists()
                val favoriteListItems = userDb.favoriteListDao().getAllItems()

                val listCounts = FavoriteListHelper.computeListCounts(allFavorites, favoriteListItems)
                val validListIds = favoriteLists.mapTo(HashSet()) { it.id }
                val playlistSummaries = favoriteLists.map { list ->
                    WidgetPlaylistSummary(
                        id = list.id,
                        name = list.name,
                        count = listCounts[list.id] ?: 0
                    )
                }

                val snapshot = readPlayerSnapshot()

                val fullWidget = AMARadioFullWidget()
                updateAppWidgetState(appContext, PreferencesGlanceStateDefinition, glanceId) { prefs ->
                    val m = prefs.toMutablePreferences()
                    snapshot.station?.let {
                        m[WidgetState.stationNameKey] = it.Name
                        m[WidgetState.stationDetailsKey] = it.TagsAll
                        m[WidgetState.stationUuidKey] = it.StationUuid
                        m[WidgetState.stationIconUrlKey] = it.IconUrl
                    }
                    m[WidgetState.isPlayingKey] = snapshot.isPlaying
                    m[WidgetState.currentTrackKey] = snapshot.trackInfo ?: ""

                    val currentSelectedId = m[WidgetState.selectedPlaylistIdKey] ?: ""
                    val effectiveListId = if (currentSelectedId.isNotEmpty() && currentSelectedId in validListIds) {
                        currentSelectedId
                    } else {
                        ""
                    }
                    if (effectiveListId != currentSelectedId) {
                        m[WidgetState.selectedPlaylistIdKey] = effectiveListId
                        m[WidgetState.playlistPickerOpenKey] = false
                    }

                    val visibleFavorites = FavoriteListHelper
                        .filterStationsForList(allFavorites, favoriteListItems, effectiveListId.ifEmpty { null })
                        .take(MAX_WIDGET_STATIONS)

                    m[WidgetState.favoritesJsonKey] = json.encodeToString(visibleFavorites)
                    m[WidgetState.historyJsonKey] = json.encodeToString(history)
                    m[WidgetState.playlistsJsonKey] = json.encodeToString(playlistSummaries)
                    m[WidgetState.totalFavoritesCountKey] = allFavorites.size

                    val current = m[WidgetState.updateCounterKey] ?: 0
                    m[WidgetState.updateCounterKey] = current + 1
                    m
                }
                fullWidget.update(appContext, glanceId)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.e(TAG, "Single full widget update failed for glanceId=$glanceId", t)
            }
        }
    }

    fun refreshAllWidgets(context: Context) {
        try {
            val snapshot = readPlayerSnapshot()
            updateAllWidgets(context, snapshot.station, snapshot.isPlaying, snapshot.trackInfo)
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to refresh all widgets", t)
        }
    }

    private fun readPlayerSnapshot(): PlayerSnapshot {
        val currentStation = try {
            PlayerServiceUtil.getCurrentStation()
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to read current station from PlayerServiceUtil", t)
            null
        }
        val isPlaying = try {
            PlayerServiceUtil.isPlaying()
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to read playing state from PlayerServiceUtil", t)
            false
        }
        val trackInfo = try {
            val live = PlayerServiceUtil.getMetadataLive()
            if (live.track.isNotEmpty()) live.track else if (live.title.isNotEmpty()) live.title else null
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to read live metadata from PlayerServiceUtil", t)
            null
        }
        return PlayerSnapshot(currentStation, isPlaying, trackInfo)
    }
}
