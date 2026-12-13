package com.ounben.amaradio.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import com.ounben.amaradio.R
import com.ounben.amaradio.station.DataRadioStation

@Composable
fun ServerInfoScreen(
    viewModel: ServerInfoViewModel, 
    onStationClick: (DataRadioStation) -> Unit,
    onFavoriteClick: (DataRadioStation) -> Unit,
    onBack: () -> Unit,
    currentPlayingUuid: String? = null,
    isPlaying: Boolean = false
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { 2 })
    val coroutineScope = rememberCoroutineScope()
    val safeSelectedIndex = pagerState.currentPage.coerceIn(0, 1)

    Column(modifier = Modifier.fillMaxSize()) {
        // Internal Back Button Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.accessibility_back))
            }
            Text(
                text = stringResource(R.string.settings_statistics),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        }

        SecondaryTabRow(
            selectedTabIndex = safeSelectedIndex,
            containerColor = MaterialTheme.colorScheme.secondary,
            contentColor = MaterialTheme.colorScheme.onSecondary,
            indicator = {
                if (safeSelectedIndex in 0..1) {
                    TabRowDefaults.SecondaryIndicator(
                        Modifier.tabIndicatorOffset(safeSelectedIndex),
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            },
            divider = {}
        ) {
            Tab(
                selected = safeSelectedIndex == 0,
                onClick = { coroutineScope.launch { pagerState.animateScrollToPage(0) } },
                text = { 
                    Text(
                        text = "Global API", 
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    ) 
                }
            )
            Tab(
                selected = safeSelectedIndex == 1,
                onClick = { coroutineScope.launch { pagerState.animateScrollToPage(1) } },
                text = { 
                    Text(
                        text = stringResource(R.string.database_summary_title), 
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    ) 
                }
            )
        }

        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
            beyondViewportPageCount = 1,
            verticalAlignment = Alignment.Top
        ) { page ->
            CompositionLocalProvider(LocalScrollNavigationActive provides (pagerState.currentPage == page)) {
                when (page) {
                    0 -> GlobalStatsTab(uiState, onRefresh = { viewModel.loadStatistics(true) })
                    1 -> LocalDbTab(
                        uiState = uiState, 
                        onSync = { viewModel.triggerManualSync() },
                        onStationClick = onStationClick,
                        onFavoriteClick = onFavoriteClick,
                        currentPlayingUuid = currentPlayingUuid,
                        isPlaying = isPlaying
                    )
                }
            }
        }
    }
}

@Composable
fun GlobalStatsTab(uiState: ServerInfoViewModel.ServerInfoUiState, onRefresh: () -> Unit) {
    Box(modifier = Modifier.fillMaxSize()) {
        if (uiState.isLoading) {
            CircularProgressIndicator(
                modifier = Modifier.align(Alignment.Center),
                color = AmaradioAmber
            )
        } else if (uiState.error != null) {
            Text(text = uiState.error, modifier = Modifier.align(Alignment.Center), color = MaterialTheme.colorScheme.error)
        } else {
            val statsListState = rememberLazyListState()
            BindScrollNavigation(listState = statsListState, enabled = uiState.statistics.isNotEmpty())
            BindListScrollRangeAccessibility(listState = statsListState, enabled = uiState.statistics.isNotEmpty())
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val horizontalPadding = adaptiveHorizontalContentPadding(
                    availableWidth = maxWidth,
                    baseHorizontalPadding = 16.dp,
                )
                LazyColumn(
                    state = statsListState,
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScrollbar(statsListState),
                    contentPadding = PaddingValues(horizontal = horizontalPadding, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                itemsIndexed(uiState.statistics) { index, item ->
                    Column(modifier = Modifier.listItemSemantics(index)) {
                        Text(
                            text = item.Name, 
                            style = MaterialTheme.typography.labelMedium, 
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = item.Value, 
                            style = MaterialTheme.typography.bodyLarge, 
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        HorizontalDivider(modifier = Modifier.padding(top = 8.dp), thickness = 0.5.dp)
                    }
                }
                item {
                    Button(
                        onClick = onRefresh,
                        modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = AmaradioAmber, contentColor = Color.Black)
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = stringResource(R.string.refresh))
                        Spacer(Modifier.width(8.dp))
                        Text("Refresh API Stats")
                    }
                }
            }
            }
        }
    }
}

@Composable
fun LocalDbTab(
    uiState: ServerInfoViewModel.ServerInfoUiState, 
    onSync: () -> Unit,
    onStationClick: (DataRadioStation) -> Unit,
    onFavoriteClick: (DataRadioStation) -> Unit,
    currentPlayingUuid: String? = null,
    isPlaying: Boolean = false
) {
    var stationWithOptions by remember { mutableStateOf<DataRadioStation?>(null) }
    val localDbListState = rememberLazyListState()
    BindScrollNavigation(listState = localDbListState, enabled = true)
    BindListScrollRangeAccessibility(listState = localDbListState, enabled = uiState.recentChanges.isNotEmpty())

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val horizontalPadding = adaptiveHorizontalContentPadding(availableWidth = maxWidth)
        LazyColumn(
            state = localDbListState,
            modifier = Modifier
                .fillMaxSize()
                .verticalScrollbar(localDbListState),
            contentPadding = PaddingValues(start = horizontalPadding, end = horizontalPadding, bottom = 16.dp)
        ) {
        item {
            Card(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(stringResource(R.string.database_summary_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    InfoRow(stringResource(R.string.database_total_stations), uiState.localStationCount.toString())
                    InfoRow(stringResource(R.string.database_last_sync), uiState.lastSyncTime)
                    if (uiState.isSyncing && uiState.syncProgressText.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        InfoRow(stringResource(R.string.database_syncing), uiState.syncProgressText)
                    }
                }
            }
        }

        item {
            Text(
                text = "Recent Updates (Local)", 
                style = MaterialTheme.typography.titleSmall, 
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(16.dp)
            )
        }

        if (uiState.recentChanges.isEmpty()) {
            item {
                Text(
                    text = "No recent changes recorded.", 
                    style = MaterialTheme.typography.bodyMedium, 
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            }
        } else {
            itemsIndexed(uiState.recentChanges, key = { _, it -> it.StationUuid }) { index, station ->
                val isCurrentPlaying = isPlaying && (station.StationUuid == currentPlayingUuid)
                Column {
                    StationListItem(
                        station = station,
                        isFavorite = uiState.favoriteIds.contains(station.StationUuid),
                        onClick = { onStationClick(station) },
                        onFavoriteClick = { onFavoriteClick(station) },
                        onLongClick = { stationWithOptions = station },
                        isPlaying = isCurrentPlaying,
                        itemCollectionInfo = listItemCollectionInfo(index + 2)
                    )
                    Text(
                        text = "Change Time: ${station.LastChangeTime}",
                        style = MaterialTheme.typography.labelSmall,
                        color = AmaradioAmber,
                        modifier = Modifier.padding(start = 72.dp, bottom = 8.dp)
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 12.dp), thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)
                }
            }
        }
    }
    }

    stationWithOptions?.let { station ->
        StationOptionsDialog(
            station = station,
            isFavorite = uiState.favoriteIds.contains(station.StationUuid),
            onFavoriteClick = { onFavoriteClick(station) },
            onDismiss = { stationWithOptions = null }
        )
    }
}

@Composable
fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
    }
}
