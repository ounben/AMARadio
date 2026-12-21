package com.ounben.amaradio.tv

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ounben.amaradio.InMemoryStationQueue
import com.ounben.amaradio.R
import com.ounben.amaradio.service.PlaybackSource
import com.ounben.amaradio.station.DataRadioStation
import com.ounben.amaradio.ui.SearchViewModel

@Composable
fun TvSearchScreen(
    searchViewModel: SearchViewModel,
    playingStationUuid: String?,
    favoriteIds: Set<String>,
    isGridView: Boolean = true,
    onToggleGridView: () -> Unit = {},
    contentFocusRequester: FocusRequester,
    railFocusRequester: FocusRequester,
    onPlayStation: (DataRadioStation) -> Unit,
    onStationOptions: (DataRadioStation) -> Unit
) {
    val context = LocalContext.current
    val searchState by searchViewModel.uiState.collectAsStateWithLifecycle()

    var searchQuery by rememberSaveable { mutableStateOf("") }
    val searchListState = rememberLazyListState()
    val searchGridState = rememberLazyGridState()
    val firstStationFocus = remember { FocusRequester() }

    val hasActiveQuery = searchQuery.trim().length >= 2

    LaunchedEffect(searchQuery) {
        if (searchQuery.trim().length >= 2) {
            searchViewModel.search(searchQuery)
        } else {
            searchViewModel.clearResults()
        }
    }

    LaunchedEffect(hasActiveQuery, searchQuery, searchState.results) {
        if (hasActiveQuery) {
            searchListState.scrollToItem(0)
            searchGridState.scrollToItem(0)
        }
    }

    val stationQueue = remember(searchState.results) {
        InMemoryStationQueue(
            context = context.applicationContext,
            stations = searchState.results,
            source = PlaybackSource.SOURCE_OTHER,
            filterId = null
        )
    }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Search + Voice Input Bar + quick Grid/List view toggle on the same top row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            TvDirectInputBar(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = stringResource(R.string.searchpreference_search),
                focusRequester = contentFocusRequester,
                startFocusRequester = railFocusRequester,
                downFocusRequester = if (hasActiveQuery && searchState.results.isNotEmpty()) firstStationFocus else null,
                showVoiceButton = true,
                onSubmit = {
                    if (searchState.results.isNotEmpty()) {
                        runCatching { firstStationFocus.requestFocus() }
                    }
                },
                onMoveDown = {
                    if (searchState.results.isNotEmpty()) {
                        runCatching { firstStationFocus.requestFocus() }
                    }
                },
                modifier = Modifier.weight(1f)
            )
            TvStationViewToggleButton(
                isGridView = isGridView,
                onToggle = onToggleGridView,
                modifier = Modifier.height(48.dp)
            )
        }

        // 2. Result count / status header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            val headerTitle = if (hasActiveQuery) {
                "${stringResource(R.string.action_search)}: \"$searchQuery\""
            } else {
                stringResource(R.string.action_search)
            }
            Text(
                text = headerTitle,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (hasActiveQuery) {
                Text(
                    text = "${searchState.results.size}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }

        // 3. Search Results Grid / List
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when {
                !hasActiveQuery -> {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = null,
                            modifier = Modifier.size(48.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = stringResource(R.string.searchpreference_search),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                searchState.isSearching -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    }
                }
                searchState.results.isEmpty() -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = stringResource(R.string.searchpreference_no_results),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                else -> {
                    key(isGridView) {
                        TvStationCollection(
                            stations = searchState.results,
                            isGridView = isGridView,
                            playingStationUuid = playingStationUuid,
                            favoriteIds = favoriteIds,
                            listState = searchListState,
                            gridState = searchGridState,
                            railFocusRequester = railFocusRequester,
                            firstStationFocusRequester = firstStationFocus,
                            upFocusRequester = contentFocusRequester,
                            onStationClick = { station ->
                                station.queue = stationQueue
                                onPlayStation(station)
                            },
                            onStationOptions = onStationOptions
                        )
                    }
                }
            }
        }
    }
}
