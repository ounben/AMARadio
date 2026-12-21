package com.ounben.amaradio.tv

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ounben.amaradio.AMARadioApp
import com.ounben.amaradio.InMemoryStationQueue
import com.ounben.amaradio.R
import com.ounben.amaradio.service.PlaybackSource
import com.ounben.amaradio.station.DataRadioStation
import com.ounben.amaradio.ui.CustomStationsViewModel
import com.ounben.amaradio.ui.LocalStationsViewModel

@Composable
fun TvFavoritesScreen(
    favoritesViewModel: LocalStationsViewModel,
    customStationsViewModel: CustomStationsViewModel,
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
    val favState by favoritesViewModel.uiState.collectAsStateWithLifecycle()
    val customState by customStationsViewModel.uiState.collectAsStateWithLifecycle()

    var showCustomStations by rememberSaveable { mutableStateOf(false) }
    var showCreatePlaylistDialog by rememberSaveable { mutableStateOf(false) }
    var showRenamePlaylistDialog by rememberSaveable { mutableStateOf(false) }
    var showDeletePlaylistDialog by rememberSaveable { mutableStateOf(false) }
    var showAddCustomDialog by rememberSaveable { mutableStateOf(false) }

    val listState = rememberLazyListState()
    val gridState = rememberLazyGridState()
    val chipsFocusRequester = remember { FocusRequester() }
    val playlistActionsFocusRequester = remember { FocusRequester() }
    LaunchedEffect(showCustomStations, favState.selectedListId) {
        listState.scrollToItem(0)
        gridState.scrollToItem(0)
    }
    val activePlaylist = remember(favState.favoriteLists, favState.selectedListId) {
        favState.favoriteLists.find { it.id == favState.selectedListId }
    }

    val app = remember(context) { context.applicationContext as? AMARadioApp }
    val displayedStations = if (showCustomStations) customState.filteredStations else favState.filteredStations

    val playlistQueue = remember(showCustomStations, favState.selectedListId, favState.filteredStations) {
        val selectedListId = favState.selectedListId
        if (!showCustomStations && selectedListId != null) {
            val isolatedStations = favState.filteredStations.map { s ->
                s.copy().apply { playableUrl = s.playableUrl }
            }
            InMemoryStationQueue(
                context = context.applicationContext,
                stations = isolatedStations,
                source = PlaybackSource.SOURCE_FAVORITES,
                playlistId = selectedListId
            )
        } else {
            null
        }
    }

    val removeFromPlaylistLabel = activePlaylist?.let {
        stringResource(R.string.action_remove_from_playlist, it.name)
    }
    val deleteCustomLabel = stringResource(R.string.action_delete)

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Horizontal LazyRow of Playlists + Custom Stations + Creation Actions + View Toggle
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(vertical = 2.dp),
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(chipsFocusRequester)
                .focusRestorer()
        ) {
            item(key = "all_favorites") {
                TvChip(
                    label = "${stringResource(R.string.favorite_list_all)} (${favState.stations.size})",
                    selected = !showCustomStations && favState.selectedListId == null,
                    icon = Icons.Default.Star,
                    onClick = {
                        showCustomStations = false
                        favoritesViewModel.selectFavoriteList(null)
                    },
                    modifier = Modifier
                        .focusRequester(contentFocusRequester)
                        .focusProperties { start = railFocusRequester }
                )
            }

            items(favState.favoriteLists, key = { "pl_${it.id}" }) { playlist ->
                val count = favState.listItemCounts[playlist.id] ?: 0
                TvChip(
                    label = "${playlist.name} ($count)",
                    selected = !showCustomStations && favState.selectedListId == playlist.id,
                    icon = Icons.AutoMirrored.Filled.PlaylistPlay,
                    onClick = {
                        showCustomStations = false
                        favoritesViewModel.selectFavoriteList(playlist.id)
                    }
                )
            }

            item(key = "custom_stations") {
                TvChip(
                    label = "${stringResource(R.string.label_custom)} (${customState.stations.size})",
                    selected = showCustomStations,
                    icon = Icons.Default.Radio,
                    onClick = { showCustomStations = true }
                )
            }

            item(key = "create_playlist") {
                TvChip(
                    label = stringResource(R.string.favorite_list_create),
                    selected = false,
                    icon = Icons.Default.Add,
                    onClick = { showCreatePlaylistDialog = true }
                )
            }

            item(key = "add_custom") {
                TvChip(
                    label = stringResource(R.string.action_add_custom),
                    selected = false,
                    icon = Icons.Default.Add,
                    onClick = { showAddCustomDialog = true }
                )
            }

            item(key = "toggle_view_mode") {
                TvChip(
                    label = stringResource(if (isGridView) R.string.action_list_view else R.string.action_grid_view),
                    selected = false,
                    icon = if (isGridView) Icons.AutoMirrored.Filled.List else Icons.Default.GridView,
                    onClick = onToggleGridView
                )
            }
        }

        // Playlist Management Bar (when a custom playlist is active)
        val hasPlaylistActions = !showCustomStations && activePlaylist != null
        if (hasPlaylistActions) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(playlistActionsFocusRequester)
                    .focusRestorer()
            ) {
                item(key = "rename_playlist") {
                    TvChip(
                        label = stringResource(R.string.favorite_list_rename),
                        selected = false,
                        icon = Icons.Default.Edit,
                        onClick = { showRenamePlaylistDialog = true },
                        modifier = Modifier.focusProperties { start = railFocusRequester }
                    )
                }
                item(key = "delete_playlist") {
                    TvChip(
                        label = stringResource(R.string.favorite_list_delete_title),
                        selected = false,
                        iconRes = R.drawable.delete_24,
                        accentDanger = true,
                        onClick = { showDeletePlaylistDialog = true }
                    )
                }
            }
        }

        // Section Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val sectionTitle = when {
                showCustomStations -> stringResource(R.string.label_custom)
                activePlaylist != null -> activePlaylist.name
                else -> stringResource(R.string.nav_item_starred)
            }
            Text(
                text = sectionTitle,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "${displayedStations.size}",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
        }

        // Stations Grid / List
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (displayedStations.isEmpty()) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = if (activePlaylist != null) {
                            stringResource(R.string.favorite_list_empty)
                        } else {
                            stringResource(R.string.searchpreference_no_results)
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (showCustomStations) {
                        Spacer(modifier = Modifier.height(14.dp))
                        TvActionButton(
                            label = stringResource(R.string.action_add_custom),
                            icon = Icons.Default.Add,
                            primary = true,
                            onClick = { showAddCustomDialog = true }
                        )
                    }
                }
            } else {
                TvStationCollection(
                    stations = displayedStations,
                    isGridView = isGridView,
                    playingStationUuid = playingStationUuid,
                    favoriteIds = favoriteIds,
                    listState = listState,
                    gridState = gridState,
                    railFocusRequester = railFocusRequester,
                    upFocusRequester = if (hasPlaylistActions) playlistActionsFocusRequester else chipsFocusRequester,
                    onStationClick = { station ->
                        val stationToPlay = station.copy().apply {
                            playableUrl = station.playableUrl
                            queue = when {
                                showCustomStations -> app?.customStationManager
                                playlistQueue != null -> playlistQueue
                                else -> app?.favouriteManager
                            }
                        }
                        onPlayStation(stationToPlay)
                    },
                    onStationOptions = { station ->
                        when {
                            showCustomStations -> onStationOptions(
                                station,
                                deleteCustomLabel
                            ) { customStationsViewModel.remove(station.StationUuid) }
                            activePlaylist != null -> onStationOptions(
                                station,
                                removeFromPlaylistLabel
                            ) { favoritesViewModel.removeStationFromSelectedList(station.StationUuid) }
                            else -> onStationOptions(station, null, null)
                        }
                    }
                )
            }
        }
    }

    if (showCreatePlaylistDialog) {
        TvTextInputDialog(
            title = stringResource(R.string.favorite_list_create),
            initialValue = "",
            placeholder = stringResource(R.string.favorite_list_name_hint),
            confirmLabel = stringResource(R.string.action_save),
            onConfirm = { name ->
                showCustomStations = false
                favoritesViewModel.createFavoriteList(name, selectAfterCreate = true)
            },
            onDismiss = { showCreatePlaylistDialog = false }
        )
    }

    if (showRenamePlaylistDialog && activePlaylist != null) {
        TvTextInputDialog(
            title = stringResource(R.string.favorite_list_rename),
            initialValue = activePlaylist.name,
            placeholder = stringResource(R.string.favorite_list_name_hint),
            confirmLabel = stringResource(R.string.action_save),
            onConfirm = { newName ->
                favoritesViewModel.renameFavoriteList(activePlaylist.id, newName)
            },
            onDismiss = { showRenamePlaylistDialog = false }
        )
    }

    if (showDeletePlaylistDialog && activePlaylist != null) {
        TvConfirmDialog(
            title = stringResource(R.string.favorite_list_delete_title),
            message = stringResource(R.string.favorite_list_delete_message, activePlaylist.name),
            confirmLabel = stringResource(R.string.action_delete),
            onConfirm = { favoritesViewModel.deleteFavoriteList(activePlaylist.id) },
            onDismiss = { showDeletePlaylistDialog = false }
        )
    }

    if (showAddCustomDialog) {
        TvAddCustomStationDialog(
            onSave = { name, url ->
                customStationsViewModel.addCustomStation(name, url, null)
                showCustomStations = true
            },
            onDismiss = { showAddCustomDialog = false }
        )
    }
}
