package com.ounben.amaradio.tv

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.LiveHelp
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Monitor
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SpeakerGroup
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ounben.amaradio.AMARadioApp
import com.ounben.amaradio.R
import com.ounben.amaradio.audio.DynamicRangeCompressionMode
import com.ounben.amaradio.cast.CastBackend
import com.ounben.amaradio.cast.CastManager
import com.ounben.amaradio.cast.fcast.FCastManager
import com.ounben.amaradio.service.PlaybackSource
import com.ounben.amaradio.station.DataRadioStation
import com.ounben.amaradio.ui.FilterViewModel
import com.ounben.amaradio.ui.ServerInfoViewModel
import com.ounben.amaradio.ui.SettingsViewModel
import com.ounben.amaradio.ui.drcModeLabel
import com.ounben.amaradio.ui.launchSystemAudioOutputSwitcher

@Composable
fun TvSettingsScreen(
    settingsViewModel: SettingsViewModel,
    serverInfoViewModel: ServerInfoViewModel,
    filterViewModel: FilterViewModel,
    currentStation: DataRadioStation?,
    contentFocusRequester: FocusRequester,
    railFocusRequester: FocusRequester,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit
) {
    val context = LocalContext.current
    val app = context.applicationContext as AMARadioApp
    val settingsState by settingsViewModel.uiState.collectAsStateWithLifecycle()
    val serverState by serverInfoViewModel.uiState.collectAsStateWithLifecycle()
    val filterState by filterViewModel.uiState.collectAsStateWithLifecycle()
    val eqState by app.inAppEqualizerManager.uiState.collectAsStateWithLifecycle()
    val fcastManager = remember(context) { FCastManager.getInstance(context.applicationContext) }
    val isFCasting by fcastManager.isCasting.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        serverInfoViewModel.loadLocalDbInfo()
    }

    // Only expose SAF Backup/Restore on TV if a document picker is actually present
    val hasSafPicker = remember(context) {
        try {
            val probe = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "application/zip"
            }
            probe.resolveActivity(context.packageManager) != null
        } catch (_: Throwable) {
            false
        }
    }

    var showEqualizerDialog by remember { mutableStateOf(false) }
    var showDrcDialog by remember { mutableStateOf(false) }
    var showStationGainDialog by remember { mutableStateOf(false) }
    var showFCastDialog by remember { mutableStateOf(false) }
    var showThemePicker by remember { mutableStateOf(false) }
    var showLanguagePicker by remember { mutableStateOf(false) }
    var showCountryPicker by remember { mutableStateOf(false) }
    var showCoverArtDialog by remember { mutableStateOf(false) }
    var showAboutDialog by remember { mutableStateOf(false) }

    val drcMode = DynamicRangeCompressionMode.fromPrefValue(settingsState.dynamicRangeCompression)
    val castBackends = remember {
        CastBackend.availableBackends(CastManager.isGoogleCastSupported)
    }
    val currentCastBackend = CastBackend.resolve(settingsState.castBackend, CastManager.isGoogleCastSupported)

    val startupOptions = remember { listOf("last", "stations", "favorites", "history") }

    val themeEntries = stringArrayResource(R.array.theme_entries)
    val themeValues = stringArrayResource(R.array.theme_values)
    val currentThemeLabel = remember(settingsState.themeName, themeEntries, themeValues) {
        val idx = themeValues.indexOf(settingsState.themeName)
        if (idx in themeEntries.indices) themeEntries[idx] else settingsState.themeName
    }

    val languageEntries = stringArrayResource(R.array.language_entries)
    val languageValues = stringArrayResource(R.array.language_values)
    val currentLanguageLabel = remember(settingsState.language, languageEntries, languageValues) {
        val idx = languageValues.indexOf(settingsState.language)
        if (idx in languageEntries.indices) languageEntries[idx] else settingsState.language
    }

    val listState = rememberLazyListState()

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .focusRestorer(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(bottom = 16.dp)
    ) {
        // --- AUDIO & SOUND ---
        item(key = "header_audio") {
            TvSettingsSectionHeader(title = "${stringResource(R.string.settings_equalizer)} & Audio")
        }

        item(key = "setting_audio_output") {
            TvSettingsActionRow(
                icon = Icons.Default.SpeakerGroup,
                title = stringResource(R.string.action_audio_output),
                subtitle = stringResource(R.string.audio_output_open_system_settings),
                value = "",
                onClick = { launchSystemAudioOutputSwitcher(context) },
                modifier = Modifier
                    .focusRequester(contentFocusRequester)
                    .focusProperties { start = railFocusRequester }
            )
        }

        item(key = "setting_eq") {
            val eqValue = if (eqState.enabled) {
                eqState.activePreset?.name ?: stringResource(R.string.eq_preset_custom)
            } else {
                stringResource(R.string.drc_mode_off)
            }
            TvSettingsActionRow(
                icon = Icons.Default.Equalizer,
                title = stringResource(R.string.settings_equalizer),
                subtitle = stringResource(R.string.eq_enable),
                value = eqValue,
                onClick = { showEqualizerDialog = true },
                modifier = Modifier.focusProperties { start = railFocusRequester }
            )
        }

        item(key = "setting_drc") {
            TvSettingsActionRow(
                icon = Icons.Default.Compress,
                title = stringResource(R.string.settings_drc_title),
                subtitle = stringResource(R.string.settings_drc_desc),
                value = drcModeLabel(drcMode),
                onClick = { showDrcDialog = true },
                modifier = Modifier.focusProperties { start = railFocusRequester }
            )
        }

        item(key = "setting_normalization") {
            TvSettingsToggleRow(
                icon = Icons.Default.GraphicEq,
                title = stringResource(R.string.settings_volume_normalization),
                subtitle = stringResource(R.string.settings_volume_normalization_desc),
                checked = settingsState.volumeNormalization,
                onToggle = { enabled ->
                    settingsViewModel.updateBoolean("settings_volume_normalization", enabled)
                    app.stationAudioManager.setAutoNormalizationEnabled(enabled)
                },
                modifier = Modifier.focusProperties { start = railFocusRequester }
            )
        }

        if (currentStation != null) {
            item(key = "setting_station_gain") {
                TvSettingsActionRow(
                    icon = Icons.Default.Tune,
                    title = stringResource(R.string.action_station_gain),
                    subtitle = currentStation.Name,
                    value = "",
                    onClick = { showStationGainDialog = true },
                    modifier = Modifier.focusProperties { start = railFocusRequester }
                )
            }
        }

        // --- CASTING ---
        item(key = "header_cast") {
            TvSettingsSectionHeader(title = stringResource(R.string.settings_cast_backend))
        }

        if (castBackends.size > 1) {
            item(key = "setting_cast_backend") {
                val castLabel = when (currentCastBackend) {
                    CastBackend.GOOGLE_CAST -> stringResource(R.string.cast_backend_google_cast)
                    CastBackend.FCAST -> stringResource(R.string.cast_backend_fcast)
                    CastBackend.UPNP -> stringResource(R.string.cast_backend_upnp)
                    CastBackend.NONE -> stringResource(R.string.drc_mode_off)
                }
                TvSettingsActionRow(
                    icon = Icons.Default.Cast,
                    title = stringResource(R.string.settings_cast_backend),
                    subtitle = castLabel,
                    value = castLabel,
                    onClick = {
                        val nextIdx = (castBackends.indexOf(currentCastBackend) + 1) % castBackends.size
                        settingsViewModel.updateString(CastBackend.PREF_KEY, castBackends[nextIdx].prefValue)
                    },
                    modifier = Modifier.focusProperties { start = railFocusRequester }
                )
            }
        }

        if (currentCastBackend == CastBackend.FCAST) {
            item(key = "setting_fcast_devices") {
                TvSettingsActionRow(
                    icon = Icons.Default.Cast,
                    title = stringResource(R.string.fcast_dialog_title),
                    subtitle = if (isFCasting) stringResource(R.string.fcast_connected_content_desc) else stringResource(R.string.fcast_connect),
                    value = if (isFCasting) "●" else "",
                    onClick = { showFCastDialog = true },
                    modifier = Modifier.focusProperties { start = railFocusRequester }
                )
            }
        }

        // --- PLAYBACK & DISPLAY ---
        item(key = "header_playback") {
            TvSettingsSectionHeader(title = stringResource(R.string.settings_play))
        }

        item(key = "setting_cover_art") {
            val coverLabel = when (settingsState.coverArtProvider) {
                "musicbrainz" -> stringResource(R.string.cover_art_provider_musicbrainz)
                "itunes" -> stringResource(R.string.cover_art_provider_itunes)
                "auto" -> stringResource(R.string.cover_art_provider_auto)
                else -> stringResource(R.string.cover_art_provider_off)
            }
            TvSettingsActionRow(
                icon = Icons.Default.Album,
                title = stringResource(R.string.settings_cover_art_lookup),
                subtitle = coverLabel,
                value = coverLabel,
                onClick = { showCoverArtDialog = true },
                modifier = Modifier.focusProperties { start = railFocusRequester }
            )
        }

        item(key = "setting_load_icons") {
            TvSettingsToggleRow(
                icon = Icons.Default.Image,
                title = stringResource(R.string.settings_load_icons),
                subtitle = stringResource(
                    if (settingsState.loadIcons) R.string.settings_load_icons_on else R.string.settings_load_icons_off
                ),
                checked = settingsState.loadIcons,
                onToggle = { com.ounben.amaradio.Utils.setLoadIcons(context, it) },
                modifier = Modifier.focusProperties { start = railFocusRequester }
            )
        }

        item(key = "setting_local_country") {
            TvSettingsActionRow(
                icon = Icons.Default.Public,
                title = stringResource(R.string.filter_country) + " (${stringResource(R.string.action_local)})",
                subtitle = settingsState.localCountry,
                value = settingsState.localCountry,
                onClick = { showCountryPicker = true },
                modifier = Modifier.focusProperties { start = railFocusRequester }
            )
        }

        item(key = "setting_theme") {
            TvSettingsActionRow(
                icon = Icons.Default.Monitor,
                title = stringResource(R.string.settings_theme_selection_title),
                subtitle = currentThemeLabel,
                value = currentThemeLabel,
                onClick = { showThemePicker = true },
                modifier = Modifier.focusProperties { start = railFocusRequester }
            )
        }

        item(key = "setting_language") {
            TvSettingsActionRow(
                icon = Icons.Default.Language,
                title = stringResource(R.string.settings_language),
                subtitle = currentLanguageLabel,
                value = currentLanguageLabel,
                onClick = { showLanguagePicker = true },
                modifier = Modifier.focusProperties { start = railFocusRequester }
            )
        }

        item(key = "setting_startup_action") {
            val startLabel = when (settingsState.startupAction) {
                "stations" -> stringResource(R.string.startup_show_all_stations)
                "favorites" -> stringResource(R.string.startup_show_favorites)
                "history" -> stringResource(R.string.startup_show_history)
                else -> stringResource(R.string.startup_show_last_view)
            }
            TvSettingsActionRow(
                icon = Icons.Default.Home,
                title = stringResource(R.string.startup_action_title),
                subtitle = startLabel,
                value = startLabel,
                onClick = {
                    val idx = (startupOptions.indexOf(settingsState.startupAction) + 1) % startupOptions.size
                    settingsViewModel.updateString("startup_action", startupOptions[idx])
                },
                modifier = Modifier.focusProperties { start = railFocusRequester }
            )
        }

        item(key = "setting_skip_queue") {
            val isSource = settingsState.skipQueueAfterRestart == PlaybackSource.MODE_SOURCE
            val queueLabel = stringResource(
                if (isSource) R.string.settings_skip_queue_source else R.string.settings_skip_queue_history
            )
            TvSettingsActionRow(
                icon = Icons.Default.SkipNext,
                title = stringResource(R.string.settings_skip_queue_after_restart),
                subtitle = queueLabel,
                value = if (isSource) "Source" else "History",
                onClick = {
                    val next = if (isSource) PlaybackSource.MODE_HISTORY else PlaybackSource.MODE_SOURCE
                    settingsViewModel.updateString(PlaybackSource.PREF_KEY_MODE, next)
                },
                modifier = Modifier.focusProperties { start = railFocusRequester }
            )
        }

        item(key = "setting_audio_focus") {
            TvSettingsToggleRow(
                icon = Icons.AutoMirrored.Filled.VolumeUp,
                title = stringResource(R.string.settings_auto_resume_audio_focus),
                subtitle = stringResource(R.string.settings_auto_resume_audio_focus_desc),
                checked = settingsState.autoResumeAudioFocus,
                onToggle = { settingsViewModel.updateBoolean("settings_auto_resume_audio_focus", it) },
                modifier = Modifier.focusProperties { start = railFocusRequester }
            )
        }

        // --- DATABASE & SYNC ---
        item(key = "header_db") {
            TvSettingsSectionHeader(title = stringResource(R.string.database_summary_title))
        }

        item(key = "setting_db_sync") {
            val syncSubtitle = when {
                serverState.isSyncing && serverState.syncProgressText.isNotEmpty() -> serverState.syncProgressText
                !serverState.isSyncing && !serverState.error.isNullOrBlank() -> serverState.error!!
                else -> "${stringResource(R.string.database_total_stations)}: ${serverState.localStationCount} • ${stringResource(R.string.database_last_sync)}: ${serverState.lastSyncTime}"
            }
            TvSettingsActionRow(
                icon = Icons.Default.Refresh,
                title = stringResource(R.string.database_full_update),
                subtitle = syncSubtitle,
                value = if (serverState.isSyncing) stringResource(R.string.database_syncing) else stringResource(R.string.refresh),
                onClick = {
                    if (!serverState.isSyncing) serverInfoViewModel.triggerFullUpdate()
                },
                modifier = Modifier.focusProperties { start = railFocusRequester }
            )
        }

        item(key = "setting_auto_sync") {
            TvSettingsToggleRow(
                icon = Icons.Default.CloudSync,
                title = stringResource(R.string.settings_auto_db_update),
                subtitle = stringResource(R.string.settings_auto_db_update_desc),
                checked = settingsState.autoDbUpdate,
                onToggle = { settingsViewModel.updateBoolean("settings_auto_db_update", it) },
                modifier = Modifier.focusProperties { start = railFocusRequester }
            )
        }

        // --- BACKUP & RESTORE (Only when SAF picker is present on this TV device) ---
        if (hasSafPicker) {
            item(key = "header_backup") {
                TvSettingsSectionHeader(title = stringResource(R.string.settings_backup_restore))
            }
            item(key = "setting_backup_export") {
                TvSettingsActionRow(
                    icon = Icons.Default.CloudUpload,
                    title = stringResource(R.string.settings_export_backup),
                    subtitle = stringResource(R.string.settings_export_backup_desc),
                    value = "ZIP",
                    onClick = onExportBackup,
                    modifier = Modifier.focusProperties { start = railFocusRequester }
                )
            }
            item(key = "setting_backup_import") {
                TvSettingsActionRow(
                    icon = Icons.Default.CloudDownload,
                    title = stringResource(R.string.settings_import_backup),
                    subtitle = stringResource(R.string.settings_import_backup_desc),
                    value = "ZIP",
                    onClick = onImportBackup,
                    modifier = Modifier.focusProperties { start = railFocusRequester }
                )
            }
        }

        // --- ABOUT ---
        item(key = "header_about") {
            TvSettingsSectionHeader(title = stringResource(R.string.settings_about))
        }
        item(key = "setting_about") {
            TvSettingsActionRow(
                icon = Icons.AutoMirrored.Filled.LiveHelp,
                title = stringResource(R.string.app_name),
                subtitle = stringResource(R.string.ad_free_promise),
                value = "v${stringResource(R.string.version_name)}",
                onClick = { showAboutDialog = true },
                modifier = Modifier.focusProperties { start = railFocusRequester }
            )
        }
    }

    if (showEqualizerDialog) {
        TvEqualizerDialog(station = null, onDismiss = { showEqualizerDialog = false })
    }
    if (showDrcDialog) {
        TvDynamicRangeCompressionDialog(station = null, onDismiss = { showDrcDialog = false })
    }
    if (showStationGainDialog && currentStation != null) {
        TvStationGainDialog(station = currentStation, onDismiss = { showStationGainDialog = false })
    }
    if (showFCastDialog) {
        TvFCastDeviceDialog(onDismiss = { showFCastDialog = false })
    }
    if (showCoverArtDialog) {
        TvCoverArtSettingsDialog(onDismiss = { showCoverArtDialog = false })
    }
    if (showThemePicker) {
        TvListPreferenceDialog(
            title = stringResource(R.string.settings_theme_selection_title),
            currentValue = settingsState.themeName,
            entries = themeEntries,
            entryValues = themeValues,
            showSearch = false,
            onSelect = { selected ->
                settingsViewModel.updateString("theme_name", selected)
                showThemePicker = false
            },
            onDismiss = { showThemePicker = false }
        )
    }
    if (showLanguagePicker) {
        TvListPreferenceDialog(
            title = stringResource(R.string.settings_language),
            currentValue = settingsState.language,
            entries = languageEntries,
            entryValues = languageValues,
            showSearch = true,
            columns = 4,
            onSelect = { selected ->
                settingsViewModel.updateString("settings_language", selected)
                showLanguagePicker = false
            },
            onDismiss = { showLanguagePicker = false }
        )
    }
    if (showCountryPicker) {
        TvCategorySinglePickerDialog(
            title = stringResource(R.string.filter_select_country),
            options = filterState.countries,
            columns = 4,
            showCount = false,
            onSelect = { item ->
                settingsViewModel.updateString("settings_manual_country_code", item.code.uppercase())
                showCountryPicker = false
            },
            onClear = {
                settingsViewModel.updateString("settings_manual_country_code", "SYSTEM")
                showCountryPicker = false
            },
            onDismiss = { showCountryPicker = false }
        )
    }
    if (showAboutDialog) {
        TvDialogFrame(
            title = "${stringResource(R.string.app_name)} v${stringResource(R.string.version_name)}",
            subtitle = stringResource(R.string.ad_free_promise),
            onDismiss = { showAboutDialog = false }
        ) {
            LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f, fill = false)) {
                item {
                    Text(
                        text = stringResource(R.string.about_text),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TvActionButton(
                    label = stringResource(R.string.action_ok),
                    primary = true,
                    onClick = { showAboutDialog = false }
                )
            }
        }
    }
}

@Composable
private fun TvSettingsSectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.padding(top = 10.dp, bottom = 4.dp, start = 4.dp)
    )
}

@Composable
private fun TvSettingsActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    value: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    TvFocusableSurface(
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        modifier = modifier.fillMaxWidth()
    ) { _ ->
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(22.dp),
                tint = MaterialTheme.colorScheme.onSurface
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (value.isNotBlank()) {
                Text(
                    text = value,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun TvSettingsToggleRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    TvFocusableSurface(
        onClick = { onToggle(!checked) },
        selected = checked,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        modifier = modifier.fillMaxWidth()
    ) { _ ->
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(22.dp),
                tint = if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(modifier = Modifier.width(10.dp))
            Switch(
                checked = checked,
                onCheckedChange = null,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                    checkedTrackColor = MaterialTheme.colorScheme.primary
                )
            )
        }
    }
}

@Composable
private fun TvListPreferenceDialog(
    title: String,
    currentValue: String,
    entries: Array<String>,
    entryValues: Array<String>,
    showSearch: Boolean,
    columns: Int = 1,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    val allOptions = remember(entries, entryValues) {
        val count = minOf(entries.size, entryValues.size)
        List(count) { idx -> entries[idx] to entryValues[idx] }
    }
    val filteredOptions = remember(query, allOptions) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            allOptions
        } else {
            allOptions.filter { (label, code) ->
                label.contains(trimmed, ignoreCase = true) ||
                    code.contains(trimmed, ignoreCase = true)
            }
        }
    }

    val listState = rememberLazyListState()
    val gridState = rememberLazyGridState()
    val searchFocus = remember { FocusRequester() }
    val selectedItemFocus = remember { FocusRequester() }
    val firstItemFocus = remember { FocusRequester() }

    val selectedFilteredIndex = remember(filteredOptions, currentValue) {
        filteredOptions.indexOfFirst { (_, value) -> value == currentValue }
    }

    LaunchedEffect(Unit) {
        if (selectedFilteredIndex >= 0) {
            if (columns > 1) gridState.scrollToItem(selectedFilteredIndex)
            else listState.scrollToItem(selectedFilteredIndex)
            withFrameNanos { }
            runCatching { selectedItemFocus.requestFocus() }
        } else if (showSearch) {
            runCatching { searchFocus.requestFocus() }
        } else if (filteredOptions.isNotEmpty()) {
            runCatching { firstItemFocus.requestFocus() }
        }
    }

    LaunchedEffect(query) {
        if (query.isNotEmpty()) {
            if (columns > 1) gridState.scrollToItem(0) else listState.scrollToItem(0)
        }
    }

    TvDialogFrame(
        title = title,
        maxWidth = if (columns > 1) 860.dp else 720.dp,
        onDismiss = onDismiss
    ) {
        if (showSearch) {
            TvDirectInputBar(
                value = query,
                onValueChange = { query = it },
                placeholder = stringResource(R.string.searchpreference_search),
                focusRequester = searchFocus,
                onSubmit = {
                    if (filteredOptions.isNotEmpty()) runCatching { firstItemFocus.requestFocus() }
                },
                onMoveDown = {
                    if (filteredOptions.isNotEmpty()) runCatching { firstItemFocus.requestFocus() }
                }
            )
            Spacer(modifier = Modifier.height(10.dp))
        }

        if (filteredOptions.isEmpty()) {
            Text(
                text = stringResource(R.string.searchpreference_no_results),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(vertical = 16.dp)
            )
        } else if (columns > 1) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(columns),
                state = gridState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                gridItemsIndexed(filteredOptions, key = { _, pair -> pair.second }) { idx, (label, value) ->
                    val isSelected = value == currentValue
                    val itemModifier = Modifier
                        .fillMaxWidth()
                        .then(if (idx == 0) Modifier.focusRequester(firstItemFocus) else Modifier)
                        .then(if (isSelected) Modifier.focusRequester(selectedItemFocus) else Modifier)
                    TvFocusableSurface(
                        onClick = { onSelect(value) },
                        selected = isSelected,
                        shape = RoundedCornerShape(4.dp),
                        unfocusedColor = MaterialTheme.colorScheme.surfaceVariant,
                        selectedColor = MaterialTheme.colorScheme.surfaceVariant,
                        focusedColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        modifier = itemModifier
                    ) { isFocused ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = if (isSelected || isFocused) FontWeight.Bold else FontWeight.SemiBold,
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (isSelected) {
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
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                itemsIndexed(filteredOptions, key = { _, pair -> pair.second }) { idx, (label, value) ->
                    val isSelected = value == currentValue
                    val itemModifier = Modifier
                        .fillMaxWidth()
                        .then(if (idx == 0) Modifier.focusRequester(firstItemFocus) else Modifier)
                        .then(if (isSelected) Modifier.focusRequester(selectedItemFocus) else Modifier)
                    TvFocusableSurface(
                        onClick = { onSelect(value) },
                        selected = isSelected,
                        shape = RoundedCornerShape(4.dp),
                        unfocusedColor = MaterialTheme.colorScheme.surfaceVariant,
                        selectedColor = MaterialTheme.colorScheme.surfaceVariant,
                        focusedColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                        modifier = itemModifier
                    ) { isFocused ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = isSelected,
                                onClick = null,
                                colors = RadioButtonDefaults.colors(
                                    selectedColor = MaterialTheme.colorScheme.primary,
                                    unselectedColor = MaterialTheme.colorScheme.onSurface
                                )
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = label,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = if (isSelected || isFocused) FontWeight.Bold else FontWeight.SemiBold,
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            TvActionButton(
                label = stringResource(R.string.action_cancel),
                onClick = onDismiss
            )
        }
    }
}
