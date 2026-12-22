package com.ounben.amaradio.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ounben.amaradio.AMARadioApp
import com.ounben.amaradio.InMemoryStationQueue
import com.ounben.amaradio.service.PlaybackSource
import com.ounben.amaradio.R
import com.ounben.amaradio.database.user.FavoriteListEntity
import com.ounben.amaradio.favorites.CreateEditFavoriteListDialog
import com.ounben.amaradio.favorites.DeleteFavoriteListConfirmDialog
import com.ounben.amaradio.favorites.FavoritePlaylistFilterBar
import com.ounben.amaradio.favorites.ManageFavoriteListsDialog
import com.ounben.amaradio.favorites.ManagePlaylistStationsDialog
import com.ounben.amaradio.favorites.rememberPlaylistM3UActions
import com.ounben.amaradio.station.DataRadioStation
import kotlinx.coroutines.launch

@Composable
fun StarredScreen(
    viewModel: LocalStationsViewModel,
    customViewModel: CustomStationsViewModel = viewModel(),
    onStationClick: (DataRadioStation) -> Unit,
    onFavoriteClick: (DataRadioStation) -> Unit,
    isFavorite: (String) -> Boolean
) {
    val context = LocalContext.current
    val app = context.applicationContext as AMARadioApp
    val coroutineScope = rememberCoroutineScope()
    val pagerState = rememberPagerState(pageCount = { 2 })

    var showCreateListDialog by rememberSaveable { mutableStateOf(false) }
    var showManageListsDialog by rememberSaveable { mutableStateOf(false) }
    var listToRenameId by rememberSaveable { mutableStateOf<String?>(null) }
    var listToDeleteId by rememberSaveable { mutableStateOf<String?>(null) }
    var listToEditStationsId by rememberSaveable { mutableStateOf<String?>(null) }

    val playlistM3UActions = rememberPlaylistM3UActions(
        onPlaylistImported = { listId -> viewModel.selectFavoriteList(listId) }
    )

    val favUiState by viewModel.uiState.collectAsStateWithLifecycle()
    val onDropStationToList: (DataRadioStation, String?) -> Unit = { station, listId ->
        if (listId != null) {
            app.favoriteListManager.addStationToList(station, listId)
            val listName = favUiState.favoriteLists.find { it.id == listId }?.name
            val msg = if (!listName.isNullOrBlank()) "${station.Name} → $listName" else station.Name
            showAppToast(context, msg)
        } else {
            app.favouriteManager.add(station)
            showAppToast(context, "${station.Name} ★")
        }
    }
    val listToRename = remember(favUiState.favoriteLists, listToRenameId) {
        listToRenameId?.let { id -> favUiState.favoriteLists.find { it.id == id } }
    }
    val listToDelete = remember(favUiState.favoriteLists, listToDeleteId) {
        listToDeleteId?.let { id -> favUiState.favoriteLists.find { it.id == id } }
    }
    val listToEditStations = remember(favUiState.favoriteLists, listToEditStationsId) {
        listToEditStationsId?.let { id -> favUiState.favoriteLists.find { it.id == id } }
    }
    val activePlaylist = remember(favUiState.favoriteLists, favUiState.selectedListId) {
        favUiState.favoriteLists.find { it.id == favUiState.selectedListId }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        val safeSelectedIndex = remember(pagerState.currentPage) {
            pagerState.currentPage.coerceIn(0, 1)
        }

        SecondaryScrollableTabRow(
            selectedTabIndex = safeSelectedIndex,
            edgePadding = 16.dp,
            containerColor = MaterialTheme.colorScheme.secondary,
            contentColor = MaterialTheme.colorScheme.onSecondary,
            indicator = {
                if (safeSelectedIndex in 0..1) {
                    TabRowDefaults.SecondaryIndicator(
                        Modifier.tabIndicatorOffset(safeSelectedIndex, matchContentSize = false),
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            },
            divider = {}
        ) {
            Tab(
                selected = pagerState.currentPage == 0,
                onClick = { coroutineScope.launch { pagerState.animateScrollToPage(0) } },
                modifier = Modifier.amaradioFocusHover(shape = RoundedCornerShape(8.dp)),
                text = { Text(text = stringResource(R.string.nav_item_starred)) }
            )
            Tab(
                selected = pagerState.currentPage == 1,
                onClick = { coroutineScope.launch { pagerState.animateScrollToPage(1) } },
                modifier = Modifier.amaradioFocusHover(shape = RoundedCornerShape(8.dp)),
                text = { Text(text = stringResource(R.string.label_custom)) }
            )
        }

        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
            beyondViewportPageCount = 0,
            verticalAlignment = Alignment.Top,
            key = { page -> page }
        ) { pageIndex ->
            CompositionLocalProvider(LocalScrollNavigationActive provides (pagerState.currentPage == pageIndex)) {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    if (pageIndex == 0) {
                        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                            val useTwoPaneFavorites = maxWidth >= 680.dp
                            if (useTwoPaneFavorites) {
                                Row(modifier = Modifier.fillMaxSize()) {
                                    FavoritePlaylistsSidebar(
                                        lists = favUiState.favoriteLists,
                                        selectedListId = favUiState.selectedListId,
                                        totalFavoritesCount = favUiState.stations.size,
                                        listItemCounts = favUiState.listItemCounts,
                                        onSelectList = { viewModel.selectFavoriteList(it) },
                                        onCreateListClick = { showCreateListDialog = true },
                                        onImportListClick = { playlistM3UActions.importPlaylist() },
                                        onManageListsClick = { showManageListsDialog = true },
                                        onStationDroppedOnList = onDropStationToList,
                                        modifier = Modifier.width(240.dp).fillMaxHeight(),
                                    )
                                    VerticalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outline)
                                    Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                                        StarredStationsListPane(
                                            favUiState = favUiState,
                                            activePlaylist = activePlaylist,
                                            onAddStationsToPlaylist = { listToEditStationsId = it },
                                            onStationClick = onStationClick,
                                            onFavoriteClick = onFavoriteClick,
                                            isFavorite = isFavorite,
                                            onReorder = { viewModel.updateAllOrder(it) },
                                            onRemoveFromPlaylist = { viewModel.removeStationFromSelectedList(it) },
                                        )
                                    }
                                }
                            } else {
                                Column(modifier = Modifier.fillMaxSize()) {
                                    FavoritePlaylistFilterBar(
                                        lists = favUiState.favoriteLists,
                                        selectedListId = favUiState.selectedListId,
                                        totalFavoritesCount = favUiState.stations.size,
                                        listItemCounts = favUiState.listItemCounts,
                                        onSelectList = { viewModel.selectFavoriteList(it) },
                                        onCreateListClick = { showCreateListDialog = true },
                                        onImportListClick = { playlistM3UActions.importPlaylist() },
                                        onManageListsClick = { showManageListsDialog = true },
                                        onStationDroppedOnList = onDropStationToList,
                                    )
                                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                        StarredStationsListPane(
                                            favUiState = favUiState,
                                            activePlaylist = activePlaylist,
                                            onAddStationsToPlaylist = { listToEditStationsId = it },
                                            onStationClick = onStationClick,
                                            onFavoriteClick = onFavoriteClick,
                                            isFavorite = isFavorite,
                                            onReorder = { viewModel.updateAllOrder(it) },
                                            onRemoveFromPlaylist = { viewModel.removeStationFromSelectedList(it) },
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        CustomStationsTab(
                            viewModel = customViewModel,
                            onStationClick = onStationClick,
                            onFavoriteClick = onFavoriteClick,
                            isFavorite = isFavorite
                        )
                    }
                }
            }
        }
    }

    if (showCreateListDialog) {
        CreateEditFavoriteListDialog(
            onConfirm = { name ->
                viewModel.createFavoriteList(name, selectAfterCreate = true)
                showCreateListDialog = false
            },
            onDismiss = { showCreateListDialog = false }
        )
    }

    if (showManageListsDialog) {
        ManageFavoriteListsDialog(
            lists = favUiState.favoriteLists,
            listItemCounts = favUiState.listItemCounts,
            onReorder = { viewModel.updateFavoriteListsOrder(it) },
            onRename = { listToRenameId = it.id },
            onEditStations = { listToEditStationsId = it.id },
            onExport = { list -> playlistM3UActions.exportPlaylist(list) },
            onDelete = { listToDeleteId = it.id },
            onCreateNew = {
                showManageListsDialog = false
                showCreateListDialog = true
            },
            onImport = {
                showManageListsDialog = false
                playlistM3UActions.importPlaylist()
            },
            onDismiss = { showManageListsDialog = false }
        )
    }

    listToRename?.let { list ->
        CreateEditFavoriteListDialog(
            initialName = list.name,
            isRename = true,
            onConfirm = { newName ->
                viewModel.renameFavoriteList(list.id, newName)
                listToRenameId = null
            },
            onDismiss = { listToRenameId = null }
        )
    }

    listToDelete?.let { list ->
        DeleteFavoriteListConfirmDialog(
            list = list,
            onConfirm = {
                viewModel.deleteFavoriteList(list.id)
                listToDeleteId = null
            },
            onDismiss = { listToDeleteId = null }
        )
    }

    listToEditStations?.let { list ->
        val initialSelected = remember(list.id) { viewModel.getStationUuidsForList(list.id) }
        ManagePlaylistStationsDialog(
            list = list,
            allFavorites = favUiState.stations,
            initialSelectedUuids = initialSelected,
            onSave = { selectedUuids ->
                viewModel.setStationsForList(list.id, selectedUuids)
            },
            onDismiss = { listToEditStationsId = null }
        )
    }
}

@Composable
private fun StarredStationsListPane(
    favUiState: LocalStationsViewModel.LocalStationsUiState,
    activePlaylist: FavoriteListEntity?,
    onAddStationsToPlaylist: (String) -> Unit,
    onStationClick: (DataRadioStation) -> Unit,
    onFavoriteClick: (DataRadioStation) -> Unit,
    isFavorite: (String) -> Boolean,
    onReorder: (List<DataRadioStation>) -> Unit,
    onRemoveFromPlaylist: (String) -> Unit,
) {
    val context = LocalContext.current

    if (favUiState.filteredStations.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(32.dp),
            contentAlignment = Alignment.Center
        ) {
            if (activePlaylist != null && favUiState.query.isEmpty()) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = stringResource(R.string.favorite_list_empty),
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center
                    )
                    if (favUiState.stations.isNotEmpty()) {
                        Button(
                            onClick = { onAddStationsToPlaylist(activePlaylist.id) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .amaradioFocusHover(shape = RoundedCornerShape(24.dp)),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AmaradioAmber,
                                contentColor = Color.Black
                            )
                        ) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.favorite_list_add_stations),
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            } else {
                Text(
                    text = stringResource(R.string.searchpreference_no_results),
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    } else {
        val playlistQueue = remember(favUiState.selectedListId, favUiState.filteredStations) {
            if (favUiState.selectedListId != null) {
                val isolatedStations = favUiState.filteredStations.map { s ->
                    s.copy().apply { playableUrl = s.playableUrl }
                }
                InMemoryStationQueue(
                    context,
                    isolatedStations,
                    PlaybackSource.SOURCE_FAVORITES,
                    favUiState.selectedListId
                )
            } else {
                null
            }
        }
        key(favUiState.selectedListId) {
            ReorderableStationList(
                stations = favUiState.filteredStations,
                isGrid = favUiState.isGrid,
                onStationClick = { station ->
                    val stationToPlay = station.copy().apply {
                        playableUrl = station.playableUrl
                        queue = playlistQueue
                            ?: (context.applicationContext as? AMARadioApp)?.favouriteManager
                    }
                    onStationClick(stationToPlay)
                },
                onFavoriteClick = onFavoriteClick,
                isFavorite = isFavorite,
                onReorder = onReorder,
                reorderEnabled = favUiState.query.isEmpty(),
                activePlaylistName = activePlaylist?.name,
                onRemoveFromPlaylistClick = if (activePlaylist != null) {
                    { station -> onRemoveFromPlaylist(station.StationUuid) }
                } else {
                    null
                },
                showFavoriteIcon = false
            )
        }
    }
}

@Composable
private fun FavoritePlaylistsSidebar(
    lists: List<FavoriteListEntity>,
    selectedListId: String?,
    totalFavoritesCount: Int,
    listItemCounts: Map<String, Int>,
    onSelectList: (String?) -> Unit,
    onCreateListClick: () -> Unit,
    onImportListClick: () -> Unit,
    onManageListsClick: () -> Unit,
    onStationDroppedOnList: (DataRadioStation, String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val allLabel = stringResource(R.string.favorite_list_all)

    Column(
        modifier = modifier.background(MaterialTheme.colorScheme.surface)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.PlaylistPlay,
                    contentDescription = null,
                    tint = AmaradioAmber,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = stringResource(R.string.nav_item_starred),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onCreateListClick,
                    modifier = Modifier
                        .size(48.dp)
                        .amaradioFocusHover(shape = CircleShape),
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = stringResource(R.string.favorite_list_create),
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(20.dp),
                    )
                }
                IconButton(
                    onClick = onImportListClick,
                    modifier = Modifier
                        .size(48.dp)
                        .amaradioFocusHover(shape = CircleShape),
                ) {
                    Icon(
                        imageVector = Icons.Default.FileDownload,
                        contentDescription = stringResource(R.string.favorite_list_import),
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(20.dp),
                    )
                }
                IconButton(
                    onClick = onManageListsClick,
                    modifier = Modifier
                        .size(48.dp)
                        .amaradioFocusHover(shape = CircleShape),
                ) {
                    Icon(
                        imageVector = Icons.Default.Settings,
                        contentDescription = stringResource(R.string.favorite_list_manage),
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
        HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outline)

        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .verticalScrollbar(listState),
            contentPadding = PaddingValues(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            item(key = "all_favorites") {
                FavoriteSidebarRow(
                    label = allLabel,
                    count = totalFavoritesCount,
                    isSelected = selectedListId == null,
                    onClick = { onSelectList(null) },
                    onStationDropped = { station -> onStationDroppedOnList(station, null) },
                )
            }
            items(lists, key = { it.id }) { list ->
                FavoriteSidebarRow(
                    label = list.name,
                    count = listItemCounts[list.id] ?: 0,
                    isSelected = selectedListId == list.id,
                    onClick = { onSelectList(list.id) },
                    onStationDropped = { station -> onStationDroppedOnList(station, list.id) },
                )
            }
        }
    }
}

@Composable
private fun FavoriteSidebarRow(
    label: String,
    count: Int,
    isSelected: Boolean,
    onClick: () -> Unit,
    onStationDropped: ((DataRadioStation) -> Unit)? = null,
) {
    val containerColor = if (isSelected) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        Color.Transparent
    }
    val textColor = if (isSelected) {
        AmaradioAmber
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(containerColor)
            .amaradioFocusHover(shape = RoundedCornerShape(8.dp))
            .stationDropTarget(
                enabled = onStationDropped != null,
                highlightShape = RoundedCornerShape(8.dp),
                onStationDropped = { station -> onStationDropped?.invoke(station) },
            )
            .selectable(
                selected = isSelected,
                role = Role.Tab,
                onClick = onClick,
            )
            .semantics { selected = isSelected }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = count.toString(),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
            color = if (isSelected) AmaradioAmber else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

