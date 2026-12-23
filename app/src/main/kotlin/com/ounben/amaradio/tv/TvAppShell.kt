package com.ounben.amaradio.tv

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.preference.PreferenceManager
import com.ounben.amaradio.AMARadioApp
import com.ounben.amaradio.R
import com.ounben.amaradio.audio.DynamicRangeCompressionMode
import com.ounben.amaradio.database.AMARadioDatabase
import com.ounben.amaradio.database.toDataStation
import com.ounben.amaradio.history.TrackHistoryViewModel
import com.ounben.amaradio.players.PlayState
import com.ounben.amaradio.recorder.RecordManager
import com.ounben.amaradio.recorder.schedule.isRecordingFeatureEnabled
import com.ounben.amaradio.station.DataRadioStation
import com.ounben.amaradio.ui.CustomStationsViewModel
import com.ounben.amaradio.ui.FilterViewModel
import com.ounben.amaradio.ui.LocalManagerType
import com.ounben.amaradio.ui.LocalStationsViewModel
import com.ounben.amaradio.ui.LocalStationsViewModelFactory
import com.ounben.amaradio.ui.MainViewModel
import com.ounben.amaradio.ui.PlayerStatusRow
import com.ounben.amaradio.ui.PlayerViewModel
import com.ounben.amaradio.ui.SearchViewModel
import com.ounben.amaradio.ui.ServerInfoViewModel
import com.ounben.amaradio.ui.SettingsViewModel
import com.ounben.amaradio.ui.StationsViewModel
import com.ounben.amaradio.ui.TrackOrStationArtwork
import com.ounben.amaradio.ui.showAppToast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class TvDestination(
    val titleRes: Int,
    val icon: ImageVector
) {
    DISCOVER(R.string.nav_item_stations, Icons.Default.Radio),
    SEARCH(R.string.action_search, Icons.Default.Search),
    FAVORITES(R.string.nav_item_starred, Icons.Default.Star),
    HISTORY(R.string.nav_item_history, Icons.Default.History),
    RECORDINGS(R.string.tab_recordings, Icons.Filled.RadioButtonChecked),
    SETTINGS(R.string.nav_item_settings, Icons.Default.Settings)
}

private data class TvStationContextRequest(
    val station: DataRadioStation,
    val extraRemoveLabel: String? = null,
    val onExtraRemove: (() -> Unit)? = null
)

@Composable
fun TvAppShell(
    playerViewModel: PlayerViewModel,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
    onExitApp: () -> Unit
) {
    val context = LocalContext.current
    val app = context.applicationContext as AMARadioApp
    val scope = rememberCoroutineScope()

    // Reuse existing AMARadio ViewModels & Repositories (zero duplicate data layer)
    val mainViewModel: MainViewModel = viewModel()
    val stationsViewModel: StationsViewModel = viewModel(key = "tv_local_stations")
    val filterViewModel: FilterViewModel = viewModel()
    val searchViewModel: SearchViewModel = viewModel()
    val settingsViewModel: SettingsViewModel = viewModel()
    val serverInfoViewModel: ServerInfoViewModel = viewModel()
    val trackHistoryViewModel: TrackHistoryViewModel = viewModel()
    val customStationsViewModel: CustomStationsViewModel = viewModel()
    val favoritesViewModel: LocalStationsViewModel = viewModel(
        key = "tv_starred",
        factory = LocalStationsViewModelFactory(app, LocalManagerType.FAVOURITES)
    )
    val historyViewModel: LocalStationsViewModel = viewModel(
        key = "tv_history",
        factory = LocalStationsViewModelFactory(app, LocalManagerType.HISTORY)
    )

    val mainState by mainViewModel.uiState.collectAsStateWithLifecycle()
    val playerState by playerViewModel.uiState.collectAsStateWithLifecycle()
    val bandwidth by playerViewModel.bandwidth.collectAsStateWithLifecycle()
    val playerWarning by playerViewModel.warningMessage.collectAsStateWithLifecycle()
    val settingsState by settingsViewModel.uiState.collectAsStateWithLifecycle()

    val showRecorder = remember(context) { isRecordingFeatureEnabled(context) }
    val recordManager = remember(context) { RecordManager.getInstance(context) }
    val recState by recordManager.recordingState.collectAsStateWithLifecycle()

    LaunchedEffect(playerWarning) {
        playerWarning?.let { msgRes ->
            showAppToast(context, msgRes, Toast.LENGTH_LONG)
            playerViewModel.clearWarning()
        }
    }

    val initialDestination = remember(settingsState.startupAction) {
        when (settingsState.startupAction) {
            "favorites" -> TvDestination.FAVORITES
            "history" -> TvDestination.HISTORY
            else -> TvDestination.DISCOVER
        }
    }

    var currentDestination by rememberSaveable { mutableStateOf(initialDestination) }
    var discoverResetTrigger by rememberSaveable { mutableIntStateOf(0) }
    var isFocusInRail by remember { mutableStateOf(true) }
    var lastBackPressMs by remember { mutableLongStateOf(0L) }

    val tvPrefs = remember(context) { PreferenceManager.getDefaultSharedPreferences(context) }
    var isStationGridView by rememberSaveable {
        mutableStateOf(
            runCatching { tvPrefs.getBoolean("tv_stations_grid_view", true) }.getOrDefault(true)
        )
    }
    val toggleStationGridView = {
        val next = !isStationGridView
        isStationGridView = next
        runCatching { tvPrefs.edit().putBoolean("tv_stations_grid_view", next).apply() }
        Unit
    }

    // Shared overlays & context dialogs
    var contextRequest by remember { mutableStateOf<TvStationContextRequest?>(null) }
    var stationToAssignPlaylists by remember { mutableStateOf<DataRadioStation?>(null) }
    var shareTrackTarget by remember { mutableStateOf<TvTrackShareTarget?>(null) }
    var showSleepTimerDialog by rememberSaveable { mutableStateOf(false) }
    var showVolumeAudioDialog by rememberSaveable { mutableStateOf(false) }
    var showFullscreenPlayer by rememberSaveable { mutableStateOf(false) }
    var showEqualizerDialog by rememberSaveable { mutableStateOf(false) }
    var showDrcDialog by rememberSaveable { mutableStateOf(false) }
    var showStationGainDialog by rememberSaveable { mutableStateOf(false) }

    val allPlaylistItems by app.favoriteListManager.allItemsFlow.collectAsStateWithLifecycle()
    val isCurrentStationInAnyPlaylist = remember(playerState.currentStation?.StationUuid, allPlaylistItems) {
        val uuid = playerState.currentStation?.StationUuid ?: return@remember false
        allPlaylistItems.any { it.stationUuid == uuid }
    }

    fun openCurrentTrackShare() {
        val station = playerState.currentStation
        val liveInfo = playerState.liveInfo
        val songTitle = liveInfo.track.ifBlank { liveInfo.title }.trim()
        val artistName = if (liveInfo.track.isNotBlank()) liveInfo.artist.trim() else ""
        if (station == null && songTitle.isBlank() && artistName.isBlank()) return
        val artUrl = liveInfo.artUrl.ifBlank { liveInfo.streamArtUrl }.ifBlank { null }
        shareTrackTarget = TvTrackShareTarget(
            trackTitle = songTitle.ifBlank { station?.Name ?: "" },
            artist = artistName,
            stationName = station?.Name ?: "",
            stationUuid = station?.StationUuid ?: "",
            stationIconUrl = station?.IconUrl,
            artUrl = artUrl
        )
    }

    // Explicit FocusRequesters for deterministic 10-foot D-Pad navigation
    val railFocusRequesters = remember { TvDestination.entries.associateWith { FocusRequester() } }
    val contentFocusRequester = remember { FocusRequester() }
    val contentPaneFocusRequester = remember { FocusRequester() }
    val nowPlayingFocusRequester = remember { FocusRequester() }

    val activeRailFocusRequester = railFocusRequesters[currentDestination] ?: remember { FocusRequester() }
    var wasFullscreenPlayer by remember { mutableStateOf(false) }
    var focusContentTrigger by remember { mutableIntStateOf(0) }
    var focusContentFresh by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (!runCatching { activeRailFocusRequester.requestFocus() }.getOrDefault(false)) {
            withFrameNanos { }
            runCatching { activeRailFocusRequester.requestFocus() }
        }
    }

    LaunchedEffect(currentDestination, focusContentTrigger) {
        if (focusContentTrigger > 0) {
            withFrameNanos { }
            val moved = if (focusContentFresh) {
                runCatching { contentFocusRequester.requestFocus() }.getOrDefault(false) ||
                    runCatching { contentPaneFocusRequester.requestFocus() }.getOrDefault(false)
            } else {
                runCatching { contentPaneFocusRequester.requestFocus() }.getOrDefault(false) ||
                    runCatching { contentFocusRequester.requestFocus() }.getOrDefault(false)
            }
            if (!moved) {
                withFrameNanos { }
                if (!runCatching { contentPaneFocusRequester.requestFocus() }.getOrDefault(false)) {
                    runCatching { contentFocusRequester.requestFocus() }
                }
            }
            focusContentFresh = false
        }
    }

    LaunchedEffect(showFullscreenPlayer) {
        if (showFullscreenPlayer) {
            wasFullscreenPlayer = true
        } else if (wasFullscreenPlayer) {
            wasFullscreenPlayer = false
            runCatching { nowPlayingFocusRequester.requestFocus() }
        }
    }

    fun performShuffle() {
        scope.launch(Dispatchers.IO) {
            val currentUuid = playerState.currentStation?.StationUuid
            val picked = try {
                val dao = AMARadioDatabase.getDatabase(context).stationDao()
                if (!currentUuid.isNullOrBlank()) {
                    dao.getRandomStationExcluding(currentUuid) ?: dao.getRandomStation()
                } else {
                    dao.getRandomStation()
                }?.toDataStation()
            } catch (_: Throwable) {
                null
            }
            if (picked != null) {
                withContext(Dispatchers.Main) {
                    playerViewModel.play(picked)
                    showAppToast(context, picked.Name)
                }
            }
        }
    }

    // Back navigation hierarchy:
    // 1. Overlays / dialogs have their own BackHandlers or onDismissRequest.
    // 2. If focus is in content or Now Playing -> move focus cleanly back to the Left Navigation Rail.
    // 3. If focus is already in the Rail -> switch to Discover, or double-press Back to exit cleanly.
    BackHandler(enabled = !showFullscreenPlayer) {
        if (!isFocusInRail) {
            runCatching { activeRailFocusRequester.requestFocus() }
        } else if (currentDestination != TvDestination.DISCOVER) {
            currentDestination = TvDestination.DISCOVER
            runCatching { railFocusRequesters[TvDestination.DISCOVER]?.requestFocus() }
        } else {
            val now = System.currentTimeMillis()
            if (now - lastBackPressMs < 2000L) {
                onExitApp()
            } else {
                lastBackPressMs = now
                showAppToast(context, R.string.alert_press_back_to_exit)
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = TvOverscanHorizontal, vertical = TvOverscanVertical)
        ) {
            // Main 2-Pane TV Workspace: Left Navigation Rail + Content Area
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                // --- LEFT NAVIGATION RAIL ---
                Column(
                    modifier = Modifier
                        .width(240.dp)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(6.dp))
                        .background(MaterialTheme.colorScheme.surface)
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(6.dp))
                        .padding(10.dp)
                        .onFocusChanged { isFocusInRail = it.hasFocus },
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    // Compact Brand Header
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Image(
                            painter = painterResource(R.drawable.ic_cat_face),
                            contentDescription = null,
                            modifier = Modifier
                                .size(28.dp)
                                .clip(RoundedCornerShape(4.dp))
                        )
                        Text(
                            text = "AMARadio",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1
                        )
                        Text(
                            text = "TV",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                    // Scrollable Destinations List (never clips bottom Shuffle button)
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        TvDestination.entries.forEach { dest ->
                            val railRequester = railFocusRequesters.getValue(dest)
                            val label = if (dest == TvDestination.RECORDINGS && !showRecorder) {
                                stringResource(R.string.nav_item_add_sleep)
                            } else {
                                stringResource(dest.titleRes)
                            }
                            val isDestSelected = currentDestination == dest
                            TvFocusableSurface(
                                onClick = {
                                    val switchingDestination = currentDestination != dest
                                    if (dest == TvDestination.DISCOVER && currentDestination == TvDestination.DISCOVER) {
                                        discoverResetTrigger++
                                    }
                                    currentDestination = dest
                                    focusContentFresh = switchingDestination || dest == TvDestination.DISCOVER || dest == TvDestination.SEARCH
                                    focusContentTrigger++
                                },
                                selected = isDestSelected,
                                shape = RoundedCornerShape(4.dp),
                                unfocusedColor = MaterialTheme.colorScheme.surface,
                                selectedColor = MaterialTheme.colorScheme.surface,
                                focusedColor = MaterialTheme.colorScheme.surface,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(railRequester)
                                    .focusProperties {
                                        end = contentPaneFocusRequester
                                    }
                            ) { _ ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = if (dest == TvDestination.RECORDINGS && !showRecorder) Icons.Outlined.Bedtime else dest.icon,
                                        contentDescription = null,
                                        modifier = Modifier.size(20.dp),
                                        tint = if (isDestSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = if (isDestSelected) FontWeight.Bold else FontWeight.Normal,
                                        color = if (isDestSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    // Bottom Rail Quick Action (Shuffle) - always fully visible & readable
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                    TvFocusableSurface(
                        onClick = { performShuffle() },
                        shape = RoundedCornerShape(4.dp),
                        unfocusedColor = MaterialTheme.colorScheme.surfaceContainer,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusProperties {
                                end = contentPaneFocusRequester
                                down = nowPlayingFocusRequester
                            }
                    ) { _ ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Shuffle,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(R.string.action_shuffle_play),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.width(18.dp))

                // --- ACTIVE CONTENT PANE ---
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                ) {
                    key(currentDestination) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .focusRequester(contentPaneFocusRequester)
                                .focusRestorer()
                                .focusGroup()
                        ) {
                            when (currentDestination) {
                                TvDestination.DISCOVER -> {
                                    TvDiscoverScreen(
                                        stationsViewModel = stationsViewModel,
                                        filterViewModel = filterViewModel,
                                        playingStationUuid = playerState.currentStation?.StationUuid,
                                        favoriteIds = mainState.favoriteIds,
                                        isGridView = isStationGridView,
                                        onToggleGridView = toggleStationGridView,
                                        localCountry = settingsState.localCountry,
                                        onSelectLocalCountry = { code ->
                                            settingsViewModel.updateString("settings_manual_country_code", code)
                                        },
                                        resetFeedTrigger = discoverResetTrigger,
                                        contentFocusRequester = contentFocusRequester,
                                        railFocusRequester = activeRailFocusRequester,
                                        onPlayStation = { playerViewModel.play(it) },
                                        onStationOptions = { station ->
                                            contextRequest = TvStationContextRequest(station = station)
                                        }
                                    )
                                }
                                TvDestination.SEARCH -> {
                                    TvSearchScreen(
                                        searchViewModel = searchViewModel,
                                        playingStationUuid = playerState.currentStation?.StationUuid,
                                        favoriteIds = mainState.favoriteIds,
                                        isGridView = isStationGridView,
                                        onToggleGridView = toggleStationGridView,
                                        contentFocusRequester = contentFocusRequester,
                                        railFocusRequester = activeRailFocusRequester,
                                        onPlayStation = { playerViewModel.play(it) },
                                        onStationOptions = { station ->
                                            contextRequest = TvStationContextRequest(station = station)
                                        }
                                    )
                                }
                                TvDestination.FAVORITES -> {
                                    TvFavoritesScreen(
                                        favoritesViewModel = favoritesViewModel,
                                        customStationsViewModel = customStationsViewModel,
                                        playingStationUuid = playerState.currentStation?.StationUuid,
                                        favoriteIds = mainState.favoriteIds,
                                        isGridView = isStationGridView,
                                        onToggleGridView = toggleStationGridView,
                                        contentFocusRequester = contentFocusRequester,
                                        railFocusRequester = activeRailFocusRequester,
                                        onPlayStation = { playerViewModel.play(it) },
                                        onStationOptions = { station, extraLabel, extraAction ->
                                            contextRequest = TvStationContextRequest(station, extraLabel, extraAction)
                                        }
                                    )
                                }
                                TvDestination.HISTORY -> {
                                    TvHistoryScreen(
                                        historyViewModel = historyViewModel,
                                        trackHistoryViewModel = trackHistoryViewModel,
                                        playingStationUuid = playerState.currentStation?.StationUuid,
                                        favoriteIds = mainState.favoriteIds,
                                        isGridView = isStationGridView,
                                        onToggleGridView = toggleStationGridView,
                                        contentFocusRequester = contentFocusRequester,
                                        railFocusRequester = activeRailFocusRequester,
                                        onPlayStation = { playerViewModel.play(it) },
                                        onStationOptions = { station, extraLabel, extraAction ->
                                            contextRequest = TvStationContextRequest(station, extraLabel, extraAction)
                                        }
                                    )
                                }
                                TvDestination.RECORDINGS -> {
                                    TvRecordingsAndTimersScreen(
                                        showRecorder = showRecorder,
                                        currentStation = playerState.currentStation,
                                        sleepTimerRemainingMinutes = playerState.sleepTimerRemainingMinutes,
                                        contentFocusRequester = contentFocusRequester,
                                        railFocusRequester = activeRailFocusRequester,
                                        onOpenSleepTimer = { showSleepTimerDialog = true }
                                    )
                                }
                                TvDestination.SETTINGS -> {
                                    TvSettingsScreen(
                                        settingsViewModel = settingsViewModel,
                                        serverInfoViewModel = serverInfoViewModel,
                                        filterViewModel = filterViewModel,
                                        currentStation = playerState.currentStation,
                                        contentFocusRequester = contentFocusRequester,
                                        railFocusRequester = activeRailFocusRequester,
                                        onExportBackup = onExportBackup,
                                        onImportBackup = onImportBackup
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // --- PERSISTENT BOTTOM MINI-PLAYER (Standard AMARadio MiniPlayer style, borderless) ---
            TvNowPlayingBar(
                playerState = playerState,
                bandwidthFlow = playerViewModel.bandwidth,
                showRecorder = showRecorder,
                isRecording = recState.isRecording,
                isInPlaylist = isCurrentStationInAnyPlaylist,
                nowPlayingFocusRequester = nowPlayingFocusRequester,
                onPrevious = { playerViewModel.skipToPrevious() },
                onPlayPause = { playerViewModel.togglePlayPause() },
                onNext = { playerViewModel.skipToNext() },
                onToggleFavorite = { playerViewModel.toggleFavorite() },
                onManagePlaylists = {
                    val station = playerState.currentStation ?: return@TvNowPlayingBar
                    stationToAssignPlaylists = station
                },
                onToggleRecord = {
                    val station = playerState.currentStation ?: return@TvNowPlayingBar
                    if (recState.isRecording) recordManager.stopRecording()
                    else recordManager.startRecording(station)
                },
                onShareTrack = { openCurrentTrackShare() },
                onOpenSleepTimer = { showSleepTimerDialog = true },
                onOpenVolumeAudio = { showVolumeAudioDialog = true },
                onExpandFullscreen = { showFullscreenPlayer = true }
            )
        }

        // Full-Screen 10-Foot Now Playing Overlay
        if (showFullscreenPlayer) {
            TvFullscreenNowPlayingOverlay(
                playerState = playerState,
                bandwidth = bandwidth,
                showRecorder = showRecorder,
                isRecording = recState.isRecording,
                isInPlaylist = isCurrentStationInAnyPlaylist,
                onPrevious = { playerViewModel.skipToPrevious() },
                onPlayPause = { playerViewModel.togglePlayPause() },
                onNext = { playerViewModel.skipToNext() },
                onToggleFavorite = { playerViewModel.toggleFavorite() },
                onManagePlaylists = {
                    val station = playerState.currentStation ?: return@TvFullscreenNowPlayingOverlay
                    stationToAssignPlaylists = station
                },
                onToggleRecord = {
                    val station = playerState.currentStation ?: return@TvFullscreenNowPlayingOverlay
                    if (recState.isRecording) recordManager.stopRecording()
                    else recordManager.startRecording(station)
                },
                onShareTrack = { openCurrentTrackShare() },
                onOpenSleepTimer = { showSleepTimerDialog = true },
                onOpenVolumeAudio = { showVolumeAudioDialog = true },
                onDismiss = { showFullscreenPlayer = false }
            )
        }
    }

    // --- SHARED TV DIALOGS ---
    stationToAssignPlaylists?.let { station ->
        TvAssignPlaylistsDialog(
            station = station,
            app = app,
            onDismiss = { stationToAssignPlaylists = null }
        )
    }

    shareTrackTarget?.let { target ->
        TvTrackShareDialog(
            target = target,
            onDismiss = { shareTrackTarget = null }
        )
    }

    contextRequest?.let { req ->
        val isFav = mainState.favoriteIds.contains(req.station.StationUuid)
        TvStationContextDialog(
            station = req.station,
            isFavorite = isFav,
            showRecorder = showRecorder,
            onPlay = { playerViewModel.play(req.station) },
            onToggleFavorite = {
                if (isFav) app.favouriteManager.remove(req.station.StationUuid)
                else app.favouriteManager.add(req.station)
            },
            extraRemoveLabel = req.extraRemoveLabel,
            onExtraRemove = req.onExtraRemove,
            onDismiss = { contextRequest = null }
        )
    }

    if (showSleepTimerDialog) {
        TvSleepTimerDialog(
            remainingMinutes = playerState.sleepTimerRemainingMinutes,
            onDismiss = { showSleepTimerDialog = false }
        )
    }

    if (showVolumeAudioDialog) {
        val drcMode = DynamicRangeCompressionMode.fromPrefValue(settingsState.dynamicRangeCompression)
        TvVolumeAndAudioDialog(
            currentStation = playerState.currentStation,
            volumeNormalizationEnabled = settingsState.volumeNormalization,
            drcMode = drcMode,
            onToggleNormalization = { enabled ->
                settingsViewModel.updateBoolean("settings_volume_normalization", enabled)
                app.stationAudioManager.setAutoNormalizationEnabled(enabled)
            },
            onOpenEqualizer = { showEqualizerDialog = true },
            onOpenDrc = { showDrcDialog = true },
            onOpenStationGain = { showStationGainDialog = true },
            onDismiss = { showVolumeAudioDialog = false }
        )
    }

    if (showEqualizerDialog) {
        TvEqualizerDialog(station = null, onDismiss = { showEqualizerDialog = false })
    }
    if (showDrcDialog) {
        TvDynamicRangeCompressionDialog(station = null, onDismiss = { showDrcDialog = false })
    }
    if (showStationGainDialog && playerState.currentStation != null) {
        TvStationGainDialog(station = playerState.currentStation!!, onDismiss = { showStationGainDialog = false })
    }
}

@Composable
private fun TvNowPlayingBar(
    playerState: PlayerViewModel.PlayerUiState,
    bandwidthFlow: StateFlow<String>,
    showRecorder: Boolean,
    isRecording: Boolean,
    isInPlaylist: Boolean,
    nowPlayingFocusRequester: FocusRequester,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onToggleFavorite: () -> Unit,
    onManagePlaylists: () -> Unit,
    onToggleRecord: () -> Unit,
    onShareTrack: () -> Unit,
    onOpenSleepTimer: () -> Unit,
    onOpenVolumeAudio: () -> Unit,
    onExpandFullscreen: () -> Unit
) {
    val station = playerState.currentStation
    val liveInfo = playerState.liveInfo
    val stationName = station?.Name ?: ""
    val songTitle = if (liveInfo.track.isNotEmpty()) liveInfo.track else if (liveInfo.title.isNotEmpty()) liveInfo.title else ""
    val artistName = if (liveInfo.track.isNotEmpty()) liveInfo.artist else ""
    val isActive = playerState.playState == PlayState.Playing || playerState.playState == PlayState.PrePlaying
    val activeArtUrl = if (isActive) {
        liveInfo.artUrl.ifBlank { null }
    } else null

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant)
    ) {
        HorizontalDivider(
            thickness = 1.dp,
            color = MaterialTheme.colorScheme.outline
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Left & Middle Area: Standard AMARadio 4-line MiniPlayer info (no border unless D-Pad focused)
            TvFocusableSurface(
                onClick = onExpandFullscreen,
                selected = false,
                showUnfocusedBorder = false,
                shape = RoundedCornerShape(4.dp),
                unfocusedColor = MaterialTheme.colorScheme.surfaceVariant,
                selectedColor = MaterialTheme.colorScheme.surfaceVariant,
                focusedColor = MaterialTheme.colorScheme.surfaceVariant,
                contentPadding = PaddingValues(3.dp),
                modifier = Modifier.weight(1f)
            ) { _ ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val artworkModifier = Modifier
                        .fillMaxHeight()
                        .aspectRatio(1f, matchHeightConstraintsFirst = true)

                    if (station != null) {
                        Box(modifier = artworkModifier, contentAlignment = Alignment.Center) {
                            TrackOrStationArtwork(
                                artUrl = activeArtUrl,
                                stationName = stationName,
                                stationUuid = station.StationUuid,
                                stationIconUrl = station.IconUrl,
                                modifier = Modifier.fillMaxSize(),
                                cornerRadius = 4.dp
                            )
                        }
                    } else {
                        Box(
                            modifier = artworkModifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Radio,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(12.dp))

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.Center
                    ) {
                        // Row 1: Station Name
                        Text(
                            text = stationName.ifBlank { stringResource(R.string.app_name) },
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        // Row 2: Song Title
                        Text(
                            text = songTitle.ifBlank { " " },
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        // Row 3: Artist
                        Text(
                            text = artistName.ifBlank { " " },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        // Row 4: Standard AMARadio Status Indicator
                        Box(
                            modifier = Modifier.padding(top = 2.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            PlayerStatusRow(
                                playState = playerState.playState,
                                bandwidthFlow = bandwidthFlow,
                                errorMessageResId = playerState.errorMessageResId,
                                warningMessageResId = playerState.warningMessageResId,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            // Right: Borderless Playback & Quick Action Buttons (only white D-Pad focus ring when focused)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                TvMiniPlayerIconButton(
                    icon = Icons.Default.SkipPrevious,
                    contentDescription = stringResource(R.string.action_skip_to_previous),
                    onClick = onPrevious
                )
                TvMiniPlayerIconButton(
                    icon = if (isActive) Icons.Default.PauseCircle else Icons.Default.PlayCircle,
                    contentDescription = stringResource(if (isActive) R.string.detail_pause else R.string.detail_play),
                    onClick = onPlayPause,
                    tint = MaterialTheme.colorScheme.primary,
                    size = 60.dp,
                    iconSize = 48.dp,
                    modifier = Modifier.focusRequester(nowPlayingFocusRequester)
                )
                TvMiniPlayerIconButton(
                    icon = Icons.Default.SkipNext,
                    contentDescription = stringResource(R.string.action_skip_to_next),
                    onClick = onNext
                )
                TvMiniPlayerIconButton(
                    icon = if (playerState.isFavorite) Icons.Filled.Star else Icons.Outlined.StarOutline,
                    contentDescription = stringResource(R.string.action_favorite),
                    onClick = onToggleFavorite,
                    tint = if (playerState.isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                )
                if (station != null) {
                    TvMiniPlayerIconButton(
                        icon = Icons.AutoMirrored.Filled.PlaylistAdd,
                        contentDescription = stringResource(R.string.favorite_list_assign_title),
                        onClick = onManagePlaylists,
                        tint = if (isInPlaylist) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                    )
                }
                if (showRecorder && station != null) {
                    TvMiniPlayerIconButton(
                        icon = if (isRecording) Icons.Filled.Stop else Icons.Filled.RadioButtonChecked,
                        contentDescription = stringResource(if (isRecording) R.string.action_stop_recording else R.string.action_record),
                        onClick = onToggleRecord,
                        tint = if (isRecording) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                    )
                }
                if (station != null || songTitle.isNotBlank() || artistName.isNotBlank()) {
                    TvMiniPlayerIconButton(
                        icon = Icons.Default.Share,
                        contentDescription = stringResource(R.string.detail_share),
                        onClick = onShareTrack
                    )
                }
                TvMiniPlayerIconButton(
                    icon = Icons.Outlined.Bedtime,
                    contentDescription = stringResource(R.string.nav_item_add_sleep),
                    onClick = onOpenSleepTimer,
                    tint = if (playerState.sleepTimerRemainingMinutes > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                )
                TvMiniPlayerIconButton(
                    icon = Icons.AutoMirrored.Filled.VolumeUp,
                    contentDescription = stringResource(R.string.fcast_volume),
                    onClick = onOpenVolumeAudio
                )
            }
        }
    }
}

@Composable
private fun TvMiniPlayerIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface,
    size: androidx.compose.ui.unit.Dp = 46.dp,
    iconSize: androidx.compose.ui.unit.Dp = 24.dp
) {
    TvFocusableSurface(
        onClick = onClick,
        selected = false,
        showUnfocusedBorder = false,
        shape = RoundedCornerShape(4.dp),
        unfocusedColor = MaterialTheme.colorScheme.surfaceVariant,
        selectedColor = MaterialTheme.colorScheme.surfaceVariant,
        focusedColor = MaterialTheme.colorScheme.surfaceVariant,
        contentPadding = PaddingValues(0.dp),
        modifier = modifier.size(size)
    ) { _ ->
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                modifier = Modifier.size(iconSize),
                tint = tint
            )
        }
    }
}
