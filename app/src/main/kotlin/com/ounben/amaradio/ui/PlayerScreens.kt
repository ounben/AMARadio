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
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.*
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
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
                                bandwidthFlow = viewModel.bandwidth,
                                errorMessageResId = uiState.errorMessageResId,
                                warningMessageResId = uiState.warningMessageResId,
                                maxLines = 1
                            )
                        }
                    }
                }

                // Right: Separate Focusable Play/Pause Button
                val playPauseDesc = stringResource(if (uiState.playState == PlayState.Playing || uiState.playState == PlayState.PrePlaying) R.string.detail_pause else R.string.detail_play)
                IconButton(
                    onClick = { viewModel.togglePlayPause() },
                    modifier = Modifier
                        .size(64.dp)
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FullPlayer(
    playerViewModel: PlayerViewModel,
    trackHistoryViewModel: TrackHistoryViewModel,
    onTrackClick: (TrackHistoryEntry) -> Unit
) {
    val uiState by playerViewModel.uiState.collectAsStateWithLifecycle()
    val tracks = trackHistoryViewModel.allHistoryPaged.collectAsLazyPagingItems()
    val context = LocalContext.current
    var trackInfoWithOptions by remember { mutableStateOf<String?>(null) }
    var showRemoveFavoriteDialog by remember { mutableStateOf(false) }
    var showCoverArtDialog by remember { mutableStateOf(false) }
    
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

    val pagerState = rememberPagerState(initialPage = 0, pageCount = { 2 })
    val coroutineScope = rememberCoroutineScope()
    val safeSelectedIndex = pagerState.currentPage.coerceIn(0, 1)

    val sharedPrefs = remember(context) {
        try {
            PreferenceManager.getDefaultSharedPreferences(context)
        } catch (_: Exception) {
            null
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
            val trackMenuClickLabel = stringResource(R.string.accessibility_menu)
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
                                    .clickable(
                                        role = Role.Button,
                                        onClickLabel = trackMenuClickLabel
                                    ) { trackInfoWithOptions = currentTrackInfo }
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
                    // Row 1: Station Name + top-aligned Track Options button
                    val fullStationName = station?.Name ?: ""
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top
                    ) {
                        Text(
                            text = fullStationName.ifBlank { " " },
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = AmaradioAmber,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Start,
                            modifier = Modifier
                                .weight(1f)
                                .then(if (fullStationName.isBlank()) Modifier.clearAndSetSemantics {} else Modifier)
                        )
                        if (currentTrackInfo.isNotEmpty()) {
                            Box(
                                modifier = Modifier
                                    .padding(start = 4.dp)
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .clickable(
                                        role = Role.Button,
                                        onClickLabel = trackMenuClickLabel
                                    ) { trackInfoWithOptions = currentTrackInfo }
                                    .clearAndSetSemantics {
                                        contentDescription = "$trackMenuClickLabel: $currentTrackInfo"
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                BoldMoreVertIcon(
                                    tint = AmaradioAmber,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }
                    }

                    // Row 2 & 3: Song Title + Artist (also tappable to open track options menu)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(
                                if (currentTrackInfo.isNotEmpty()) {
                                    Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable(
                                            role = Role.Button,
                                            onClickLabel = trackMenuClickLabel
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

            // Tags
            if (station != null && station.TagsAll.isNotEmpty()) {
                Spacer(modifier = Modifier.height(12.dp))
                val tags = remember(station.TagsAll) { 
                    station.TagsAll.split(",").map { it.trim() }.filter { it.isNotEmpty() } 
                }
                
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Start
                ) {
                    tags.take(8).forEach { tag ->
                        Surface(
                            modifier = Modifier.padding(end = 6.dp, bottom = 6.dp),
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                        ) {
                            Text(
                                text = tag,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        // AMARadio Tabs: Track History -> Album Cover
        HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outline)
        SecondaryTabRow(
            selectedTabIndex = safeSelectedIndex,
            containerColor = MaterialTheme.colorScheme.secondary,
            contentColor = MaterialTheme.colorScheme.onSecondary,
            indicator = {
                TabRowDefaults.SecondaryIndicator(
                    Modifier.tabIndicatorOffset(safeSelectedIndex),
                    color = MaterialTheme.colorScheme.primary
                )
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
                        fontWeight = if (safeSelectedIndex == 0) FontWeight.Bold else FontWeight.Normal,
                        color = if (safeSelectedIndex == 0) AmaradioAmber else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            )
            Tab(
                selected = safeSelectedIndex == 1,
                onClick = { coroutineScope.launch { pagerState.animateScrollToPage(1) } },
                text = {
                    Text(
                        text = stringResource(R.string.tab_player_art),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontWeight = if (safeSelectedIndex == 1) FontWeight.Bold else FontWeight.Normal,
                        color = if (safeSelectedIndex == 1) AmaradioAmber else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            )
        }

        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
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
                            .padding(horizontal = 24.dp, vertical = 16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        val isCoverArtOff = coverArtProvider == CoverArtProvider.OFF
                        val trackOptionsButtonDesc = if (currentTrackInfo.isNotEmpty()) {
                            "${stringResource(R.string.accessibility_menu)}: $currentTrackInfo"
                        } else {
                            stringResource(R.string.accessibility_menu)
                        }
                        if (isCoverArtOff) {
                            val availableArtHeight = (maxHeight - 92.dp).coerceAtLeast(100.dp)
                            val artSize = minOf(maxWidth, availableArtHeight).coerceIn(100.dp, 300.dp)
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
                                                    .clickable(
                                                        role = Role.Button,
                                                        onClickLabel = stringResource(R.string.accessibility_menu)
                                                    ) { trackInfoWithOptions = currentTrackInfo }
                                                    .clearAndSetSemantics {
                                                        contentDescription = trackOptionsButtonDesc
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
                                    Box(modifier = Modifier.fillMaxSize()) {
                                        TrackOrStationArtwork(
                                            artUrl = activeArtUrl,
                                            stationName = station?.Name ?: "",
                                            stationUuid = station?.StationUuid ?: "",
                                            stationIconUrl = station?.IconUrl,
                                            cornerRadius = 12.dp,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                        if (currentTrackInfo.isNotEmpty()) {
                                            Surface(
                                                modifier = Modifier
                                                    .align(Alignment.TopEnd)
                                                    .padding(8.dp)
                                                    .size(48.dp),
                                                shape = CircleShape,
                                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                                tonalElevation = 0.dp
                                            ) {
                                                Box(
                                                    modifier = Modifier.fillMaxSize(),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    BoldMoreVertIcon(
                                                        tint = AmaradioAmber,
                                                        modifier = Modifier.size(26.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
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
                            val artSize = minOf(maxWidth, maxHeight).coerceIn(140.dp, 360.dp)
                            Surface(
                                modifier = Modifier
                                    .size(artSize)
                                    .then(
                                        if (currentTrackInfo.isNotEmpty()) {
                                            Modifier
                                                .clip(RoundedCornerShape(12.dp))
                                                .clickable(
                                                    role = Role.Button,
                                                    onClickLabel = stringResource(R.string.accessibility_menu)
                                                ) { trackInfoWithOptions = currentTrackInfo }
                                                .clearAndSetSemantics {
                                                    contentDescription = trackOptionsButtonDesc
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
                                Box(modifier = Modifier.fillMaxSize()) {
                                    TrackOrStationArtwork(
                                        artUrl = activeArtUrl,
                                        stationName = station?.Name ?: "",
                                        stationUuid = station?.StationUuid ?: "",
                                        stationIconUrl = station?.IconUrl,
                                        cornerRadius = 12.dp,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    if (currentTrackInfo.isNotEmpty()) {
                                        Surface(
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .padding(8.dp)
                                                .size(48.dp),
                                            shape = CircleShape,
                                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                            tonalElevation = 0.dp
                                        ) {
                                            Box(
                                                modifier = Modifier.fillMaxSize(),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                BoldMoreVertIcon(
                                                    tint = AmaradioAmber,
                                                    modifier = Modifier.size(26.dp)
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

                IconButton(
                    onClick = { playerViewModel.skipToPrevious() },
                    modifier = Modifier.clearAndSetSemantics { contentDescription = prevDesc }
                ) {
                    Icon(
                        imageVector = Icons.Default.SkipPrevious,
                        contentDescription = null,
                        modifier = Modifier.size(32.dp),
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }

                IconButton(
                    onClick = { playerViewModel.togglePlayPause() },
                    modifier = Modifier
                        .size(64.dp)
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

                IconButton(
                    onClick = { playerViewModel.skipToNext() },
                    modifier = Modifier.clearAndSetSemantics { contentDescription = nextDesc }
                ) {
                    Icon(
                        imageVector = Icons.Default.SkipNext,
                        contentDescription = null,
                        modifier = Modifier.size(32.dp),
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }

                // Record Button (🔴 / 🛑) with Timer Selection
                com.ounben.amaradio.recorder.RecordButtonWithTimer(
                    currentStation = station,
                    iconSize = 28.dp
                )

                IconButton(
                    onClick = {
                        if (uiState.isFavorite) {
                            showRemoveFavoriteDialog = true
                        } else {
                            playerViewModel.toggleFavorite()
                        }
                    },
                    modifier = Modifier.clearAndSetSemantics { contentDescription = favDesc }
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

    if (showCoverArtDialog) {
        CoverArtSettingsDialog(onDismiss = { showCoverArtDialog = false })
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
    modifier: Modifier = Modifier
) {
    val uiState by playerViewModel.uiState.collectAsStateWithLifecycle()
    val historyFlow = remember(trackHistoryViewModel) { trackHistoryViewModel.allHistoryPaged }
    val tracks = historyFlow.collectAsLazyPagingItems()
    var trackInfoWithOptions by remember { mutableStateOf<String?>(null) }
    var showRemoveFavoriteDialog by remember { mutableStateOf(false) }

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
                val sideTrackMenuClickLabel = stringResource(R.string.accessibility_menu)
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
                                        .clickable(
                                            role = Role.Button,
                                            onClickLabel = sideTrackMenuClickLabel
                                        ) { trackInfoWithOptions = currentTrackInfo }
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
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Left-aligned text with titleLarge typography across all lines in landscape side player
                val sideStationName = station?.Name ?: ""
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top
                ) {
                    Text(
                        text = sideStationName.ifBlank { " " },
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = AmaradioAmber,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Start,
                        modifier = Modifier
                            .weight(1f)
                            .then(if (sideStationName.isBlank()) Modifier.clearAndSetSemantics {} else Modifier)
                    )
                    if (currentTrackInfo.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .padding(start = 4.dp)
                                .size(28.dp)
                                .clip(CircleShape)
                                .clickable(
                                    role = Role.Button,
                                    onClickLabel = sideTrackMenuClickLabel
                                ) { trackInfoWithOptions = currentTrackInfo }
                                .clearAndSetSemantics {
                                    contentDescription = "$sideTrackMenuClickLabel: $currentTrackInfo"
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            BoldMoreVertIcon(
                                tint = AmaradioAmber,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (currentTrackInfo.isNotEmpty()) {
                                Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable(
                                        role = Role.Button,
                                        onClickLabel = sideTrackMenuClickLabel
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
                Box(modifier = Modifier.padding(top = 4.dp), contentAlignment = Alignment.CenterStart) {
                    PlayerStatusRow(
                        playState = uiState.playState,
                        bandwidthFlow = playerViewModel.bandwidth,
                        errorMessageResId = uiState.errorMessageResId,
                        warningMessageResId = uiState.warningMessageResId,
                        maxLines = 2
                    )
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

            // Controls: still comfortable touch targets (>= 44dp), but compact enough for small panels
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

                IconButton(
                    onClick = { playerViewModel.skipToPrevious() },
                    modifier = Modifier
                        .size(48.dp)
                        .clearAndSetSemantics { contentDescription = prevDesc }
                ) {
                    Icon(
                        imageVector = Icons.Default.SkipPrevious,
                        contentDescription = null,
                        modifier = Modifier.size(36.dp),
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }

                IconButton(
                    onClick = { playerViewModel.togglePlayPause() },
                    modifier = Modifier
                        .size(72.dp)
                        .clearAndSetSemantics { contentDescription = playPauseDesc }
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Default.PauseCircle else Icons.Default.PlayCircle,
                        contentDescription = null,
                        modifier = Modifier.size(60.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }

                IconButton(
                    onClick = { playerViewModel.skipToNext() },
                    modifier = Modifier
                        .size(48.dp)
                        .clearAndSetSemantics { contentDescription = nextDesc }
                ) {
                    Icon(
                        imageVector = Icons.Default.SkipNext,
                        contentDescription = null,
                        modifier = Modifier.size(36.dp),
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }

                // Record Button (🔴 / 🛑) with Timer Selection
                com.ounben.amaradio.recorder.RecordButtonWithTimer(
                    currentStation = station,
                    iconSize = 26.dp
                )

                IconButton(
                    onClick = {
                        // Same as FullPlayer: removing a favourite asks for confirmation
                        if (uiState.isFavorite) {
                            showRemoveFavoriteDialog = true
                        } else {
                            playerViewModel.toggleFavorite()
                        }
                    },
                    modifier = Modifier
                        .size(44.dp)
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
}

@Composable
private fun BoldMoreVertIcon(
    tint: Color,
    modifier: Modifier = Modifier
) {
    androidx.compose.foundation.Canvas(modifier = modifier) {
        val radius = size.minDimension * (2.9f / 24f)
        val cx = size.width / 2f
        val topY = size.height * (4.5f / 24f)
        val midY = size.height * 0.5f
        val botY = size.height * (19.5f / 24f)
        drawCircle(color = tint, radius = radius, center = androidx.compose.ui.geometry.Offset(cx, topY))
        drawCircle(color = tint, radius = radius, center = androidx.compose.ui.geometry.Offset(cx, midY))
        drawCircle(color = tint, radius = radius, center = androidx.compose.ui.geometry.Offset(cx, botY))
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
