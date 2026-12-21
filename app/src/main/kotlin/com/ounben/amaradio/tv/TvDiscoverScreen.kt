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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ounben.amaradio.InMemoryStationQueue
import com.ounben.amaradio.R
import com.ounben.amaradio.Utils
import com.ounben.amaradio.service.PlaybackSource
import com.ounben.amaradio.station.DataRadioStation
import com.ounben.amaradio.ui.FilterTabItem
import com.ounben.amaradio.ui.FilterViewModel
import com.ounben.amaradio.ui.SearchUtils
import com.ounben.amaradio.ui.SearchViewModel
import com.ounben.amaradio.ui.StationsViewModel
import com.ounben.amaradio.utils.EmojiUtils
import java.util.Locale

@Composable
fun TvDiscoverScreen(
    stationsViewModel: StationsViewModel,
    filterViewModel: FilterViewModel,
    searchViewModel: SearchViewModel,
    playingStationUuid: String?,
    favoriteIds: Set<String>,
    isGridView: Boolean = true,
    onToggleGridView: () -> Unit = {},
    localCountry: String = "SYSTEM",
    onSelectLocalCountry: (String) -> Unit = {},
    resetSearchTrigger: Int = 0,
    contentFocusRequester: FocusRequester,
    railFocusRequester: FocusRequester,
    onPlayStation: (DataRadioStation) -> Unit,
    onStationOptions: (DataRadioStation) -> Unit
) {
    val context = LocalContext.current
    val countryCode = remember(context, localCountry) {
        if (localCountry.isNotBlank() && !localCountry.equals("SYSTEM", ignoreCase = true)) {
            localCountry.trim().uppercase(Locale.ROOT)
        } else {
            Utils.getCountryCode(context).ifBlank { "CH" }
        }
    }
    val localUrl = remember(countryCode) {
        "json/stations/bycountrycodeexact/$countryCode?order=clickcount&reverse=true"
    }

    val stationsState by stationsViewModel.uiState.collectAsStateWithLifecycle()
    val filterState by filterViewModel.uiState.collectAsStateWithLifecycle()
    val searchState by searchViewModel.uiState.collectAsStateWithLifecycle()

    // 0 = Local, 1..N = FilterTabItem at index (selectedFeedIndex - 1)
    var selectedFeedIndex by rememberSaveable { mutableIntStateOf(0) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var editingFilterTabIndex by rememberSaveable { mutableStateOf<Int?>(null) }
    var showLocalCountryPicker by rememberSaveable { mutableStateOf(false) }

    val feedListState = rememberLazyListState()
    val searchListState = rememberLazyListState()
    val feedGridState = rememberLazyGridState()
    val searchGridState = rememberLazyGridState()
    val feedChipsFocusRequester = remember { FocusRequester() }
    val firstStationFocus = remember { FocusRequester() }
    var lastHandledReset by remember { mutableIntStateOf(resetSearchTrigger) }

    LaunchedEffect(resetSearchTrigger) {
        if (resetSearchTrigger != lastHandledReset) {
            lastHandledReset = resetSearchTrigger
            searchQuery = ""
            searchViewModel.clearResults()
            selectedFeedIndex = 0
            feedListState.scrollToItem(0)
            feedGridState.scrollToItem(0)
        }
    }

    LaunchedEffect(localUrl) {
        stationsViewModel.loadStations(localUrl)
    }

    LaunchedEffect(searchQuery) {
        if (searchQuery.trim().length >= 2) {
            searchViewModel.search(searchQuery)
        } else {
            searchViewModel.clearResults()
        }
    }

    // Keep selectedFeedIndex in bounds when filter tabs are removed
    val maxFeedIndex = filterState.tabs.size
    LaunchedEffect(maxFeedIndex) {
        if (selectedFeedIndex > maxFeedIndex) {
            selectedFeedIndex = maxFeedIndex
        }
    }

    val activeFilterTabIndex = (selectedFeedIndex - 1).takeIf { it in filterState.tabs.indices }
    val activeFilterTab: FilterTabItem? = activeFilterTabIndex?.let { filterState.tabs[it] }

    LaunchedEffect(activeFilterTabIndex, activeFilterTab?.id) {
        if (activeFilterTabIndex != null) {
            filterViewModel.selectTab(activeFilterTabIndex)
            val tab = activeFilterTab
            if (tab != null && tab.stations.isEmpty() && !filterState.isSearching &&
                (tab.name.isNotBlank() || tab.countryCode.isNotBlank() || tab.languageCode.isNotBlank() || tab.tag.isNotBlank() || tab.codec.isNotBlank() || tab.bitrate > 0)
            ) {
                filterViewModel.performSearch(activeFilterTabIndex)
            }
        }
    }

    val isSearchMode = searchQuery.trim().length >= 2

    // Always show the top search result when entering search or receiving new results
    LaunchedEffect(isSearchMode, searchQuery, searchState.results) {
        if (isSearchMode) {
            searchListState.scrollToItem(0)
            searchGridState.scrollToItem(0)
        }
    }

    // Reset feed scroll position when switching between Local and Filter tabs
    LaunchedEffect(selectedFeedIndex, activeFilterTab?.id) {
        feedListState.scrollToItem(0)
        feedGridState.scrollToItem(0)
    }

    val displayedStations: List<DataRadioStation> = when {
        isSearchMode -> searchState.results
        activeFilterTab != null -> activeFilterTab.stations
        else -> stationsState.filteredStations
    }

    val isLoading: Boolean = when {
        isSearchMode -> searchState.isSearching
        activeFilterTab != null -> filterState.isSearching && activeFilterTab.stations.isEmpty()
        else -> stationsState.isLoading
    }

    val queueSource = when {
        isSearchMode -> PlaybackSource.SOURCE_OTHER
        else -> PlaybackSource.SOURCE_FILTER
    }
    val queueFilterId = when {
        isSearchMode -> null
        activeFilterTab != null -> activeFilterTab.id
        else -> PlaybackSource.FILTER_ID_LOCAL
    }

    val stationQueue = remember(displayedStations, queueSource, queueFilterId) {
        InMemoryStationQueue(
            context = context.applicationContext,
            stations = displayedStations,
            source = queueSource,
            filterId = queueFilterId
        )
    }

    val localLabel = stringResource(R.string.action_local)
    val localTabTitle = remember(countryCode, localLabel) {
        val flag = EmojiUtils.getFlagEmoji(countryCode.uppercase(Locale.ROOT)).orEmpty()
        if (flag.isNotEmpty()) "$flag $localLabel ($countryCode)" else "$localLabel ($countryCode)"
    }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // 1. Search + Voice Input Bar
        TvDirectInputBar(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = stringResource(R.string.searchpreference_search),
            focusRequester = contentFocusRequester,
            downFocusRequester = if (!isSearchMode) feedChipsFocusRequester else null,
            showVoiceButton = true,
            onSubmit = {
                if (displayedStations.isNotEmpty()) {
                    runCatching { firstStationFocus.requestFocus() }
                }
            },
            onMoveDown = {
                if (!isSearchMode) {
                    runCatching { feedChipsFocusRequester.requestFocus() }
                } else if (displayedStations.isNotEmpty()) {
                    runCatching { firstStationFocus.requestFocus() }
                }
            },
            modifier = Modifier.focusProperties { start = railFocusRequester }
        )

        // 2. Feed & Saved Filter Tabs Row (Horizontal LazyRow, includes quick Grid/List toggle)
        if (!isSearchMode) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(vertical = 2.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(feedChipsFocusRequester)
                    .focusRestorer()
            ) {
                item(key = "feed_local") {
                    TvChip(
                        label = localTabTitle,
                        selected = selectedFeedIndex == 0,
                        icon = Icons.Default.Public,
                        onClick = {
                            if (selectedFeedIndex == 0) {
                                showLocalCountryPicker = true
                            } else {
                                selectedFeedIndex = 0
                            }
                        },
                        modifier = Modifier.focusProperties { start = railFocusRequester }
                    )
                }

                itemsIndexed(filterState.tabs, key = { _, tab -> "filter_${tab.id}" }) { index, tab ->
                    TvChip(
                        label = tab.label.ifBlank { stringResource(R.string.action_filter) },
                        selected = selectedFeedIndex == index + 1,
                        icon = Icons.Default.FilterList,
                        onClick = { selectedFeedIndex = index + 1 }
                    )
                }

                if (activeFilterTabIndex != null) {
                    item(key = "edit_active_filter") {
                        TvChip(
                            label = stringResource(R.string.action_edit),
                            selected = false,
                            icon = Icons.Default.Tune,
                            onClick = { editingFilterTabIndex = activeFilterTabIndex }
                        )
                    }
                }

                if (filterState.tabs.size < 5) {
                    item(key = "add_filter_tab") {
                        TvChip(
                            label = stringResource(R.string.accessibility_add_filter),
                            selected = false,
                            icon = Icons.Default.Add,
                            onClick = {
                                val nextIndex = filterState.tabs.size
                                filterViewModel.addTab()
                                selectedFeedIndex = nextIndex + 1
                                editingFilterTabIndex = nextIndex
                            }
                        )
                    }
                }

                if (selectedFeedIndex == 0) {
                    item(key = "pick_local_country") {
                        TvChip(
                            label = stringResource(R.string.filter_select_country),
                            selected = false,
                            icon = Icons.Default.Public,
                            onClick = { showLocalCountryPicker = true }
                        )
                    }

                    item(key = "refresh_local") {
                        TvChip(
                            label = stringResource(R.string.refresh),
                            selected = false,
                            icon = Icons.Default.Refresh,
                            onClick = { stationsViewModel.loadStations(localUrl, forceUpdate = true) }
                        )
                    }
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
        }

        // Result count / status header (toggle button only shown here during search when chips row is hidden)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            val headerTitle = when {
                isSearchMode -> "${stringResource(R.string.action_search)}: \"$searchQuery\""
                activeFilterTab != null -> activeFilterTab.label.ifBlank { stringResource(R.string.action_filter) }
                else -> localTabTitle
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
            Text(
                text = "${displayedStations.size}",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (isSearchMode) {
                TvStationViewToggleButton(
                    isGridView = isGridView,
                    onToggle = onToggleGridView,
                    modifier = Modifier.focusProperties { start = railFocusRequester }
                )
            }
        }

        // 4. Stations Grid / List
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when {
                isLoading -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    }
                }
                displayedStations.isEmpty() -> {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = if (activeFilterTab != null) {
                                stringResource(R.string.filter_empty_title)
                            } else {
                                stringResource(R.string.searchpreference_no_results)
                            },
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (activeFilterTabIndex != null) {
                            Spacer(modifier = Modifier.height(14.dp))
                            TvActionButton(
                                label = stringResource(R.string.accessibility_configure),
                                icon = Icons.Default.Tune,
                                primary = true,
                                onClick = { editingFilterTabIndex = activeFilterTabIndex }
                            )
                        }
                    }
                }
                else -> {
                    val activeListState = if (isSearchMode) searchListState else feedListState
                    val activeGridState = if (isSearchMode) searchGridState else feedGridState
                    key(isSearchMode, isGridView) {
                        TvStationCollection(
                            stations = displayedStations,
                            isGridView = isGridView,
                            playingStationUuid = playingStationUuid,
                            favoriteIds = favoriteIds,
                            listState = activeListState,
                            gridState = activeGridState,
                            railFocusRequester = railFocusRequester,
                            firstStationFocusRequester = firstStationFocus,
                            upFocusRequester = if (!isSearchMode) feedChipsFocusRequester else null,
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

    if (showLocalCountryPicker) {
        TvCategorySinglePickerDialog(
            title = stringResource(R.string.filter_select_country),
            options = filterState.countries,
            columns = 4,
            showCount = false,
            onSelect = { item ->
                onSelectLocalCountry(item.code.uppercase(Locale.ROOT))
                showLocalCountryPicker = false
            },
            onClear = {
                onSelectLocalCountry("SYSTEM")
                showLocalCountryPicker = false
            },
            onDismiss = { showLocalCountryPicker = false }
        )
    }

    // Dedicated D-Pad Filter Editor Dialog
    editingFilterTabIndex?.let { tabIdx ->
        val tab = filterState.tabs.getOrNull(tabIdx)
        if (tab != null) {
            TvFilterEditorDialog(
                tabIndex = tabIdx,
                tab = tab,
                filterState = filterState,
                filterViewModel = filterViewModel,
                onDeleted = {
                    editingFilterTabIndex = null
                    selectedFeedIndex = 0
                },
                onDismiss = { editingFilterTabIndex = null }
            )
        } else {
            editingFilterTabIndex = null
        }
    }
}

@Composable
private fun TvFilterEditorDialog(
    tabIndex: Int,
    tab: FilterTabItem,
    filterState: FilterViewModel.FilterUiState,
    filterViewModel: FilterViewModel,
    onDeleted: () -> Unit,
    onDismiss: () -> Unit
) {
    var showRenameDialog by remember { mutableStateOf(false) }
    var showNameSearchDialog by remember { mutableStateOf(false) }
    var showCountryPicker by remember { mutableStateOf(false) }
    var showLanguagePicker by remember { mutableStateOf(false) }
    var showTagPicker by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    val codecs = remember { listOf("", "MP3", "AAC", "OGG", "FLAC") }
    val bitrates = remember { listOf(0, 64, 128, 192, 256, 320) }
    val sortModes = remember { listOf("clickcount", "Name", "Votes", "LastChangeTime") }

    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { firstFocus.requestFocus() } }

    TvDialogFrame(
        title = "${stringResource(R.string.action_filter)}: ${tab.label.ifBlank { stringResource(R.string.action_filter) }}",
        onDismiss = onDismiss
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                TvFilterConfigRow(
                    label = stringResource(R.string.action_rename_tab),
                    value = tab.label,
                    modifier = Modifier.focusRequester(firstFocus),
                    onClick = { showRenameDialog = true }
                )
            }
            item {
                TvFilterConfigRow(
                    label = stringResource(R.string.detail_name),
                    value = tab.name.ifBlank { stringResource(R.string.filter_all) },
                    onClick = { showNameSearchDialog = true }
                )
            }
            item {
                TvFilterConfigRow(
                    label = stringResource(R.string.filter_country),
                    value = tab.countryLabel.ifBlank { stringResource(R.string.filter_all) },
                    onClick = { showCountryPicker = true }
                )
            }
            item {
                TvFilterConfigRow(
                    label = stringResource(R.string.filter_language),
                    value = tab.languageLabel.ifBlank { stringResource(R.string.filter_all) },
                    onClick = { showLanguagePicker = true }
                )
            }
            item {
                TvFilterConfigRow(
                    label = stringResource(R.string.filter_tag),
                    value = tab.tag.ifBlank { stringResource(R.string.filter_all) },
                    onClick = { showTagPicker = true }
                )
            }
            item {
                TvFilterConfigRow(
                    label = stringResource(R.string.filter_codec),
                    value = tab.codec.ifBlank { stringResource(R.string.filter_all) },
                    onClick = {
                        val nextIdx = (codecs.indexOf(tab.codec) + 1) % codecs.size
                        val next = codecs[nextIdx]
                        if (next.isEmpty()) filterViewModel.clearCodec(tabIndex)
                        else filterViewModel.onCodecSelect(tabIndex, next)
                        filterViewModel.performSearch(tabIndex)
                    }
                )
            }
            item {
                TvFilterConfigRow(
                    label = stringResource(R.string.filter_bitrate),
                    value = if (tab.bitrate > 0) "${tab.bitrateOperator} ${tab.bitrate} kbps" else stringResource(R.string.filter_all),
                    onClick = {
                        val nextIdx = (bitrates.indexOf(tab.bitrate) + 1) % bitrates.size
                        val next = bitrates[nextIdx]
                        if (next == 0) filterViewModel.clearBitrate(tabIndex)
                        else filterViewModel.onBitrateSelect(tabIndex, next)
                        filterViewModel.performSearch(tabIndex)
                    }
                )
            }
            item {
                val sortLabel = when (tab.sortBy) {
                    "Name" -> stringResource(R.string.sort_name)
                    "Votes" -> stringResource(R.string.sort_votes)
                    "LastChangeTime" -> stringResource(R.string.sort_lastchange)
                    else -> stringResource(R.string.sort_clicks)
                }
                TvFilterConfigRow(
                    label = stringResource(R.string.filter_sort_by),
                    value = "$sortLabel (${if (tab.reverse) "↓" else "↑"})",
                    onClick = {
                        val nextIdx = (sortModes.indexOf(tab.sortBy) + 1) % sortModes.size
                        filterViewModel.onSortByChange(tabIndex, sortModes[nextIdx])
                    }
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
        Spacer(modifier = Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TvActionButton(
                label = stringResource(R.string.action_delete),
                iconRes = R.drawable.delete_24,
                danger = true,
                onClick = { showDeleteConfirm = true }
            )
            TvActionButton(
                label = stringResource(R.string.action_ok),
                primary = true,
                onClick = {
                    filterViewModel.performSearch(tabIndex)
                    onDismiss()
                }
            )
        }
    }

    if (showRenameDialog) {
        TvTextInputDialog(
            title = stringResource(R.string.action_rename_tab),
            initialValue = tab.label,
            placeholder = stringResource(R.string.detail_name),
            confirmLabel = stringResource(R.string.action_save),
            onConfirm = { filterViewModel.updateTabLabel(tabIndex, it) },
            onDismiss = { showRenameDialog = false }
        )
    }

    if (showNameSearchDialog) {
        TvTextInputDialog(
            title = stringResource(R.string.detail_name),
            initialValue = tab.name,
            placeholder = stringResource(R.string.station_name),
            confirmLabel = stringResource(R.string.action_ok),
            onConfirm = {
                filterViewModel.onNameChange(tabIndex, it)
                filterViewModel.performSearch(tabIndex)
            },
            onDismiss = { showNameSearchDialog = false }
        )
    }

    if (showCountryPicker) {
        val initialCodes = remember(tab.countryCode) {
            tab.countryCode.split(",").map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        }
        TvCategoryMultiPickerDialog(
            title = stringResource(R.string.filter_select_country),
            options = filterState.countries,
            initialSelectedCodes = initialCodes,
            columns = 4,
            onConfirm = { selected ->
                if (selected.isEmpty()) filterViewModel.clearCountry(tabIndex)
                else filterViewModel.onMultiCountrySelect(tabIndex, selected)
                filterViewModel.performSearch(tabIndex)
                showCountryPicker = false
            },
            onDismiss = { showCountryPicker = false }
        )
    }

    if (showLanguagePicker) {
        TvCategorySinglePickerDialog(
            title = stringResource(R.string.filter_select_language),
            options = filterState.languages,
            columns = 4,
            showCount = false,
            sortByCountDesc = true,
            onSelect = { item ->
                filterViewModel.onLanguageSelect(tabIndex, item.code, item.label)
                filterViewModel.performSearch(tabIndex)
                showLanguagePicker = false
            },
            onClear = {
                filterViewModel.clearLanguage(tabIndex)
                filterViewModel.performSearch(tabIndex)
                showLanguagePicker = false
            },
            onDismiss = { showLanguagePicker = false }
        )
    }

    if (showTagPicker) {
        TvCategorySinglePickerDialog(
            title = stringResource(R.string.filter_tag),
            options = filterState.tags,
            columns = 4,
            showCount = false,
            sortByCountDesc = true,
            onSelect = { item ->
                filterViewModel.onTagSelect(tabIndex, item.code)
                filterViewModel.performSearch(tabIndex)
                showTagPicker = false
            },
            onClear = {
                filterViewModel.clearTag(tabIndex, 1)
                filterViewModel.performSearch(tabIndex)
                showTagPicker = false
            },
            onDismiss = { showTagPicker = false }
        )
    }

    if (showDeleteConfirm) {
        TvConfirmDialog(
            title = stringResource(R.string.action_delete),
            message = stringResource(R.string.confirm_delete_filter_tab, tab.label),
            confirmLabel = stringResource(R.string.action_delete),
            onConfirm = {
                filterViewModel.removeTab(tabIndex)
                onDeleted()
            },
            onDismiss = { showDeleteConfirm = false }
        )
    }
}

@Composable
private fun TvFilterConfigRow(
    label: String,
    value: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    TvFocusableSurface(
        onClick = onClick,
        unfocusedColor = MaterialTheme.colorScheme.surfaceVariant,
        selectedColor = MaterialTheme.colorScheme.surfaceVariant,
        focusedColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)
    ) { isFocused ->
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (isFocused) FontWeight.Bold else FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.End,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

/**
 * 10-foot Multi-Selection Dialog (Countries) with top Clear/Cancel/OK bar and 4-column grid layout.
 */
@Composable
fun TvCategoryMultiPickerDialog(
    title: String,
    options: List<FilterViewModel.CategoryItem>,
    initialSelectedCodes: Set<String>,
    columns: Int = 4,
    onConfirm: (List<FilterViewModel.CategoryItem>) -> Unit,
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    val selectedCodes = remember(initialSelectedCodes) {
        mutableStateListOf<String>().apply { addAll(initialSelectedCodes) }
    }
    val filtered = remember(query, options) {
        SearchUtils.filterAndSortCategories(options, query)
    }

    val okFocus = remember { FocusRequester() }
    val clearFocus = remember { FocusRequester() }
    val firstItemFocus = remember { FocusRequester() }
    val searchFocus = remember { FocusRequester() }
    val gridState = rememberLazyGridState()
    val listState = rememberLazyListState()

    LaunchedEffect(Unit) { runCatching { searchFocus.requestFocus() } }
    LaunchedEffect(query) {
        if (columns > 1) gridState.scrollToItem(0) else listState.scrollToItem(0)
    }

    TvDialogFrame(
        title = title,
        maxWidth = if (columns > 1) 860.dp else 720.dp,
        onDismiss = onDismiss
    ) {
        TvDirectInputBar(
            value = query,
            onValueChange = { query = it },
            placeholder = stringResource(R.string.searchpreference_search),
            focusRequester = searchFocus,
            onSubmit = {
                if (filtered.isNotEmpty()) runCatching { firstItemFocus.requestFocus() }
            },
            onMoveDown = {
                if (filtered.isNotEmpty()) runCatching { firstItemFocus.requestFocus() }
            }
        )
        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TvActionButton(
                label = stringResource(R.string.sleep_timer_clear),
                modifier = Modifier.focusRequester(clearFocus),
                onClick = { selectedCodes.clear() }
            )
            Spacer(modifier = Modifier.weight(1f))
            TvActionButton(label = stringResource(R.string.action_cancel), onClick = onDismiss)
            val okLabel = if (selectedCodes.isNotEmpty()) {
                "${stringResource(R.string.action_ok)} (${selectedCodes.size})"
            } else {
                stringResource(R.string.action_ok)
            }
            TvActionButton(
                label = okLabel,
                primary = true,
                modifier = Modifier.focusRequester(okFocus),
                onClick = {
                    val chosen = options
                        .filter { opt -> selectedCodes.any { it.equals(opt.code.trim(), ignoreCase = true) } }
                        .distinctBy { it.code.trim().uppercase(Locale.ROOT) }
                    onConfirm(chosen)
                }
            )
        }

        Spacer(modifier = Modifier.height(10.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
        Spacer(modifier = Modifier.height(8.dp))

        if (columns > 1) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(columns),
                state = gridState,
                modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                gridItemsIndexed(filtered, key = { idx, item -> "${item.code}_$idx" }) { index, item ->
                    val code = item.code.trim()
                    val isChecked = selectedCodes.any { it.equals(code, ignoreCase = true) }
                    TvFocusableSurface(
                        onClick = {
                            if (isChecked) {
                                selectedCodes.removeAll { it.equals(code, ignoreCase = true) }
                            } else {
                                selectedCodes.add(code)
                            }
                        },
                        selected = isChecked,
                        unfocusedColor = MaterialTheme.colorScheme.surfaceVariant,
                        selectedColor = MaterialTheme.colorScheme.surfaceVariant,
                        focusedColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(if (index == 0) Modifier.focusRequester(firstItemFocus) else Modifier)
                    ) { isFocused ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (item.emoji.isNotEmpty()) {
                                Text(item.emoji, style = MaterialTheme.typography.titleMedium)
                            }
                            Text(
                                text = item.label,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = if (isChecked || isFocused) FontWeight.Bold else FontWeight.SemiBold,
                                color = if (isChecked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (isChecked) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                itemsIndexed(filtered, key = { idx, item -> "${item.code}_$idx" }) { index, item ->
                    val code = item.code.trim()
                    val isChecked = selectedCodes.any { it.equals(code, ignoreCase = true) }
                    TvFocusableSurface(
                        onClick = {
                            if (isChecked) {
                                selectedCodes.removeAll { it.equals(code, ignoreCase = true) }
                            } else {
                                selectedCodes.add(code)
                            }
                        },
                        selected = isChecked,
                        unfocusedColor = MaterialTheme.colorScheme.surfaceVariant,
                        selectedColor = MaterialTheme.colorScheme.surfaceVariant,
                        focusedColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(if (index == 0) Modifier.focusRequester(firstItemFocus) else Modifier)
                            .focusProperties {
                                end = okFocus
                                start = clearFocus
                            }
                    ) { isFocused ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            if (item.emoji.isNotEmpty()) {
                                Text(item.emoji, style = MaterialTheme.typography.titleMedium)
                            }
                            Text(
                                text = item.label,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = if (isChecked || isFocused) FontWeight.Bold else FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Checkbox(
                                checked = isChecked,
                                onCheckedChange = null,
                                colors = CheckboxDefaults.colors(
                                    checkedColor = MaterialTheme.colorScheme.primary,
                                    uncheckedColor = MaterialTheme.colorScheme.onSurface,
                                    checkmarkColor = MaterialTheme.colorScheme.onPrimary
                                )
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun TvCategorySinglePickerDialog(
    title: String,
    options: List<FilterViewModel.CategoryItem>,
    columns: Int = 1,
    showCount: Boolean = true,
    sortByCountDesc: Boolean = false,
    onSelect: (FilterViewModel.CategoryItem) -> Unit,
    onClear: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    val baseOptions = remember(options, sortByCountDesc) {
        if (sortByCountDesc) {
            options.sortedWith(
                compareByDescending<FilterViewModel.CategoryItem> { it.count }
                    .thenBy { it.label.lowercase(Locale.ROOT) }
            )
        } else {
            options
        }
    }
    val filtered = remember(query, baseOptions) {
        SearchUtils.filterAndSortCategories(baseOptions, query)
    }

    val firstItemFocus = remember { FocusRequester() }
    val cancelFocus = remember { FocusRequester() }
    val searchFocus = remember { FocusRequester() }
    val gridState = rememberLazyGridState()
    val listState = rememberLazyListState()

    LaunchedEffect(Unit) { runCatching { searchFocus.requestFocus() } }
    LaunchedEffect(query) {
        if (columns > 1) gridState.scrollToItem(0) else listState.scrollToItem(0)
    }

    TvDialogFrame(
        title = title,
        maxWidth = if (columns > 1) 860.dp else 720.dp,
        onDismiss = onDismiss
    ) {
        TvDirectInputBar(
            value = query,
            onValueChange = { query = it },
            placeholder = stringResource(R.string.searchpreference_search),
            focusRequester = searchFocus,
            onSubmit = {
                if (filtered.isNotEmpty()) runCatching { firstItemFocus.requestFocus() }
            },
            onMoveDown = {
                if (filtered.isNotEmpty()) runCatching { firstItemFocus.requestFocus() }
            }
        )
        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (onClear != null) {
                TvActionButton(label = stringResource(R.string.sleep_timer_clear), onClick = onClear)
            } else {
                Spacer(modifier = Modifier.width(1.dp))
            }
            TvActionButton(
                label = stringResource(R.string.action_cancel),
                modifier = Modifier.focusRequester(cancelFocus),
                onClick = onDismiss
            )
        }

        Spacer(modifier = Modifier.height(10.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
        Spacer(modifier = Modifier.height(8.dp))

        if (columns > 1) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(columns),
                state = gridState,
                modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                gridItemsIndexed(filtered, key = { idx, item -> "${item.code}_$idx" }) { index, item ->
                    TvFocusableSurface(
                        onClick = { onSelect(item) },
                        unfocusedColor = MaterialTheme.colorScheme.surfaceVariant,
                        selectedColor = MaterialTheme.colorScheme.surfaceVariant,
                        focusedColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(if (index == 0) Modifier.focusRequester(firstItemFocus) else Modifier)
                    ) { isFocused ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (item.emoji.isNotEmpty()) {
                                Text(item.emoji, style = MaterialTheme.typography.titleMedium)
                            }
                            Text(
                                text = item.label,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = if (isFocused) FontWeight.Bold else FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (showCount && item.count > 0) {
                                Text(
                                    text = "${item.count}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                itemsIndexed(filtered, key = { idx, item -> "${item.code}_$idx" }) { index, item ->
                    TvFocusableSurface(
                        onClick = { onSelect(item) },
                        unfocusedColor = MaterialTheme.colorScheme.surfaceVariant,
                        selectedColor = MaterialTheme.colorScheme.surfaceVariant,
                        focusedColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(if (index == 0) Modifier.focusRequester(firstItemFocus) else Modifier)
                            .focusProperties { end = cancelFocus }
                    ) { isFocused ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            if (item.emoji.isNotEmpty()) {
                                Text(item.emoji, style = MaterialTheme.typography.titleMedium)
                            }
                            Text(
                                text = item.label,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = if (isFocused) FontWeight.Bold else FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (showCount && item.count > 0) {
                                Text(
                                    text = "${item.count}",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
