package com.ounben.amaradio.ui

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.core.content.edit
import com.ounben.amaradio.Utils
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.*
import androidx.preference.PreferenceManager
import com.ounben.amaradio.AMARadioApp
import com.ounben.amaradio.R
import com.ounben.amaradio.players.PlayState
import com.ounben.amaradio.station.DataRadioStation
import com.ounben.amaradio.service.PlayerServiceUtil
import com.ounben.amaradio.history.TrackHistoryViewModel
import com.ounben.amaradio.recorder.RecordManager
import com.ounben.amaradio.recorder.RecordingStatusBar
import com.ounben.amaradio.database.toDataStation
import com.ounben.amaradio.favorites.FavoriteListHelper
import com.ounben.amaradio.database.user.AMARadioUserDatabase
import com.ounben.amaradio.database.AMARadioDatabase
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

sealed class Screen(val route: String, val titleRes: Int, val icon: androidx.compose.ui.graphics.vector.ImageVector) {
    object Stations : Screen("stations", R.string.nav_item_stations, Icons.Default.Radio)
    object Favourites : Screen("starred", R.string.nav_item_starred, Icons.Default.Star)
    object History : Screen("history", R.string.nav_item_history, Icons.Default.History)
    object Settings : Screen("settings", R.string.nav_item_settings, Icons.Default.Settings)
    object About : Screen("about", R.string.settings_about, Icons.Default.Info)
    object Statistics : Screen("statistics", R.string.settings_statistics, Icons.Default.BarChart)
    object Alarm : Screen("alarm", R.string.action_alarm, Icons.Default.Alarm)
    object ScheduledRecordings : Screen("scheduled_recordings", R.string.action_schedule_recording, Icons.Default.Schedule)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    onSaveM3U: () -> Unit,
    onLoadM3U: () -> Unit,
    onExportBackup: () -> Unit = {},
    onImportBackup: () -> Unit = {}
) {
    val navController = rememberNavController()
    val context = LocalContext.current
    val app = context.applicationContext as AMARadioApp
    
    val mainViewModel: MainViewModel = viewModel()
    val playerViewModel: PlayerViewModel = viewModel()
    val trackHistoryViewModel: TrackHistoryViewModel = viewModel()
    val searchViewModel: SearchViewModel = viewModel()
    val serverInfoViewModel: ServerInfoViewModel = viewModel()
    
    val mainUiState by mainViewModel.uiState.collectAsStateWithLifecycle()
    val playerUiState by playerViewModel.uiState.collectAsStateWithLifecycle()
    val searchUiState by searchViewModel.uiState.collectAsStateWithLifecycle()
    val playerWarning by playerViewModel.warningMessage.collectAsStateWithLifecycle()
    
    // Observe player warnings
    LaunchedEffect(playerWarning) {
        playerWarning?.let { msgRes ->
            showAppToast(context, msgRes, Toast.LENGTH_LONG)
            playerViewModel.clearWarning()
        }
    }

    var showSleepTimerDialog by rememberSaveable { mutableStateOf(false) }
    var showProxyDialog by rememberSaveable { mutableStateOf(false) }
    var showInAppEqualizerDialog by rememberSaveable { mutableStateOf(false) }
    val radioAlarmManager = remember(context) { com.ounben.amaradio.alarm.RadioAlarmManager.getInstance(context) }
    val hasActiveAlarm by remember(radioAlarmManager) {
        radioAlarmManager.alarms
            .map { list -> list.any { it.enabled } }
            .distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = false)
    val showRecorderFeature = remember(context) {
        com.ounben.amaradio.recorder.schedule.isRecordingFeatureEnabled(context)
    }
    val hasScheduledRecording by remember(showRecorderFeature) {
        if (showRecorderFeature) {
            com.ounben.amaradio.recorder.schedule.RecordingScheduleManager.getInstance(context)
                .schedules
                .map { list -> list.any { it.enabled } }
                .distinctUntilChanged()
        } else {
            flowOf(false)
        }
    }.collectAsStateWithLifecycle(initialValue = false)
    var showExportPlaylistDialog by rememberSaveable { mutableStateOf(false) }
    var showPlayerSelectorDialog by rememberSaveable { mutableStateOf<DataRadioStation?>(null) }
    var showDeleteConfirmDialog by rememberSaveable { mutableStateOf<Int?>(null) }
    var isPlayerExpanded by rememberSaveable { mutableStateOf(false) }
    val scrollNavigationController = remember { ScrollNavigationController() }
    val coroutineScope = rememberCoroutineScope()
    val playlistM3UActions = com.ounben.amaradio.favorites.rememberPlaylistM3UActions(
        askTargetWhenNoPlaylistId = true
    )
    
    val settingsViewModel: SettingsViewModel = viewModel()
    val filterViewModel: FilterViewModel = viewModel()
    val starredViewModel: LocalStationsViewModel = viewModel(key = "starred", factory = LocalStationsViewModelFactory(app, LocalManagerType.FAVOURITES))
    val historyViewModel: LocalStationsViewModel = viewModel(key = "history", factory = LocalStationsViewModelFactory(app, LocalManagerType.HISTORY))
    val settingsUiState by settingsViewModel.uiState.collectAsStateWithLifecycle()

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination
    val currentRoute = currentDestination?.route

    fun performShufflePlay() {
        coroutineScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            try {
                val stationToPlay: DataRadioStation? = when {
                    mainUiState.isSearching -> {
                        searchUiState.results.randomOrNull()
                    }
                    currentRoute == Screen.Favourites.route -> {
                        val favState = starredViewModel.uiState.value
                        val favStations = favState.filteredStations
                        val picked = favStations.randomOrNull()
                        if (picked != null) {
                            val selectedListId = favState.selectedListId
                            if (selectedListId != null) {
                                val isolated = favStations.map { s -> s.copy().apply { playableUrl = s.playableUrl } }
                                val queue = com.ounben.amaradio.InMemoryStationQueue(
                                    context,
                                    isolated,
                                    source = com.ounben.amaradio.service.PlaybackSource.SOURCE_FAVORITES,
                                    playlistId = selectedListId
                                )
                                isolated.find { it.StationUuid == picked.StationUuid }
                                    ?: picked.copy().apply {
                                        playableUrl = picked.playableUrl
                                        this.queue = queue
                                    }
                            } else {
                                picked.copy().apply {
                                    playableUrl = picked.playableUrl
                                    this.queue = app.favouriteManager
                                }
                            }
                        } else {
                            null
                        }
                    }
                    currentRoute == Screen.History.route -> {
                        historyViewModel.uiState.value.filteredStations.randomOrNull()
                    }
                    else -> {
                        val activeSubTab = mainUiState.stationsInitialTab
                        if (activeSubTab == 2) {
                            val filterState = filterViewModel.uiState.value
                            val currentFilterTab = filterState.tabs.getOrNull(filterState.selectedTabIndex)
                            val filterStations = currentFilterTab?.stations
                            if (!filterStations.isNullOrEmpty()) {
                                val picked = filterStations.randomOrNull()
                                if (picked != null) {
                                    val isolated = filterStations.map { s -> s.copy().apply { playableUrl = s.playableUrl } }
                                    val queue = com.ounben.amaradio.InMemoryStationQueue(
                                        context,
                                        isolated,
                                        source = com.ounben.amaradio.service.PlaybackSource.SOURCE_FILTER,
                                        filterId = currentFilterTab.id
                                    )
                                    isolated.find { it.StationUuid == picked.StationUuid }
                                        ?: picked.copy().apply {
                                            playableUrl = picked.playableUrl
                                            this.queue = queue
                                        }
                                } else {
                                    null
                                }
                            } else {
                                AMARadioDatabase.getDatabase(context).stationDao().getRandomStation()?.toDataStation()
                            }
                        } else {
                            AMARadioDatabase.getDatabase(context).stationDao().getRandomStation()?.toDataStation()
                        }
                    }
                }

                if (stationToPlay != null) {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                        if (sharedPrefHasExternalPlayer(context)) {
                            showPlayerSelectorDialog = stationToPlay
                        } else {
                            playerViewModel.play(stationToPlay)
                        }
                    }
                } else {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                        showAppToast(context, R.string.searchpreference_no_results)
                    }
                }
            } catch (t: Throwable) {
                android.util.Log.e("MainScreen", "Shuffle play failed", t)
            }
        }
    }

    // 1. Determine Initial Route (Startup Action)
    val startRoute = remember(settingsUiState.startupAction) {
        val action = settingsUiState.startupAction
        val validStartRoutes = setOf(Screen.Stations.route, Screen.Favourites.route, Screen.History.route)
        val lastRoute = try {
            val sharedPref = PreferenceManager.getDefaultSharedPreferences(context)
            val saved = sharedPref.getString("last_view_route", Screen.Stations.route) ?: Screen.Stations.route
            if (saved in validStartRoutes) saved else Screen.Stations.route
        } catch (t: Throwable) {
            android.util.Log.w("MainScreen", "Failed to read last_view_route", t)
            Screen.Stations.route
        }

        when (action) {
            "history" -> Screen.History.route
            "favorites" -> Screen.Favourites.route
            "stations" -> Screen.Stations.route
            "last" -> lastRoute
            else -> Screen.Stations.route
        }
    }

    // 2. Save Last View Route
    LaunchedEffect(currentRoute) {
        if (currentRoute != null &&
            currentRoute != Screen.About.route &&
            currentRoute != Screen.Statistics.route &&
            currentRoute != Screen.Alarm.route &&
            currentRoute != Screen.ScheduledRecordings.route &&
            currentRoute != Screen.Settings.route) {
            try {
                val sharedPref = PreferenceManager.getDefaultSharedPreferences(context)
                sharedPref.edit {
                    putString("last_view_route", currentRoute)
                }
            } catch (t: Throwable) {
                android.util.Log.w("MainScreen", "Failed to persist last_view_route", t)
            }
        }
    }

    // Fix: Identify if we are in Settings sub-screens
    val isSettingsSubScreen = currentRoute == Screen.About.route || currentRoute == Screen.Statistics.route
    val isSettingsActive = currentRoute == Screen.Settings.route || isSettingsSubScreen

    // Shared by the bottom navigation bar (portrait) and the navigation rail (landscape)
    val navItems = listOf(Screen.Stations, Screen.Favourites, Screen.History, Screen.Settings)

    fun isNavItemSelected(screen: Screen): Boolean =
        if (screen == Screen.Settings) isSettingsActive
        else currentDestination?.hierarchy?.any { it.route == screen.route } == true

    fun popTransientOverlayRoutes() {
        val current = navController.currentDestination?.route
        if (current == Screen.Alarm.route) {
            navController.popBackStack(Screen.Alarm.route, inclusive = true)
        } else if (current == Screen.ScheduledRecordings.route) {
            navController.popBackStack(Screen.ScheduledRecordings.route, inclusive = true)
        }
    }

    fun openScheduledRecordings() {
        if (!showRecorderFeature) return
        isPlayerExpanded = false
        if (mainUiState.isSearching) {
            mainViewModel.setSearchActive(false)
            searchViewModel.clearResults()
        }
        if (navController.currentDestination?.route == Screen.Alarm.route) {
            navController.popBackStack(Screen.Alarm.route, inclusive = true)
        }
        navController.navigate(Screen.ScheduledRecordings.route) {
            launchSingleTop = true
        }
    }

    fun onNavItemClick(screen: Screen) {
        isPlayerExpanded = false
        popTransientOverlayRoutes()
        val activeRoute = navController.currentDestination?.route
        val onSettingsSubScreen = activeRoute == Screen.About.route || activeRoute == Screen.Statistics.route
        if (screen == Screen.Settings && onSettingsSubScreen) {
            // Jump back to main settings if on sub-screen
            navController.popBackStack(Screen.Settings.route, false)
        } else {
            if (screen == Screen.Stations) mainViewModel.setStationsInitialTab(0)
            if (activeRoute != screen.route) {
                navController.navigate(screen.route) {
                    popUpTo(navController.graph.findStartDestination().id) {
                        saveState = true
                    }
                    launchSingleTop = true
                    restoreState = true
                }
            }
        }
    }

    BackHandler(enabled = isPlayerExpanded) { isPlayerExpanded = false }

    BackHandler(enabled = mainUiState.isSearching) {
        mainViewModel.setSearchActive(false)
        searchViewModel.clearResults()
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        // Landscape screens (car tablets, tablets, phones held sideways) use a wide layout:
        // navigation rail on the left and a permanent player column on the right, instead of
        // bottom bar + mini player, which together take almost half of a landscape screen's height.
        // maxWidth/maxHeight already include the app's own UI scale (see Theme.kt).
        val useWideLayout = maxWidth > maxHeight && maxWidth >= 560.dp
        val sidePanelWidth = (maxWidth * 0.36f).coerceIn(300.dp, 440.dp)
        val showSidePlayer = useWideLayout && playerUiState.currentStation != null

        // The expandable full-screen player is not used in the wide layout
        LaunchedEffect(useWideLayout) {
            if (useWideLayout) isPlayerExpanded = false
        }

        CompositionLocalProvider(
            LocalScrollNavigationController provides scrollNavigationController,
            com.ounben.amaradio.recorder.schedule.LocalOpenScheduledRecordings provides if (showRecorderFeature) {
                { openScheduledRecordings() }
            } else {
                null
            }
        ) {
        Scaffold(
            topBar = {
                MainTopBar(
                    isSearching = mainUiState.isSearching,
                    searchQuery = mainUiState.searchQuery,
                    isLoading = mainUiState.isLoading || searchUiState.isSearching,
                    onSearchQueryChange = { query -> 
                        mainViewModel.setSearchQuery(query)
                        searchViewModel.search(query)
                    },
                    onSearchToggle = { active -> 
                        if (active) {
                            isPlayerExpanded = false
                            if (mainUiState.searchQuery.isNotEmpty()) {
                                searchViewModel.search(mainUiState.searchQuery)
                            }
                        }
                        mainViewModel.setSearchActive(active)
                        if (!active) searchViewModel.clearResults()
                    },
                    onFilterClick = { 
                        isPlayerExpanded = false
                        mainViewModel.setStationsInitialTab(1)
                        popTransientOverlayRoutes()
                        if (navController.currentDestination?.route != Screen.Stations.route) {
                            navController.navigate(Screen.Stations.route) {
                                popUpTo(navController.graph.findStartDestination().id) {
                                    saveState = true
                                }
                                launchSingleTop = true
                                restoreState = true
                            }
                        }
                    },
                    onSleepTimerClick = { showSleepTimerDialog = true },
                    onDeleteClick = { 
                        showDeleteConfirmDialog = if (currentRoute == Screen.Favourites.route) R.string.alert_delete_favorites else R.string.alert_delete_history 
                    },
                    onViewToggleClick = { mainViewModel.toggleGridView() },
                    isGridView = mainUiState.isGridView,
                    sleepTimerRemainingMinutes = playerUiState.sleepTimerRemainingMinutes,
                    isDeleteVisible = currentRoute == Screen.Favourites.route || currentRoute == Screen.History.route,
                    deleteTitleRes = R.string.action_delete,
                    currentStation = playerUiState.currentStation,
                    hasActiveAlarm = hasActiveAlarm,
                    onAlarmClick = {
                        isPlayerExpanded = false
                        if (mainUiState.isSearching) {
                            mainViewModel.setSearchActive(false)
                            searchViewModel.clearResults()
                        }
                        if (navController.currentDestination?.route == Screen.ScheduledRecordings.route) {
                            navController.popBackStack(Screen.ScheduledRecordings.route, inclusive = true)
                        }
                        navController.navigate(Screen.Alarm.route) {
                            launchSingleTop = true
                        }
                    },
                    showScheduleRecording = showRecorderFeature,
                    hasScheduledRecording = hasScheduledRecording,
                    onScheduleRecordingClick = { openScheduledRecordings() },
                    onEqualizerClick = { showInAppEqualizerDialog = true },
                    onExportPlaylist = { showExportPlaylistDialog = true },
                    onImportPlaylist = { playlistM3UActions.importPlaylist() },
                    onExportBackup = onExportBackup,
                    onImportBackup = onImportBackup
                )
            },
            bottomBar = {
                if (!useWideLayout && !mainUiState.isSearching) {
                    NavigationBar(
                        modifier = Modifier
                            .navigationBarsPadding()
                            .height(64.dp),
                        containerColor = MaterialTheme.colorScheme.surface,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        tonalElevation = 0.dp,
                        windowInsets = WindowInsets(0, 0, 0, 0)
                    ) {
                        navItems.forEach { screen ->
                            NavigationBarItem(
                                icon = { Icon(screen.icon, contentDescription = stringResource(screen.titleRes)) },
                                selected = isNavItemSelected(screen),
                                onClick = { onNavItemClick(screen) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = AmaradioAmber,
                                    selectedTextColor = AmaradioAmber,
                                    indicatorColor = Color.Transparent,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurface
                                )
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                if (useWideLayout) {
                    // Landscape: vertical navigation rail with icons only (no text labels)
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        windowInsets = WindowInsets(0, 0, 0, 0)
                    ) {
                        Spacer(modifier = Modifier.weight(1f))
                        navItems.forEach { screen ->
                            NavigationRailItem(
                                icon = { Icon(screen.icon, contentDescription = stringResource(screen.titleRes)) },
                                selected = isNavItemSelected(screen),
                                onClick = {
                                    // The rail stays visible while searching: leave search before navigating
                                    if (mainUiState.isSearching) {
                                        mainViewModel.setSearchActive(false)
                                        searchViewModel.clearResults()
                                    }
                                    onNavItemClick(screen)
                                },
                                alwaysShowLabel = false,
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = AmaradioAmber,
                                    indicatorColor = Color.Transparent,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurface
                                )
                            )
                        }
                        Spacer(modifier = Modifier.weight(1f))
                    }
                    VerticalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outline)
                }

                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    val showRecorder = remember(context) {
                        try {
                            context.resources.getBoolean(R.bool.show_recorder_button)
                        } catch (_: Exception) {
                            false
                        }
                    }
                    val isRecording by remember(showRecorder) {
                        if (showRecorder) {
                            RecordManager.getInstance(context)
                                .recordingState
                                .map { it.isRecording }
                                .distinctUntilChanged()
                        } else {
                            flowOf(false)
                        }
                    }.collectAsStateWithLifecycle(initialValue = false)

                    // Dynamically track the measured MiniPlayer + RecordingStatusBar height so content
                    // never clips or overlaps at large font/UI scales or in split-screen windows.
                    // In the wide layout the player has its own column, so nothing overlaps the content.
                    val density = LocalDensity.current
                    var miniPlayerHeightPx by remember { mutableIntStateOf(0) }
                    val miniPlayerHeightDp = with(density) { miniPlayerHeightPx.toDp() }
                    var wideRecordingBarHeightPx by remember { mutableIntStateOf(0) }
                    val wideRecordingBarHeightDp = with(density) { wideRecordingBarHeightPx.toDp() }
                    val fallbackBottomPadding = if (isRecording) 158.dp else 110.dp
                    val contentBottomPadding = when {
                        useWideLayout -> 0.dp
                        miniPlayerHeightDp > 0.dp -> miniPlayerHeightDp
                        else -> fallbackBottomPadding
                    }
                    val contentTopPadding = if (useWideLayout && !showSidePlayer && isRecording) {
                        if (wideRecordingBarHeightDp > 0.dp) wideRecordingBarHeightDp else 48.dp
                    } else {
                        0.dp
                    }
                
                    if (mainUiState.isSearching) {
                        Surface(
                            modifier = Modifier
                                .fillMaxSize()
                                .imePadding()
                                .padding(
                                    top = contentTopPadding,
                                    bottom = if (playerUiState.currentStation != null || isRecording) contentBottomPadding else 0.dp
                                ),
                            color = MaterialTheme.colorScheme.background
                        ) {
                            if (searchUiState.isSearching && searchUiState.results.isEmpty()) {
                                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    CircularProgressIndicator(color = AmaradioAmber)
                                }
                            } else if (searchUiState.results.isEmpty() && mainUiState.searchQuery.isNotEmpty()) {
                                Box(modifier = Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.TopCenter) {
                                    Text(stringResource(R.string.searchpreference_no_results), color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            } else {
                                StationListTemplate(
                                    stations = searchUiState.results,
                                    isGrid = mainUiState.isGridView,
                                    isLoading = searchUiState.isSearching,
                                    error = searchUiState.error,
                                    emptyMessage = stringResource(R.string.searchpreference_no_results),
                                    onStationClick = { station ->
                                        if (sharedPrefHasExternalPlayer(context)) showPlayerSelectorDialog = station
                                        else playerViewModel.play(station)
                                    },
                                    onFavoriteClick = { station ->
                                        if (app.favouriteManager.has(station.StationUuid)) app.favouriteManager.remove(station.StationUuid)
                                        else app.favouriteManager.add(station)
                                    },
                                    isFavorite = { uuid -> searchUiState.favoriteIds.contains(uuid) }
                                )
                            }
                        }
                    } else {
                        NavHost(
                            navController = navController,
                            startDestination = startRoute,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(top = contentTopPadding, bottom = contentBottomPadding)
                                .then(
                                    if (isPlayerExpanded && playerUiState.currentStation != null)
                                        Modifier.clearAndSetSemantics { }
                                    else
                                        Modifier
                                )
                        ) {
                            composable(Screen.Stations.route) {
                                TabsScreen(
                                    initialTab = mainUiState.stationsInitialTab,
                                    onStationClick = { station -> 
                                        if (sharedPrefHasExternalPlayer(context)) showPlayerSelectorDialog = station
                                        else playerViewModel.play(station)
                                    },
                                    onCategoryClick = { }
                                )
                            }
                            composable(Screen.Favourites.route) {
                                StarredScreen(
                                    viewModel = starredViewModel,
                                    onStationClick = { station -> 
                                        if (sharedPrefHasExternalPlayer(context)) showPlayerSelectorDialog = station
                                        else playerViewModel.play(station)
                                    },
                                    onFavoriteClick = { station -> 
                                        if (app.favouriteManager.has(station.StationUuid)) app.favouriteManager.remove(station.StationUuid)
                                        else app.favouriteManager.add(station)
                                    },
                                    isFavorite = { uuid -> mainUiState.favoriteIds.contains(uuid) }
                                )
                            }
                            composable(Screen.History.route) {
                                HistoryScreen(
                                    localStationsViewModel = historyViewModel,
                                    trackHistoryViewModel = trackHistoryViewModel,
                                    onStationClick = { station -> 
                                        if (sharedPrefHasExternalPlayer(context)) showPlayerSelectorDialog = station
                                        else playerViewModel.play(station)
                                    },
                                    onFavoriteClick = { station -> 
                                        if (app.favouriteManager.has(station.StationUuid)) app.favouriteManager.remove(station.StationUuid)
                                        else app.favouriteManager.add(station)
                                    },
                                    onTrackClick = { },
                                    isFavorite = { uuid -> mainUiState.favoriteIds.contains(uuid) }
                                )
                            }
                            composable(Screen.Settings.route) {
                                val viewModel: SettingsViewModel = viewModel()
                                SettingsScreen(
                                    viewModel = viewModel,
                                    serverInfoViewModel = serverInfoViewModel,
                                    onOpenProxy = { showProxyDialog = true },
                                    onOpenAbout = { 
                                        isPlayerExpanded = false
                                        navController.navigate(Screen.About.route) 
                                    },
                                    onOpenStatistics = { 
                                        isPlayerExpanded = false
                                        navController.navigate(Screen.Statistics.route) 
                                    },
                                    onOpenEqualizer = {
                                        showInAppEqualizerDialog = true
                                    },
                                    onBatteryOptimize = {
                                        Utils.openBatteryOrAppSettings(context)
                                    },
                                    onRateApp = {
                                        (context as? android.app.Activity)?.let {
                                            app.reviewManager.launchReviewFlow(it)
                                        }
                                    },
                                    onExportBackup = onExportBackup,
                                    onImportBackup = onImportBackup
                                )
                            }
                            composable(Screen.About.route) { AboutScreen { navController.popBackStack() } }
                            composable(Screen.Statistics.route) { 
                                ServerInfoScreen(
                                    viewModel = serverInfoViewModel,
                                    currentPlayingUuid = playerUiState.currentStation?.StationUuid,
                                    isPlaying = playerUiState.playState == PlayState.Playing,
                                    onStationClick = { station ->
                                        if (sharedPrefHasExternalPlayer(context)) showPlayerSelectorDialog = station
                                        else playerViewModel.play(station)
                                    },
                                    onFavoriteClick = { station ->
                                        if (app.favouriteManager.has(station.StationUuid)) app.favouriteManager.remove(station.StationUuid)
                                        else app.favouriteManager.add(station)
                                    },
                                    onBack = { navController.popBackStack() }
                                )
                            }
                            composable(Screen.Alarm.route) {
                                val alarmAddButtonEndPadding = when {
                                    settingsUiState.showScrollButtons && settingsUiState.showShuffleButton -> 132.dp
                                    settingsUiState.showScrollButtons || settingsUiState.showShuffleButton -> 76.dp
                                    else -> 16.dp
                                }
                                com.ounben.amaradio.alarm.RadioAlarmScreen(
                                    currentStation = playerUiState.currentStation,
                                    addButtonEndPadding = alarmAddButtonEndPadding,
                                    onBack = { navController.popBackStack() }
                                )
                            }
                            composable(Screen.ScheduledRecordings.route) {
                                val scheduleAddButtonEndPadding = when {
                                    settingsUiState.showScrollButtons && settingsUiState.showShuffleButton -> 132.dp
                                    settingsUiState.showScrollButtons || settingsUiState.showShuffleButton -> 76.dp
                                    else -> 16.dp
                                }
                                com.ounben.amaradio.recorder.schedule.RecordingScheduleScreen(
                                    currentStation = playerUiState.currentStation,
                                    addButtonEndPadding = scheduleAddButtonEndPadding,
                                    onBack = { navController.popBackStack() }
                                )
                            }
                        }
                    }

                    // Permanently visible bottom-right Scroll-to-Top / Scroll-to-Bottom buttons positioned above the MiniPlayer
                    val baseBottomPadding = if (useWideLayout) {
                        16.dp
                    } else if (miniPlayerHeightDp > 0.dp) {
                        miniPlayerHeightDp + 12.dp
                    } else {
                        contentBottomPadding + 12.dp
                    }
                    if (settingsUiState.showScrollButtons || settingsUiState.showShuffleButton) {
                        ScrollNavigationButtons(
                            onScrollToTop = {
                                coroutineScope.launch {
                                    scrollNavigationController.scrollToTop()
                                }
                            },
                            onScrollToBottom = {
                                coroutineScope.launch {
                                    scrollNavigationController.scrollToBottom()
                                }
                            },
                            showScrollButtons = settingsUiState.showScrollButtons,
                            onShuffle = if (settingsUiState.showShuffleButton) {
                                { performShufflePlay() }
                            } else null,
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(
                                    end = 16.dp,
                                    bottom = baseBottomPadding + scrollNavigationController.extraBottomOffset,
                                )
                                .then(
                                    if (isPlayerExpanded && playerUiState.currentStation != null)
                                        Modifier.clearAndSetSemantics { }
                                    else
                                        Modifier
                                )
                        )
                    }

                    // MiniPlayer / FullPlayer Container (portrait and narrow screens only)
                    if (!useWideLayout) Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(
                                if (isPlayerExpanded && playerUiState.currentStation != null) 
                                    Modifier
                                        .fillMaxHeight()
                                        .pointerInput(Unit) { detectTapGestures { } }
                                        .semantics { isTraversalGroup = true }
                                else 
                                    Modifier
                                        .wrapContentHeight()
                                        .onSizeChanged { miniPlayerHeightPx = it.height }
                            )
                            .align(Alignment.BottomCenter)
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .draggable(
                                orientation = Orientation.Vertical,
                                state = rememberDraggableState { /* ignore delta */ },
                                onDragStopped = { velocity ->
                                    if (velocity < -500f && playerUiState.currentStation != null) isPlayerExpanded = true
                                    if (velocity > 500f) isPlayerExpanded = false
                                }
                            )
                    ) {
                        if (isPlayerExpanded && playerUiState.currentStation != null) {
                            val minimizeDesc = stringResource(R.string.accessibility_minimize_player)
                            Column {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                ) {
                                    // 1. Left-aligned Minimize IconButton (48dp x 48dp) for TalkBack
                                    IconButton(
                                        onClick = { isPlayerExpanded = false },
                                        modifier = Modifier
                                            .size(48.dp)
                                            .align(Alignment.CenterStart)
                                            .clearAndSetSemantics {
                                                contentDescription = minimizeDesc
                                            }
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurface
                                        )
                                    }

                                    // 2. Centered Drag Handle Pill (decorative for TalkBack)
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.Center)
                                            .size(40.dp, 4.dp)
                                            .background(MaterialTheme.colorScheme.onSurfaceVariant, RoundedCornerShape(2.dp))
                                            .clearAndSetSemantics {}
                                    )
                                }
                                RecordingStatusBar()
                                FullPlayer(
                                    playerViewModel = playerViewModel,
                                    trackHistoryViewModel = trackHistoryViewModel,
                                    onTrackClick = { },
                                    onStationClick = { station ->
                                        if (sharedPrefHasExternalPlayer(context)) showPlayerSelectorDialog = station
                                        else playerViewModel.play(station)
                                    },
                                    showScrollButtons = settingsUiState.showScrollButtons,
                                    showShuffleButton = settingsUiState.showShuffleButton,
                                    onShuffle = { performShufflePlay() }
                                )
                            }
                        } else {
                            Column(modifier = Modifier.fillMaxWidth().wrapContentHeight()) {
                                RecordingStatusBar()
                                MiniPlayer(
                                    viewModel = playerViewModel,
                                    isHeaderRole = false,
                                    onToggleBottomSheet = { 
                                        if (playerUiState.currentStation != null) isPlayerExpanded = true 
                                    },
                                    onMoreClick = { }
                                )
                            }
                        }
                    }

                    if (useWideLayout && !showSidePlayer) {
                        RecordingStatusBar(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .onSizeChanged { wideRecordingBarHeightPx = it.height }
                        )
                    }
                }

                // Wide layout: the player is always visible in its own column on the right
                if (showSidePlayer) {
                    VerticalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outline)
                    Column(modifier = Modifier.width(sidePanelWidth).fillMaxHeight()) {
                        RecordingStatusBar()
                        SidePanelPlayer(
                            playerViewModel = playerViewModel,
                            trackHistoryViewModel = trackHistoryViewModel,
                            modifier = Modifier.weight(1f).fillMaxWidth()
                        )
                    }
                }
            }
        }
        PlaybackStatusLiveRegion(uiState = playerUiState)
        ToastAnnouncementLiveRegion()
        }
    }

    if (showSleepTimerDialog) SleepTimerDialog(onDismiss = { showSleepTimerDialog = false })
    if (showProxyDialog) ProxySettingsDialogCompose(onDismiss = { showProxyDialog = false })
    if (showInAppEqualizerDialog) {
        InAppEqualizerDialog(
            station = null,
            onDismiss = { showInAppEqualizerDialog = false }
        )
    }
    if (showExportPlaylistDialog) {
        val favoriteLists by app.favoriteListManager.listsFlow.collectAsStateWithLifecycle()
        val allListItems by app.favoriteListManager.allItemsFlow.collectAsStateWithLifecycle()
        val allFavorites by app.favouriteManager.stationsFlow.collectAsStateWithLifecycle()
        val listItemCounts = remember(allFavorites, allListItems) {
            com.ounben.amaradio.favorites.FavoriteListHelper.computeListCounts(allFavorites, allListItems)
        }
        com.ounben.amaradio.favorites.SelectPlaylistToExportDialog(
            lists = favoriteLists,
            totalFavoritesCount = allFavorites.size,
            listItemCounts = listItemCounts,
            onSelectAll = {
                showExportPlaylistDialog = false
                onSaveM3U()
            },
            onSelect = { list ->
                showExportPlaylistDialog = false
                playlistM3UActions.exportPlaylist(list)
            },
            onDismiss = { showExportPlaylistDialog = false }
        )
    }
    showPlayerSelectorDialog?.let { station -> 
        PlayerSelectorDialogCompose(
            station = station, 
            playerViewModel = playerViewModel,
            onDismiss = { showPlayerSelectorDialog = null }
        ) 
    }
    showDeleteConfirmDialog?.let { msgRes ->
        val isDark = isSystemInDarkTheme()
        val deleteRedColor = if (isDark) SolidRedError else SolidRedErrorLight

        AlertDialog(
            onDismissRequest = { showDeleteConfirmDialog = null },
            containerColor = MaterialTheme.colorScheme.surface,
            tonalElevation = 0.dp,
            title = {
                Text(
                    text = stringResource(R.string.action_delete),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            },
            text = {
                Text(
                    text = stringResource(msgRes),
                    color = MaterialTheme.colorScheme.onSurface
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (msgRes == R.string.alert_delete_favorites) {
                            app.favouriteManager.clear()
                            Utils.showToast(context, R.string.notify_deleted_favorites)
                        } else {
                            app.historyManager.clear()
                            app.trackHistoryRepository.deleteHistory()
                            Utils.showToast(context, R.string.notify_deleted_history)
                        }
                        showDeleteConfirmDialog = null
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = deleteRedColor)
                ) {
                    Text(
                        text = stringResource(R.string.yes),
                        fontWeight = FontWeight.Bold,
                        color = deleteRedColor
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDeleteConfirmDialog = null },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant)
                ) {
                    Text(
                        text = stringResource(R.string.no),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        )
    }

    val activeFallbackAlarmStation by com.ounben.amaradio.alarm.RadioAlarmFallbackTone.activeStationName.collectAsStateWithLifecycle()
    activeFallbackAlarmStation?.let { alarmStationName ->
        AlertDialog(
            onDismissRequest = {
                com.ounben.amaradio.alarm.RadioAlarmFallbackTone.stop(context)
            },
            containerColor = MaterialTheme.colorScheme.surface,
            tonalElevation = 0.dp,
            title = {
                Text(
                    text = "${stringResource(R.string.action_alarm)}: $alarmStationName",
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.alarm_fallback_tone_message),
                    color = MaterialTheme.colorScheme.onSurface
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        com.ounben.amaradio.alarm.RadioAlarmFallbackTone.stop(context)
                    },
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.heightIn(min = 48.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AmaradioAmber,
                        contentColor = Color.Black
                    )
                ) {
                    Text(
                        text = stringResource(R.string.action_stop),
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        )
    }
}

@Composable
private fun ToastAnnouncementLiveRegion() {
    val announcement by ToastAnnouncementBus.announcements.collectAsStateWithLifecycle()
    var currentMessage by remember { mutableStateOf("") }

    LaunchedEffect(announcement) {
        val entry = announcement ?: return@LaunchedEffect
        val (token, message) = entry
        if (currentMessage == message) {
            currentMessage = ""
            delay(50L)
        }
        currentMessage = message
        delay(3_000L)
        currentMessage = ""
        ToastAnnouncementBus.clear(token)
    }

    Box(
        modifier = Modifier
            .size(1.dp)
            .alpha(0f)
            .focusable(false)
            .semantics {
                liveRegion = LiveRegionMode.Polite
                contentDescription = currentMessage
            }
    )
}

private fun sharedPrefHasExternalPlayer(context: Context): Boolean {
    return try {
        androidx.preference.PreferenceManager.getDefaultSharedPreferences(context).getBoolean("play_external", false)
    } catch (t: Throwable) {
        android.util.Log.w("MainScreen", "Failed to read play_external preference", t)
        false
    }
}
