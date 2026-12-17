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
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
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

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3AdaptiveApi::class)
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
    val listRoutes = remember {
        setOf(Screen.Stations.route, Screen.Favourites.route, Screen.History.route)
    }

    // 1. Determine Initial Route (Startup Action)
    val startRoute = remember(settingsUiState.startupAction) {
        val action = settingsUiState.startupAction
        val lastRoute = try {
            val sharedPref = PreferenceManager.getDefaultSharedPreferences(context)
            val saved = sharedPref.getString("last_view_route", Screen.Stations.route) ?: Screen.Stations.route
            if (saved in listRoutes) saved else Screen.Stations.route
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

    // 2. Track & persist the last visited station-list route so Shuffle and Shake ("Current list")
    // continue using that list while the user is on Settings or overlay screens.
    var lastListRoute by rememberSaveable { mutableStateOf(startRoute) }
    LaunchedEffect(currentRoute) {
        if (currentRoute != null && currentRoute in listRoutes) {
            lastListRoute = currentRoute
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

    fun performShufflePlay(
        forceAllDatabase: Boolean = false,
        announceStation: Boolean = false
    ) {
        // Read live state at invocation time so callbacks (e.g. ShakeDetector) never observe stale closures
        val activeRoute = navController.currentDestination?.route
        val effectiveRoute = com.ounben.amaradio.shake.ShakeSettings.resolveEffectiveListRoute(
            currentRoute = activeRoute,
            lastListRoute = lastListRoute,
            listRoutes = listRoutes
        )
        val liveMainState = mainViewModel.uiState.value
        val liveSearchResults = searchViewModel.uiState.value.results
        val currentUuid = playerViewModel.uiState.value.currentStation?.StationUuid

        coroutineScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            try {
                suspend fun randomFromDatabase(): DataRadioStation? {
                    val dao = AMARadioDatabase.getDatabase(context).stationDao()
                    val picked = if (!currentUuid.isNullOrBlank()) {
                        dao.getRandomStationExcluding(currentUuid) ?: dao.getRandomStation()
                    } else {
                        dao.getRandomStation()
                    }
                    return picked?.toDataStation()
                }

                val stationToPlay: DataRadioStation? = if (forceAllDatabase) {
                    randomFromDatabase()
                } else {
                    when {
                        liveMainState.isSearching -> {
                            com.ounben.amaradio.shake.ShakeSettings.pickRandomExcluding(
                                liveSearchResults,
                                currentUuid
                            )
                        }
                        effectiveRoute == Screen.Favourites.route -> {
                            val favState = starredViewModel.uiState.value
                            val favStations = favState.filteredStations
                            val picked = com.ounben.amaradio.shake.ShakeSettings.pickRandomExcluding(
                                favStations,
                                currentUuid
                            )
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
                        effectiveRoute == Screen.History.route -> {
                            val picked = com.ounben.amaradio.shake.ShakeSettings.pickRandomExcluding(
                                historyViewModel.uiState.value.filteredStations,
                                currentUuid
                            )
                            picked?.copy()?.apply {
                                playableUrl = picked.playableUrl
                                this.queue = app.historyManager
                            }
                        }
                        else -> {
                            val activeSubTab = liveMainState.activeStationsSubTab
                            if (activeSubTab >= 1) {
                                val filterState = filterViewModel.uiState.value
                                val currentFilterTab = filterState.tabs.getOrNull(activeSubTab - 1)
                                    ?: filterState.tabs.getOrNull(filterState.selectedTabIndex)
                                val filterStations = currentFilterTab?.stations
                                if (!filterStations.isNullOrEmpty()) {
                                    val picked = com.ounben.amaradio.shake.ShakeSettings.pickRandomExcluding(
                                        filterStations,
                                        currentUuid
                                    )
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
                                    randomFromDatabase()
                                }
                            } else {
                                randomFromDatabase()
                            }
                        }
                    }
                }

                if (Utils.isDebug) {
                    android.util.Log.d(
                        "MainScreen",
                        "performShufflePlay(forceAll=$forceAllDatabase, activeRoute=$activeRoute, effectiveRoute=$effectiveRoute, subTab=${liveMainState.activeStationsSubTab}) -> '${stationToPlay?.Name}'"
                    )
                }

                if (stationToPlay != null) {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                        if (sharedPrefHasExternalPlayer(context)) {
                            showPlayerSelectorDialog = stationToPlay
                        } else {
                            playerViewModel.play(stationToPlay)
                            if (announceStation && stationToPlay.Name.isNotBlank()) {
                                ToastAnnouncementBus.announce(stationToPlay.Name)
                            }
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

    val recordingStorageGate = com.ounben.amaradio.recorder.rememberRecordingStorageGate()

    // Foreground Shake-to-Skip / Shake-to-Random / Shake-to-Record gesture handling
    val lifecycleOwner = LocalLifecycleOwner.current
    val shakeConfig = settingsUiState.shakeConfig
    val latestShakeConfig by rememberUpdatedState(shakeConfig)
    val latestResources by rememberUpdatedState(androidx.compose.ui.platform.LocalResources.current)
    val latestCurrentStation by rememberUpdatedState(playerUiState.currentStation)
    val latestCurrentStationUuid by rememberUpdatedState(playerUiState.currentStation?.StationUuid)
    val latestRecordingStorageGate by rememberUpdatedState(recordingStorageGate)
    val latestPerformShufflePlay by rememberUpdatedState { forceAllDatabase: Boolean, announceStation: Boolean ->
        performShufflePlay(forceAllDatabase, announceStation)
    }
    var isAppResumed by remember {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    var pendingShakeNextAnnouncementUntilMs by remember { mutableLongStateOf(0L) }
    var shakeNextOriginStationUuid by remember { mutableStateOf<String?>(null) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    isAppResumed = true
                    com.ounben.amaradio.shake.ShakeCoordinator.setForegroundActive(true)
                }
                Lifecycle.Event.ON_PAUSE -> {
                    isAppResumed = false
                    com.ounben.amaradio.shake.ShakeCoordinator.setForegroundActive(false)
                }
                else -> Unit
            }
        }
        val initiallyResumed = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        isAppResumed = initiallyResumed
        com.ounben.amaradio.shake.ShakeCoordinator.setForegroundActive(initiallyResumed)
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            com.ounben.amaradio.shake.ShakeCoordinator.setForegroundActive(false)
        }
    }

    LaunchedEffect(playerUiState.currentStation?.StationUuid) {
        val newStation = playerUiState.currentStation ?: return@LaunchedEffect
        val nowMs = android.os.SystemClock.elapsedRealtime()
        if (nowMs <= pendingShakeNextAnnouncementUntilMs &&
            newStation.StationUuid != shakeNextOriginStationUuid &&
            newStation.Name.isNotBlank()
        ) {
            pendingShakeNextAnnouncementUntilMs = 0L
            ToastAnnouncementBus.announce(newStation.Name)
        }
    }

    DisposableEffect(context, isAppResumed, shakeConfig.isEnabled, shakeConfig.sensitivity) {
        if (!isAppResumed || !shakeConfig.isEnabled || !com.ounben.amaradio.shake.ShakeDetector.isSupported(context)) {
            onDispose { }
        } else {
            val detector = com.ounben.amaradio.shake.ShakeDetector(
                context = context,
                sensitivity = shakeConfig.sensitivity,
                onShake = {
                    try {
                        val cfg = latestShakeConfig
                        if (!cfg.isEnabled) return@ShakeDetector
                        val recordingActive = try {
                            showRecorderFeature &&
                                RecordManager.getInstance(context).recordingState.value.isRecording
                        } catch (t: Throwable) {
                            android.util.Log.w("MainScreen", "Failed to check recording state on shake", t)
                            false
                        }
                        if (cfg.actionMode != com.ounben.amaradio.shake.ShakeActionMode.RECORD &&
                            cfg.ignoreWhileRecording &&
                            recordingActive
                        ) {
                            if (Utils.isDebug) {
                                android.util.Log.d("MainScreen", "Foreground shake ignored: recording active")
                            }
                            showAppToast(context, R.string.shake_ignored_recording_active)
                            return@ShakeDetector
                        }
                        if (Utils.isDebug) {
                            android.util.Log.d(
                                "MainScreen",
                                "Foreground shake triggered (action=${cfg.actionMode}, source=${cfg.randomSource}, sensitivity=${cfg.sensitivity})"
                            )
                        }
                        when (cfg.actionMode) {
                            com.ounben.amaradio.shake.ShakeActionMode.NEXT -> {
                                if (cfg.hapticFeedback) {
                                    com.ounben.amaradio.shake.ShakeFeedback.performHaptic(context)
                                }
                                shakeNextOriginStationUuid = latestCurrentStationUuid
                                pendingShakeNextAnnouncementUntilMs = android.os.SystemClock.elapsedRealtime() + 4_000L
                                playerViewModel.skipToNext()
                            }
                            com.ounben.amaradio.shake.ShakeActionMode.RANDOM -> {
                                if (cfg.hapticFeedback) {
                                    com.ounben.amaradio.shake.ShakeFeedback.performHaptic(context)
                                }
                                latestPerformShufflePlay(
                                    cfg.randomSource == com.ounben.amaradio.shake.ShakeRandomSource.ALL_STATIONS,
                                    true
                                )
                            }
                            com.ounben.amaradio.shake.ShakeActionMode.RECORD -> {
                                if (!showRecorderFeature) return@ShakeDetector
                                val recordManager = RecordManager.getInstance(context)
                                if (recordingActive) {
                                    if (cfg.hapticFeedback) {
                                        com.ounben.amaradio.shake.ShakeFeedback.performHaptic(
                                            context,
                                            com.ounben.amaradio.shake.ShakeHapticStyle.RECORDING_STOP
                                        )
                                    }
                                    recordManager.stopRecording()
                                } else {
                                    val station = latestCurrentStation ?: return@ShakeDetector
                                    latestRecordingStorageGate.runWithStorage {
                                        if (recordManager.recordingState.value.isRecording) return@runWithStorage
                                        com.ounben.amaradio.recorder.requestRecordingNotificationPermissionIfNeeded(context)
                                        recordManager.startRecording(station, 0L)
                                        if (latestShakeConfig.hapticFeedback) {
                                            com.ounben.amaradio.shake.ShakeFeedback.performHaptic(
                                                context,
                                                com.ounben.amaradio.shake.ShakeHapticStyle.RECORDING_START
                                            )
                                        }
                                        showAppToast(
                                            context,
                                            latestResources.getString(R.string.shake_recording_started, station.Name)
                                        )
                                    }
                                }
                            }
                            com.ounben.amaradio.shake.ShakeActionMode.OFF -> Unit
                        }
                    } catch (t: Throwable) {
                        android.util.Log.e("MainScreen", "Foreground shake handler failed", t)
                    }
                }
            )
            try {
                detector.start()
            } catch (t: Throwable) {
                android.util.Log.w("MainScreen", "Failed to start foreground shake detector", t)
            }
            onDispose {
                try {
                    detector.stop()
                } catch (t: Throwable) {
                    android.util.Log.w("MainScreen", "Failed to stop foreground shake detector", t)
                }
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

    var isTabletopOverlayDismissed by rememberSaveable { mutableStateOf(false) }
    var isFullscreenCoverActive by rememberSaveable { mutableStateOf(false) }
    var droppedStreamNameForDialog by rememberSaveable { mutableStateOf<String?>(null) }
    var droppedStreamUrlForDialog by rememberSaveable { mutableStateOf<String?>(null) }
    val customStationsViewModel: CustomStationsViewModel = viewModel()
    var isSearchFieldFocused by remember { mutableStateOf(false) }
    var searchFocusTrigger by remember { mutableIntStateOf(0) }

    val playStationRespectingExternal: (DataRadioStation) -> Unit = { station ->
        if (sharedPrefHasExternalPlayer(context)) showPlayerSelectorDialog = station
        else playerViewModel.play(station)
    }

    fun toggleRecordingShortcut() {
        if (!showRecorderFeature) return
        val recordManager = RecordManager.getInstance(context)
        val recState = recordManager.recordingState.value
        if (recState.isRecording) {
            recordManager.stopRecording()
        } else {
            val station = playerUiState.currentStation ?: return
            recordingStorageGate.runWithStorage {
                com.ounben.amaradio.recorder.requestRecordingNotificationPermissionIfNeeded(context)
                recordManager.startRecording(station, 0L)
            }
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .externalMediaDropTarget(
                context = context,
                coroutineScope = coroutineScope,
                onStreamUrlDropped = { dropped ->
                    droppedStreamNameForDialog = dropped.suggestedName
                    droppedStreamUrlForDialog = dropped.streamUrl
                },
                onPlaylistFirstStationReady = { station ->
                    playStationRespectingExternal(station)
                },
            )
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false

                val hasCtrl = keyEvent.isCtrlPressed && !keyEvent.isAltPressed && !keyEvent.isMetaPressed
                val hasNoModifiers = !keyEvent.isCtrlPressed && !keyEvent.isAltPressed &&
                    !keyEvent.isShiftPressed && !keyEvent.isMetaPressed

                when {
                    keyEvent.key == Key.Escape && hasNoModifiers -> {
                        when {
                            isFullscreenCoverActive -> {
                                isFullscreenCoverActive = false
                                true
                            }
                            mainUiState.isSearching -> {
                                mainViewModel.setSearchActive(false)
                                searchViewModel.clearResults()
                                true
                            }
                            isPlayerExpanded -> {
                                isPlayerExpanded = false
                                true
                            }
                            isSettingsSubScreen ||
                                currentRoute == Screen.Alarm.route ||
                                currentRoute == Screen.ScheduledRecordings.route -> {
                                navController.popBackStack()
                                true
                            }
                            else -> false
                        }
                    }

                    keyEvent.key == Key.F11 && hasNoModifiers && playerUiState.currentStation != null -> {
                        isFullscreenCoverActive = !isFullscreenCoverActive
                        true
                    }

                    keyEvent.key == Key.Spacebar && hasNoModifiers && !isSearchFieldFocused -> {
                        playerViewModel.togglePlayPause()
                        true
                    }

                    (hasCtrl && !keyEvent.isShiftPressed && keyEvent.key == Key.F) ||
                        (hasNoModifiers && !isSearchFieldFocused && keyEvent.key == Key.Slash) -> {
                        isPlayerExpanded = false
                        mainViewModel.setSearchActive(true)
                        if (mainUiState.searchQuery.isNotEmpty()) {
                            searchViewModel.search(mainUiState.searchQuery)
                        }
                        searchFocusTrigger++
                        true
                    }

                    hasCtrl && !keyEvent.isShiftPressed && keyEvent.key == Key.DirectionLeft -> {
                        playerViewModel.skipToPrevious()
                        true
                    }

                    hasCtrl && !keyEvent.isShiftPressed && keyEvent.key == Key.DirectionRight -> {
                        playerViewModel.skipToNext()
                        true
                    }

                    hasCtrl && !keyEvent.isShiftPressed && keyEvent.key == Key.One -> {
                        if (mainUiState.isSearching) {
                            mainViewModel.setSearchActive(false)
                            searchViewModel.clearResults()
                        }
                        onNavItemClick(Screen.Stations)
                        true
                    }

                    hasCtrl && !keyEvent.isShiftPressed && keyEvent.key == Key.Two -> {
                        if (mainUiState.isSearching) {
                            mainViewModel.setSearchActive(false)
                            searchViewModel.clearResults()
                        }
                        onNavItemClick(Screen.Favourites)
                        true
                    }

                    hasCtrl && !keyEvent.isShiftPressed && keyEvent.key == Key.Three -> {
                        if (mainUiState.isSearching) {
                            mainViewModel.setSearchActive(false)
                            searchViewModel.clearResults()
                        }
                        onNavItemClick(Screen.History)
                        true
                    }

                    hasCtrl && !keyEvent.isShiftPressed && keyEvent.key == Key.Four -> {
                        if (mainUiState.isSearching) {
                            mainViewModel.setSearchActive(false)
                            searchViewModel.clearResults()
                        }
                        onNavItemClick(Screen.Settings)
                        true
                    }

                    hasCtrl && !keyEvent.isShiftPressed && keyEvent.key == Key.G -> {
                        mainViewModel.toggleGridView()
                        true
                    }

                    hasCtrl && !keyEvent.isShiftPressed && keyEvent.key == Key.R && showRecorderFeature -> {
                        toggleRecordingShortcut()
                        true
                    }

                    hasCtrl && keyEvent.isShiftPressed && keyEvent.key == Key.S -> {
                        performShufflePlay()
                        true
                    }

                    else -> false
                }
            }
    ) {
        // WindowSizeClass-driven adaptive layout (Compact < 600dp, Medium 600..839dp, Expanded >= 840dp).
        // currentWindowAdaptiveInfoV2() and maxWidth/maxHeight both honor AMARadioTheme's scaled LocalDensity.
        val adaptiveInfo = rememberAmaradioAdaptiveInfo(
            availableWidth = maxWidth,
            availableHeight = maxHeight,
        )
        val navigationSuiteType = adaptiveInfo.resolveNavigationSuiteType(
            isSearching = mainUiState.isSearching,
        )
        val isSideNavigation =
            navigationSuiteType == NavigationSuiteType.WideNavigationRailCollapsed ||
                navigationSuiteType == NavigationSuiteType.WideNavigationRailExpanded
        val showNavLabels = false
        val isVerticalHingeSplit = adaptiveInfo.isVerticalHingeSplit
        val isTabletopModeActive = adaptiveInfo.isTabletopPosture && !isTabletopOverlayDismissed
        val useSidePlayer = adaptiveInfo.useSidePlayerLayout
        val showSidePlayer = useSidePlayer

        // Automatically re-enable dedicated Tabletop layout the next time the device enters Tabletop posture
        LaunchedEffect(adaptiveInfo.isTabletopPosture) {
            if (!adaptiveInfo.isTabletopPosture) {
                isTabletopOverlayDismissed = false
            }
        }

        // Pressing Back inside Tabletop mode switches to the standard browse UI while staying in Tabletop
        BackHandler(enabled = isTabletopModeActive) {
            isTabletopOverlayDismissed = true
        }

        // The expandable full-screen player is not used when the permanent side player column is active
        LaunchedEffect(useSidePlayer) {
            if (useSidePlayer) isPlayerExpanded = false
        }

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

        CompositionLocalProvider(
            LocalAmaradioAdaptiveInfo provides adaptiveInfo,
            LocalScrollNavigationController provides scrollNavigationController,
            com.ounben.amaradio.recorder.schedule.LocalOpenScheduledRecordings provides if (showRecorderFeature) {
                { openScheduledRecordings() }
            } else {
                null
            }
        ) {
        if (isFullscreenCoverActive && playerUiState.currentStation != null) {
            FullscreenCoverOverlay(
                playerViewModel = playerViewModel,
                onExitFullscreen = { isFullscreenCoverActive = false },
            )
        } else if (isTabletopModeActive) {
            TabletopPlayerScreen(
                foldablePosture = adaptiveInfo.foldablePosture,
                playerViewModel = playerViewModel,
                trackHistoryViewModel = trackHistoryViewModel,
                starredViewModel = starredViewModel,
                historyViewModel = historyViewModel,
                onStationClick = { station ->
                    if (sharedPrefHasExternalPlayer(context)) showPlayerSelectorDialog = station
                    else playerViewModel.play(station)
                },
                onFavoriteClick = { station ->
                    if (app.favouriteManager.has(station.StationUuid)) app.favouriteManager.remove(station.StationUuid)
                    else app.favouriteManager.add(station)
                },
                isFavorite = { uuid -> mainUiState.favoriteIds.contains(uuid) },
                onShuffle = { performShufflePlay() },
                onExitTabletop = { isTabletopOverlayDismissed = true },
            )
        } else {
        Scaffold(
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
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
                    onImportBackup = onImportBackup,
                    onOpenInNewWindow = { Utils.openInNewWindow(context) },
                    searchFocusTrigger = searchFocusTrigger,
                    onSearchFieldFocusChanged = { focused -> isSearchFieldFocused = focused },
                )
            },
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .consumeWindowInsets(WindowInsets.statusBars)
            ) {
                NavigationSuiteScaffold(
                    navigationSuiteType = if (isSideNavigation) {
                        NavigationSuiteType.None
                    } else {
                        navigationSuiteType
                    },
                    navigationSuiteColors = navigationSuiteColors,
                    containerColor = MaterialTheme.colorScheme.background,
                    contentColor = MaterialTheme.colorScheme.onBackground,
                    navigationItemVerticalArrangement = Arrangement.Top,
                    navigationItems = {
                        if (!isSideNavigation) {
                            navItems.forEach { screen ->
                                val titleText = stringResource(screen.titleRes)
                                NavigationSuiteItem(
                                    navigationSuiteType = navigationSuiteType,
                                    selected = isNavItemSelected(screen),
                                    modifier = Modifier.stationDropTarget(
                                        enabled = screen == Screen.Favourites,
                                        highlightShape = RoundedCornerShape(12.dp),
                                        onStationDropped = { station ->
                                            app.favouriteManager.add(station)
                                            showAppToast(context, "${station.Name} ★")
                                        },
                                    ),
                                    onClick = { onNavItemClick(screen) },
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
                        }
                    },
                ) {
                    Row(modifier = Modifier.fillMaxSize()) {
                        if (isSideNavigation) {
                            CompactSideNavigationRail(
                                navItems = navItems,
                                isSelected = { isNavItemSelected(it) },
                                onItemClick = { screen ->
                                    if (mainUiState.isSearching) {
                                        mainViewModel.setSearchActive(false)
                                        searchViewModel.clearResults()
                                    }
                                    onNavItemClick(screen)
                                },
                                onStationDroppedOnFavorites = { station ->
                                    app.favouriteManager.add(station)
                                    showAppToast(context, "${station.Name} ★")
                                },
                                modifier = Modifier
                                    .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Start))
                                    .navigationBarsPadding(),
                            )
                            VerticalDivider(
                                thickness = 1.dp,
                                color = MaterialTheme.colorScheme.outline,
                                modifier = Modifier.navigationBarsPadding(),
                            )
                        }

                        BoxWithConstraints(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        ) {
                        val contentRowModifier = Modifier
                            .fillMaxSize()
                            .then(
                                if (isSideNavigation || navigationSuiteType == NavigationSuiteType.None) {
                                    Modifier.navigationBarsPadding()
                                } else {
                                    Modifier
                                }
                            )
                        val preferredSidePlayerWidth = when {
                            maxWidth >= 740.dp -> 360.dp
                            maxWidth >= 660.dp -> 340.dp
                            maxWidth >= 560.dp -> 320.dp
                            else -> (maxWidth * 0.50f).coerceAtLeast(280.dp)
                        }
                        val paneExpansionAnchors = remember(maxWidth >= 740.dp, maxWidth >= 660.dp, maxWidth >= 560.dp) {
                            when {
                                maxWidth >= 740.dp -> listOf(
                                    PaneExpansionAnchor.Proportion(0.50f),
                                    PaneExpansionAnchor.Offset.fromEnd(360.dp),
                                )
                                maxWidth >= 660.dp -> listOf(
                                    PaneExpansionAnchor.Proportion(0.50f),
                                    PaneExpansionAnchor.Offset.fromEnd(340.dp),
                                )
                                maxWidth >= 560.dp -> listOf(
                                    PaneExpansionAnchor.Offset.fromEnd(320.dp),
                                    PaneExpansionAnchor.Proportion(0.50f),
                                )
                                else -> listOf(
                                    PaneExpansionAnchor.Proportion(0.50f),
                                )
                            }
                        }
                        val initialAnchorIndex = if (maxWidth >= 660.dp) 1 else 0
                        val userPaneExpansionState = rememberPaneExpansionState(
                            key = PaneExpansionStateKey.Default,
                            anchors = paneExpansionAnchors,
                            initialAnchoredIndex = initialAnchorIndex,
                        )
                        // In Book / vertical-hinge posture, keep expansion unspecified so
                        // SupportingPaneScaffold aligns left & right panes strictly to excludedBounds.
                        val hingePaneExpansionState = rememberPaneExpansionState()
                        val activePaneExpansionState = if (isVerticalHingeSplit) {
                            hingePaneExpansionState
                        } else {
                            userPaneExpansionState
                        }
                        val verticalHingeExcludedBounds = if (isVerticalHingeSplit) {
                            adaptiveInfo.foldablePosture.verticalHingeBounds
                        } else {
                            emptyList()
                        }
                        val supportingPaneDirective = remember(showSidePlayer, isVerticalHingeSplit, verticalHingeExcludedBounds, preferredSidePlayerWidth) {
                            PaneScaffoldDirective(
                                maxHorizontalPartitions = if (showSidePlayer) 2 else 1,
                                horizontalPartitionSpacerSize = when {
                                    isVerticalHingeSplit -> 24.dp
                                    showSidePlayer -> 12.dp
                                    else -> 0.dp
                                },
                                maxVerticalPartitions = 1,
                                verticalPartitionSpacerSize = 0.dp,
                                defaultPanePreferredWidth = preferredSidePlayerWidth,
                                defaultPanePreferredHeight = 360.dp,
                                excludedBounds = verticalHingeExcludedBounds,
                                shouldAutoFocusCurrentDestination = false,
                            )
                        }
                        val supportingPaneValue = remember(showSidePlayer) {
                            ThreePaneScaffoldValue(
                                primary = PaneAdaptedValue.Expanded,
                                secondary = if (showSidePlayer) {
                                    PaneAdaptedValue.Expanded
                                } else {
                                    PaneAdaptedValue.Hidden
                                },
                                tertiary = PaneAdaptedValue.Hidden,
                            )
                        }

                        Row(modifier = contentRowModifier) {
                            SupportingPaneScaffold(
                                directive = supportingPaneDirective,
                                value = supportingPaneValue,
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                                paneExpansionState = activePaneExpansionState,
                                paneExpansionDragHandle = if (showSidePlayer && !isVerticalHingeSplit) {
                                    { state ->
                                        val dragInteractionSource = remember { MutableInteractionSource() }
                                        val isDragged by dragInteractionSource.collectIsDraggedAsState()
                                        val isHovered by dragInteractionSource.collectIsHoveredAsState()
                                        Box(
                                            modifier = Modifier
                                                .fillMaxHeight()
                                                .width(12.dp)
                                                .paneExpansionDraggable(
                                                    state = state,
                                                    minTouchTargetSize = 48.dp,
                                                    interactionSource = dragInteractionSource,
                                                )
                                                .pointerHoverIcon(
                                                    PointerIcon(android.view.PointerIcon.TYPE_HORIZONTAL_DOUBLE_ARROW)
                                                ),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            VerticalDivider(
                                                thickness = 1.dp,
                                                color = if (isDragged || isHovered) {
                                                    AmaradioAmber
                                                } else {
                                                    MaterialTheme.colorScheme.outline
                                                },
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .width(4.dp)
                                                    .height(if (isDragged || isHovered) 52.dp else 36.dp)
                                                    .background(
                                                        color = if (isDragged || isHovered) {
                                                            AmaradioAmber
                                                        } else {
                                                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                                                        },
                                                        shape = RoundedCornerShape(2.dp),
                                                    )
                                            )
                                        }
                                    }
                                } else {
                                    null
                                },
                                mainPane = {
                                    Box(modifier = Modifier.fillMaxSize()) {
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
                    // When the permanent side player column is active, nothing overlaps the content.
                    val density = LocalDensity.current
                    var miniPlayerHeightPx by remember { mutableIntStateOf(0) }
                    val miniPlayerHeightDp = with(density) { miniPlayerHeightPx.toDp() }
                    var wideRecordingBarHeightPx by remember { mutableIntStateOf(0) }
                    val wideRecordingBarHeightDp = with(density) { wideRecordingBarHeightPx.toDp() }
                    val fallbackBottomPadding = if (isRecording) 158.dp else 110.dp
                    val contentBottomPadding = when {
                        useSidePlayer -> 0.dp
                        miniPlayerHeightDp > 0.dp -> miniPlayerHeightDp
                        else -> fallbackBottomPadding
                    }
                    val contentTopPadding = if (useSidePlayer && !showSidePlayer && isRecording) {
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
                                    onTabChanged = { tabIndex -> mainViewModel.setActiveStationsSubTab(tabIndex) },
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
                    val baseBottomPadding = if (useSidePlayer) {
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
                    if (!useSidePlayer) Box(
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
                            .stationDropTarget(
                                highlightShape = RoundedCornerShape(4.dp),
                                onStationDropped = { station ->
                                    playStationRespectingExternal(station)
                                },
                            )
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
                                            .semantics {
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
                                    onShuffle = { performShufflePlay() },
                                    onOpenFullscreenCover = { isFullscreenCoverActive = true },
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

                    if (useSidePlayer && !showSidePlayer) {
                        RecordingStatusBar(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .onSizeChanged { wideRecordingBarHeightPx = it.height }
                        )
                    }
                                    }
                                },
                                supportingPane = {
                                    AnimatedPane(modifier = Modifier.fillMaxSize()) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .stationDropTarget(
                                                    highlightShape = RoundedCornerShape(4.dp),
                                                    onStationDropped = { station ->
                                                        playStationRespectingExternal(station)
                                                    },
                                                )
                                        ) {
                                            RecordingStatusBar()
                                            if (playerUiState.currentStation != null) {
                                                SidePanelPlayer(
                                                    playerViewModel = playerViewModel,
                                                    trackHistoryViewModel = trackHistoryViewModel,
                                                    modifier = Modifier.weight(1f).fillMaxWidth(),
                                                    onStationClick = { station ->
                                                        if (sharedPrefHasExternalPlayer(context)) showPlayerSelectorDialog = station
                                                        else playerViewModel.play(station)
                                                    },
                                                    showScrollButtons = settingsUiState.showScrollButtons,
                                                    onCollapse = null,
                                                    onOpenFullscreenCover = { isFullscreenCoverActive = true },
                                                )
                                            } else {
                                                EmptySidePanelPlayer(
                                                    onShuffle = { performShufflePlay() },
                                                    modifier = Modifier.weight(1f).fillMaxWidth(),
                                                )
                                            }
                                        }
                                    }
                                },
                            )
                        }
                        }
                    }
                }

                // Quick re-entry chip when user dismissed Tabletop mode while still in Tabletop posture
                if (adaptiveInfo.isTabletopPosture && isTabletopOverlayDismissed) {
                    val restoreTabletopDesc = stringResource(R.string.accessibility_maximize_player)
                    AmaradioTooltip(
                        text = restoreTabletopDesc,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 8.dp, end = 12.dp),
                    ) {
                        SmallFloatingActionButton(
                            onClick = { isTabletopOverlayDismissed = false },
                            containerColor = AmaradioAmber,
                            contentColor = Color.Black,
                            modifier = Modifier
                                .size(48.dp)
                                .amaradioFocusHover(shape = RoundedCornerShape(12.dp))
                                .semantics { contentDescription = restoreTabletopDesc },
                        ) {
                            Icon(
                                imageVector = Icons.Default.OpenInFull,
                                contentDescription = null,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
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
    droppedStreamUrlForDialog?.let { droppedUrl ->
        AddEditCustomStationDialog(
            initialName = droppedStreamNameForDialog,
            initialUrl = droppedUrl,
            onDismiss = {
                droppedStreamNameForDialog = null
                droppedStreamUrlForDialog = null
            },
            onConfirm = { name, url, iconUri ->
                customStationsViewModel.addCustomStation(name, url, iconUri)
                droppedStreamNameForDialog = null
                droppedStreamUrlForDialog = null
            },
            onPlayDirectly = { name, url ->
                val directStation = DataRadioStation(
                    Name = name.ifBlank { suggestStationNameFromUrl(url) },
                    StationUuid = com.ounben.amaradio.CustomStationManager.generateUuidFromUrl(url),
                    StreamUrl = url.trim(),
                )
                droppedStreamNameForDialog = null
                droppedStreamUrlForDialog = null
                playStationRespectingExternal(directStation)
            },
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

@Composable
internal fun CompactSideNavigationRail(
    navItems: List<Screen>,
    isSelected: (Screen) -> Boolean,
    onItemClick: (Screen) -> Unit,
    modifier: Modifier = Modifier,
    onStationDroppedOnFavorites: ((DataRadioStation) -> Unit)? = null,
) {
    Column(
        modifier = modifier
            .width(56.dp)
            .fillMaxHeight()
            .background(MaterialTheme.colorScheme.surface)
            .padding(top = 8.dp, bottom = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.Top),
    ) {
        navItems.forEach { screen ->
            val selected = isSelected(screen)
            val titleText = stringResource(screen.titleRes)
            AmaradioTooltip(text = titleText) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .stationDropTarget(
                            enabled = screen == Screen.Favourites && onStationDroppedOnFavorites != null,
                            highlightShape = RoundedCornerShape(12.dp),
                            onStationDropped = { station ->
                                onStationDroppedOnFavorites?.invoke(station)
                            },
                        )
                        .clip(RoundedCornerShape(12.dp))
                        .amaradioFocusHover(shape = RoundedCornerShape(12.dp))
                        .selectable(
                            selected = selected,
                            role = Role.Tab,
                            onClick = { onItemClick(screen) },
                        )
                        .semantics { contentDescription = titleText },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = screen.icon,
                        contentDescription = null,
                        tint = if (selected) AmaradioAmber else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
        }
    }
}

private fun sharedPrefHasExternalPlayer(context: Context): Boolean {
    return try {
        androidx.preference.PreferenceManager.getDefaultSharedPreferences(context).getBoolean("play_external", false)
    } catch (t: Throwable) {
        android.util.Log.w("MainScreen", "Failed to read play_external preference", t)
        false
    }
}
