package com.ounben.amaradio.tv

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.compose.collectAsLazyPagingItems
import com.ounben.amaradio.AMARadioApp
import com.ounben.amaradio.InMemoryStationQueue
import com.ounben.amaradio.R
import com.ounben.amaradio.database.AMARadioDatabase
import com.ounben.amaradio.database.toDataStation
import com.ounben.amaradio.history.TrackHistoryEntry
import com.ounben.amaradio.history.TrackHistoryViewModel
import com.ounben.amaradio.service.PlaybackSource
import com.ounben.amaradio.station.DataRadioStation
import com.ounben.amaradio.ui.LocalStationsViewModel
import com.ounben.amaradio.ui.TrackOrStationArtwork
import com.ounben.amaradio.ui.showAppToast
import com.ounben.amaradio.ui.verticalScrollbar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat

@Composable
fun TvHistoryScreen(
    historyViewModel: LocalStationsViewModel,
    trackHistoryViewModel: TrackHistoryViewModel,
    playingStationUuid: String?,
    favoriteIds: Set<String>,
    isGridView: Boolean = true,
    onToggleGridView: () -> Unit = {},
    contentFocusRequester: FocusRequester,
    railFocusRequester: FocusRequester,
    onPlayStation: (DataRadioStation) -> Unit,
    onStationOptions: (station: DataRadioStation, extraRemoveLabel: String?, onExtraRemove: (() -> Unit)?) -> Unit
) {
    val context = LocalContext.current
    val app = context.applicationContext as AMARadioApp
    val scope = rememberCoroutineScope()

    val historyState by historyViewModel.uiState.collectAsStateWithLifecycle()
    val tracks = trackHistoryViewModel.allHistoryPaged.collectAsLazyPagingItems()

    // 0 = Recently Played Stations, 1 = Track History
    var selectedSubTab by rememberSaveable { mutableIntStateOf(0) }
    var showClearConfirm by rememberSaveable { mutableStateOf(false) }
    var selectedTrack by remember { mutableStateOf<TrackHistoryEntry?>(null) }
    var stationForPlaylists by remember { mutableStateOf<DataRadioStation?>(null) }

    val stationsListState = rememberLazyListState()
    val stationsGridState = rememberLazyGridState()
    val tracksListState = rememberLazyListState()
    val topChipsFocusRequester = remember { FocusRequester() }
    val dateFormat = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT) }

    val stationQueue = remember(historyState.filteredStations) {
        InMemoryStationQueue(
            context = context.applicationContext,
            stations = historyState.filteredStations,
            source = PlaybackSource.SOURCE_HISTORY
        )
    }

    val deleteLabel = stringResource(R.string.action_delete)

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(topChipsFocusRequester)
                .focusRestorer()
        ) {
            item(key = "history_stations_tab") {
                TvChip(
                    label = "${stringResource(R.string.nav_item_history)} (${historyState.stations.size})",
                    selected = selectedSubTab == 0,
                    icon = Icons.Default.History,
                    onClick = { selectedSubTab = 0 },
                    modifier = Modifier
                        .focusRequester(contentFocusRequester)
                        .focusProperties { start = railFocusRequester }
                )
            }
            item(key = "history_tracks_tab") {
                TvChip(
                    label = "${stringResource(R.string.tab_player_history)} (${tracks.itemCount})",
                    selected = selectedSubTab == 1,
                    icon = Icons.Default.LibraryMusic,
                    onClick = { selectedSubTab = 1 }
                )
            }
            if (selectedSubTab == 0) {
                item(key = "history_view_toggle") {
                    TvChip(
                        label = stringResource(if (isGridView) R.string.action_list_view else R.string.action_grid_view),
                        selected = false,
                        icon = if (isGridView) Icons.AutoMirrored.Filled.List else Icons.Default.GridView,
                        onClick = onToggleGridView
                    )
                }
            }
            item(key = "history_clear_btn") {
                TvChip(
                    label = stringResource(
                        if (selectedSubTab == 0) R.string.action_delete_history else R.string.action_delete_stream_history
                    ),
                    selected = false,
                    iconRes = R.drawable.delete_24,
                    accentDanger = true,
                    onClick = { showClearConfirm = true }
                )
            }
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (selectedSubTab == 0) {
                if (historyState.filteredStations.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = stringResource(R.string.searchpreference_no_results),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                } else {
                    TvStationCollection(
                        stations = historyState.filteredStations,
                        isGridView = isGridView,
                        playingStationUuid = playingStationUuid,
                        favoriteIds = favoriteIds,
                        listState = stationsListState,
                        gridState = stationsGridState,
                        railFocusRequester = railFocusRequester,
                        upFocusRequester = topChipsFocusRequester,
                        onStationClick = { station ->
                            station.queue = stationQueue
                            onPlayStation(station)
                        },
                        onStationOptions = { station ->
                            onStationOptions(station, deleteLabel) {
                                app.historyManager.remove(station.StationUuid)
                            }
                        }
                    )
                }
            } else {
                if (tracks.itemCount == 0) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = stringResource(R.string.searchpreference_no_results),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                } else {
                    LazyColumn(
                        state = tracksListState,
                        contentPadding = PaddingValues(end = 12.dp, bottom = 12.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScrollbar(
                                state = tracksListState,
                                color = MaterialTheme.colorScheme.primary,
                                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                width = 5.dp,
                                endMargin = 2.dp,
                                minThumbHeight = 32.dp
                            )
                            .focusRestorer()
                    ) {
                        items(
                            count = tracks.itemCount,
                            key = { index ->
                                val track = tracks.peek(index)
                                if (track != null) "${track.uid}_$index" else "placeholder_$index"
                            },
                            contentType = { "track" }
                        ) { index ->
                            val track = tracks[index] ?: return@items
                            TvTrackHistoryRow(
                                track = track,
                                formattedTime = track.getFormattedTime(context),
                                onClick = { selectedTrack = track },
                                modifier = Modifier.focusProperties {
                                    start = railFocusRequester
                                    if (index == 0) up = topChipsFocusRequester
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showClearConfirm) {
        TvConfirmDialog(
            title = stringResource(
                if (selectedSubTab == 0) R.string.action_delete_history else R.string.action_delete_stream_history
            ),
            message = stringResource(R.string.alert_delete_history),
            confirmLabel = stringResource(R.string.yes),
            onConfirm = {
                if (selectedSubTab == 0) {
                    app.historyManager.clear()
                    showAppToast(context, R.string.notify_deleted_history)
                } else {
                    app.trackHistoryRepository.deleteHistory()
                    showAppToast(context, R.string.notify_deleted_history)
                }
            },
            onDismiss = { showClearConfirm = false }
        )
    }

    selectedTrack?.let { track ->
        val displayTitle = track.track.ifBlank { track.title }.ifBlank { track.stationName }
        val displayArtist = if (track.track.isNotBlank()) track.artist else ""
        val formattedDate = remember(track, dateFormat) { dateFormat.format(track.startTime) }
        val target = remember(track, displayTitle, displayArtist, formattedDate) {
            TvTrackShareTarget(
                trackTitle = displayTitle,
                artist = displayArtist,
                stationName = track.stationName,
                stationUuid = track.stationUuid,
                stationIconUrl = track.stationIconUrl,
                artUrl = track.artUrl?.takeIf { it.isNotBlank() },
                subtitle = formattedDate
            )
        }
        suspend fun resolveTrackStation(stationUuid: String): DataRadioStation? {
            return withContext(Dispatchers.IO) {
                app.historyManager.getById(stationUuid)
                    ?: app.favouriteManager.getById(stationUuid)
                    ?: app.customStationManager.getById(stationUuid)
                    ?: AMARadioDatabase.getDatabase(context).stationDao()
                        .getStationByUuid(stationUuid)?.toDataStation()
            }
        }
        TvTrackShareDialog(
            target = target,
            onDismiss = { selectedTrack = null },
            onPlayStation = {
                scope.launch {
                    val station = resolveTrackStation(track.stationUuid)
                    if (station != null) {
                        onPlayStation(station)
                    } else {
                        showAppToast(context, R.string.error_station_load)
                    }
                }
            },
            onAddToPlaylist = {
                scope.launch {
                    val station = resolveTrackStation(track.stationUuid)
                    if (station != null) {
                        stationForPlaylists = station
                    } else {
                        showAppToast(context, R.string.error_station_load)
                    }
                }
            }
        )
    }

    stationForPlaylists?.let { station ->
        TvAssignPlaylistsDialog(
            station = station,
            app = app,
            onDismiss = { stationForPlaylists = null }
        )
    }
}

@Composable
private fun TvTrackHistoryRow(
    track: TrackHistoryEntry,
    formattedTime: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val displayTitle = track.track.ifBlank { track.title }.ifBlank { track.stationName }
    val displayArtist = if (track.track.isNotBlank()) track.artist else ""

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 2.dp, horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TvFocusableSurface(
                onClick = onClick,
                selected = false,
                showUnfocusedBorder = false,
                shape = RoundedCornerShape(4.dp),
                unfocusedColor = MaterialTheme.colorScheme.background,
                selectedColor = MaterialTheme.colorScheme.background,
                focusedColor = MaterialTheme.colorScheme.background,
                contentPadding = PaddingValues(vertical = 6.dp, horizontal = 8.dp),
                modifier = modifier.fillMaxWidth()
            ) { _ ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TrackOrStationArtwork(
                        artUrl = track.artUrl?.takeIf { it.isNotBlank() },
                        stationName = track.stationName.ifEmpty { track.stationUuid },
                        stationUuid = track.stationUuid,
                        stationIconUrl = track.stationIconUrl,
                        modifier = Modifier.size(48.dp),
                        cornerRadius = 4.dp
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = displayTitle,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (displayArtist.isNotBlank() && displayArtist != displayTitle) {
                            Text(
                                text = displayArtist,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (formattedTime.isNotBlank()) {
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = formattedTime,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1
                        )
                    }
                }
            }
        }
        HorizontalDivider(
            modifier = Modifier.padding(horizontal = 12.dp),
            thickness = 0.5.dp,
            color = MaterialTheme.colorScheme.outline
        )
    }
}
