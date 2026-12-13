package com.ounben.amaradio.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuOpen
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ShortNavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.WideNavigationRailDefaults
import androidx.compose.material3.WideNavigationRailItemDefaults
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.layout.AnimatedPane
import androidx.compose.material3.adaptive.layout.PaneAdaptedValue
import androidx.compose.material3.adaptive.layout.PaneExpansionAnchor
import androidx.compose.material3.adaptive.layout.PaneExpansionStateKey
import androidx.compose.material3.adaptive.layout.PaneScaffoldDirective
import androidx.compose.material3.adaptive.layout.SupportingPaneScaffold
import androidx.compose.material3.adaptive.layout.ThreePaneScaffoldValue
import androidx.compose.material3.adaptive.layout.rememberPaneExpansionState
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteItem
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewScreenSizes
import androidx.compose.ui.unit.dp
import androidx.paging.PagingData
import androidx.paging.compose.collectAsLazyPagingItems
import com.ounben.amaradio.R
import com.ounben.amaradio.history.TrackHistoryEntry
import com.ounben.amaradio.players.PlayState
import com.ounben.amaradio.station.DataRadioStation
import com.ounben.amaradio.station.live.StreamLiveInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import java.util.Date

private val PreviewStations: List<DataRadioStation> = listOf(
    DataRadioStation(
        StationUuid = "preview-srf3",
        Name = "SRF 3",
        StreamUrl = "https://stream.srg-ssr.ch/m/drs3/mp3_128",
        Country = "Switzerland",
        CountryCode = "CH",
        Codec = "MP3",
        Bitrate = 128,
        TagsAll = "pop, rock, news",
    ),
    DataRadioStation(
        StationUuid = "preview-fip",
        Name = "FIP Radio",
        StreamUrl = "https://icecast.radiofrance.fr/fip-hifi.aac",
        Country = "France",
        CountryCode = "FR",
        Codec = "AAC",
        Bitrate = 192,
        TagsAll = "eclectic, jazz, electro",
    ),
    DataRadioStation(
        StationUuid = "preview-dlf",
        Name = "Deutschlandfunk Nova",
        StreamUrl = "https://st03.sslstream.dlf.de/dlf/03/128/mp3/stream.mp3",
        Country = "Germany",
        CountryCode = "DE",
        Codec = "MP3",
        Bitrate = 128,
        TagsAll = "indie, culture, talk",
    ),
    DataRadioStation(
        StationUuid = "preview-soma",
        Name = "SomaFM Groove Salad",
        StreamUrl = "https://ice2.somafm.com/groovesalad-256-mp3",
        Country = "United States",
        CountryCode = "US",
        Codec = "MP3",
        Bitrate = 256,
        TagsAll = "ambient, downtempo, chill",
    ),
    DataRadioStation(
        StationUuid = "preview-bbc6",
        Name = "BBC Radio 6 Music",
        StreamUrl = "https://stream.live.vc.bbcmedia.co.uk/bbc_6music",
        Country = "United Kingdom",
        CountryCode = "GB",
        Codec = "AAC",
        Bitrate = 128,
        TagsAll = "alternative, indie, rock",
    ),
)

private val PreviewTracks: List<TrackHistoryEntry> = listOf(
    TrackHistoryEntry().apply {
        uid = 1
        stationUuid = "preview-fip"
        stationName = "FIP Radio"
        artist = "Khruangbin"
        track = "Time (You and I)"
        title = "Khruangbin - Time (You and I)"
        startTime = Date(System.currentTimeMillis() - 180_000L)
    },
    TrackHistoryEntry().apply {
        uid = 2
        stationUuid = "preview-fip"
        stationName = "FIP Radio"
        artist = "Air"
        track = "La Femme d'Argent"
        title = "Air - La Femme d'Argent"
        startTime = Date(System.currentTimeMillis() - 540_000L)
    },
    TrackHistoryEntry().apply {
        uid = 3
        stationUuid = "preview-fip"
        stationName = "FIP Radio"
        artist = "Bonobo"
        track = "Kerala"
        title = "Bonobo - Kerala"
        startTime = Date(System.currentTimeMillis() - 900_000L)
    },
)

private fun previewPlayerUiState(): PlayerViewModel.PlayerUiState = PlayerViewModel.PlayerUiState(
    currentStation = PreviewStations[1],
    playState = PlayState.Playing,
    liveInfo = StreamLiveInfo(
        artist = "Khruangbin",
        track = "Time (You and I)",
        title = "Khruangbin - Time (You and I)",
    ),
    isFavorite = true,
)

@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
private fun MainScreenAdaptivePreviewHarness(
    foldableOverride: FoldablePostureState? = null,
    darkTheme: Boolean = true,
) {
    AMARadioTheme(darkTheme = darkTheme) {
        val samplePlayerState = remember { previewPlayerUiState() }
        val bandwidthFlow = remember { MutableStateFlow("192 kbps") }
        val tracks = remember { flowOf(PagingData.from(PreviewTracks)) }.collectAsLazyPagingItems()
        val navItems = remember {
            listOf(Screen.Stations, Screen.Favourites, Screen.History, Screen.Settings)
        }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
        ) {
            val baseAdaptiveInfo = rememberAmaradioAdaptiveInfo(
                availableWidth = maxWidth,
                availableHeight = maxHeight,
            )
            val adaptiveInfo = if (foldableOverride != null) {
                baseAdaptiveInfo.copy(foldablePosture = foldableOverride)
            } else {
                baseAdaptiveInfo
            }

            val navigationSuiteType = adaptiveInfo.resolveNavigationSuiteType(
                isSearching = false,
                isExpandedDrawerCollapsed = false,
            )
            val isSideNavigation =
                navigationSuiteType == NavigationSuiteType.WideNavigationRailCollapsed ||
                    navigationSuiteType == NavigationSuiteType.WideNavigationRailExpanded
            val showNavLabels = navigationSuiteType == NavigationSuiteType.WideNavigationRailExpanded
            val isVerticalHingeSplit = adaptiveInfo.isVerticalHingeSplit
            val showSidePlayer = isVerticalHingeSplit || adaptiveInfo.useSidePlayerLayout

            val navigationSuiteColors = NavigationSuiteDefaults.colors(
                shortNavigationBarContainerColor = MaterialTheme.colorScheme.surface,
                shortNavigationBarContentColor = MaterialTheme.colorScheme.onSurface,
                wideNavigationRailColors = WideNavigationRailDefaults.colors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ),
                navigationBarContainerColor = MaterialTheme.colorScheme.surface,
                navigationBarContentColor = MaterialTheme.colorScheme.onSurface,
                navigationRailContainerColor = MaterialTheme.colorScheme.surface,
                navigationRailContentColor = MaterialTheme.colorScheme.onSurface,
                navigationDrawerContainerColor = MaterialTheme.colorScheme.surface,
                navigationDrawerContentColor = MaterialTheme.colorScheme.onSurface,
            )
            val navItemColors = if (isSideNavigation) {
                WideNavigationRailItemDefaults.colors(
                    selectedIconColor = AmaradioAmber,
                    selectedTextColorTopIconPosition = AmaradioAmber,
                    selectedTextColorStartIconPosition = AmaradioAmber,
                    selectedIndicatorColor = if (showNavLabels) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        Color.Transparent
                    },
                    unselectedIconColor = MaterialTheme.colorScheme.onSurface,
                    unselectedTextColor = MaterialTheme.colorScheme.onSurface,
                )
            } else {
                ShortNavigationBarItemDefaults.colors(
                    selectedIconColor = AmaradioAmber,
                    selectedTextColorTopIconPosition = AmaradioAmber,
                    selectedTextColorStartIconPosition = AmaradioAmber,
                    selectedIndicatorColor = Color.Transparent,
                    unselectedIconColor = MaterialTheme.colorScheme.onSurface,
                    unselectedTextColor = MaterialTheme.colorScheme.onSurface,
                )
            }

            CompositionLocalProvider(LocalAmaradioAdaptiveInfo provides adaptiveInfo) {
                Scaffold(
                    contentWindowInsets = WindowInsets(0, 0, 0, 0),
                    topBar = {
                        MainTopBar(
                            isSearching = false,
                            searchQuery = "",
                            isLoading = false,
                            onSearchQueryChange = {},
                            onSearchToggle = {},
                            onFilterClick = {},
                            onSleepTimerClick = {},
                            onDeleteClick = {},
                            onViewToggleClick = {},
                            isGridView = false,
                            isDeleteVisible = false,
                            deleteTitleRes = R.string.action_delete,
                            currentStation = samplePlayerState.currentStation,
                        )
                    },
                ) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        NavigationSuiteScaffold(
                            navigationSuiteType = navigationSuiteType,
                            navigationSuiteColors = navigationSuiteColors,
                            containerColor = MaterialTheme.colorScheme.background,
                            contentColor = MaterialTheme.colorScheme.onBackground,
                            navigationItemVerticalArrangement = if (adaptiveInfo.supportsExpandedNavDrawer) {
                                Arrangement.Top
                            } else {
                                Arrangement.Center
                            },
                            primaryActionContent = {
                                if (adaptiveInfo.supportsExpandedNavDrawer) {
                                    IconButton(
                                        onClick = {},
                                        modifier = Modifier
                                            .padding(start = 12.dp, top = 4.dp, bottom = 4.dp)
                                            .size(48.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.MenuOpen,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurface,
                                        )
                                    }
                                }
                            },
                            navigationItems = {
                                navItems.forEachIndexed { idx, screen ->
                                    val titleText = stringResource(screen.titleRes)
                                    NavigationSuiteItem(
                                        navigationSuiteType = navigationSuiteType,
                                        selected = idx == 0,
                                        onClick = {},
                                        icon = {
                                            Icon(
                                                imageVector = screen.icon,
                                                contentDescription = if (showNavLabels) null else titleText,
                                            )
                                        },
                                        label = if (showNavLabels) {
                                            {
                                                Text(
                                                    text = titleText,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        } else {
                                            null
                                        },
                                        colors = navItemColors,
                                    )
                                }
                            },
                        ) {
                            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                                val isWidePane = maxWidth >= 760.dp
                                val anchors = remember(isWidePane) {
                                    if (isWidePane) {
                                        listOf(
                                            PaneExpansionAnchor.Proportion(0.50f),
                                            PaneExpansionAnchor.Offset.fromEnd(360.dp),
                                            PaneExpansionAnchor.Offset.fromEnd(280.dp),
                                        )
                                    } else {
                                        listOf(
                                            PaneExpansionAnchor.Proportion(0.50f),
                                            PaneExpansionAnchor.Offset.fromEnd(280.dp),
                                        )
                                    }
                                }
                                val userExpansionState = rememberPaneExpansionState(
                                    key = PaneExpansionStateKey.Default,
                                    anchors = anchors,
                                    initialAnchoredIndex = 1,
                                )
                                val hingeExpansionState = rememberPaneExpansionState()
                                val directive = PaneScaffoldDirective(
                                    maxHorizontalPartitions = if (showSidePlayer) 2 else 1,
                                    horizontalPartitionSpacerSize = when {
                                        isVerticalHingeSplit -> 24.dp
                                        showSidePlayer -> 12.dp
                                        else -> 0.dp
                                    },
                                    maxVerticalPartitions = 1,
                                    verticalPartitionSpacerSize = 0.dp,
                                    defaultPanePreferredWidth = 360.dp,
                                    defaultPanePreferredHeight = 360.dp,
                                    excludedBounds = if (isVerticalHingeSplit) {
                                        adaptiveInfo.foldablePosture.verticalHingeBounds
                                    } else {
                                        emptyList()
                                    },
                                    shouldAutoFocusCurrentDestination = false,
                                )
                                val scaffoldValue = ThreePaneScaffoldValue(
                                    primary = PaneAdaptedValue.Expanded,
                                    secondary = if (showSidePlayer) PaneAdaptedValue.Expanded else PaneAdaptedValue.Hidden,
                                    tertiary = PaneAdaptedValue.Hidden,
                                )

                                Row(modifier = Modifier.fillMaxSize()) {
                                    if (isSideNavigation) {
                                        VerticalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outline)
                                    }
                                    SupportingPaneScaffold(
                                        directive = directive,
                                        value = scaffoldValue,
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight(),
                                        paneExpansionState = if (isVerticalHingeSplit) hingeExpansionState else userExpansionState,
                                        paneExpansionDragHandle = if (showSidePlayer && !isVerticalHingeSplit) {
                                            {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxHeight()
                                                        .width(12.dp),
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    VerticalDivider(
                                                        thickness = 1.dp,
                                                        color = MaterialTheme.colorScheme.outline,
                                                    )
                                                    Box(
                                                        modifier = Modifier
                                                            .width(4.dp)
                                                            .height(36.dp)
                                                            .background(
                                                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                                                                shape = RoundedCornerShape(2.dp),
                                                            )
                                                    )
                                                }
                                            }
                                        } else {
                                            null
                                        },
                                        mainPane = {
                                            Column(modifier = Modifier.fillMaxSize()) {
                                                LazyColumn(
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .fillMaxWidth(),
                                                    contentPadding = PaddingValues(vertical = 4.dp),
                                                ) {
                                                    items(PreviewStations, key = { it.StationUuid }) { station ->
                                                        StationListItem(
                                                            station = station,
                                                            isFavorite = station.StationUuid == "preview-fip" || station.StationUuid == "preview-srf3",
                                                            isPlaying = station.StationUuid == "preview-fip",
                                                            onClick = {},
                                                            onLongClick = {},
                                                            onFavoriteClick = {},
                                                        )
                                                        HorizontalDivider(
                                                            thickness = 0.5.dp,
                                                            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
                                                        )
                                                    }
                                                }
                                                if (!showSidePlayer) {
                                                    MiniPlayerContent(
                                                        uiState = samplePlayerState,
                                                        bandwidthFlow = bandwidthFlow,
                                                        onToggleBottomSheet = {},
                                                        onTogglePlayPause = {},
                                                    )
                                                }
                                            }
                                        },
                                        supportingPane = {
                                            AnimatedPane(modifier = Modifier.fillMaxSize()) {
                                                SidePanelPlayerContent(
                                                    uiState = samplePlayerState,
                                                    bandwidthFlow = bandwidthFlow,
                                                    tracks = tracks,
                                                    onPrevious = {},
                                                    onPlayPause = {},
                                                    onNext = {},
                                                    onToggleFavorite = {},
                                                    onCollapse = if (isVerticalHingeSplit) null else ({}),
                                                    onOpenFullscreenCover = {},
                                                    modifier = Modifier.fillMaxSize(),
                                                )
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@PreviewScreenSizes
@Composable
fun MainScreenSizeClassesPreview() {
    MainScreenAdaptivePreviewHarness()
}

@Preview(
    name = "Foldable Book Posture (Vertical Hinge)",
    device = "spec:width=841dp,height=673dp,dpi=320",
    showBackground = true,
)
@Composable
fun MainScreenBookPosturePreview() {
    val density = LocalDensity.current
    val hingeLeftPx = with(density) { 414.dp.toPx() }
    val hingeRightPx = with(density) { 427.dp.toPx() }
    val hingeBottomPx = with(density) { 673.dp.toPx() }
    MainScreenAdaptivePreviewHarness(
        foldableOverride = FoldablePostureState(
            isBook = true,
            verticalHingeBounds = listOf(Rect(hingeLeftPx, 0f, hingeRightPx, hingeBottomPx)),
            isVerticalHingeOccluding = false,
        )
    )
}

@Preview(
    name = "Desktop Freeform (1280x800)",
    device = "spec:width=1280dp,height=800dp,dpi=240",
    showBackground = true,
)
@Preview(
    name = "Desktop Freeform Compact (1000x680)",
    device = "spec:width=1000dp,height=680dp,dpi=240",
    showBackground = true,
)
@Composable
fun MainScreenDesktopPreview() {
    MainScreenAdaptivePreviewHarness()
}

@Preview(
    name = "SidePanelPlayer - Tablet / Desktop",
    widthDp = 380,
    heightDp = 760,
    showBackground = true,
)
@Preview(
    name = "SidePanelPlayer - Short Split / Car Head-Unit",
    widthDp = 360,
    heightDp = 380,
    showBackground = true,
)
@Composable
fun SidePanelPlayerPreview() {
    AMARadioTheme(darkTheme = true) {
        val samplePlayerState = remember { previewPlayerUiState() }
        val bandwidthFlow = remember { MutableStateFlow("192 kbps") }
        val tracks = remember { flowOf(PagingData.from(PreviewTracks)) }.collectAsLazyPagingItems()
        SidePanelPlayerContent(
            uiState = samplePlayerState,
            bandwidthFlow = bandwidthFlow,
            tracks = tracks,
            onPrevious = {},
            onPlayPause = {},
            onNext = {},
            onToggleFavorite = {},
            onCollapse = {},
            onOpenFullscreenCover = {},
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Preview(
    name = "Tabletop Foldable (Flexible Crease)",
    widthDp = 841,
    heightDp = 673,
    showBackground = true,
)
@Preview(
    name = "Tabletop Foldable (Occluding Hinge)",
    widthDp = 760,
    heightDp = 640,
    showBackground = true,
)
@Composable
fun TabletopPlayerPreview() {
    AMARadioTheme(darkTheme = true) {
        val density = LocalDensity.current
        val samplePlayerState = remember { previewPlayerUiState() }
        val bandwidthFlow = remember { MutableStateFlow("192 kbps") }
        val tracks = remember { flowOf(PagingData.from(PreviewTracks)) }.collectAsLazyPagingItems()
        val hingeTopPx = with(density) { 320.dp.toPx() }
        val hingeBottomPx = with(density) { 340.dp.toPx() }
        val hingeWidthPx = with(density) { 841.dp.toPx() }

        TabletopPlayerContent(
            foldablePosture = FoldablePostureState(
                isTabletop = true,
                horizontalHingeBounds = Rect(0f, hingeTopPx, hingeWidthPx, hingeBottomPx),
                isHorizontalHingeOccluding = false,
            ),
            playerUiState = samplePlayerState,
            bandwidthFlow = bandwidthFlow,
            favoriteStations = PreviewStations,
            historyStations = PreviewStations.reversed(),
            tracks = tracks,
            onPrevious = {},
            onPlayPause = {},
            onNext = {},
            onToggleCurrentFavorite = {},
            onStationClick = {},
            onFavoriteClick = {},
            isFavorite = { uuid -> uuid == "preview-fip" || uuid == "preview-srf3" },
            onShuffle = {},
            onExitTabletop = {},
            modifier = Modifier.fillMaxSize(),
        )
    }
}
