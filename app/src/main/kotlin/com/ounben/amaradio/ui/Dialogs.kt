package com.ounben.amaradio.ui

import android.app.SearchManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CollectionInfo
import androidx.compose.ui.semantics.CollectionItemInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.collectionInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.core.content.edit
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.preference.PreferenceManager
import com.ounben.amaradio.R
import com.ounben.amaradio.Utils
import com.ounben.amaradio.database.AMARadioDatabase
import com.ounben.amaradio.database.toDataStation
import com.ounben.amaradio.favorites.AssignFavoriteListsDialog
import com.ounben.amaradio.history.TrackHistoryEntry
import com.ounben.amaradio.players.PlayStationTask
import com.ounben.amaradio.players.selector.PlayerType
import com.ounben.amaradio.recorder.formatAccessibleDuration
import com.ounben.amaradio.service.PlayerServiceUtil
import com.ounben.amaradio.station.DataRadioStation
import com.ounben.amaradio.station.StationActions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.Proxy
import java.net.URLEncoder
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SleepTimerDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val sharedPref = remember { PreferenceManager.getDefaultSharedPreferences(context) }
    val cur = PlayerServiceUtil.getTimerSeconds()
    
    val minMinutes = 1
    val maxMinutes = 120

    var sliderValue by remember {
        mutableStateOf(
            (if (cur <= 0) sharedPref.getInt("sleep_timer_default_minutes", 10)
            else if (cur < 60) minMinutes else (cur / 60).toInt())
                .coerceIn(minMinutes, maxMinutes)
                .toFloat()
        )
    }

    val configuration = LocalConfiguration.current
    val locale = remember(configuration) {
        configuration.locales.takeIf { !it.isEmpty }?.get(0) ?: Locale.getDefault()
    }
    val totalMinutes = sliderValue.roundToInt()
    val spokenMinutes = remember(totalMinutes, locale) {
        try {
            MeasureFormat.getInstance(locale, MeasureFormat.FormatWidth.WIDE)
                .format(Measure(totalMinutes, MeasureUnit.MINUTE))
        } catch (_: Exception) {
            "$totalMinutes min"
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        title = { Text(stringResource(R.string.sleep_timer_title), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface) },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "$totalMinutes min",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.clearAndSetSemantics {
                        contentDescription = spokenMinutes
                    }
                )
                Spacer(modifier = Modifier.height(12.dp))
                AmaradioSlider(
                    value = sliderValue,
                    onValueChange = { sliderValue = it.roundToInt().toFloat() },
                    valueRange = minMinutes.toFloat()..maxMinutes.toFloat(),
                    steps = (maxMinutes - minMinutes - 1).coerceAtLeast(0),
                    modifier = Modifier.semantics {
                        stateDescription = spokenMinutes
                    }
                )
                Spacer(modifier = Modifier.height(12.dp))

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val rows = remember {
                        listOf(
                            listOf("5 min" to 5f, "15 min" to 15f, "30 min" to 30f),
                            listOf("45 min" to 45f, "1 h" to 60f, "2 h" to 120f)
                        )
                    }

                    rows.forEach { row ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            row.forEach { (label, minutes) ->
                                val isSelected = totalMinutes == minutes.toInt()
                                val spokenLabel = remember(minutes, locale) {
                                    formatAccessibleDuration(minutes.toLong() * 60_000L, locale)
                                }
                                FilterChip(
                                    selected = isSelected,
                                    onClick = { sliderValue = minutes },
                                    label = {
                                        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                            Text(
                                                text = label,
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.clearAndSetSemantics {
                                                    contentDescription = spokenLabel
                                                }
                                            )
                                        }
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .amaradioFocusHover(shape = RoundedCornerShape(8.dp)),
                                    colors = FilterChipDefaults.filterChipColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                        labelColor = MaterialTheme.colorScheme.onSurface,
                                        selectedContainerColor = AmaradioAmber,
                                        selectedLabelColor = Color.Black
                                    )
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    PlayerServiceUtil.clearTimer()
                    PlayerServiceUtil.addTimer(totalMinutes * 60)
                    sharedPref.edit { putInt("sleep_timer_default_minutes", totalMinutes) }
                    onDismiss()
                },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .amaradioFocusHover(shape = RoundedCornerShape(8.dp)),
                colors = ButtonDefaults.textButtonColors(contentColor = AmaradioAmber)
            ) {
                Text(stringResource(R.string.sleep_timer_apply), fontWeight = FontWeight.Bold, color = AmaradioAmber)
            }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    PlayerServiceUtil.clearTimer()
                    onDismiss()
                },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .amaradioFocusHover(shape = RoundedCornerShape(8.dp)),
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant)
            ) {
                Text(stringResource(R.string.sleep_timer_clear), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    )
}

@Composable
fun PlayerSelectorDialogCompose(
    station: DataRadioStation,
    playerViewModel: PlayerViewModel,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        title = { Text(stringResource(R.string.alert_select_player), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface) },
        text = {
            Column {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.app_name), color = MaterialTheme.colorScheme.onSurface) },
                    leadingContent = { 
                        Icon(
                            imageVector = Icons.Default.PlayCircle,
                            contentDescription = null,
                            tint = AmaradioAmber
                        ) 
                    },
                    modifier = Modifier.clickable {
                        Utils.playAndWarnIfMetered(context, station, PlayerType.AMARadio) {
                            playerViewModel.play(station)
                        }
                        onDismiss()
                    },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                )
                ListItem(
                    headlineContent = { Text(stringResource(R.string.action_play_in_external), color = MaterialTheme.colorScheme.onSurface) },
                    leadingContent = { 
                        Icon(
                            Icons.Default.PlayArrow, 
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface
                        ) 
                    },
                    modifier = Modifier.clickable {
                        Utils.playAndWarnIfMetered(context, station, PlayerType.EXTERNAL) {
                            PlayStationTask.playExternal(station, context).execute()
                        }
                        onDismiss()
                    },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant)
            ) {
                Text(stringResource(R.string.action_cancel), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProxySettingsDialogCompose(onDismiss: () -> Unit) {
    val viewModel: ProxyViewModel = viewModel()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        title = { Text(stringResource(R.string.settings_proxy), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface) },
        text = {
            val scrollState = rememberScrollState()
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .disableAutofillContextMenu()
                    .verticalScrollbar(scrollState)
                    .verticalScroll(scrollState),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = uiState.host,
                    onValueChange = viewModel::onHostChange,
                    label = { Text(stringResource(R.string.hostname)) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AmaradioAmber,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                        focusedTextColor = MaterialTheme.colorScheme.onSurface,
                        unfocusedTextColor = MaterialTheme.colorScheme.onSurface
                    )
                )
                OutlinedTextField(
                    value = uiState.port,
                    onValueChange = viewModel::onPortChange,
                    label = { Text(stringResource(R.string.port)) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AmaradioAmber,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                        focusedTextColor = MaterialTheme.colorScheme.onSurface,
                        unfocusedTextColor = MaterialTheme.colorScheme.onSurface
                    )
                )
                
                var expanded by remember { mutableStateOf(false) }
                Box {
                    OutlinedTextField(
                        value = uiState.type.name,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Proxy Type") },
                        modifier = Modifier.fillMaxWidth(),
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = AmaradioAmber,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                            focusedTextColor = MaterialTheme.colorScheme.onSurface,
                            unfocusedTextColor = MaterialTheme.colorScheme.onSurface
                        )
                    )
                    Box(modifier = Modifier.matchParentSize().clickable { expanded = true })
                    DropdownMenu(
                        expanded = expanded, 
                        onDismissRequest = { expanded = false },
                        modifier = Modifier.background(MaterialTheme.colorScheme.surface)
                    ) {
                        listOf(Proxy.Type.DIRECT, Proxy.Type.HTTP, Proxy.Type.SOCKS).forEach { type ->
                            DropdownMenuItem(
                                text = { Text(type.name, color = MaterialTheme.colorScheme.onSurface) },
                                onClick = {
                                    viewModel.onTypeChange(type)
                                    expanded = false
                                }
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = uiState.login,
                    onValueChange = viewModel::onLoginChange,
                    label = { Text(stringResource(R.string.settings_proxy_login)) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AmaradioAmber,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                        focusedTextColor = MaterialTheme.colorScheme.onSurface,
                        unfocusedTextColor = MaterialTheme.colorScheme.onSurface
                    )
                )
                OutlinedTextField(
                    value = uiState.password,
                    onValueChange = viewModel::onPasswordChange,
                    label = { Text(stringResource(R.string.settings_proxy_password)) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AmaradioAmber,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                        focusedTextColor = MaterialTheme.colorScheme.onSurface,
                        unfocusedTextColor = MaterialTheme.colorScheme.onSurface
                    )
                )

                if (uiState.testResult.isNotEmpty()) {
                    Text(
                        text = uiState.testResult,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
                
                if (uiState.isTesting) {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth(),
                        color = AmaradioAmber,
                        trackColor = MaterialTheme.colorScheme.primaryContainer
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    viewModel.save()
                    onDismiss()
                },
                colors = ButtonDefaults.textButtonColors(contentColor = AmaradioAmber)
            ) {
                Text(stringResource(R.string.action_ok), fontWeight = FontWeight.Bold, color = AmaradioAmber)
            }
        },
        dismissButton = {
            Row {
                TextButton(
                    onClick = { viewModel.testProxy() },
                    enabled = !uiState.isTesting,
                    colors = ButtonDefaults.textButtonColors(contentColor = AmaradioAmber)
                ) {
                    Text(stringResource(R.string.settings_proxy_action_test), fontWeight = FontWeight.Bold, color = AmaradioAmber)
                }
                Spacer(modifier = Modifier.width(8.dp))
                TextButton(
                    onClick = onDismiss,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant)
                ) {
                    Text(stringResource(R.string.action_cancel), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    )
}

@Composable
fun StationOptionsDialog(
    station: DataRadioStation,
    isFavorite: Boolean,
    onFavoriteClick: () -> Unit,
    onDeleteClick: (() -> Unit)? = null,
    activePlaylistName: String? = null,
    onRemoveFromPlaylistClick: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val showRecorder = remember(context) {
        try {
            context.resources.getBoolean(R.bool.show_recorder_button)
        } catch (_: Exception) {
            false
        }
    }
    var showRecordTimerDialog by rememberSaveable { mutableStateOf(false) }
    var showScheduleRecordingDialog by rememberSaveable { mutableStateOf(false) }
    var showAlarmDialog by rememberSaveable { mutableStateOf(false) }
    var showAssignPlaylistsDialog by rememberSaveable { mutableStateOf(false) }
    var showStationGainDialog by rememberSaveable { mutableStateOf(false) }
    var showStationEqualizerDialog by rememberSaveable { mutableStateOf(false) }
    var showStationDrcDialog by rememberSaveable { mutableStateOf(false) }
    var pendingReplaceRequest by remember { mutableStateOf<Pair<Long, String>?>(null) }
    val isDark = isSystemInDarkTheme()
    val recordRedColor = if (isDark) SolidRedError else SolidRedErrorLight
    val recordManager = remember { com.ounben.amaradio.recorder.RecordManager.getInstance(context) }
    val recordState by recordManager.recordingState.collectAsStateWithLifecycle()
    val recordingStorageGate = com.ounben.amaradio.recorder.rememberRecordingStorageGate()
    val isThisStationRecording = recordState.isRecording && recordState.stationUuid == station.StationUuid
    val app = remember(context) { context.applicationContext as com.ounben.amaradio.AMARadioApp }
    val stationGains by app.stationAudioManager.stationGains.collectAsStateWithLifecycle()
    val stationEqProfiles by app.stationAudioManager.stationEqProfiles.collectAsStateWithLifecycle()
    val stationDrcModes by app.stationAudioManager.stationDrcModes.collectAsStateWithLifecycle()
    val stationManualGainDb = stationGains[station.StationUuid] ?: 0f
    val stationEqProfile = stationEqProfiles[station.StationUuid]
    val stationDrcMode = stationDrcModes[station.StationUuid]

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        title = { Text(station.Name, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface) },
        text = {
            val scrollState = rememberScrollState()
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScrollbar(scrollState)
                    .verticalScroll(scrollState)
                    .padding(end = 4.dp)
            ) {
                ListItem(
                    headlineContent = { 
                        Text(
                            text = stringResource(R.string.detail_play),
                            color = MaterialTheme.colorScheme.onSurface
                        ) 
                    },
                    leadingContent = { Icon(Icons.Default.PlayCircle, contentDescription = null, tint = AmaradioAmber) },
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .amaradioFocusHover(shape = RoundedCornerShape(8.dp))
                        .clickable {
                            StationActions.playInAMARadio(context, station)
                            onDismiss()
                        },
                    colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface)
                )
                ListItem(
                    headlineContent = { 
                        Text(
                            text = stringResource(R.string.action_play_in_external),
                            color = MaterialTheme.colorScheme.onSurface
                        ) 
                    },
                    leadingContent = { Icon(Icons.Default.PlayArrow, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface) },
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .amaradioFocusHover(shape = RoundedCornerShape(8.dp))
                        .clickable {
                            Utils.playAndWarnIfMetered(context, station, PlayerType.EXTERNAL) {
                                PlayStationTask.playExternal(station, context).execute()
                            }
                            onDismiss()
                        },
                    colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface)
                )
                if (showRecorder) {
                    ListItem(
                        headlineContent = { 
                            Text(
                                text = if (isThisStationRecording) stringResource(R.string.label_button_cancel) else stringResource(R.string.action_record),
                                color = if (isThisStationRecording) recordRedColor else MaterialTheme.colorScheme.onSurface
                            ) 
                        },
                        leadingContent = { 
                            Icon(
                                imageVector = if (isThisStationRecording) Icons.Filled.Stop else Icons.Filled.RadioButtonChecked, 
                                contentDescription = null, 
                                tint = recordRedColor
                            ) 
                        },
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .amaradioFocusHover(shape = RoundedCornerShape(8.dp))
                            .clickable {
                                if (isThisStationRecording) {
                                    recordManager.stopRecording()
                                    onDismiss()
                                } else {
                                    showRecordTimerDialog = true
                                }
                            },
                        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface)
                    )
                }
                ListItem(
                    headlineContent = {
                        Text(
                            text = stringResource(R.string.action_alarm),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    },
                    leadingContent = {
                        Icon(
                            imageVector = Icons.Outlined.Alarm,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    },
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .amaradioFocusHover(shape = RoundedCornerShape(8.dp))
                        .clickable {
                            showAlarmDialog = true
                        },
                    colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface)
                )
                ListItem(
                    headlineContent = { 
                        Text(
                            text = stringResource(if (isFavorite) R.string.action_starred_remove else R.string.action_starred_add),
                            color = MaterialTheme.colorScheme.onSurface
                        ) 
                    },
                    leadingContent = { 
                        Icon(
                            imageVector = if (isFavorite) Icons.Default.Star else Icons.Default.StarBorder, 
                            contentDescription = null,
                            tint = if (isFavorite) AmaradioAmber else MaterialTheme.colorScheme.onSurface
                        ) 
                    },
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .amaradioFocusHover(shape = RoundedCornerShape(8.dp))
                        .clickable {
                            onFavoriteClick()
                            onDismiss()
                        },
                    colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface)
                )
                ListItem(
                    headlineContent = {
                        Text(
                            text = stringResource(R.string.action_manage_station_playlists),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    },
                    leadingContent = {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.PlaylistAdd,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    },
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .amaradioFocusHover(shape = RoundedCornerShape(8.dp))
                        .clickable {
                            showAssignPlaylistsDialog = true
                        },
                    colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface)
                )
                if (activePlaylistName != null && onRemoveFromPlaylistClick != null) {
                    ListItem(
                        headlineContent = {
                            Text(
                                text = stringResource(R.string.action_remove_from_playlist, activePlaylistName),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        },
                        leadingContent = {
                            Icon(
                                imageVector = Icons.Default.PlaylistRemove,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        },
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .amaradioFocusHover(shape = RoundedCornerShape(8.dp))
                            .clickable {
                                onRemoveFromPlaylistClick()
                                onDismiss()
                            },
                        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface)
                    )
                }
                ListItem(
                    headlineContent = {
                        Text(
                            text = stringResource(R.string.action_station_gain),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    },
                    supportingContent = if (kotlin.math.abs(stationManualGainDb) >= 0.01f) {
                        {
                            Text(
                                text = com.ounben.amaradio.audio.StationAudioManager.formatGainDb(stationManualGainDb),
                                color = AmaradioAmber,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    } else null,
                    leadingContent = {
                        Icon(
                            imageVector = Icons.Default.Tune,
                            contentDescription = null,
                            tint = if (kotlin.math.abs(stationManualGainDb) >= 0.01f) AmaradioAmber else MaterialTheme.colorScheme.onSurface
                        )
                    },
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .amaradioFocusHover(shape = RoundedCornerShape(8.dp))
                        .clickable {
                            showStationGainDialog = true
                        },
                    colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface)
                )
                ListItem(
                    headlineContent = {
                        Text(
                            text = stringResource(R.string.settings_equalizer),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    },
                    supportingContent = if (stationEqProfile != null) {
                        {
                            Text(
                                text = stringResource(R.string.settings_equalizer),
                                color = AmaradioAmber,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    } else null,
                    leadingContent = {
                        Icon(
                            imageVector = Icons.Default.Equalizer,
                            contentDescription = null,
                            tint = if (stationEqProfile != null) AmaradioAmber else MaterialTheme.colorScheme.onSurface
                        )
                    },
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .amaradioFocusHover(shape = RoundedCornerShape(8.dp))
                        .clickable {
                            showStationEqualizerDialog = true
                        },
                    colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface)
                )
                if (com.ounben.amaradio.audio.DynamicRangeCompressorManager.isApiSupported) {
                    ListItem(
                        headlineContent = {
                            Text(
                                text = stringResource(R.string.settings_drc_title),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        },
                        supportingContent = if (stationDrcMode != null) {
                            {
                                Text(
                                    text = drcModeLabel(stationDrcMode),
                                    color = AmaradioAmber,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        } else null,
                        leadingContent = {
                            Icon(
                                imageVector = Icons.Default.Compress,
                                contentDescription = null,
                                tint = if (stationDrcMode != null) AmaradioAmber else MaterialTheme.colorScheme.onSurface
                            )
                        },
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .amaradioFocusHover(shape = RoundedCornerShape(8.dp))
                            .clickable {
                                showStationDrcDialog = true
                            },
                        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface)
                    )
                }
                ListItem(
                    headlineContent = { 
                        Text(
                            text = stringResource(R.string.action_station_visit_website),
                            color = MaterialTheme.colorScheme.onSurface
                        ) 
                    },
                    leadingContent = { Icon(Icons.Default.Language, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface) },
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .amaradioFocusHover(shape = RoundedCornerShape(8.dp))
                        .clickable {
                            StationActions.openStationHomeUrl(context, station)
                            onDismiss()
                        },
                    colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface)
                )
                ListItem(
                    headlineContent = { 
                        Text(
                            text = stringResource(R.string.action_station_share),
                            color = MaterialTheme.colorScheme.onSurface
                        ) 
                    },
                    leadingContent = { Icon(Icons.Default.Share, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface) },
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .amaradioFocusHover(shape = RoundedCornerShape(8.dp))
                        .clickable {
                            StationActions.share(context, station)
                            onDismiss()
                        },
                    colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface)
                )
                if (onDeleteClick != null) {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp), thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)
                    ListItem(
                        headlineContent = { 
                            Text(
                                text = stringResource(R.string.action_delete),
                                color = MaterialTheme.colorScheme.error
                            ) 
                        },
                        leadingContent = { Icon(painter = painterResource(R.drawable.delete_24), contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .amaradioFocusHover(shape = RoundedCornerShape(8.dp))
                            .clickable {
                                onDeleteClick()
                                onDismiss()
                            },
                        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface)
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .amaradioFocusHover(shape = RoundedCornerShape(8.dp))
            ) {
                Text(stringResource(R.string.action_cancel), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    )

    if (showRecorder && showRecordTimerDialog) {
        val configuration = LocalConfiguration.current
        val locale = remember(configuration) {
            configuration.locales.takeIf { !it.isEmpty }?.get(0) ?: Locale.getDefault()
        }
        val infiniteLabel = stringResource(R.string.timer_infinite)
        val timerOptions = listOf(
            " 5 min" to 5 * 60 * 1000L,
            "15 min" to 15 * 60 * 1000L,
            "30 min" to 30 * 60 * 1000L,
            " 1 h" to 60 * 60 * 1000L,
            " 2 h" to 120 * 60 * 1000L,
            " $infiniteLabel" to 0L
        )

        AlertDialog(
            onDismissRequest = { showRecordTimerDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            tonalElevation = 0.dp,
            title = { Text(stringResource(R.string.action_record), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface) },
            text = {
                Column {
                    timerOptions.forEach { (label, durationMs) ->
                        val spokenLabel = remember(durationMs, infiniteLabel, locale) {
                            if (durationMs > 0L) formatAccessibleDuration(durationMs, locale) else infiniteLabel
                        }
                        ListItem(
                            headlineContent = {
                                Text(
                                    text = label,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.clearAndSetSemantics {
                                        contentDescription = spokenLabel
                                    }
                                )
                            },
                            leadingContent = { Icon(Icons.Outlined.Timer, contentDescription = null, tint = AmaradioAmber) },
                            modifier = Modifier.clickable {
                                showRecordTimerDialog = false
                                val liveState = recordManager.recordingState.value
                                if (liveState.isRecording && liveState.stationUuid != station.StationUuid) {
                                    pendingReplaceRequest = Pair(durationMs, liveState.stationName)
                                } else if (!liveState.isRecording) {
                                    recordingStorageGate.runWithStorage {
                                        com.ounben.amaradio.recorder.requestRecordingNotificationPermissionIfNeeded(context)
                                        recordManager.startRecording(station, durationMs)
                                        onDismiss()
                                    }
                                } else {
                                    onDismiss()
                                }
                            },
                            colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface)
                        )
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                    ListItem(
                        headlineContent = {
                            Text(
                                text = stringResource(R.string.action_schedule_recording),
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        },
                        leadingContent = {
                            Icon(
                                imageVector = Icons.Outlined.Schedule,
                                contentDescription = null,
                                tint = AmaradioAmber
                            )
                        },
                        modifier = Modifier.clickable {
                            showRecordTimerDialog = false
                            showScheduleRecordingDialog = true
                        },
                        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface)
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showRecordTimerDialog = false }) {
                    Text(stringResource(R.string.label_button_cancel), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        )
    }

    if (showRecorder && showScheduleRecordingDialog) {
        com.ounben.amaradio.recorder.schedule.RecordingScheduleEditorSheet(
            initialStation = station,
            editingSchedule = null,
            onDismiss = {
                showScheduleRecordingDialog = false
                onDismiss()
            }
        )
    }

    if (showAlarmDialog) {
        com.ounben.amaradio.alarm.RadioAlarmEditorSheet(
            initialStation = station,
            editingAlarm = null,
            onDismiss = {
                showAlarmDialog = false
                onDismiss()
            }
        )
    }

    if (showAssignPlaylistsDialog) {
        AssignFavoriteListsDialog(
            station = station,
            onDismiss = {
                showAssignPlaylistsDialog = false
                onDismiss()
            }
        )
    }

    if (showStationGainDialog) {
        StationGainDialog(
            station = station,
            onDismiss = {
                showStationGainDialog = false
            }
        )
    }

    if (showStationEqualizerDialog) {
        InAppEqualizerDialog(
            station = station,
            onDismiss = {
                showStationEqualizerDialog = false
            }
        )
    }

    if (showStationDrcDialog) {
        StationDrcDialog(
            station = station,
            onDismiss = {
                showStationDrcDialog = false
            }
        )
    }

    pendingReplaceRequest?.let { (durationMs, activeStationName) ->
        val replaceLocale = LocalConfiguration.current.locales.takeIf { !it.isEmpty }?.get(0) ?: Locale.getDefault()
        val replaceInfiniteLabel = stringResource(R.string.timer_infinite)
        val replaceRemainingInfo = if (recordState.isRecording) {
            if (recordState.hasPlannedEnd) {
                val nowMs = System.currentTimeMillis()
                val endDisplay = com.ounben.amaradio.recorder.schedule.RecordingScheduleTimeCalculator
                    .formatEndTimeForContext(
                        context = context,
                        endTimeMs = recordState.plannedEndTimeMs,
                        nowMs = nowMs,
                        includeDateForTomorrow = false,
                        locale = replaceLocale
                    )
                val remCompact = com.ounben.amaradio.recorder.schedule.RecordingScheduleTimeCalculator
                    .formatRemainingCompact(recordState.remainingMs(nowMs) ?: 0L)
                stringResource(R.string.recording_ends_at_remaining, endDisplay, remCompact)
            } else {
                replaceInfiniteLabel
            }
        } else {
            null
        }
        com.ounben.amaradio.recorder.ReplaceRecordingWarningDialog(
            currentStationName = activeStationName,
            newStationName = station.Name,
            currentRemainingInfo = replaceRemainingInfo,
            onConfirm = {
                pendingReplaceRequest = null
                recordingStorageGate.runWithStorage {
                    com.ounben.amaradio.recorder.requestRecordingNotificationPermissionIfNeeded(context)
                    recordManager.replaceRecording(station, durationMs)
                    onDismiss()
                }
            },
            onDismiss = {
                pendingReplaceRequest = null
            }
        )
    }
}

internal fun formatTrackInfo(track: TrackHistoryEntry): String {
    return if (track.artist.isNotEmpty() && track.track.isNotEmpty()) {
        "${track.artist} - ${track.track}"
    } else {
        track.title.ifEmpty { track.track }
    }.trim()
}

@Composable
fun TrackOptionsDialog(
    track: TrackHistoryEntry,
    onDismiss: () -> Unit
) {
    TrackOptionsDialog(
        trackInfo = formatTrackInfo(track),
        onDismiss = onDismiss
    )
}

@Composable
fun TrackOptionsDialog(
    trackInfo: String,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val cleanQuery = remember(trackInfo) { trackInfo.trim() }
    val encodedQuery = remember(cleanQuery) {
        try {
            URLEncoder.encode(cleanQuery, "UTF-8")
        } catch (_: Throwable) {
            Uri.encode(cleanQuery)
        }
    }
    val encodedPathQuery = remember(cleanQuery) { Uri.encode(cleanQuery) }

    fun openExternalUrl(url: String) {
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            com.ounben.amaradio.Utils.applyAdjacentMultiWindowFlags(context, intent)
            context.startActivity(intent)
        } catch (t: Throwable) {
            android.util.Log.w("Dialogs", "Failed to open external track search URL: $url", t)
        }
    }

    fun openWebSearch() {
        try {
            val intent = Intent(Intent.ACTION_WEB_SEARCH).apply {
                putExtra(SearchManager.QUERY, cleanQuery)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            com.ounben.amaradio.Utils.applyAdjacentMultiWindowFlags(context, intent)
            context.startActivity(intent)
        } catch (_: Throwable) {
            openExternalUrl("https://www.google.com/search?q=$encodedQuery")
        }
    }

    fun openSpotifySearch() {
        val spotifyQuery = cleanQuery.replace(Regex("""\s+[-–—]\s+"""), " ").trim()
        val encodedSpotify = Uri.encode(spotifyQuery)
        try {
            val appIntent = Intent(Intent.ACTION_VIEW, Uri.parse("spotify:search:$encodedSpotify")).apply {
                setPackage("com.spotify.music")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            com.ounben.amaradio.Utils.applyAdjacentMultiWindowFlags(context, appIntent)
            context.startActivity(appIntent)
            return
        } catch (_: Throwable) {
            // Spotify app not installed -> fall back to Spotify web search
        }
        openExternalUrl("https://open.spotify.com/search/$encodedSpotify")
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        title = {
            Text(
                text = stringResource(R.string.detail_share),
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
        },
        text = {
            val listState = rememberLazyListState()
            val firstItemFocusRequester = remember { FocusRequester() }
            val lastItemFocusRequester = remember { FocusRequester() }
            val serviceGroups = remember(encodedQuery, encodedPathQuery) {
                listOf(
                    R.string.track_search_group_free to listOf(
                        Triple(R.string.track_search_bandcamp, Icons.Default.Storefront, "https://bandcamp.com/search?q=$encodedQuery"),
                        Triple(R.string.track_search_soundcloud, Icons.Default.Cloud, "https://soundcloud.com/search?q=$encodedQuery"),
                        Triple(R.string.track_search_youtube, Icons.Default.SmartDisplay, "https://www.youtube.com/results?search_query=$encodedQuery"),
                        Triple(R.string.track_search_youtube_music, Icons.Default.MusicNote, "https://music.youtube.com/search?q=$encodedQuery")
                    ),
                    R.string.track_search_group_open to listOf(
                        Triple(R.string.track_search_discogs, Icons.Default.Album, "https://www.discogs.com/search/?q=$encodedQuery&type=all"),
                        Triple(R.string.track_search_musicbrainz, Icons.Default.Public, "https://musicbrainz.org/search?query=$encodedQuery&type=recording")
                    ),
                    R.string.track_search_group_commercial to listOf(
                        Triple(R.string.track_search_amazon_music, Icons.Default.PlayCircleOutline, "https://music.amazon.com/search/$encodedPathQuery"),
                        Triple(R.string.track_search_apple_music, Icons.Default.LibraryMusic, "https://music.apple.com/search?term=$encodedQuery"),
                        Triple(R.string.track_search_deezer, Icons.Default.Headphones, "https://www.deezer.com/search/$encodedPathQuery"),
                        Triple(R.string.track_search_qobuz, Icons.Default.HighQuality, "https://www.qobuz.com/search?q=$encodedQuery"),
                        Triple(R.string.track_search_spotify, Icons.Default.GraphicEq, "https://open.spotify.com/search/$encodedPathQuery"),
                        Triple(R.string.track_search_tidal, Icons.Default.Waves, "https://listen.tidal.com/search?q=$encodedQuery")
                    )
                )
            }
            val lastServiceLabelRes = serviceGroups.lastOrNull()?.second?.lastOrNull()?.first

            BindListScrollRangeAccessibility(listState = listState)

            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = cleanQuery,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(bottom = 12.dp, start = 16.dp, end = 16.dp),
                    color = MaterialTheme.colorScheme.onSurface
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                ) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScrollbar(listState)
                    ) {
                        item(key = "copy") {
                            ListItem(
                                headlineContent = {
                                    Text(
                                        text = stringResource(R.string.action_copy_info),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                },
                                leadingContent = {
                                    Icon(
                                        Icons.Default.ContentCopy,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurface
                                    )
                                },
                                modifier = Modifier
                                    .focusRequester(firstItemFocusRequester)
                                    .focusable()
                                    .clickable(role = Role.Button) {
                                        try {
                                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                            if (clipboard != null) {
                                                val clip = ClipData.newPlainText("Track info", cleanQuery)
                                                clipboard.setPrimaryClip(clip)
                                                showAppToast(context, R.string.notify_track_info_copied)
                                            }
                                        } catch (t: Throwable) {
                                            android.util.Log.w("Dialogs", "Failed to copy track info to clipboard", t)
                                        }
                                        onDismiss()
                                    },
                                colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                            )
                        }
                        item(key = "share") {
                            ListItem(
                                headlineContent = {
                                    Text(
                                        text = stringResource(R.string.detail_share),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                },
                                leadingContent = {
                                    Icon(
                                        Icons.Default.Share,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurface
                                    )
                                },
                                modifier = Modifier.clickable(role = Role.Button) {
                                    try {
                                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                            type = "text/plain"
                                            putExtra(Intent.EXTRA_TEXT, cleanQuery)
                                        }
                                        val chooser = Intent.createChooser(shareIntent, null).apply {
                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        }
                                        context.startActivity(chooser)
                                    } catch (t: Throwable) {
                                        android.util.Log.w("Dialogs", "Failed to share track info", t)
                                    }
                                    onDismiss()
                                },
                                colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                            )
                        }
                        item(key = "web_search") {
                            ListItem(
                                headlineContent = {
                                    Text(
                                        text = stringResource(R.string.track_search_web),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                },
                                leadingContent = {
                                    Icon(
                                        Icons.Default.Search,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurface
                                    )
                                },
                                modifier = Modifier.clickable(role = Role.Button) {
                                    openWebSearch()
                                    onDismiss()
                                },
                                colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                            )
                        }

                        serviceGroups.forEach { (groupTitleRes, services) ->
                            item(key = "group_$groupTitleRes") {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    HorizontalDivider(
                                        color = MaterialTheme.colorScheme.outline,
                                        modifier = Modifier.padding(vertical = 4.dp)
                                    )
                                    Text(
                                        text = stringResource(groupTitleRes),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                                    )
                                }
                            }
                            services.forEach { (labelRes, icon, url) ->
                                val isLast = labelRes == lastServiceLabelRes
                                item(key = "service_$labelRes") {
                                    ListItem(
                                        headlineContent = {
                                            Text(
                                                text = stringResource(labelRes),
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        },
                                        leadingContent = {
                                            Icon(
                                                imageVector = icon,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onSurface
                                            )
                                        },
                                        modifier = Modifier
                                            .then(
                                                if (isLast) {
                                                    Modifier
                                                        .focusRequester(lastItemFocusRequester)
                                                        .focusable()
                                                } else {
                                                    Modifier
                                                }
                                            )
                                            .clickable(role = Role.Button) {
                                                if (labelRes == R.string.track_search_spotify) {
                                                    openSpotifySearch()
                                                } else {
                                                    openExternalUrl(url)
                                                }
                                                onDismiss()
                                            },
                                        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                                    )
                                }
                            }
                        }
                    }

                    DialogScrollNavigationRow(
                        listState = listState,
                        firstItemFocusRequester = firstItemFocusRequester,
                        lastItemFocusRequester = lastItemFocusRequester,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 12.dp, bottom = 12.dp)
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant)
            ) {
                Text(stringResource(R.string.action_cancel), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    )
}

@Composable
fun BatteryOptimizationDialog(
    onDismiss: () -> Unit,
    onOpenSettings: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        title = {
            Text(
                text = stringResource(R.string.settings_disable_battery_optimization),
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
        },
        text = {
            Text(
                text = stringResource(R.string.settings_disable_battery_optimization_desc),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        },
        confirmButton = {
            TextButton(
                onClick = onOpenSettings,
                colors = ButtonDefaults.textButtonColors(contentColor = AmaradioAmber)
            ) {
                Text(
                    text = stringResource(R.string.battery_opt_open_settings),
                    color = AmaradioAmber,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant)
            ) {
                Text(
                    text = stringResource(R.string.battery_opt_later),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    )
}

sealed interface QuickStationFilter {
    val title: String
    val spokenTitle: String get() = title

    data class Tag(val tag: String) : QuickStationFilter {
        override val title: String get() = tag
    }

    data class Country(
        val countryCode: String,
        val displayName: String,
        val flagEmoji: String
    ) : QuickStationFilter {
        override val title: String
            get() = when {
                flagEmoji.isNotEmpty() && displayName.isNotEmpty() -> "$flagEmoji $displayName"
                displayName.isNotEmpty() -> displayName
                else -> countryCode
            }

        override val spokenTitle: String
            get() = displayName.ifEmpty { countryCode }
    }
}

@Composable
fun TagStationsDialog(
    filter: QuickStationFilter,
    currentStationUuid: String?,
    onStationClick: (DataRadioStation) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as com.ounben.amaradio.AMARadioApp }
    val favoriteStations by app.favouriteManager.stationsFlow.collectAsStateWithLifecycle()
    val favoriteIds = remember(favoriteStations) { favoriteStations.map { it.StationUuid }.toSet() }

    var stations by remember(filter) { mutableStateOf<List<DataRadioStation>>(emptyList()) }
    var isLoading by remember(filter) { mutableStateOf(true) }
    var stationWithOptions by rememberSaveable { mutableStateOf<DataRadioStation?>(null) }

    LaunchedEffect(filter) {
        isLoading = true
        stations = withContext(Dispatchers.IO) {
            try {
                val countryCodeParam = when (filter) {
                    is QuickStationFilter.Country -> {
                        val upper = filter.countryCode.trim().uppercase(Locale.ROOT)
                        when (upper) {
                            "" -> null
                            "UK", "GB" -> "GB,UK"
                            else -> upper
                        }
                    }
                    is QuickStationFilter.Tag -> null
                }
                val tagParam = when (filter) {
                    is QuickStationFilter.Tag -> filter.tag
                    is QuickStationFilter.Country -> null
                }
                AMARadioDatabase.getDatabase(context).stationDao().getStationsFiltered(
                    w1 = null, w2 = null, w3 = null,
                    countryCode = countryCodeParam, language = null,
                    tag1 = tagParam, tag2 = null, tag3 = null, tagOperator = "AND",
                    codec = null, bitrate = 0, bitrateOperator = ">=",
                    orderBy = "clickcount", reverse = 1
                ).map { it.toDataStation() }
            } catch (t: Throwable) {
                android.util.Log.w("Dialogs", "Failed to query stations for filter: $filter", t)
                emptyList()
            }
        }
        isLoading = false
    }

    val activeQueue = remember(stations) {
        com.ounben.amaradio.InMemoryStationQueue(context, stations)
    }
    val listState = rememberLazyListState()
    val firstItemFocusRequester = remember { FocusRequester() }
    val lastItemFocusRequester = remember { FocusRequester() }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 0.dp,
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .widthIn(max = MAX_DIALOG_WIDTH)
                .fillMaxWidth()
                .fillMaxHeight(0.85f)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                val displayTitle = if (!isLoading && stations.isNotEmpty()) "${filter.title} (${stations.size})" else filter.title
                val spokenHeaderTitle = if (!isLoading && stations.isNotEmpty()) "${filter.spokenTitle} (${stations.size})" else filter.spokenTitle
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 4.dp, top = 12.dp, bottom = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = displayTitle,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .clearAndSetSemantics { contentDescription = spokenHeaderTitle }
                    )
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = stringResource(R.string.action_cancel),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                when {
                    isLoading -> {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = AmaradioAmber)
                        }
                    }
                    stations.isEmpty() -> {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = stringResource(R.string.searchpreference_no_results),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    else -> {
                        BindListScrollRangeAccessibility(listState = listState, enabled = true)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                        ) {
                            LazyColumn(
                                state = listState,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScrollbar(listState)
                                    .semantics {
                                        collectionInfo = CollectionInfo(rowCount = stations.size, columnCount = 1)
                                    }
                            ) {
                                itemsIndexed(
                                    items = stations,
                                    key = { index, station -> "${station.StationUuid}_$index" },
                                    contentType = { _, _ -> "station" }
                                ) { index, station ->
                                    val isFav = favoriteIds.contains(station.StationUuid)
                                    StationListItem(
                                        station = station,
                                        isFavorite = isFav,
                                        isPlaying = station.StationUuid == currentStationUuid,
                                        onClick = {
                                            station.queue = activeQueue
                                            onStationClick(station)
                                            onDismiss()
                                        },
                                        onFavoriteClick = {
                                            if (app.favouriteManager.has(station.StationUuid)) {
                                                app.favouriteManager.remove(station.StationUuid)
                                            } else {
                                                app.favouriteManager.add(station)
                                            }
                                        },
                                        onLongClick = { stationWithOptions = station },
                                        focusRequester = when (index) {
                                            0 -> firstItemFocusRequester
                                            stations.lastIndex -> lastItemFocusRequester
                                            else -> null
                                        },
                                        itemCollectionInfo = CollectionItemInfo(
                                            rowIndex = index,
                                            rowSpan = 1,
                                            columnIndex = 0,
                                            columnSpan = 1
                                        )
                                    )
                                    HorizontalDivider(
                                        modifier = Modifier.padding(horizontal = 12.dp),
                                        thickness = 0.5.dp,
                                        color = MaterialTheme.colorScheme.outline
                                    )
                                }
                            }

                            if (stations.size > 1) {
                                DialogScrollNavigationRow(
                                    listState = listState,
                                    firstItemFocusRequester = firstItemFocusRequester,
                                    lastItemFocusRequester = lastItemFocusRequester,
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(end = 12.dp, bottom = 12.dp)
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(
                        onClick = onDismiss,
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant)
                    ) {
                        Text(
                            text = stringResource(R.string.action_cancel),
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }

    stationWithOptions?.let { station ->
        StationOptionsDialog(
            station = station,
            isFavorite = favoriteIds.contains(station.StationUuid),
            onFavoriteClick = {
                if (app.favouriteManager.has(station.StationUuid)) {
                    app.favouriteManager.remove(station.StationUuid)
                } else {
                    app.favouriteManager.add(station)
                }
            },
            onDismiss = { stationWithOptions = null }
        )
    }
}
