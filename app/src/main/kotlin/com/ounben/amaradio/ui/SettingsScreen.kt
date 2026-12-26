package com.ounben.amaradio.ui

import android.content.Context
import android.os.PowerManager
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Launch
import androidx.compose.material.icons.automirrored.filled.LiveHelp
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.ounben.amaradio.AMARadioApp
import com.ounben.amaradio.R
import com.ounben.amaradio.utils.UiScaler
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.Locale
import kotlin.math.abs

@Serializable
private data class CountryJson(
    val name: String? = null,
    val code: String? = null
)

@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    serverInfoViewModel: ServerInfoViewModel,
    onOpenProxy: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenStatistics: () -> Unit,
    onOpenEqualizer: () -> Unit,
    onBatteryOptimize: () -> Unit,
    onRateApp: () -> Unit,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val serverInfoUiState by serverInfoViewModel.uiState.collectAsStateWithLifecycle()
    val scrollState = rememberScrollState()

    BindScrollNavigation(scrollState = scrollState)

    val context = LocalContext.current
    fun checkBatteryIgnoring(): Boolean {
        return try {
            val pm = context.applicationContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
            pm?.isIgnoringBatteryOptimizations(context.packageName) == true
        } catch (t: Throwable) {
            android.util.Log.w("SettingsScreen", "Failed to check battery optimization status", t)
            true
        }
    }
    var isIgnoringBatteryOpt by remember { mutableStateOf(checkBatteryIgnoring()) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        isIgnoringBatteryOpt = checkBatteryIgnoring()
        serverInfoViewModel.loadLocalDbInfo()
    }

    SingleTabContainer(titleRes = R.string.nav_item_settings) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val horizontalPadding = adaptiveHorizontalContentPadding(
                availableWidth = maxWidth,
                baseHorizontalPadding = 16.dp,
            )
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScrollbar(scrollState)
                    .verticalScroll(scrollState)
                    .padding(horizontal = horizontalPadding, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
            if (!uiState.isReviewCompleted || !isIgnoringBatteryOpt) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    if (!uiState.isReviewCompleted) {
                        val app = LocalContext.current.applicationContext as? AMARadioApp
                        if (app != null) {
                            SettingsClickable(
                                title = stringResource(app.reviewManager.getLabelRes()),
                                summary = stringResource(app.reviewManager.getSummaryRes()),
                                icon = Icons.Default.Star,
                                verticalPadding = 4.dp,
                                onClick = onRateApp
                            )
                            HorizontalDivider(
                                modifier = Modifier.padding(vertical = 4.dp),
                                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.1f)
                            )
                        }
                    }

                    if (!isIgnoringBatteryOpt) {
                        val isDark = isSystemInDarkTheme()
                        val batteryIconTint = if (isDark) SolidRedError else SolidRedErrorLight
                        SettingsClickable(
                            title = stringResource(R.string.settings_disable_battery_optimization),
                            summary = stringResource(R.string.settings_disable_battery_optimization_desc),
                            icon = Icons.Outlined.WarningAmber,
                            iconTint = batteryIconTint,
                            iconSize = 32.dp,
                            verticalPadding = 4.dp,
                            onClick = onBatteryOptimize
                        )
                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 4.dp),
                            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.1f)
                        )
                    }
                }
            }

            // Database info
            SettingsCategory(title = stringResource(R.string.database_summary_title)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    InfoRow(stringResource(R.string.database_last_sync), serverInfoUiState.lastSyncTime)
                    InfoRow(stringResource(R.string.database_total_stations), "${serverInfoUiState.localStationCount}")

                    if (serverInfoUiState.isSyncing) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.database_syncing),
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Bold,
                                color = AmaradioAmber
                            )
                            if (serverInfoUiState.syncProgressText.isNotEmpty()) {
                                Text(
                                    text = serverInfoUiState.syncProgressText,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth().height(6.dp),
                            color = AmaradioAmber,
                            trackColor = MaterialTheme.colorScheme.primaryContainer
                        )
                    }

                    serverInfoUiState.error?.let { errorText ->
                        Text(
                            text = errorText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    SettingsSwitch(
                        title = stringResource(R.string.settings_auto_db_update),
                        summary = stringResource(R.string.settings_auto_db_update_desc),
                        checked = uiState.autoDbUpdate,
                        icon = Icons.Default.CloudSync,
                        onCheckedChange = { viewModel.updateBoolean("settings_auto_db_update", it) }
                    )
                    
                    Spacer(modifier = Modifier.height(8.dp))
                    
                    Button(
                        onClick = { serverInfoViewModel.triggerFullUpdate() },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !serverInfoUiState.isSyncing,
                        colors = ButtonDefaults.buttonColors(containerColor = AmaradioAmber, contentColor = Color.Black)
                    ) {
                        if (serverInfoUiState.isSyncing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                color = Color.White,
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(Icons.Default.Refresh, contentDescription = stringResource(R.string.refresh))
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(if (serverInfoUiState.isSyncing) stringResource(R.string.database_syncing) else stringResource(R.string.database_full_update))
                    }
                }
            }

            // Appearance
            SettingsCategory(title = stringResource(R.string.settings_appearance)) {
                SettingsListPreference(
                    title = stringResource(R.string.settings_theme_selection_title),
                    currentValue = uiState.themeName,
                    entries = stringArrayResource(R.array.theme_entries),
                    entryValues = stringArrayResource(R.array.theme_values),
                    icon = Icons.Default.Monitor,
                    onValueChange = { viewModel.updateString("theme_name", it) }
                )
                var showUiScaleSheet by rememberSaveable { mutableStateOf(false) }
                val activeUiScale = remember(uiState.uiScaleLevel) {
                    UiScaler.parseScaleFactor(uiState.uiScaleLevel)
                }
                val uiScaleSummary = if (abs(activeUiScale - UiScaler.SCALE_STANDARD) < 0.005f) {
                    "${stringResource(R.string.ui_scale_standard)} (${UiScaler.formatPercent(activeUiScale)})"
                } else {
                    UiScaler.formatPercent(activeUiScale)
                }
                SettingsClickable(
                    title = stringResource(R.string.settings_ui_scale),
                    summary = uiScaleSummary,
                    icon = Icons.Default.FormatSize,
                    onClick = { showUiScaleSheet = true }
                )
                if (showUiScaleSheet) {
                    UiScaleBottomSheet(
                        activeScale = activeUiScale,
                        onApply = { newScale ->
                            viewModel.updateString(UiScaler.PREF_KEY_UI_SCALE, UiScaler.toPrefValue(newScale))
                            showUiScaleSheet = false
                        },
                        onDismiss = { showUiScaleSheet = false }
                    )
                }
                SettingsListPreference(
                    title = stringResource(R.string.settings_language),
                    currentValue = uiState.language,
                    entries = stringArrayResource(R.array.language_entries),
                    entryValues = stringArrayResource(R.array.language_values),
                    icon = Icons.Default.Language,
                    onValueChange = { viewModel.updateString("settings_language", it) }
                )

                // Local Country Preference
                var showCountryDialog by rememberSaveable { mutableStateOf(false) }
                val currentCountryCode = uiState.localCountry
                val currentCountryName = if (currentCountryCode == "SYSTEM") {
                    stringResource(R.string.theme_system)
                } else {
                    val countryName = com.ounben.amaradio.CountryCodeDictionary.instance.getCountryByCode(currentCountryCode) ?: currentCountryCode
                    "$countryName ($currentCountryCode)"
                }
                val currentCountryDisplay = if (currentCountryCode == "SYSTEM") {
                    stringResource(R.string.theme_system)
                } else {
                    val flag = com.ounben.amaradio.utils.EmojiUtils.getFlagEmoji(currentCountryCode) ?: ""
                    if (flag.isNotEmpty()) "$flag $currentCountryName" else currentCountryName
                }

                SettingsClickable(
                    title = stringResource(R.string.filter_country),
                    summary = currentCountryDisplay,
                    summaryContentDescription = currentCountryName,
                    icon = Icons.Default.Public,
                    onClick = { showCountryDialog = true }
                )

                if (showCountryDialog) {
                    val systemLabel = stringResource(R.string.theme_system)
                    val countryOptions = remember(systemLabel) {
                        val list = mutableListOf(
                            FilterViewModel.CategoryItem("SYSTEM", systemLabel, emoji = "🌐", count = 0)
                        )
                        try {
                            val inputStream = context.applicationContext.resources.openRawResource(R.raw.countries)
                            val jsonContent = inputStream.bufferedReader().use { it.readText() }
                            val json = Json { ignoreUnknownKeys = true }
                            val countries = json.decodeFromString<List<CountryJson>>(jsonContent)
                            val categories = countries.mapNotNull { item ->
                                val code = item.code?.uppercase(Locale.ROOT) ?: return@mapNotNull null
                                val rawName = item.name ?: code
                                val label = com.ounben.amaradio.CountryCodeDictionary.instance.getCountryByCode(code) ?: rawName
                                val emoji = com.ounben.amaradio.utils.EmojiUtils.getFlagEmoji(code) ?: ""
                                FilterViewModel.CategoryItem(code, label, emoji = emoji, count = 0)
                            }.sortedBy { it.label }
                            list.addAll(categories)
                        } catch (t: Throwable) {
                            android.util.Log.e("SettingsScreen", "Error parsing countries", t)
                        }
                        list
                    }
                    SearchableSelectionDialog(
                        title = stringResource(R.string.filter_country),
                        options = countryOptions,
                        showCount = false,
                        onSelect = { item ->
                            viewModel.updateString("settings_manual_country_code", item.code)
                            showCountryDialog = false
                        },
                        onDismiss = { showCountryDialog = false }
                    )
                }

                val androidAutoLayoutEntries = arrayOf(
                    stringResource(R.string.action_list_view),
                    stringResource(R.string.action_grid_view)
                )
                val androidAutoLayoutValues = arrayOf(
                    com.ounben.amaradio.service.AMARadioBrowser.ANDROID_AUTO_LAYOUT_LIST,
                    com.ounben.amaradio.service.AMARadioBrowser.ANDROID_AUTO_LAYOUT_GRID
                )
                SettingsListPreference(
                    title = stringResource(R.string.settings_android_auto_layout),
                    currentValue = uiState.androidAutoLayout,
                    entries = androidAutoLayoutEntries,
                    entryValues = androidAutoLayoutValues,
                    icon = Icons.Default.DirectionsCar,
                    onValueChange = {
                        viewModel.updateString(
                            com.ounben.amaradio.service.AMARadioBrowser.PREF_KEY_ANDROID_AUTO_LAYOUT,
                            it
                        )
                    }
                )

                SettingsSwitch(
                    title = stringResource(R.string.settings_show_shuffle_button),
                    summary = stringResource(R.string.settings_show_shuffle_button_desc),
                    checked = uiState.showShuffleButton,
                    icon = Icons.Default.Shuffle,
                    onCheckedChange = { viewModel.updateBoolean("settings_show_shuffle_button", it) }
                )

                SettingsSwitch(
                    title = stringResource(R.string.settings_show_scroll_buttons),
                    summary = stringResource(R.string.settings_show_scroll_buttons_desc),
                    checked = uiState.showScrollButtons,
                    icon = Icons.Default.UnfoldMore,
                    onCheckedChange = { viewModel.updateBoolean("settings_show_scroll_buttons", it) }
                )
            }

            // Startup Behaviour
            SettingsCategory(title = stringResource(R.string.settings_startup_behaviour)) {
                SettingsListPreference(
                    title = stringResource(R.string.startup_action_title),
                    currentValue = uiState.startupAction,
                    entries = stringArrayResource(R.array.startup_action_entries),
                    entryValues = stringArrayResource(R.array.startup_action_entryvalues),
                    icon = Icons.Default.Home,
                    onValueChange = { viewModel.updateString("startup_action", it) }
                )
                // Which list previous/next walk after the app/service was restarted
                SettingsListPreference(
                    title = stringResource(R.string.settings_skip_queue_after_restart),
                    currentValue = uiState.skipQueueAfterRestart,
                    entries = arrayOf(
                        stringResource(R.string.settings_skip_queue_history),
                        stringResource(R.string.settings_skip_queue_source)
                    ),
                    entryValues = arrayOf(
                        com.ounben.amaradio.service.PlaybackSource.MODE_HISTORY,
                        com.ounben.amaradio.service.PlaybackSource.MODE_SOURCE
                    ),
                    icon = Icons.Default.SkipNext,
                    onValueChange = {
                        viewModel.updateString(com.ounben.amaradio.service.PlaybackSource.PREF_KEY_MODE, it)
                    }
                )
            }

            // Player
            SettingsCategory(title = stringResource(R.string.settings_play)) {
                SettingsSwitch(
                    title = stringResource(R.string.settings_play_external),
                    checked = uiState.playExternal,
                    icon = Icons.AutoMirrored.Filled.Launch,
                    onCheckedChange = { viewModel.updateBoolean("play_external", it) }
                )
                SettingsSwitch(
                    title = stringResource(R.string.settings_warn_no_wifi),
                    checked = uiState.warnNoWifi,
                    icon = Icons.Default.WarningAmber,
                    onCheckedChange = { viewModel.updateBoolean("warn_no_wifi", it) }
                )
                SettingsSwitch(
                    title = stringResource(R.string.settings_pause_when_noisy),
                    checked = uiState.pauseWhenNoisy,
                    icon = Icons.Default.Headphones,
                    onCheckedChange = { viewModel.updateBoolean("pause_when_noisy", it) }
                )
                SettingsSwitch(
                    title = stringResource(R.string.settings_remove_notification_on_stop),
                    checked = uiState.removeNotificationOnStop,
                    icon = Icons.Default.NotificationsOff,
                    onCheckedChange = { viewModel.updateBoolean("settings_remove_notification_on_stop", it) }
                )
                val autoResumeAllowed = !uiState.removeNotificationOnStop
                SettingsSwitch(
                    title = stringResource(R.string.settings_auto_resume_audio_focus),
                    summary = if (!autoResumeAllowed) {
                        stringResource(R.string.settings_auto_resume_audio_focus_disabled_hint)
                    } else {
                        null
                    },
                    checked = autoResumeAllowed && uiState.autoResumeAudioFocus,
                    enabled = autoResumeAllowed,
                    icon = Icons.AutoMirrored.Filled.VolumeUp,
                    onCheckedChange = { viewModel.updateBoolean("settings_auto_resume_audio_focus", it) }
                )
                SettingsSwitch(
                    title = stringResource(R.string.settings_volume_normalization),
                    summary = stringResource(R.string.settings_volume_normalization_desc),
                    checked = uiState.volumeNormalization,
                    icon = Icons.Default.GraphicEq,
                    onCheckedChange = { viewModel.updateBoolean("settings_volume_normalization", it) }
                )
                if (com.ounben.amaradio.audio.DynamicRangeCompressorManager.isApiSupported) {
                    val currentDrcMode = com.ounben.amaradio.audio.DynamicRangeCompressionMode.fromPrefValue(
                        uiState.dynamicRangeCompression
                    )
                    var showDrcDialog by rememberSaveable { mutableStateOf(false) }
                    SettingsClickable(
                        title = stringResource(R.string.settings_drc_title),
                        summary = drcModeLabel(currentDrcMode),
                        icon = Icons.Default.Compress,
                        iconTint = if (currentDrcMode != com.ounben.amaradio.audio.DynamicRangeCompressionMode.OFF) {
                            AmaradioAmber
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        trailingContent = {
                            Icon(
                                imageVector = Icons.Default.ChevronRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        },
                        onClick = { showDrcDialog = true }
                    )
                    if (showDrcDialog) {
                        DynamicRangeCompressionDialog(
                            station = null,
                            onDismiss = { showDrcDialog = false }
                        )
                    }
                }
                val currentCoverArtProvider = com.ounben.amaradio.coverart.CoverArtProvider.fromPrefValue(uiState.coverArtProvider)
                var showCoverArtDialog by rememberSaveable { mutableStateOf(false) }
                SettingsClickable(
                    title = stringResource(R.string.settings_cover_art_lookup),
                    summary = coverArtProviderDisplayLabel(currentCoverArtProvider),
                    icon = Icons.Default.Album,
                    iconTint = if (currentCoverArtProvider != com.ounben.amaradio.coverart.CoverArtProvider.OFF) {
                        AmaradioAmber
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    trailingContent = {
                        Icon(
                            imageVector = Icons.Default.ChevronRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    },
                    onClick = { showCoverArtDialog = true }
                )
                if (showCoverArtDialog) {
                    CoverArtSettingsDialog(onDismiss = { showCoverArtDialog = false })
                }
                SettingsSwitch(
                    title = stringResource(R.string.settings_load_icons),
                    summary = stringResource(
                        if (uiState.loadIcons) R.string.settings_load_icons_on else R.string.settings_load_icons_off
                    ),
                    checked = uiState.loadIcons,
                    icon = Icons.Default.Image,
                    onCheckedChange = { com.ounben.amaradio.Utils.setLoadIcons(context, it) }
                )
                val hasShakeSensor = remember(context) {
                    com.ounben.amaradio.shake.ShakeDetector.isSupported(context)
                }
                if (hasShakeSensor) {
                    var showShakeDialog by rememberSaveable { mutableStateOf(false) }
                    SettingsClickable(
                        title = stringResource(R.string.settings_shake_title),
                        summary = shakeConfigSummaryLabel(uiState.shakeConfig),
                        icon = Icons.Default.Vibration,
                        iconTint = if (uiState.shakeConfig.isEnabled) {
                            AmaradioAmber
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        trailingContent = {
                            Icon(
                                imageVector = Icons.Default.ChevronRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        },
                        onClick = { showShakeDialog = true }
                    )
                    if (showShakeDialog) {
                        ShakeSettingsDialog(onDismiss = { showShakeDialog = false })
                    }
                }
                val availableCastBackends = remember {
                    com.ounben.amaradio.cast.CastBackend.availableBackends(
                        com.ounben.amaradio.cast.CastManager.isGoogleCastSupported
                    )
                }
                if (availableCastBackends.size > 1) {
                    val castEntries = availableCastBackends.map { backend ->
                        when (backend) {
                            com.ounben.amaradio.cast.CastBackend.GOOGLE_CAST -> stringResource(R.string.cast_backend_google_cast)
                            com.ounben.amaradio.cast.CastBackend.FCAST -> stringResource(R.string.cast_backend_fcast)
                            com.ounben.amaradio.cast.CastBackend.UPNP -> stringResource(R.string.cast_backend_upnp)
                            com.ounben.amaradio.cast.CastBackend.NONE -> stringResource(R.string.drc_mode_off)
                        }
                    }.toTypedArray()
                    val castValues = availableCastBackends.map { it.prefValue }.toTypedArray()
                    SettingsListPreference(
                        title = stringResource(R.string.settings_cast_backend),
                        currentValue = uiState.castBackend,
                        entries = castEntries,
                        entryValues = castValues,
                        icon = Icons.Default.Cast,
                        onValueChange = { viewModel.updateString(com.ounben.amaradio.cast.CastBackend.PREF_KEY, it) }
                    )
                }
                SettingsClickable(
                    title = stringResource(R.string.settings_equalizer),
                    icon = Icons.Default.Equalizer,
                    trailingContent = {
                        Icon(
                            imageVector = Icons.Default.ChevronRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    },
                    onClick = onOpenEqualizer
                )
            }

            // Backup & Restore
            SettingsCategory(title = stringResource(R.string.settings_backup_restore)) {
                SettingsClickable(
                    title = stringResource(R.string.settings_export_backup),
                    summary = stringResource(R.string.settings_export_backup_desc),
                    icon = Icons.Default.CloudUpload,
                    onClick = onExportBackup
                )
                SettingsClickable(
                    title = stringResource(R.string.settings_import_backup),
                    summary = stringResource(R.string.settings_import_backup_desc),
                    icon = Icons.Default.CloudDownload,
                    onClick = onImportBackup
                )
            }

            // Other
            SettingsCategory(title = stringResource(R.string.settings_other)) {
                SettingsSwitch(
                    title = stringResource(R.string.settings_station_click_counter),
                    summary = stringResource(R.string.settings_station_click_counter_desc),
                    checked = uiState.stationClickCounter,
                    icon = Icons.Default.Analytics,
                    onCheckedChange = { viewModel.updateBoolean("settings_station_click_counter", it) }
                )
                SettingsClickable(
                    title = stringResource(R.string.settings_statistics),
                    icon = Icons.Default.Poll,
                    onClick = onOpenStatistics
                )
                SettingsClickable(
                    title = stringResource(R.string.settings_about),
                    icon = Icons.AutoMirrored.Filled.LiveHelp,
                    onClick = onOpenAbout
                )
            }
        }
        }
    }
}

@Composable
fun SettingsCategory(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(bottom = 4.dp)
        )
        content()
        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.outline.copy(alpha = 0.1f))
    }
}

@Composable
fun SettingsSwitch(
    title: String,
    checked: Boolean,
    icon: ImageVector,
    summary: String? = null,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit
) {
    val contentAlpha = if (enabled) 1f else 0.38f
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .amaradioFocusHover(shape = RoundedCornerShape(8.dp))
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                onValueChange = onCheckedChange
            )
            .padding(vertical = 12.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier.size(32.dp),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface.copy(alpha = contentAlpha)
            )
        }
        Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = contentAlpha)
            )
            if (!summary.isNullOrBlank()) {
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(
                        alpha = if (enabled) 1f else 0.7f
                    )
                )
            }
        }
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

@Composable
fun SettingsClickable(
    title: String,
    summary: String? = null,
    summaryContentDescription: String? = null,
    icon: ImageVector,
    iconTint: Color = MaterialTheme.colorScheme.onSurface,
    iconSize: Dp = 24.dp,
    verticalPadding: Dp = 12.dp,
    trailingContent: (@Composable () -> Unit)? = null,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .amaradioFocusHover(shape = RoundedCornerShape(8.dp))
            .clickable { onClick() }
            .padding(vertical = verticalPadding, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier.size(32.dp),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(iconSize)
            )
        }
        Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (!summary.isNullOrBlank()) {
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = if (summaryContentDescription != null) {
                        Modifier.clearAndSetSemantics { contentDescription = summaryContentDescription }
                    } else Modifier
                )
            }
        }
        if (trailingContent != null) {
            Spacer(modifier = Modifier.width(8.dp))
            trailingContent()
        }
    }
}

@Composable
fun SettingsListPreference(
    title: String,
    currentValue: String,
    entries: Array<String>,
    entryValues: Array<String>,
    icon: ImageVector,
    onValueChange: (String) -> Unit
) {
    var showDialog by rememberSaveable(title) { mutableStateOf(false) }
    val currentIndex = entryValues.indexOf(currentValue).coerceAtLeast(0)
    val currentLabel = if (entries.isNotEmpty()) entries[currentIndex] else currentValue

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .amaradioFocusHover(shape = RoundedCornerShape(8.dp))
            .clickable { showDialog = true }
            .padding(vertical = 12.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier.size(32.dp),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface)
        }
        Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (!currentLabel.isNullOrBlank()) {
                Text(text = currentLabel, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }

    if (showDialog) {
        AlertDialog(
            onDismissRequest = { showDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            tonalElevation = 0.dp,
            title = { 
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                ) 
            },
            text = {
                val listState = rememberLazyListState()
                BindListScrollRangeAccessibility(listState = listState, enabled = entries.isNotEmpty())
                // LazyColumn with a fixed max height to ensure scrollability in the dialog
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 400.dp)
                        .verticalScrollbar(listState)
                ) {
                    itemsIndexed(entries) { index, label ->
                        // Only show non-empty entries and ensure we have a corresponding value
                        if (label.trim().isNotEmpty() && index < entryValues.size) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .amaradioFocusHover(shape = RoundedCornerShape(8.dp))
                                    .clickable { 
                                        onValueChange(entryValues[index])
                                        showDialog = false 
                                    }
                                    .listItemSemantics(index)
                                    .padding(vertical = 12.dp, horizontal = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = (index == currentIndex),
                                    onClick = null,
                                    colors = RadioButtonDefaults.colors(
                                        selectedColor = AmaradioAmber,
                                        unselectedColor = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { showDialog = false },
                    modifier = Modifier.amaradioFocusHover(shape = RoundedCornerShape(8.dp)),
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant)
                ) {
                    Text(
                        text = stringResource(R.string.action_cancel),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun UiScaleBottomSheet(
    activeScale: Float,
    onApply: (Float) -> Unit,
    onDismiss: () -> Unit
) {
    var draftScale by rememberSaveable(activeScale) { mutableFloatStateOf(activeScale) }
    val percentText = remember(draftScale) { UiScaler.formatPercent(draftScale) }
    val isModifiedFromDefault = abs(draftScale - UiScaler.SCALE_STANDARD) >= 0.005f

    val currentDensity = LocalDensity.current
    val previewDensity = remember(currentDensity, activeScale, draftScale) {
        val safeActive = if (activeScale > 0f) activeScale else UiScaler.SCALE_STANDARD
        val unscaledDensity = currentDensity.density / safeActive
        Density(
            density = unscaledDensity * draftScale,
            fontScale = currentDensity.fontScale
        )
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val sheetScrollState = rememberScrollState()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        sheetMaxWidth = MAX_BOTTOM_SHEET_WIDTH,
        sheetGesturesEnabled = false,
        dragHandle = null,
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScrollbar(sheetScrollState)
                .verticalScroll(sheetScrollState)
                .padding(horizontal = 20.dp)
                .padding(top = 20.dp, bottom = 16.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = stringResource(R.string.settings_ui_scale),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )

            // Live proportional preview of two station rows in a fixed-height container
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(148.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.background)
                    .border(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                        shape = RoundedCornerShape(12.dp)
                    )
            ) {
                CompositionLocalProvider(LocalDensity provides previewDensity) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        UiScalePreviewStationRow(
                            name = "AMARadio Lounge",
                            details = "256 kbps | MP3 | 2117",
                            tags = "chillout, lounge",
                            isPlaying = true,
                            isFavorite = true
                        )
                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 12.dp),
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
                        )
                        UiScalePreviewStationRow(
                            name = "Classic FM",
                            details = "192 kbps | AAC | 1840",
                            tags = "classical, acoustic",
                            isPlaying = false,
                            isFavorite = false
                        )
                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 12.dp),
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
                        )
                        UiScalePreviewStationRow(
                            name = "Jazz Radio",
                            details = "128 kbps | MP3 | 960",
                            tags = "jazz, smooth",
                            isPlaying = false,
                            isFavorite = false
                        )
                    }
                }
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = percentText,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (isModifiedFromDefault) AmaradioAmber else MaterialTheme.colorScheme.onSurface
                )

                AmaradioSlider(
                    value = draftScale,
                    onValueChange = { draftScale = UiScaler.normalizeScaleFactor(it) },
                    valueRange = UiScaler.MIN_SCALE..UiScaler.MAX_SCALE,
                    steps = UiScaler.SLIDER_STEPS,
                    debugTag = "ui_scale",
                    modifier = Modifier.semantics {
                        stateDescription = percentText
                    }
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = UiScaler.formatPercent(UiScaler.MIN_SCALE),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = UiScaler.formatPercent(UiScaler.SCALE_STANDARD),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = UiScaler.formatPercent(UiScaler.MAX_SCALE),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = { draftScale = UiScaler.SCALE_STANDARD },
                    enabled = isModifiedFromDefault,
                    modifier = Modifier.heightIn(min = 48.dp),
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant)
                ) {
                    Text(
                        text = stringResource(R.string.action_reset),
                        color = if (isModifiedFromDefault) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.outline
                        }
                    )
                }
                TextButton(
                    onClick = { onApply(draftScale) },
                    modifier = Modifier.heightIn(min = 48.dp),
                    colors = ButtonDefaults.textButtonColors(contentColor = AmaradioAmber)
                ) {
                    Text(
                        text = stringResource(R.string.action_ok),
                        fontWeight = FontWeight.Bold,
                        color = AmaradioAmber
                    )
                }
            }
        }
    }
}

@Composable
private fun UiScalePreviewStationRow(
    name: String,
    details: String,
    tags: String,
    isPlaying: Boolean,
    isFavorite: Boolean
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp, horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Radio,
                contentDescription = null,
                tint = if (isPlaying) AmaradioAmber else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(26.dp)
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = name,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = if (isPlaying) AmaradioAmber else MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = details,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = tags,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Box(
            modifier = Modifier.size(48.dp),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (isFavorite) Icons.Filled.Star else Icons.Outlined.StarOutline,
                contentDescription = null,
                tint = if (isFavorite) AmaradioAmber else MaterialTheme.colorScheme.onSurface
            )
        }
    }
}
