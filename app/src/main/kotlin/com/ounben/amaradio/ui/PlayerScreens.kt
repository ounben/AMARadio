package com.ounben.amaradio.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.StarOutline
import com.ounben.amaradio.favorites.AssignFavoriteListsDialog
import androidx.compose.material3.*
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.content.SharedPreferences
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.preference.PreferenceManager
import coil.compose.AsyncImage
import com.ounben.amaradio.R
import com.ounben.amaradio.coverart.CoverArtLookupService
import com.ounben.amaradio.coverart.CoverArtProvider
import com.ounben.amaradio.history.TrackHistoryEntry
import com.ounben.amaradio.history.TrackHistoryViewModel
import com.ounben.amaradio.players.PlayState
import com.ounben.amaradio.utils.EmojiUtils
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

@Composable
fun MiniPlayer(
    viewModel: PlayerViewModel,
    isHeaderRole: Boolean,
    onToggleBottomSheet: () -> Unit,
    onMoreClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    MiniPlayerContent(
        uiState = uiState,
        bandwidthFlow = viewModel.bandwidth,
        onToggleBottomSheet = onToggleBottomSheet,
        onTogglePlayPause = { viewModel.togglePlayPause() },
        modifier = modifier,
    )
}

@Composable
internal fun MiniPlayerContent(
    uiState: PlayerViewModel.PlayerUiState,
    bandwidthFlow: StateFlow<String>,
    onToggleBottomSheet: () -> Unit,
    onTogglePlayPause: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val station = uiState.currentStation
    val liveInfo = uiState.liveInfo
    val stationName = station?.Name ?: ""

    val songTitle = if (liveInfo.track.isNotEmpty()) liveInfo.track else if (liveInfo.title.isNotEmpty()) liveInfo.title else ""
    val artistName = if (liveInfo.track.isNotEmpty()) liveInfo.artist else ""

    Box(
        modifier = modifier
            .fillMaxWidth()
            .wrapContentHeight()
            .background(MaterialTheme.colorScheme.surfaceVariant)
    ) {
        HorizontalDivider(
            modifier = Modifier.align(Alignment.TopStart),
            thickness = 1.dp,
            color = MaterialTheme.colorScheme.outline
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .wrapContentHeight(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Drag Handle (Visual indicator for opening the player)
            Box(
                modifier = Modifier
                    .padding(top = 8.dp)
                    .size(40.dp, 4.dp)
                    .background(MaterialTheme.colorScheme.onSurfaceVariant, shape = MaterialTheme.shapes.small)
                    .clearAndSetSemantics {}
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .wrapContentHeight()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Left & Middle Area: Clickable to expand player
                val maximizeLabel = stringResource(R.string.accessibility_maximize_player)
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .amaradioFocusHover(shape = RoundedCornerShape(8.dp))
                        .clickable(
                            onClickLabel = maximizeLabel,
                            onClick = { onToggleBottomSheet() }
                        ),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val activeArtUrl = if (uiState.playState == PlayState.Playing || uiState.playState == PlayState.PrePlaying) {
                        liveInfo.artUrl.ifBlank { null }
                    } else null
                    Box(modifier = Modifier.size(60.dp), contentAlignment = Alignment.Center) {
                        TrackOrStationArtwork(
                            artUrl = activeArtUrl,
                            stationName = stationName,
                            stationUuid = station?.StationUuid ?: "",
                            stationIconUrl = station?.IconUrl,
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    Spacer(modifier = Modifier.width(16.dp))

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .wrapContentHeight(),
                        verticalArrangement = Arrangement.Center
                    ) {
                        // Row 1: Station Name
                        Text(
                            text = stationName.ifBlank { " " },
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Bold,
                            color = AmaradioAmber,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = if (stationName.isBlank()) Modifier.clearAndSetSemantics {} else Modifier
                        )

                        // Row 2: Song Title
                        Text(
                            text = songTitle.ifBlank { " " },
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = if (songTitle.isBlank()) Modifier.clearAndSetSemantics {} else Modifier
                        )

                        // Row 3: Artist
                        Text(
                            text = artistName.ifBlank { " " },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = if (artistName.isBlank()) Modifier.clearAndSetSemantics {} else Modifier
                        )

                        // Row 4: Status Indicator
                        Box(modifier = Modifier.wrapContentHeight().padding(top = 2.dp), contentAlignment = Alignment.CenterStart) {
                            PlayerStatusRow(
                                playState = uiState.playState,
                                bandwidthFlow = bandwidthFlow,
                                errorMessageResId = uiState.errorMessageResId,
                                warningMessageResId = uiState.warningMessageResId,
                                maxLines = 1
                            )
                        }
                    }
                }

                // Right: Separate Focusable Play/Pause Button
                val playPauseDesc = stringResource(if (uiState.playState == PlayState.Playing || uiState.playState == PlayState.PrePlaying) R.string.detail_pause else R.string.detail_play)
                AmaradioTooltip(text = "$playPauseDesc (Space)", above = true) {
                    IconButton(
                        onClick = onTogglePlayPause,
                        modifier = Modifier
                            .size(64.dp)
                            .amaradioFocusHover(shape = CircleShape)
                            .clearAndSetSemantics { contentDescription = playPauseDesc }
                    ) {
                        Icon(
                            imageVector = if (uiState.playState == PlayState.Playing || uiState.playState == PlayState.PrePlaying)
                                Icons.Default.PauseCircle
                            else Icons.Default.PlayCircle,
                            contentDescription = null,
                            modifier = Modifier.size(52.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FullPlayer(
    playerViewModel: PlayerViewModel,
    trackHistoryViewModel: TrackHistoryViewModel,
    onTrackClick: (TrackHistoryEntry) -> Unit,
    onStationClick: (com.ounben.amaradio.station.DataRadioStation) -> Unit = { playerViewModel.play(it) },
    showScrollButtons: Boolean = true,
    showShuffleButton: Boolean = false,
    onShuffle: (() -> Unit)? = null,
    onOpenFullscreenCover: (() -> Unit)? = null,
) {
    val uiState by playerViewModel.uiState.collectAsStateWithLifecycle()
    val tracks = trackHistoryViewModel.allHistoryPaged.collectAsLazyPagingItems()
    val context = LocalContext.current
    var trackInfoWithOptions by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedChipFilter by remember { mutableStateOf<QuickStationFilter?>(null) }
    var showRemoveFavoriteDialog by rememberSaveable { mutableStateOf(false) }
    var showCoverArtDialog by rememberSaveable { mutableStateOf(false) }
    var showAssignPlaylistsDialog by rememberSaveable { mutableStateOf(false) }
    
    val station = uiState.currentStation
    val liveInfo = uiState.liveInfo
    
    val songTitle = if (liveInfo.track.isNotEmpty()) liveInfo.track else if (liveInfo.title.isNotEmpty()) liveInfo.title else ""
    val artistName = if (liveInfo.track.isNotEmpty()) liveInfo.artist else ""
    val currentTrackInfo = remember(liveInfo.artist, liveInfo.track, liveInfo.title) {
        when {
            liveInfo.artist.isNotBlank() && liveInfo.track.isNotBlank() ->
                "${liveInfo.artist.trim()} - ${liveInfo.track.trim()}"
            liveInfo.title.isNotBlank() -> liveInfo.title.trim()
            liveInfo.track.isNotBlank() -> liveInfo.track.trim()
            else -> ""
        }
    }
    val activeArtUrl = if (uiState.playState == PlayState.Playing || uiState.playState == PlayState.PrePlaying) {
        liveInfo.artUrl.ifBlank { null }
    } else null

    val sharedPrefs = remember(context) {
        try {
            PreferenceManager.getDefaultSharedPreferences(context)
        } catch (_: Exception) {
            null
        }
    }
    val initialPlayerTab = remember(sharedPrefs) {
        (sharedPrefs?.getInt("player_last_tab_index", 0) ?: 0).coerceIn(0, 1)
    }
    val pagerState = rememberPagerState(initialPage = initialPlayerTab, pageCount = { 2 })
    val coroutineScope = rememberCoroutineScope()
    val safeSelectedIndex = pagerState.currentPage.coerceIn(0, 1)

    LaunchedEffect(pagerState.currentPage) {
        try {
            sharedPrefs?.edit()?.putInt("player_last_tab_index", pagerState.currentPage)?.apply()
        } catch (t: Throwable) {
            android.util.Log.w("PlayerScreens", "Failed to save player_last_tab_index", t)
        }
    }
    var coverArtProvider by remember(sharedPrefs) {
        mutableStateOf(
            try {
                CoverArtProvider.fromPrefValue(
                    sharedPrefs?.getString(CoverArtLookupService.PREF_COVER_ART_PROVIDER, CoverArtProvider.OFF.prefValue)
                )
            } catch (_: Exception) {
                CoverArtProvider.OFF
            }
        )
    }
    DisposableEffect(sharedPrefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
            if (key == CoverArtLookupService.PREF_COVER_ART_PROVIDER) {
                try {
                    coverArtProvider = CoverArtProvider.fromPrefValue(
                        prefs.getString(CoverArtLookupService.PREF_COVER_ART_PROVIDER, CoverArtProvider.OFF.prefValue)
                    )
                } catch (_: Exception) {}
            }
        }
        try { sharedPrefs?.registerOnSharedPreferenceChangeListener(listener) } catch (_: Exception) {}
        onDispose {
            try { sharedPrefs?.unregisterOnSharedPreferenceChangeListener(listener) } catch (_: Exception) {}
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant)) {
        HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outline)
        
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 12.dp),
            horizontalAlignment = Alignment.Start
        ) {
            // Header Layout: Row with Icon Left (Top Aligned) and Text Right
            val trackShareLabel = stringResource(R.string.detail_share)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top
            ) {
                // Track Album Art or Station Icon (top-aligned, same size as in station list: 52.dp)
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .padding(top = 2.dp)
                        .then(
                            if (currentTrackInfo.isNotEmpty()) {
                                Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable(role = Role.Button) { trackInfoWithOptions = currentTrackInfo }
                                    .clearAndSetSemantics { contentDescription = trackShareLabel }
                            } else {
                                Modifier
                            }
                        ),
                    contentAlignment = Alignment.TopCenter
                ) {
                    TrackOrStationArtwork(
                        artUrl = activeArtUrl,
                        stationName = station?.Name ?: "",
                        stationUuid = station?.StationUuid ?: "",
                        stationIconUrl = station?.IconUrl,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                Spacer(modifier = Modifier.width(16.dp))

                // Left-aligned Text Info with identical titleLarge typography across all lines
                Column(modifier = Modifier.weight(1f)) {
                    // Row 1: Station Name
                    val fullStationName = station?.Name ?: ""
                    Text(
                        text = fullStationName.ifBlank { " " },
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = AmaradioAmber,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Start,
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(if (fullStationName.isBlank()) Modifier.clearAndSetSemantics {} else Modifier)
                    )

                    // Row 2 & 3: Song Title + Artist (also tappable to open track share dialog)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(
                                if (currentTrackInfo.isNotEmpty()) {
                                    Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable(
                                            role = Role.Button,
                                            onClickLabel = trackShareLabel
                                        ) { trackInfoWithOptions = currentTrackInfo }
                                } else {
                                    Modifier
                                }
                            )
                    ) {
                        // Row 2: Song Title
                        Text(
                            text = songTitle.ifBlank { " " },
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Start,
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(if (songTitle.isBlank()) Modifier.clearAndSetSemantics {} else Modifier)
                        )

                        // Row 3: Artist
                        Text(
                            text = artistName.ifBlank { " " },
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Start,
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(if (artistName.isBlank()) Modifier.clearAndSetSemantics {} else Modifier)
                        )
                    }

                    // Row 4: Status / Metadata
                    Box(modifier = Modifier.wrapContentHeight().padding(top = 2.dp), contentAlignment = Alignment.CenterStart) {
                        if (uiState.playState == PlayState.Playing ||
                            uiState.playState == PlayState.PrePlaying ||
                            uiState.playState == PlayState.Error
                        ) {
                            PlayerStatusRow(
                                playState = uiState.playState,
                                bandwidthFlow = playerViewModel.bandwidth,
                                errorMessageResId = uiState.errorMessageResId,
                                warningMessageResId = uiState.warningMessageResId,
                                maxLines = 2
                            )
                        } else if (station != null) {
                            val flagEmoji = remember(station.CountryCode) { EmojiUtils.getFlagEmoji(station.CountryCode) ?: "" }
                            val details = remember(station) { station.getShortDetails(context) }
                            val countryName = remember(station.CountryCode, station.Country) {
                                val code = station.CountryCode.trim().uppercase(java.util.Locale.ROOT)
                                val normalizedCode = if (code == "UK") "GB" else code
                                if (normalizedCode.length == 2 && normalizedCode[0] in 'A'..'Z' && normalizedCode[1] in 'A'..'Z') {
                                    val loc = try { java.util.Locale.Builder().setRegion(normalizedCode).build() } catch (_: Exception) { null }
                                    val displayCountry = loc?.getDisplayCountry(java.util.Locale.getDefault()) ?: ""
                                    if (displayCountry.isNotEmpty() && !displayCountry.equals(normalizedCode, ignoreCase = true)) {
                                        return@remember displayCountry
                                    }
                                }
                                station.Country
                            }
                            val pausedPrefix = if (uiState.playState == PlayState.Paused) {
                                "${stringResource(R.string.notify_paused)} · "
                            } else ""
                            val spokenStatusPrefix = if (uiState.playState == PlayState.Paused) {
                                "${stringResource(R.string.player_info_status)}${stringResource(R.string.notify_paused)}, "
                            } else ""
                            val spokenText = remember(spokenStatusPrefix, countryName, details) {
                                val base = if (countryName.isNotEmpty()) "$countryName, $details" else details
                                "$spokenStatusPrefix$base"
                            }
                            Text(
                                text = "$pausedPrefix${if (flagEmoji.isNotEmpty()) "$flagEmoji $details" else details}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.clearAndSetSemantics {
                                    contentDescription = spokenText
                                }
                            )
                        }
                    }
                }
            }

            val stationFlagEmoji = remember(station?.CountryCode) {
                station?.CountryCode?.let { EmojiUtils.getFlagEmoji(it) } ?: ""
            }
            val stationCountryName = remember(station?.CountryCode, station?.Country) {
                val rawCode = station?.CountryCode?.trim()?.uppercase(java.util.Locale.ROOT).orEmpty()
                val normalizedCode = if (rawCode == "UK") "GB" else rawCode
                if (normalizedCode.length == 2 && normalizedCode[0] in 'A'..'Z' && normalizedCode[1] in 'A'..'Z') {
                    val loc = try { java.util.Locale.Builder().setRegion(normalizedCode).build() } catch (_: Exception) { null }
                    val displayCountry = loc?.getDisplayCountry(java.util.Locale.getDefault()) ?: ""
                    if (displayCountry.isNotEmpty() && !displayCountry.equals(normalizedCode, ignoreCase = true)) {
                        return@remember displayCountry
                    }
                }
                station?.Country.orEmpty()
            }

            // Country + Tags (fixed 2-row area, max 2 lines) + static bottom-right Track Share button above the tab bar
            val hasCountryChip = station != null && stationFlagEmoji.isNotEmpty() && station.CountryCode.isNotBlank()
            val hasTags = station != null && station.TagsAll.isNotEmpty()
            val hasTrackInfo = currentTrackInfo.isNotEmpty()
            val density = LocalDensity.current
            val chipTextStyle = MaterialTheme.typography.labelSmall
            val chipLineHeight = if (chipTextStyle.lineHeight.isSp) chipTextStyle.lineHeight else 16.sp
            val chipVerticalPadding = 4.dp
            val chipSpacing = 6.dp
            val chipRowHeight = with(density) { chipLineHeight.toDp() } + (chipVerticalPadding * 2) + 2.dp
            val twoChipRowsHeight = ((chipRowHeight * 2) + chipSpacing).coerceAtLeast(48.dp)

            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = twoChipRowsHeight),
                verticalAlignment = Alignment.Bottom
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .wrapContentHeight(),
                    contentAlignment = Alignment.TopStart
                ) {
                    if (hasCountryChip || hasTags) {
                        val tags = remember(station.TagsAll) {
                            station.TagsAll.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                        }

                        val tagSearchLabel = stringResource(R.string.action_search)
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(chipSpacing, Alignment.Start),
                            verticalArrangement = Arrangement.spacedBy(chipSpacing, Alignment.Top),
                            maxLines = 2
                        ) {
                            if (hasCountryChip) {
                                val countryCode = station.CountryCode.trim()
                                val countryLabel = stationCountryName.ifBlank { countryCode }
                                Surface(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clip(MaterialTheme.shapes.small)
                                        .amaradioFocusHover(shape = MaterialTheme.shapes.small)
                                        .clickable(
                                            role = Role.Button,
                                            onClickLabel = tagSearchLabel
                                        ) {
                                            selectedChipFilter = QuickStationFilter.Country(
                                                countryCode = countryCode,
                                                displayName = countryLabel,
                                                flagEmoji = stationFlagEmoji
                                            )
                                        }
                                        .semantics {
                                            contentDescription = countryLabel
                                        },
                                    shape = MaterialTheme.shapes.small,
                                    color = MaterialTheme.colorScheme.surface,
                                    contentColor = MaterialTheme.colorScheme.onSurface,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                                ) {
                                    Text(
                                        text = stationFlagEmoji,
                                        modifier = Modifier
                                            .padding(horizontal = 8.dp, vertical = chipVerticalPadding)
                                            .clearAndSetSemantics {},
                                        style = chipTextStyle,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1
                                    )
                                }
                            }
                            tags.forEach { tag ->
                                Surface(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clip(MaterialTheme.shapes.small)
                                        .amaradioFocusHover(shape = MaterialTheme.shapes.small)
                                        .clickable(
                                            role = Role.Button,
                                            onClickLabel = tagSearchLabel
                                        ) { selectedChipFilter = QuickStationFilter.Tag(tag) },
                                    shape = MaterialTheme.shapes.small,
                                    color = MaterialTheme.colorScheme.surface,
                                    contentColor = MaterialTheme.colorScheme.onSurface,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                                ) {
                                    Text(
                                        text = tag,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = chipVerticalPadding),
                                        style = chipTextStyle,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.width(6.dp))
                val playlistAddLabel = stringResource(R.string.favorite_list_assign_title)
                AmaradioTooltip(text = playlistAddLabel, above = true) {
                    IconButton(
                        onClick = { if (station != null) showAssignPlaylistsDialog = true },
                        enabled = station != null,
                        modifier = Modifier
                            .size(48.dp)
                            .amaradioFocusHover(shape = CircleShape)
                            .semantics { contentDescription = playlistAddLabel }
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.PlaylistAdd,
                            contentDescription = null,
                            tint = if (station != null) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                            },
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(2.dp))
                AmaradioTooltip(text = trackShareLabel, above = true) {
                    IconButton(
                        onClick = { if (hasTrackInfo) trackInfoWithOptions = currentTrackInfo },
                        enabled = hasTrackInfo,
                        modifier = Modifier
                            .size(48.dp)
                            .amaradioFocusHover(shape = CircleShape)
                            .semantics { contentDescription = trackShareLabel }
                    ) {
                        Icon(
                            imageVector = Icons.Default.Share,
                            contentDescription = null,
                            tint = if (hasTrackInfo) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                            },
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }
        }

        // AMARadio Tabs: Track History -> Album Cover
        HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outline)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .background(MaterialTheme.colorScheme.secondary),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SecondaryTabRow(
                selectedTabIndex = safeSelectedIndex,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                containerColor = Color.Transparent,
                contentColor = MaterialTheme.colorScheme.onSecondary,
                indicator = {
                    if (safeSelectedIndex in 0..1) {
                        TabRowDefaults.SecondaryIndicator(
                            Modifier.tabIndicatorOffset(safeSelectedIndex),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                },
                divider = {
                    HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outline)
                }
            ) {
                Tab(
                    selected = safeSelectedIndex == 0,
                    onClick = { coroutineScope.launch { pagerState.animateScrollToPage(0) } },
                    text = {
                        Text(
                            text = stringResource(R.string.tab_player_history),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                )
                Tab(
                    selected = safeSelectedIndex == 1,
                    onClick = { coroutineScope.launch { pagerState.animateScrollToPage(1) } },
                    text = {
                        Text(
                            text = stringResource(R.string.tab_player_cover),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                )
            }
        }

        val scrollNavigationController = LocalScrollNavigationController.current
        val showTrackScrollButtons = showScrollButtons &&
            safeSelectedIndex == 0 &&
            tracks.itemCount > 1 &&
            scrollNavigationController != null
        val activeShuffleAction = if (showShuffleButton) onShuffle else null

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize(),
                beyondViewportPageCount = 1,
                verticalAlignment = Alignment.Top
            ) { page ->
                when (page) {
                    0 -> {
                        TrackList(
                            tracks = tracks,
                            onTrackClick = {
                                onTrackClick(it)
                                trackInfoWithOptions = formatTrackInfo(it)
                            },
                            onTrackLongClick = { trackInfoWithOptions = formatTrackInfo(it) },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    else -> {
                        BoxWithConstraints(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(MaterialTheme.colorScheme.background)
                                .padding(8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            val isCoverArtOff = coverArtProvider == CoverArtProvider.OFF
                            val trackShareLabel = stringResource(R.string.detail_share)
                            if (isCoverArtOff) {
                                val availableArtHeight = (maxHeight - 84.dp).coerceAtLeast(100.dp)
                                val artSize = minOf(maxWidth, availableArtHeight).coerceAtLeast(100.dp)
                                Column(
                                    modifier = Modifier.fillMaxSize(),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)
                                ) {
                                    Surface(
                                        modifier = Modifier
                                            .size(artSize)
                                            .then(
                                                if (currentTrackInfo.isNotEmpty()) {
                                                    Modifier
                                                        .clip(RoundedCornerShape(12.dp))
                                                        .clickable(role = Role.Button) { trackInfoWithOptions = currentTrackInfo }
                                                        .clearAndSetSemantics {
                                                            contentDescription = trackShareLabel
                                                        }
                                                } else {
                                                    Modifier
                                                }
                                            ),
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.surface,
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                        tonalElevation = 0.dp
                                    ) {
                                        TrackOrStationArtwork(
                                            artUrl = activeArtUrl,
                                            stationName = station?.Name ?: "",
                                            stationUuid = station?.StationUuid ?: "",
                                            stationIconUrl = station?.IconUrl,
                                            cornerRadius = 12.dp,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                    Surface(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 8.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable(role = Role.Button) { showCoverArtDialog = true },
                                        shape = RoundedCornerShape(8.dp),
                                        color = MaterialTheme.colorScheme.surface,
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                        tonalElevation = 0.dp
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Info,
                                                contentDescription = null,
                                                tint = AmaradioAmber,
                                                modifier = Modifier.size(20.dp)
                                            )
                                            Text(
                                                text = stringResource(R.string.cover_art_disabled_hint),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Icon(
                                                imageVector = Icons.Default.ChevronRight,
                                                contentDescription = null,
                                                tint = AmaradioAmber,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                }
                            } else {
                                val artSize = minOf(maxWidth, maxHeight).coerceAtLeast(100.dp)
                                Surface(
                                    modifier = Modifier
                                        .size(artSize)
                                        .then(
                                            if (currentTrackInfo.isNotEmpty()) {
                                                Modifier
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .clickable(role = Role.Button) { trackInfoWithOptions = currentTrackInfo }
                                                    .clearAndSetSemantics {
                                                        contentDescription = trackShareLabel
                                                    }
                                            } else {
                                                Modifier
                                            }
                                        ),
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                    tonalElevation = 0.dp
                                ) {
                                    TrackOrStationArtwork(
                                        artUrl = activeArtUrl,
                                        stationName = station?.Name ?: "",
                                        stationUuid = station?.StationUuid ?: "",
                                        stationIconUrl = station?.IconUrl,
                                        cornerRadius = 12.dp,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                            }
                            if (onOpenFullscreenCover != null && station != null) {
                                val fullscreenDesc = stringResource(R.string.action_fullscreen_cover)
                                AmaradioTooltip(
                                    text = "$fullscreenDesc (F11)",
                                    above = false,
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(4.dp),
                                ) {
                                    IconButton(
                                        onClick = onOpenFullscreenCover,
                                        modifier = Modifier
                                            .size(48.dp)
                                            .background(
                                                MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                                                CircleShape,
                                            )
                                            .amaradioFocusHover(shape = CircleShape)
                                            .clearAndSetSemantics { contentDescription = fullscreenDesc },
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Fullscreen,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.size(24.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (showTrackScrollButtons || activeShuffleAction != null) {
                ScrollNavigationButtons(
                    onScrollToTop = {
                        coroutineScope.launch {
                            scrollNavigationController?.scrollToTop()
                        }
                    },
                    onScrollToBottom = {
                        coroutineScope.launch {
                            scrollNavigationController?.scrollToBottom()
                        }
                    },
                    showScrollButtons = showTrackScrollButtons,
                    onShuffle = activeShuffleAction,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 16.dp, bottom = 12.dp)
                )
            }
        }

        HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outline)

        // Control Bar
        Surface(
            tonalElevation = 0.dp,
            modifier = Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.surfaceVariant
        ) {
            val recordManager = remember { com.ounben.amaradio.recorder.RecordManager.getInstance(context) }
            val recordState by recordManager.recordingState.collectAsStateWithLifecycle()

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp, horizontal = 8.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val prevDesc = stringResource(R.string.description_btn_skip_to_previous)
                val playPauseDesc = stringResource(if (uiState.playState == PlayState.Playing || uiState.playState == PlayState.PrePlaying) R.string.detail_pause else R.string.detail_play)
                val nextDesc = stringResource(R.string.description_btn_skip_to_next)
                val favDesc = stringResource(if (uiState.isFavorite) R.string.accessibility_favorite_selected else R.string.accessibility_favorite_not_selected)

                AmaradioTooltip(text = "$prevDesc (Ctrl+←)", above = true) {
                    IconButton(
                        onClick = { playerViewModel.skipToPrevious() },
                        modifier = Modifier
                            .size(48.dp)
                            .amaradioFocusHover(shape = CircleShape)
                            .clearAndSetSemantics { contentDescription = prevDesc }
                    ) {
                        Icon(
                            imageVector = Icons.Default.SkipPrevious,
                            contentDescription = null,
                            modifier = Modifier.size(32.dp),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                AmaradioTooltip(text = "$playPauseDesc (Space)", above = true) {
                    IconButton(
                        onClick = { playerViewModel.togglePlayPause() },
                        modifier = Modifier
                            .size(64.dp)
                            .amaradioFocusHover(shape = CircleShape)
                            .clearAndSetSemantics { contentDescription = playPauseDesc }
                    ) {
                        Icon(
                            imageVector = if (uiState.playState == PlayState.Playing || uiState.playState == PlayState.PrePlaying) 
                                Icons.Default.PauseCircle 
                            else Icons.Default.PlayCircle,
                            contentDescription = null,
                            modifier = Modifier.size(56.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                AmaradioTooltip(text = "$nextDesc (Ctrl+→)", above = true) {
                    IconButton(
                        onClick = { playerViewModel.skipToNext() },
                        modifier = Modifier
                            .size(48.dp)
                            .amaradioFocusHover(shape = CircleShape)
                            .clearAndSetSemantics { contentDescription = nextDesc }
                    ) {
                        Icon(
                            imageVector = Icons.Default.SkipNext,
                            contentDescription = null,
                            modifier = Modifier.size(32.dp),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                // Record Button (🔴 / 🛑) with Timer Selection
                com.ounben.amaradio.recorder.RecordButtonWithTimer(
                    currentStation = station,
                    iconSize = 28.dp
                )

                AudioOutputSwitcherButton(
                    iconSize = 26.dp,
                    tooltipAbove = true,
                )

                AmaradioTooltip(text = favDesc, above = true) {
                    IconButton(
                        onClick = {
                            if (uiState.isFavorite) {
                                showRemoveFavoriteDialog = true
                            } else {
                                playerViewModel.toggleFavorite()
                            }
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .amaradioFocusHover(shape = CircleShape)
                            .clearAndSetSemantics { contentDescription = favDesc }
                    ) {
                        Icon(
                            imageVector = if (uiState.isFavorite) Icons.Filled.Star else Icons.Outlined.StarOutline,
                            contentDescription = null,
                            modifier = Modifier.size(28.dp),
                            tint = if (uiState.isFavorite) AmaradioAmber else MaterialTheme.colorScheme.onSurface
                        )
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
                    color = MaterialTheme.colorScheme.onSurface
                )
            },
            text = {
                Text(
                    text = "${stringResource(R.string.detail_unstar)}: ${station?.Name ?: ""}?",
                    color = MaterialTheme.colorScheme.onSurface
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        playerViewModel.toggleFavorite()
                        showRemoveFavoriteDialog = false
                    }
                ) {
                    Text(
                        text = stringResource(R.string.action_ok),
                        fontWeight = FontWeight.Bold,
                        color = AmaradioAmber
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showRemoveFavoriteDialog = false }) {
                    Text(
                        text = stringResource(R.string.action_cancel),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        )
    }

    trackInfoWithOptions?.let { info ->
        TrackOptionsDialog(
            trackInfo = info,
            onDismiss = { trackInfoWithOptions = null }
        )
    }

    selectedChipFilter?.let { filter ->
        TagStationsDialog(
            filter = filter,
            currentStationUuid = station?.StationUuid,
            onStationClick = onStationClick,
            onDismiss = { selectedChipFilter = null }
        )
    }

    if (showCoverArtDialog) {
        CoverArtSettingsDialog(onDismiss = { showCoverArtDialog = false })
    }

    if (showAssignPlaylistsDialog && station != null) {
        AssignFavoriteListsDialog(
            station = station,
            onDismiss = { showAssignPlaylistsDialog = false }
        )
    }
}

/**
 * Permanent player column for the wide (landscape) layout, e.g. car tablets.
 * Large centred artwork and text that can be read at a glance, and comfortable touch targets.
 * On short screens (small head units) the recent-tracks list is dropped so the
 * controls always stay fully visible.
 */
@Composable
fun SidePanelPlayer(
    playerViewModel: PlayerViewModel,
    trackHistoryViewModel: TrackHistoryViewModel,
    modifier: Modifier = Modifier,
    onCollapse: (() -> Unit)? = null,
    onOpenFullscreenCover: (() -> Unit)? = null,
) {
    val uiState by playerViewModel.uiState.collectAsStateWithLifecycle()
    val historyFlow = remember(trackHistoryViewModel) { trackHistoryViewModel.allHistoryPaged }
    val tracks = historyFlow.collectAsLazyPagingItems()
    SidePanelPlayerContent(
        uiState = uiState,
        bandwidthFlow = playerViewModel.bandwidth,
        tracks = tracks,
        onPrevious = { playerViewModel.skipToPrevious() },
        onPlayPause = { playerViewModel.togglePlayPause() },
        onNext = { playerViewModel.skipToNext() },
        onToggleFavorite = { playerViewModel.toggleFavorite() },
        modifier = modifier,
        onCollapse = onCollapse,
        onOpenFullscreenCover = onOpenFullscreenCover,
    )
}

@Composable
internal fun SidePanelPlayerContent(
    uiState: PlayerViewModel.PlayerUiState,
    bandwidthFlow: StateFlow<String>,
    tracks: LazyPagingItems<TrackHistoryEntry>,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onToggleFavorite: () -> Unit,
    modifier: Modifier = Modifier,
    onCollapse: (() -> Unit)? = null,
    onOpenFullscreenCover: (() -> Unit)? = null,
) {
    var trackInfoWithOptions by rememberSaveable { mutableStateOf<String?>(null) }
    var showRemoveFavoriteDialog by rememberSaveable { mutableStateOf(false) }

    val station = uiState.currentStation
    val liveInfo = uiState.liveInfo
    val songTitle = if (liveInfo.track.isNotEmpty()) liveInfo.track else if (liveInfo.title.isNotEmpty()) liveInfo.title else ""
    val artistName = if (liveInfo.track.isNotEmpty()) liveInfo.artist else ""
    val currentTrackInfo = remember(liveInfo.artist, liveInfo.track, liveInfo.title) {
        when {
            liveInfo.artist.isNotBlank() && liveInfo.track.isNotBlank() ->
                "${liveInfo.artist.trim()} - ${liveInfo.track.trim()}"
            liveInfo.title.isNotBlank() -> liveInfo.title.trim()
            liveInfo.track.isNotBlank() -> liveInfo.track.trim()
            else -> ""
        }
    }
    val isPlaying = uiState.playState == PlayState.Playing || uiState.playState == PlayState.PrePlaying

    BoxWithConstraints(modifier = modifier.background(MaterialTheme.colorScheme.surfaceVariant)) {
        val showTrackList = maxHeight >= 480.dp
        val iconSize = 52.dp

        Column(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.Start,
                verticalArrangement = if (showTrackList) Arrangement.Top else Arrangement.Center
            ) {
                val sideTrackShareLabel = stringResource(R.string.detail_share)
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.CenterStart
                ) {
                    val activeArtUrl = if (isPlaying) liveInfo.artUrl.ifBlank { null } else null
                    Box(
                        modifier = Modifier
                            .size(iconSize)
                            .then(
                                if (currentTrackInfo.isNotEmpty()) {
                                    Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable(role = Role.Button) { trackInfoWithOptions = currentTrackInfo }
                                        .clearAndSetSemantics { contentDescription = sideTrackShareLabel }
                                } else {
                                    Modifier
                                }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        TrackOrStationArtwork(
                            artUrl = activeArtUrl,
                            stationName = station?.Name ?: "",
                            stationUuid = station?.StationUuid ?: "",
                            stationIconUrl = station?.IconUrl,
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    Row(
                        modifier = Modifier.align(Alignment.TopEnd),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AudioOutputSwitcherButton(
                            iconSize = 22.dp,
                            tooltipAbove = false,
                        )
                        if (onOpenFullscreenCover != null && station != null) {
                            val fullscreenDesc = stringResource(R.string.action_fullscreen_cover)
                            AmaradioTooltip(text = "$fullscreenDesc (F11)", above = false) {
                                IconButton(
                                    onClick = onOpenFullscreenCover,
                                    modifier = Modifier
                                        .size(48.dp)
                                        .amaradioFocusHover(shape = CircleShape)
                                        .clearAndSetSemantics { contentDescription = fullscreenDesc },
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Fullscreen,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.size(22.dp),
                                    )
                                }
                            }
                        }
                        if (onCollapse != null) {
                            val collapseDesc = stringResource(R.string.accessibility_minimize_player)
                            AmaradioTooltip(text = collapseDesc, above = false) {
                                IconButton(
                                    onClick = onCollapse,
                                    modifier = Modifier
                                        .size(48.dp)
                                        .amaradioFocusHover(shape = CircleShape)
                                        .clearAndSetSemantics { contentDescription = collapseDesc }
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Left-aligned text with titleLarge typography across all lines in landscape side player
                val sideStationName = station?.Name ?: ""
                Text(
                    text = sideStationName.ifBlank { " " },
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = AmaradioAmber,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Start,
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (sideStationName.isBlank()) Modifier.clearAndSetSemantics {} else Modifier)
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (currentTrackInfo.isNotEmpty()) {
                                Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable(
                                        role = Role.Button,
                                        onClickLabel = sideTrackShareLabel
                                    ) { trackInfoWithOptions = currentTrackInfo }
                            } else {
                                Modifier
                            }
                        )
                ) {
                    Text(
                        text = songTitle.ifBlank { " " },
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        minLines = if (showTrackList) 2 else 1,
                        maxLines = if (showTrackList) 2 else 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Start,
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(if (songTitle.isBlank()) Modifier.clearAndSetSemantics {} else Modifier)
                    )
                    Text(
                        text = artistName.ifBlank { " " },
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Start,
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(if (artistName.isBlank()) Modifier.clearAndSetSemantics {} else Modifier)
                    )
                }
                val sideHasTrackInfo = currentTrackInfo.isNotEmpty()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .padding(top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        PlayerStatusRow(
                            playState = uiState.playState,
                            bandwidthFlow = bandwidthFlow,
                            errorMessageResId = uiState.errorMessageResId,
                            warningMessageResId = uiState.warningMessageResId,
                            maxLines = 2
                        )
                    }
                    AmaradioTooltip(text = sideTrackShareLabel, above = true) {
                        IconButton(
                            onClick = { if (sideHasTrackInfo) trackInfoWithOptions = currentTrackInfo },
                            enabled = sideHasTrackInfo,
                            modifier = Modifier
                                .size(48.dp)
                                .amaradioFocusHover(shape = CircleShape)
                                .semantics { contentDescription = sideTrackShareLabel }
                        ) {
                            Icon(
                                imageVector = Icons.Default.Share,
                                contentDescription = null,
                                tint = if (sideHasTrackInfo) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                                },
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                }

                if (showTrackList) {
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = stringResource(R.string.tab_player_history),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                    )
                    TrackList(
                        tracks = tracks,
                        onTrackClick = { trackInfoWithOptions = formatTrackInfo(it) },
                        onTrackLongClick = { trackInfoWithOptions = formatTrackInfo(it) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outline)

            // Controls: still comfortable touch targets (>= 48dp), compact enough for small panels
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val prevDesc = stringResource(R.string.description_btn_skip_to_previous)
                val playPauseDesc = stringResource(if (isPlaying) R.string.detail_pause else R.string.detail_play)
                val nextDesc = stringResource(R.string.description_btn_skip_to_next)
                val favDesc = stringResource(if (uiState.isFavorite) R.string.accessibility_favorite_selected else R.string.accessibility_favorite_not_selected)

                AmaradioTooltip(text = "$prevDesc (Ctrl+←)", above = true) {
                    IconButton(
                        onClick = onPrevious,
                        modifier = Modifier
                            .size(48.dp)
                            .amaradioFocusHover(shape = CircleShape)
                            .clearAndSetSemantics { contentDescription = prevDesc }
                    ) {
                        Icon(
                            imageVector = Icons.Default.SkipPrevious,
                            contentDescription = null,
                            modifier = Modifier.size(36.dp),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                AmaradioTooltip(text = "$playPauseDesc (Space)", above = true) {
                    IconButton(
                        onClick = onPlayPause,
                        modifier = Modifier
                            .size(72.dp)
                            .amaradioFocusHover(shape = CircleShape)
                            .clearAndSetSemantics { contentDescription = playPauseDesc }
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Default.PauseCircle else Icons.Default.PlayCircle,
                            contentDescription = null,
                            modifier = Modifier.size(60.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                AmaradioTooltip(text = "$nextDesc (Ctrl+→)", above = true) {
                    IconButton(
                        onClick = onNext,
                        modifier = Modifier
                            .size(48.dp)
                            .amaradioFocusHover(shape = CircleShape)
                            .clearAndSetSemantics { contentDescription = nextDesc }
                    ) {
                        Icon(
                            imageVector = Icons.Default.SkipNext,
                            contentDescription = null,
                            modifier = Modifier.size(36.dp),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                // Record Button (🔴 / 🛑) with Timer Selection
                com.ounben.amaradio.recorder.RecordButtonWithTimer(
                    currentStation = station,
                    iconSize = 26.dp
                )

                AmaradioTooltip(text = favDesc, above = true) {
                    IconButton(
                        onClick = {
                            // Same as FullPlayer: removing a favourite asks for confirmation
                            if (uiState.isFavorite) {
                                showRemoveFavoriteDialog = true
                            } else {
                                onToggleFavorite()
                            }
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .amaradioFocusHover(shape = CircleShape)
                            .clearAndSetSemantics { contentDescription = favDesc }
                    ) {
                        Icon(
                            imageVector = if (uiState.isFavorite) Icons.Filled.Star else Icons.Outlined.StarOutline,
                            contentDescription = null,
                            modifier = Modifier.size(26.dp),
                            tint = if (uiState.isFavorite) AmaradioAmber else MaterialTheme.colorScheme.onSurface
                        )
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
                    color = MaterialTheme.colorScheme.onSurface
                )
            },
            text = {
                Text(
                    text = "${stringResource(R.string.detail_unstar)}: ${station?.Name ?: ""}?",
                    color = MaterialTheme.colorScheme.onSurface
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onToggleFavorite()
                        showRemoveFavoriteDialog = false
                    }
                ) {
                    Text(
                        text = stringResource(R.string.action_ok),
                        fontWeight = FontWeight.Bold,
                        color = AmaradioAmber
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showRemoveFavoriteDialog = false }) {
                    Text(
                        text = stringResource(R.string.action_cancel),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        )
    }

    trackInfoWithOptions?.let { info ->
        TrackOptionsDialog(
            trackInfo = info,
            onDismiss = { trackInfoWithOptions = null }
        )
    }
}

/**
 * Placeholder shown in the supporting right pane on foldables in Book / vertical-hinge posture
 * when no station is selected yet, keeping the left pane cleanly aligned to the left of the hinge.
 */
@Composable
fun EmptySidePanelPlayer(
    onShuffle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        Icon(
            imageVector = Icons.Default.Radio,
            contentDescription = null,
            tint = AmaradioAmber,
            modifier = Modifier.size(64.dp),
        )
        Text(
            text = stringResource(R.string.schedule_recording_no_station_selected),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
        Text(
            text = stringResource(R.string.schedule_recording_error_no_station),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        val shuffleLabel = stringResource(R.string.action_shuffle_play)
        OutlinedButton(
            onClick = onShuffle,
            modifier = Modifier
                .heightIn(min = 48.dp)
                .amaradioFocusHover(shape = CircleShape),
            border = BorderStroke(1.dp, AmaradioAmber),
        ) {
            Icon(
                imageVector = Icons.Default.Shuffle,
                contentDescription = null,
                tint = AmaradioAmber,
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = shuffleLabel,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

/**
 * Compact docked strip shown on the end edge when the user collapses [SidePanelPlayer] on
 * wide screens, keeping playback status, play/pause control, and one-click re-expansion accessible.
 */
@Composable
fun CollapsedSidePlayerStrip(
    playerViewModel: PlayerViewModel,
    onExpand: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by playerViewModel.uiState.collectAsStateWithLifecycle()
    val station = uiState.currentStation
    val liveInfo = uiState.liveInfo
    val isPlaying = uiState.playState == PlayState.Playing || uiState.playState == PlayState.PrePlaying
    val activeArtUrl = if (isPlaying) liveInfo.artUrl.ifBlank { null } else null

    val expandDesc = stringResource(R.string.accessibility_maximize_player)
    val playPauseDesc = stringResource(if (isPlaying) R.string.detail_pause else R.string.detail_play)

    Column(
        modifier = modifier
            .width(56.dp)
            .fillMaxHeight()
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        AmaradioTooltip(text = expandDesc) {
            IconButton(
                onClick = onExpand,
                modifier = Modifier
                    .size(48.dp)
                    .amaradioFocusHover(shape = CircleShape)
                    .clearAndSetSemantics { contentDescription = expandDesc },
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .amaradioFocusHover(shape = RoundedCornerShape(8.dp))
                    .clickable(role = Role.Button, onClickLabel = expandDesc, onClick = onExpand)
                    .padding(4.dp),
                contentAlignment = Alignment.Center,
            ) {
                TrackOrStationArtwork(
                    artUrl = activeArtUrl,
                    stationName = station?.Name ?: "",
                    stationUuid = station?.StationUuid ?: "",
                    stationIconUrl = station?.IconUrl,
                    modifier = Modifier.fillMaxSize(),
                    cornerRadius = 6.dp,
                )
            }

            AmaradioTooltip(text = "$playPauseDesc (Space)", above = true) {
                IconButton(
                    onClick = { playerViewModel.togglePlayPause() },
                    modifier = Modifier
                        .size(48.dp)
                        .amaradioFocusHover(shape = CircleShape)
                        .clearAndSetSemantics { contentDescription = playPauseDesc },
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Default.PauseCircle else Icons.Default.PlayCircle,
                        contentDescription = null,
                        modifier = Modifier.size(36.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}


/**
 * Unmerged polite live-region mounted once at app level so TalkBack / Jieshuo automatically
 * announce station playback errors and lost-connection reconnect warnings once without
 * repeating live bandwidth updates or track metadata changes.
 */
@Composable
fun PlaybackStatusLiveRegion(
    uiState: PlayerViewModel.PlayerUiState
) {
    val stationName = uiState.currentStation?.Name?.trim().orEmpty()
    val alertText = when {
        uiState.playState == PlayState.Error -> {
            val msg = stringResource(uiState.errorMessageResId ?: R.string.error_station_load)
            if (stationName.isNotEmpty()) "$stationName: $msg" else msg
        }
        uiState.playState == PlayState.PrePlaying && uiState.warningMessageResId != null -> {
            val msg = stringResource(uiState.warningMessageResId)
            if (stationName.isNotEmpty()) "$stationName: $msg" else msg
        }
        else -> ""
    }

    Box(
        modifier = Modifier
            .size(0.dp)
            .semantics {
                liveRegion = LiveRegionMode.Polite
                if (alertText.isNotEmpty()) {
                    contentDescription = alertText
                }
            }
    )
}

@Composable
fun PlayerStatusRow(
    playState: PlayState,
    bandwidthFlow: StateFlow<String>,
    errorMessageResId: Int? = null,
    warningMessageResId: Int? = null,
    maxLines: Int = 1
) {
    val statusPrefix = stringResource(R.string.player_info_status)
    val errorColor = Color(0xFFF44336)
    val playingColor = Color(0xFF4CAF50)

    when {
        playState == PlayState.Error -> {
            val errorText = stringResource(errorMessageResId ?: R.string.error_station_load)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .wrapContentHeight()
                    .clearAndSetSemantics {
                        contentDescription = "$statusPrefix$errorText"
                    }
            ) {
                Icon(
                    imageVector = Icons.Default.Error,
                    contentDescription = null,
                    tint = errorColor,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = errorText,
                    color = errorColor,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = maxLines,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        playState == PlayState.PrePlaying && warningMessageResId != null -> {
            val warningText = stringResource(warningMessageResId)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .wrapContentHeight()
                    .clearAndSetSemantics {
                        contentDescription = "$statusPrefix$warningText"
                    }
            ) {
                Icon(
                    imageVector = Icons.Default.Warning,
                    contentDescription = null,
                    tint = AmaradioAmber,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = warningText,
                    color = AmaradioAmber,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = maxLines,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        playState == PlayState.PrePlaying -> {
            val connectingText = stringResource(R.string.notify_pre_play)
            val bandwidth by bandwidthFlow.collectAsStateWithLifecycle()
            val hasBandwidth = bandwidth.isNotEmpty() && bandwidth != "0.0 kB/s"
            val displayText = if (hasBandwidth) {
                "$connectingText · $bandwidth"
            } else {
                connectingText
            }
            val spokenText = if (hasBandwidth) {
                "$statusPrefix$connectingText, $bandwidth"
            } else {
                "$statusPrefix$connectingText"
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .wrapContentHeight()
                    .clearAndSetSemantics {
                        contentDescription = spokenText
                    }
            ) {
                Text(
                    text = displayText,
                    color = AmaradioAmber,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        playState == PlayState.Playing -> {
            val playingText = stringResource(R.string.notify_play)
            val bandwidth by bandwidthFlow.collectAsStateWithLifecycle()
            val displayText = if (bandwidth.isNotEmpty()) {
                "$playingText · $bandwidth"
            } else {
                playingText
            }
            val spokenText = if (bandwidth.isNotEmpty()) {
                "$statusPrefix$playingText, $bandwidth"
            } else {
                "$statusPrefix$playingText"
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .wrapContentHeight()
                    .clearAndSetSemantics {
                        contentDescription = spokenText
                    }
            ) {
                Text(
                    text = displayText,
                    color = playingColor,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        playState == PlayState.Paused -> {
            val pausedText = stringResource(R.string.notify_paused)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .wrapContentHeight()
                    .clearAndSetSemantics {
                        contentDescription = "$statusPrefix$pausedText"
                    }
            ) {
                Text(
                    text = pausedText,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        else -> {
            // Placeholder to keep the 4th row height stable during Idle
            Text(
                text = " ",
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.clearAndSetSemantics {}
            )
        }
    }
}
