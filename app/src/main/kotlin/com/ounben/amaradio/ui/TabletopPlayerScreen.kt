package com.ounben.amaradio.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloseFullscreen
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import com.ounben.amaradio.R
import com.ounben.amaradio.history.TrackHistoryEntry
import com.ounben.amaradio.history.TrackHistoryViewModel
import com.ounben.amaradio.players.PlayState
import com.ounben.amaradio.recorder.RecordButtonWithTimer
import com.ounben.amaradio.recorder.RecordingStatusBar
import com.ounben.amaradio.station.DataRadioStation
import com.ounben.amaradio.utils.EmojiUtils
import kotlinx.coroutines.flow.StateFlow

/**
 * Dedicated Tabletop-posture player experience for foldables with a horizontal HALF_OPENED hinge
 * (Tier 1 Foldables_Postures):
 * - Upper display half (above the hinge): large distance-readable cover art / station logo,
 *   station name, current track title & artist, live status & bandwidth.
 * - Hinge zone ([FoldablePostureState.horizontalHingeBounds], respecting occlusionType):
 *   completely free of text, artwork, and interactive controls.
 * - Lower display half (below the hinge): large playback controls (Prev / Play-Pause / Next /
 *   Favorite / Record / Shuffle / Browse toggle) and quick-access Favorites, Track History,
 *   and Station History lists.
 */
@Composable
fun TabletopPlayerScreen(
    foldablePosture: FoldablePostureState,
    playerViewModel: PlayerViewModel,
    trackHistoryViewModel: TrackHistoryViewModel,
    starredViewModel: LocalStationsViewModel,
    historyViewModel: LocalStationsViewModel,
    onStationClick: (DataRadioStation) -> Unit,
    onFavoriteClick: (DataRadioStation) -> Unit,
    isFavorite: (String) -> Boolean,
    onShuffle: () -> Unit,
    onExitTabletop: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val playerUiState by playerViewModel.uiState.collectAsStateWithLifecycle()
    val starredUiState by starredViewModel.uiState.collectAsStateWithLifecycle()
    val historyUiState by historyViewModel.uiState.collectAsStateWithLifecycle()
    val tracks = trackHistoryViewModel.allHistoryPaged.collectAsLazyPagingItems()

    TabletopPlayerContent(
        foldablePosture = foldablePosture,
        playerUiState = playerUiState,
        bandwidthFlow = playerViewModel.bandwidth,
        favoriteStations = starredUiState.filteredStations,
        historyStations = historyUiState.filteredStations,
        tracks = tracks,
        onPrevious = { playerViewModel.skipToPrevious() },
        onPlayPause = { playerViewModel.togglePlayPause() },
        onNext = { playerViewModel.skipToNext() },
        onToggleCurrentFavorite = { playerViewModel.toggleFavorite() },
        onStationClick = onStationClick,
        onFavoriteClick = onFavoriteClick,
        isFavorite = isFavorite,
        onShuffle = onShuffle,
        onExitTabletop = onExitTabletop,
        modifier = modifier,
    )
}

@Composable
internal fun TabletopPlayerContent(
    foldablePosture: FoldablePostureState,
    playerUiState: PlayerViewModel.PlayerUiState,
    bandwidthFlow: StateFlow<String>,
    favoriteStations: List<DataRadioStation>,
    historyStations: List<DataRadioStation>,
    tracks: LazyPagingItems<TrackHistoryEntry>,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onToggleCurrentFavorite: () -> Unit,
    onStationClick: (DataRadioStation) -> Unit,
    onFavoriteClick: (DataRadioStation) -> Unit,
    isFavorite: (String) -> Boolean,
    onShuffle: () -> Unit,
    onExitTabletop: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current

    var containerTopInWindowPx by remember { mutableFloatStateOf(0f) }
    var containerHeightPx by remember { mutableFloatStateOf(0f) }

    var selectedQuickTab by rememberSaveable { mutableIntStateOf(0) }
    var showRemoveFavoriteDialog by rememberSaveable { mutableStateOf(false) }
    var trackInfoWithOptions by rememberSaveable { mutableStateOf<String?>(null) }
    var stationWithOptions by remember { mutableStateOf<DataRadioStation?>(null) }

    val station = playerUiState.currentStation
    val liveInfo = playerUiState.liveInfo
    val isPlaying = playerUiState.playState == PlayState.Playing ||
        playerUiState.playState == PlayState.PrePlaying

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .onGloballyPositioned { coords ->
                val winBounds = coords.boundsInWindow()
                containerTopInWindowPx = winBounds.top
                containerHeightPx = winBounds.height
            }
    ) {
        val totalHeightPx = if (containerHeightPx > 0f) {
            containerHeightPx
        } else {
            with(density) { maxHeight.toPx() }
        }
        val minCreaseGapPx = with(density) { 16.dp.toPx() }
        val occludingMarginPx = with(density) { 4.dp.toPx() }

        val hingeBounds = foldablePosture.horizontalHingeBounds
        val splitMetrics = remember(
            hingeBounds,
            foldablePosture.isHorizontalHingeOccluding,
            containerTopInWindowPx,
            totalHeightPx,
            minCreaseGapPx,
            occludingMarginPx,
        ) {
            if (hingeBounds != null && totalHeightPx > 0f) {
                val rawTop = (hingeBounds.top - containerTopInWindowPx).coerceIn(0f, totalHeightPx)
                val rawBottom = (hingeBounds.bottom - containerTopInWindowPx).coerceIn(rawTop, totalHeightPx)
                val physicalHingeHeight = (rawBottom - rawTop).coerceAtLeast(0f)

                if (rawTop > 0f && rawBottom < totalHeightPx) {
                    if (physicalHingeHeight > 0f || foldablePosture.isHorizontalHingeOccluding) {
                        val safeTop = (rawTop - occludingMarginPx).coerceAtLeast(0f)
                        val safeBottom = (rawBottom + occludingMarginPx).coerceAtMost(totalHeightPx)
                        val gap = (safeBottom - safeTop).coerceAtLeast(minCreaseGapPx)
                        safeTop to gap
                    } else {
                        // Zero-height flexible OLED fold: keep a safe crease buffer centered on fold line
                        val halfCrease = minCreaseGapPx / 2f
                        val safeTop = (rawTop - halfCrease).coerceAtLeast(0f)
                        safeTop to minCreaseGapPx
                    }
                } else {
                    ((totalHeightPx - minCreaseGapPx) / 2f).coerceAtLeast(0f) to minCreaseGapPx
                }
            } else {
                ((totalHeightPx - minCreaseGapPx) / 2f).coerceAtLeast(0f) to minCreaseGapPx
            }
        }

        val topHalfHeightDp = with(density) { splitMetrics.first.toDp() }
        val hingeGapHeightDp = with(density) { splitMetrics.second.toDp() }

        Column(modifier = Modifier.fillMaxSize()) {
            // 1. UPPER DISPLAY HALF (above the hinge — tilted display, distance-readable)
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(topHalfHeightDp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                tonalElevation = 0.dp,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                ) {
                    RecordingStatusBar()
                    TabletopUpperDisplay(
                        station = station,
                        liveInfo = liveInfo,
                        playState = playerUiState.playState,
                        errorMessageResId = playerUiState.errorMessageResId,
                        warningMessageResId = playerUiState.warningMessageResId,
                        bandwidthFlow = bandwidthFlow,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    )
                }
            }

            // 2. HINGE SEPARATION ZONE (strictly empty of text & interactive controls)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(hingeGapHeightDp)
                    .background(
                        if (foldablePosture.isHorizontalHingeOccluding) {
                            Color.Black
                        } else {
                            MaterialTheme.colorScheme.background
                        }
                    )
                    .clearAndSetSemantics { },
                contentAlignment = Alignment.Center,
            ) {
                if (!foldablePosture.isHorizontalHingeOccluding) {
                    HorizontalDivider(
                        thickness = 1.dp,
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)
                    )
                }
            }

            // 3. LOWER DISPLAY HALF (below the hinge — flat playback controls & quick lists)
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                color = MaterialTheme.colorScheme.background,
                tonalElevation = 0.dp,
            ) {
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxSize()
                        .navigationBarsPadding()
                ) {
                    val showQuickLists = maxHeight >= 180.dp
                    val controlsHorizontalPadding = adaptiveHorizontalContentPadding(
                        availableWidth = maxWidth,
                        maxContentWidth = MAX_READABLE_CONTENT_WIDTH,
                        baseHorizontalPadding = 12.dp,
                    )

                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = if (showQuickLists) Arrangement.Top else Arrangement.Center,
                    ) {
                        TabletopControlDeck(
                            station = station,
                            isPlaying = isPlaying,
                            isFavorite = playerUiState.isFavorite,
                            onPrevious = onPrevious,
                            onPlayPause = onPlayPause,
                            onNext = onNext,
                            onToggleFavorite = {
                                if (playerUiState.isFavorite) {
                                    showRemoveFavoriteDialog = true
                                } else {
                                    onToggleCurrentFavorite()
                                }
                            },
                            onShuffle = onShuffle,
                            onExitTabletop = onExitTabletop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = controlsHorizontalPadding, vertical = 6.dp),
                        )

                        if (showQuickLists) {
                            HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outline)

                            val safeTabIndex = selectedQuickTab.coerceIn(0, 2)
                            SecondaryTabRow(
                                selectedTabIndex = safeTabIndex,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp),
                                containerColor = MaterialTheme.colorScheme.secondary,
                                contentColor = MaterialTheme.colorScheme.onSecondary,
                                indicator = {
                                    TabRowDefaults.SecondaryIndicator(
                                        Modifier.tabIndicatorOffset(safeTabIndex),
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                },
                                divider = {
                                    HorizontalDivider(
                                        thickness = 1.dp,
                                        color = MaterialTheme.colorScheme.outline
                                    )
                                },
                            ) {
                                Tab(
                                    selected = safeTabIndex == 0,
                                    onClick = { selectedQuickTab = 0 },
                                    text = {
                                        Text(
                                            text = stringResource(R.string.nav_item_starred),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            style = MaterialTheme.typography.labelLarge,
                                        )
                                    },
                                )
                                Tab(
                                    selected = safeTabIndex == 1,
                                    onClick = { selectedQuickTab = 1 },
                                    text = {
                                        Text(
                                            text = stringResource(R.string.tab_player_history),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            style = MaterialTheme.typography.labelLarge,
                                        )
                                    },
                                )
                                Tab(
                                    selected = safeTabIndex == 2,
                                    onClick = { selectedQuickTab = 2 },
                                    text = {
                                        Text(
                                            text = stringResource(R.string.nav_item_history),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            style = MaterialTheme.typography.labelLarge,
                                        )
                                    },
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                            ) {
                                when (safeTabIndex) {
                                    0 -> TabletopQuickStationList(
                                        stations = favoriteStations,
                                        currentStationUuid = station?.StationUuid,
                                        isPlaying = isPlaying,
                                        emptyText = stringResource(R.string.searchpreference_no_results),
                                        onStationClick = onStationClick,
                                        onFavoriteClick = onFavoriteClick,
                                        onStationLongClick = { stationWithOptions = it },
                                        isFavorite = isFavorite,
                                    )
                                    1 -> TrackList(
                                        tracks = tracks,
                                        onTrackClick = { trackInfoWithOptions = formatTrackInfo(it) },
                                        onTrackLongClick = { trackInfoWithOptions = formatTrackInfo(it) },
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                    else -> TabletopQuickStationList(
                                        stations = historyStations,
                                        currentStationUuid = station?.StationUuid,
                                        isPlaying = isPlaying,
                                        emptyText = stringResource(R.string.searchpreference_no_results),
                                        onStationClick = onStationClick,
                                        onFavoriteClick = onFavoriteClick,
                                        onStationLongClick = { stationWithOptions = it },
                                        isFavorite = isFavorite,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showRemoveFavoriteDialog) {
        AlertDialog(
            onDismissRequest = { showRemoveFavoriteDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            tonalElevation = 0.dp,
            title = {
                Text(
                    text = stringResource(R.string.detail_unstar),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            },
            text = {
                Text(
                    text = "${stringResource(R.string.detail_unstar)}: ${station?.Name ?: ""}?",
                    color = MaterialTheme.colorScheme.onSurface,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onToggleCurrentFavorite()
                        showRemoveFavoriteDialog = false
                    }
                ) {
                    Text(
                        text = stringResource(R.string.action_ok),
                        fontWeight = FontWeight.Bold,
                        color = AmaradioAmber,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showRemoveFavoriteDialog = false }) {
                    Text(
                        text = stringResource(R.string.action_cancel),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
        )
    }

    trackInfoWithOptions?.let { info ->
        TrackOptionsDialog(
            trackInfo = info,
            onDismiss = { trackInfoWithOptions = null },
        )
    }

    stationWithOptions?.let { selectedStation ->
        StationOptionsDialog(
            station = selectedStation,
            isFavorite = isFavorite(selectedStation.StationUuid),
            onFavoriteClick = { onFavoriteClick(selectedStation) },
            onDismiss = { stationWithOptions = null },
        )
    }
}

@Composable
private fun TabletopUpperDisplay(
    station: DataRadioStation?,
    liveInfo: com.ounben.amaradio.station.live.StreamLiveInfo,
    playState: PlayState,
    errorMessageResId: Int?,
    warningMessageResId: Int?,
    bandwidthFlow: StateFlow<String>,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val isPlaying = playState == PlayState.Playing || playState == PlayState.PrePlaying
    val songTitle = if (liveInfo.track.isNotEmpty()) liveInfo.track else liveInfo.title
    val artistName = if (liveInfo.track.isNotEmpty()) liveInfo.artist else ""
    val activeArtUrl = if (isPlaying) liveInfo.artUrl.ifBlank { null } else null

    BoxWithConstraints(
        modifier = modifier.padding(horizontal = 20.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (station == null) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.Radio,
                    contentDescription = null,
                    tint = AmaradioAmber,
                    modifier = Modifier.size(64.dp),
                )
                Text(
                    text = stringResource(R.string.schedule_recording_no_station_selected),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                )
            }
            return@BoxWithConstraints
        }

        val isCompactUpper = maxHeight < 170.dp || maxWidth < 460.dp
        val artworkSize = (maxHeight - 16.dp)
            .coerceIn(76.dp, if (isCompactUpper) 128.dp else 210.dp)
            .coerceAtMost(maxWidth * 0.38f)

        val flagEmoji = remember(station.CountryCode) {
            EmojiUtils.getFlagEmoji(station.CountryCode) ?: ""
        }
        val shortDetails = remember(station) { station.getShortDetails(context) }

        Row(
            modifier = Modifier
                .widthIn(max = MAX_READABLE_CONTENT_WIDTH)
                .fillMaxWidth()
                .fillMaxHeight(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (isCompactUpper) 16.dp else 24.dp),
        ) {
            Surface(
                modifier = Modifier.size(artworkSize),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(
                    width = 1.5.dp,
                    color = if (isPlaying) AmaradioAmber.copy(alpha = 0.7f) else MaterialTheme.colorScheme.outline
                ),
                tonalElevation = 0.dp,
            ) {
                TrackOrStationArtwork(
                    artUrl = activeArtUrl,
                    stationName = station.Name,
                    stationUuid = station.StationUuid,
                    stationIconUrl = station.IconUrl,
                    cornerRadius = 16.dp,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(if (isCompactUpper) 4.dp else 8.dp),
            ) {
                Text(
                    text = station.Name,
                    style = if (isCompactUpper) {
                        MaterialTheme.typography.headlineSmall
                    } else {
                        MaterialTheme.typography.headlineMedium
                    },
                    fontWeight = FontWeight.Bold,
                    color = AmaradioAmber,
                    maxLines = if (isCompactUpper) 1 else 2,
                    overflow = TextOverflow.Ellipsis,
                )

                if (songTitle.isNotBlank()) {
                    Text(
                        text = songTitle,
                        style = if (isCompactUpper) {
                            MaterialTheme.typography.titleMedium
                        } else {
                            MaterialTheme.typography.headlineSmall
                        },
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (artistName.isNotBlank()) {
                    Text(
                        text = artistName,
                        style = if (isCompactUpper) {
                            MaterialTheme.typography.bodyLarge
                        } else {
                            MaterialTheme.typography.titleLarge
                        },
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                // Live status & bandwidth + stream codec/bitrate metadata
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (playState == PlayState.Playing ||
                        playState == PlayState.PrePlaying ||
                        playState == PlayState.Error
                    ) {
                        PlayerStatusRow(
                            playState = playState,
                            bandwidthFlow = bandwidthFlow,
                            errorMessageResId = errorMessageResId,
                            warningMessageResId = warningMessageResId,
                            maxLines = 1,
                        )
                    } else if (playState == PlayState.Paused) {
                        Text(
                            text = stringResource(R.string.notify_paused),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    if (shortDetails.isNotBlank()) {
                        Text(
                            text = if (flagEmoji.isNotEmpty()) "$flagEmoji $shortDetails" else shortDetails,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TabletopControlDeck(
    station: DataRadioStation?,
    isPlaying: Boolean,
    isFavorite: Boolean,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onToggleFavorite: () -> Unit,
    onShuffle: () -> Unit,
    onExitTabletop: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val prevDesc = stringResource(R.string.description_btn_skip_to_previous)
    val playPauseDesc = stringResource(if (isPlaying) R.string.detail_pause else R.string.detail_play)
    val nextDesc = stringResource(R.string.description_btn_skip_to_next)
    val favDesc = stringResource(
        if (isFavorite) R.string.accessibility_favorite_selected else R.string.accessibility_favorite_not_selected
    )
    val shuffleDesc = stringResource(R.string.action_shuffle_play)
    val exitDesc = stringResource(R.string.accessibility_minimize_player)

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AmaradioTooltip(text = "$prevDesc (Ctrl+←)", above = true) {
            IconButton(
                onClick = onPrevious,
                modifier = Modifier
                    .size(52.dp)
                    .amaradioFocusHover(shape = CircleShape)
                    .clearAndSetSemantics { contentDescription = prevDesc },
            ) {
                Icon(
                    imageVector = Icons.Default.SkipPrevious,
                    contentDescription = null,
                    modifier = Modifier.size(34.dp),
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
        }

        AmaradioTooltip(text = "$playPauseDesc (Space)", above = true) {
            IconButton(
                onClick = onPlayPause,
                modifier = Modifier
                    .size(68.dp)
                    .amaradioFocusHover(shape = CircleShape)
                    .clearAndSetSemantics { contentDescription = playPauseDesc },
            ) {
                Icon(
                    imageVector = if (isPlaying) Icons.Default.PauseCircle else Icons.Default.PlayCircle,
                    contentDescription = null,
                    modifier = Modifier.size(60.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }

        AmaradioTooltip(text = "$nextDesc (Ctrl+→)", above = true) {
            IconButton(
                onClick = onNext,
                modifier = Modifier
                    .size(52.dp)
                    .amaradioFocusHover(shape = CircleShape)
                    .clearAndSetSemantics { contentDescription = nextDesc },
            ) {
                Icon(
                    imageVector = Icons.Default.SkipNext,
                    contentDescription = null,
                    modifier = Modifier.size(34.dp),
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
        }

        AmaradioTooltip(text = favDesc, above = true) {
            IconButton(
                onClick = onToggleFavorite,
                enabled = station != null,
                modifier = Modifier
                    .size(48.dp)
                    .amaradioFocusHover(shape = CircleShape)
                    .clearAndSetSemantics { contentDescription = favDesc },
            ) {
                Icon(
                    imageVector = if (isFavorite) Icons.Filled.Star else Icons.Outlined.StarOutline,
                    contentDescription = null,
                    modifier = Modifier.size(28.dp),
                    tint = if (isFavorite) AmaradioAmber else MaterialTheme.colorScheme.onSurface,
                )
            }
        }

        RecordButtonWithTimer(
            currentStation = station,
            iconSize = 28.dp,
        )

        AudioOutputSwitcherButton(
            iconSize = 26.dp,
            tooltipAbove = true,
        )

        AmaradioTooltip(text = "$shuffleDesc (Ctrl+Shift+S)", above = true) {
            IconButton(
                onClick = onShuffle,
                modifier = Modifier
                    .size(48.dp)
                    .amaradioFocusHover(shape = CircleShape)
                    .clearAndSetSemantics { contentDescription = shuffleDesc },
            ) {
                Icon(
                    imageVector = Icons.Default.Shuffle,
                    contentDescription = null,
                    modifier = Modifier.size(26.dp),
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
        }

        AmaradioTooltip(text = exitDesc, above = true) {
            IconButton(
                onClick = onExitTabletop,
                modifier = Modifier
                    .size(48.dp)
                    .amaradioFocusHover(shape = CircleShape)
                    .clearAndSetSemantics { contentDescription = exitDesc },
            ) {
                Icon(
                    imageVector = Icons.Default.CloseFullscreen,
                    contentDescription = null,
                    modifier = Modifier.size(24.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun TabletopQuickStationList(
    stations: List<DataRadioStation>,
    currentStationUuid: String?,
    isPlaying: Boolean,
    emptyText: String,
    onStationClick: (DataRadioStation) -> Unit,
    onFavoriteClick: (DataRadioStation) -> Unit,
    onStationLongClick: (DataRadioStation) -> Unit,
    isFavorite: (String) -> Boolean,
) {
    if (stations.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = emptyText,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        return
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val horizontalPadding = adaptiveHorizontalContentPadding(
            availableWidth = maxWidth,
            maxContentWidth = MAX_READABLE_CONTENT_WIDTH,
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = horizontalPadding, vertical = 4.dp),
        ) {
            itemsIndexed(
                items = stations,
                key = { _, item -> item.StationUuid },
            ) { index, station ->
                StationListItem(
                    station = station,
                    isFavorite = isFavorite(station.StationUuid),
                    isPlaying = isPlaying && station.StationUuid == currentStationUuid,
                    onClick = { onStationClick(station) },
                    onFavoriteClick = { onFavoriteClick(station) },
                    onLongClick = { onStationLongClick(station) },
                    itemCollectionInfo = listItemCollectionInfo(index),
                )
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 12.dp),
                    thickness = 0.5.dp,
                    color = MaterialTheme.colorScheme.outline,
                )
            }
        }
    }
}
