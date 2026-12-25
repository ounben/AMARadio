package com.ounben.amaradio.tv

import android.content.Context
import android.content.SharedPreferences
import android.media.AudioManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.annotation.DrawableRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.SpeakerGroup
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.edit
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.preference.PreferenceManager
import com.ounben.amaradio.AMARadioApp
import com.ounben.amaradio.R
import com.ounben.amaradio.audio.DynamicRangeCompressionMode
import com.ounben.amaradio.audio.EqualizerPreset
import com.ounben.amaradio.audio.InAppEqualizerManager
import com.ounben.amaradio.coverart.CoverArtLookupService
import com.ounben.amaradio.coverart.CoverArtProvider
import com.ounben.amaradio.database.user.FavoriteListEntity
import com.ounben.amaradio.players.PlayState
import com.ounben.amaradio.recorder.RecordManager
import com.ounben.amaradio.service.PlayerServiceUtil
import com.ounben.amaradio.station.DataRadioStation
import com.ounben.amaradio.ui.PlayerViewModel
import com.ounben.amaradio.ui.TrackOrStationArtwork
import com.ounben.amaradio.ui.drcModeLabel
import com.ounben.amaradio.ui.equalizerPresetLabel
import com.ounben.amaradio.ui.launchSystemAudioOutputSwitcher
import com.ounben.amaradio.ui.showAppToast
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

@Composable
fun TvDialogFrame(
    title: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    maxWidth: androidx.compose.ui.unit.Dp = 720.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    // Swallow any lingering D-Pad confirm key repeats / KeyUp from the long-press that opened
    // this dialog so releasing OK never immediately triggers the initially focused action.
    var seenFreshConfirmKeyDown by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = false
        )
    ) {
        Surface(
            modifier = modifier
                .onPreviewKeyEvent { keyEvent ->
                    if (isTvConfirmKey(keyEvent.key)) {
                        when (keyEvent.type) {
                            KeyEventType.KeyDown -> {
                                if (keyEvent.nativeKeyEvent.repeatCount == 0) {
                                    seenFreshConfirmKeyDown = true
                                    return@onPreviewKeyEvent false
                                } else if (!seenFreshConfirmKeyDown) {
                                    return@onPreviewKeyEvent true
                                }
                            }
                            KeyEventType.KeyUp -> {
                                if (!seenFreshConfirmKeyDown) {
                                    return@onPreviewKeyEvent true
                                }
                                seenFreshConfirmKeyDown = false
                                return@onPreviewKeyEvent false
                            }
                            else -> Unit
                        }
                    }
                    false
                }
                .padding(horizontal = TvOverscanHorizontal, vertical = 16.dp)
                .widthIn(min = 480.dp, max = maxWidth)
                .heightIn(max = 492.dp)
                .fillMaxWidth(),
            shape = RoundedCornerShape(6.dp),
            color = MaterialTheme.colorScheme.surface,
            border = androidx.compose.foundation.BorderStroke(1.5.dp, MaterialTheme.colorScheme.outline),
            tonalElevation = 0.dp,
            shadowElevation = 0.dp
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (!subtitle.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    TvIconButton(
                        icon = Icons.Default.Close,
                        contentDescription = stringResource(R.string.accessibility_close),
                        onClick = onDismiss,
                        size = 42.dp
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                Spacer(modifier = Modifier.height(10.dp))
                content()
            }
        }
    }
}

@Composable
fun TvConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    danger: Boolean = true
) {
    val cancelFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { cancelFocus.requestFocus() } }

    TvDialogFrame(title = title, onDismiss = onDismiss) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(modifier = Modifier.height(22.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            TvActionButton(
                label = stringResource(R.string.action_cancel),
                onClick = onDismiss,
                modifier = Modifier.focusRequester(cancelFocus)
            )
            Spacer(modifier = Modifier.width(12.dp))
            TvActionButton(
                label = confirmLabel,
                onClick = {
                    onConfirm()
                    onDismiss()
                },
                primary = !danger,
                danger = danger
            )
        }
    }
}

@Composable
fun TvTextInputDialog(
    title: String,
    initialValue: String,
    placeholder: String,
    confirmLabel: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var text by remember(initialValue) { mutableStateOf(initialValue) }
    val inputFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { inputFocus.requestFocus() } }

    TvDialogFrame(title = title, onDismiss = onDismiss) {
        TvDirectInputBar(
            value = text,
            onValueChange = { text = it },
            placeholder = placeholder,
            focusRequester = inputFocus,
            imeAction = ImeAction.Done,
            onSubmit = {
                val trimmed = text.trim()
                if (trimmed.isNotEmpty()) {
                    onConfirm(trimmed)
                    onDismiss()
                }
            }
        )
        Spacer(modifier = Modifier.height(20.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            TvActionButton(
                label = stringResource(R.string.action_cancel),
                onClick = onDismiss
            )
            Spacer(modifier = Modifier.width(12.dp))
            TvActionButton(
                label = confirmLabel,
                onClick = {
                    val trimmed = text.trim()
                    if (trimmed.isNotEmpty()) {
                        onConfirm(trimmed)
                        onDismiss()
                    }
                },
                primary = true,
                enabled = text.trim().isNotEmpty()
            )
        }
    }
}

@Composable
fun TvAddCustomStationDialog(
    onSave: (name: String, url: String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("https://") }
    val nameFocus = remember { FocusRequester() }
    val urlFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { nameFocus.requestFocus() } }

    TvDialogFrame(title = stringResource(R.string.action_add_custom), onDismiss = onDismiss) {
        Text(
            text = stringResource(R.string.station_name),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(modifier = Modifier.height(6.dp))
        TvDirectInputBar(
            value = name,
            onValueChange = { name = it },
            placeholder = stringResource(R.string.station_name),
            focusRequester = nameFocus,
            imeAction = ImeAction.Next,
            onMoveDown = { runCatching { urlFocus.requestFocus() } }
        )
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = stringResource(R.string.stream_url),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(modifier = Modifier.height(6.dp))
        TvDirectInputBar(
            value = url,
            onValueChange = { url = it },
            placeholder = "https://stream.example.org/radio.mp3",
            focusRequester = urlFocus,
            imeAction = ImeAction.Done
        )
        Spacer(modifier = Modifier.height(20.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            TvActionButton(label = stringResource(R.string.action_cancel), onClick = onDismiss)
            Spacer(modifier = Modifier.width(12.dp))
            TvActionButton(
                label = stringResource(R.string.action_save),
                primary = true,
                enabled = name.trim().isNotEmpty() && url.trim().startsWith("http", ignoreCase = true),
                onClick = {
                    val trimmedUrl = url.trim()
                    if (!trimmedUrl.startsWith("http://", true) && !trimmedUrl.startsWith("https://", true)) {
                        showAppToast(context, R.string.error_invalid_url)
                        return@TvActionButton
                    }
                    onSave(name.trim(), trimmedUrl)
                    onDismiss()
                }
            )
        }
    }
}

/**
 * D-Pad context menu for any station (replaces touch-only swipe/overflow menus on TV).
 */
@Composable
fun TvStationContextDialog(
    station: DataRadioStation,
    isFavorite: Boolean,
    showRecorder: Boolean,
    onPlay: () -> Unit,
    onToggleFavorite: () -> Unit,
    onDismiss: () -> Unit,
    extraRemoveLabel: String? = null,
    onExtraRemove: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val app = context.applicationContext as AMARadioApp
    val recordManager = remember(context) { RecordManager.getInstance(context) }
    val recState by recordManager.recordingState.collectAsStateWithLifecycle()
    val isRecordingThis = recState.isRecording && recState.stationUuid == station.StationUuid

    var showPlaylistsDialog by remember { mutableStateOf(false) }
    var showGainDialog by remember { mutableStateOf(false) }
    var showEqDialog by remember { mutableStateOf(false) }
    var showDrcDialog by remember { mutableStateOf(false) }

    val firstActionFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { firstActionFocus.requestFocus() } }

    val techSubtitle = remember(station) {
        buildList {
            if (station.Country.isNotBlank()) add(station.Country)
            if (station.Language.isNotBlank()) add(station.Language)
            if (station.Codec.isNotBlank()) add(station.Codec.uppercase())
            if (station.Bitrate > 0) add("${station.Bitrate} kbps")
        }.joinToString(" • ")
    }

    TvDialogFrame(
        title = station.Name.ifBlank { station.StreamUrl },
        subtitle = techSubtitle.ifBlank { null },
        onDismiss = onDismiss
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                TvMenuActionRow(
                    icon = Icons.Default.PlayCircle,
                    label = stringResource(R.string.detail_play),
                    highlighted = true,
                    modifier = Modifier.focusRequester(firstActionFocus),
                    onClick = {
                        onPlay()
                        onDismiss()
                    }
                )
            }
            item {
                TvMenuActionRow(
                    icon = if (isFavorite) Icons.Filled.Star else Icons.Outlined.StarOutline,
                    label = stringResource(if (isFavorite) R.string.action_starred_remove else R.string.action_starred_add),
                    onClick = {
                        onToggleFavorite()
                        onDismiss()
                    }
                )
            }
            item {
                TvMenuActionRow(
                    icon = Icons.AutoMirrored.Filled.PlaylistAdd,
                    label = stringResource(R.string.action_manage_station_playlists),
                    onClick = { showPlaylistsDialog = true }
                )
            }
            if (showRecorder) {
                item {
                    TvMenuActionRow(
                        icon = if (isRecordingThis) Icons.Filled.Stop else Icons.Filled.RadioButtonChecked,
                        label = stringResource(if (isRecordingThis) R.string.action_stop_recording else R.string.action_record),
                        danger = isRecordingThis,
                        onClick = {
                            if (isRecordingThis) {
                                recordManager.stopRecording()
                            } else {
                                recordManager.startRecording(station)
                            }
                            onDismiss()
                        }
                    )
                }
            }
            item {
                TvMenuActionRow(
                    icon = Icons.Default.Tune,
                    label = stringResource(R.string.action_station_gain),
                    onClick = { showGainDialog = true }
                )
            }
            item {
                TvMenuActionRow(
                    icon = Icons.Default.Equalizer,
                    label = stringResource(R.string.settings_equalizer),
                    onClick = { showEqDialog = true }
                )
            }
            item {
                TvMenuActionRow(
                    icon = Icons.Default.Compress,
                    label = stringResource(R.string.settings_drc_title),
                    onClick = { showDrcDialog = true }
                )
            }
            if (extraRemoveLabel != null && onExtraRemove != null) {
                item {
                    TvMenuActionRow(
                        iconRes = R.drawable.delete_24,
                        label = extraRemoveLabel,
                        danger = true,
                        onClick = {
                            onExtraRemove()
                            onDismiss()
                        }
                    )
                }
            }
            if (station.TagsAll.isNotBlank() || station.StreamUrl.isNotBlank()) {
                item {
                    Spacer(modifier = Modifier.height(6.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(4.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainer)
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (station.TagsAll.isNotBlank()) {
                            Text(
                                text = "${stringResource(R.string.detail_tags)}: ${station.TagsAll}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (station.StreamUrl.isNotBlank()) {
                            Text(
                                text = station.StreamUrl,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }

    if (showPlaylistsDialog) {
        TvAssignPlaylistsDialog(
            station = station,
            app = app,
            onDismiss = { showPlaylistsDialog = false }
        )
    }
    if (showGainDialog) {
        TvStationGainDialog(station = station, onDismiss = { showGainDialog = false })
    }
    if (showEqDialog) {
        TvEqualizerDialog(station = station, onDismiss = { showEqDialog = false })
    }
    if (showDrcDialog) {
        TvDynamicRangeCompressionDialog(station = station, onDismiss = { showDrcDialog = false })
    }
}

@Composable
private fun TvMenuActionRow(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    @DrawableRes iconRes: Int? = null,
    highlighted: Boolean = false,
    danger: Boolean = false
) {
    TvFocusableSurface(
        onClick = onClick,
        selected = highlighted,
        shape = RoundedCornerShape(4.dp),
        unfocusedColor = MaterialTheme.colorScheme.surfaceContainer,
        selectedColor = MaterialTheme.colorScheme.surfaceContainer,
        focusedColor = MaterialTheme.colorScheme.surfaceContainer,
        selectedBorderColor = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        modifier = modifier.fillMaxWidth()
    ) { _ ->
        val contentTint = when {
            danger -> MaterialTheme.colorScheme.error
            highlighted -> MaterialTheme.colorScheme.primary
            else -> MaterialTheme.colorScheme.onSurface
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (iconRes != null) {
                Icon(
                    painter = painterResource(iconRes),
                    contentDescription = null,
                    modifier = Modifier.size(22.dp),
                    tint = contentTint
                )
            } else if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(22.dp),
                    tint = contentTint
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (highlighted) FontWeight.Bold else FontWeight.Normal,
                color = contentTint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun TvAssignPlaylistsDialog(
    station: DataRadioStation,
    app: AMARadioApp,
    onDismiss: () -> Unit
) {
    val lists by app.favoriteListManager.listsFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val selectedIds = remember(station.StationUuid) {
        mutableStateListOf<String>().apply {
            addAll(app.favoriteListManager.getListIdsForStationSync(station.StationUuid))
        }
    }
    var showCreateDialog by remember { mutableStateOf(false) }
    val createFocus = remember { FocusRequester() }
    val firstListFocus = remember { FocusRequester() }
    val saveFocus = remember { FocusRequester() }

    LaunchedEffect(lists.isEmpty()) {
        if (lists.isNotEmpty()) {
            runCatching { firstListFocus.requestFocus() }
        } else {
            runCatching { createFocus.requestFocus() }
        }
    }

    TvDialogFrame(
        title = stringResource(R.string.favorite_list_assign_title),
        subtitle = station.Name,
        onDismiss = onDismiss
    ) {
        // Top action bar on TV so OK / Create are always 1 D-Pad step away
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TvActionButton(
                label = stringResource(R.string.favorite_list_create),
                icon = Icons.Default.Add,
                modifier = Modifier.focusRequester(createFocus),
                onClick = { showCreateDialog = true }
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TvActionButton(label = stringResource(R.string.action_cancel), onClick = onDismiss)
                TvActionButton(
                    label = stringResource(R.string.action_save),
                    primary = true,
                    modifier = Modifier.focusRequester(saveFocus),
                    onClick = {
                        app.favoriteListManager.setStationLists(station, selectedIds.toSet())
                        onDismiss()
                    }
                )
            }
        }
        Spacer(modifier = Modifier.height(14.dp))

        if (lists.isEmpty()) {
            Text(
                text = stringResource(R.string.favorite_list_none_yet),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(vertical = 16.dp)
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(lists.size, key = { idx -> lists[idx].id }) { index ->
                    val list: FavoriteListEntity = lists[index]
                    val checked = selectedIds.contains(list.id)
                    TvFocusableSurface(
                        onClick = {
                            if (checked) selectedIds.remove(list.id) else selectedIds.add(list.id)
                        },
                        selected = checked,
                        unfocusedColor = MaterialTheme.colorScheme.surfaceVariant,
                        selectedColor = MaterialTheme.colorScheme.surfaceVariant,
                        focusedColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(if (index == 0) Modifier.focusRequester(firstListFocus) else Modifier)
                            .focusProperties { end = saveFocus }
                    ) { isFocused ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = list.name,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = if (checked || isFocused) FontWeight.Bold else FontWeight.SemiBold,
                                color = if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            Checkbox(
                                checked = checked,
                                onCheckedChange = null,
                                colors = CheckboxDefaults.colors(
                                    checkedColor = MaterialTheme.colorScheme.primary,
                                    uncheckedColor = MaterialTheme.colorScheme.onSurface,
                                    checkmarkColor = MaterialTheme.colorScheme.onPrimary
                                )
                            )
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        TvTextInputDialog(
            title = stringResource(R.string.favorite_list_create),
            initialValue = "",
            placeholder = stringResource(R.string.favorite_list_name_hint),
            confirmLabel = stringResource(R.string.action_save),
            onConfirm = { newName ->
                app.favoriteListManager.createList(newName) { newId ->
                    if (!selectedIds.contains(newId)) selectedIds.add(newId)
                }
            },
            onDismiss = { showCreateDialog = false }
        )
    }
}

@Composable
fun TvSleepTimerDialog(
    remainingMinutes: Int,
    onDismiss: () -> Unit
) {
    val presets = remember { listOf(15, 30, 45, 60, 90, 120) }
    val firstPresetFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { firstPresetFocus.requestFocus() } }

    TvDialogFrame(
        title = stringResource(R.string.nav_item_add_sleep),
        subtitle = if (remainingMinutes > 0) "${remainingMinutes} min" else stringResource(R.string.sleep_timer_title),
        onDismiss = onDismiss
    ) {
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            items(presets) { minutes ->
                TvActionButton(
                    label = "$minutes min",
                    primary = remainingMinutes == minutes,
                    modifier = if (minutes == presets.first()) Modifier.focusRequester(firstPresetFocus) else Modifier,
                    onClick = {
                        PlayerServiceUtil.clearTimer()
                        PlayerServiceUtil.addTimer(minutes * 60)
                        onDismiss()
                    }
                )
            }
        }
        Spacer(modifier = Modifier.height(18.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            if (remainingMinutes > 0) {
                TvActionButton(
                    label = stringResource(R.string.sleep_timer_clear),
                    danger = true,
                    onClick = {
                        PlayerServiceUtil.clearTimer()
                        onDismiss()
                    }
                )
            } else {
                Spacer(modifier = Modifier.width(1.dp))
            }
            TvActionButton(
                label = stringResource(R.string.accessibility_close),
                onClick = onDismiss
            )
        }
    }
}

/**
 * Quick 10-foot Audio/Volume dialog reachable directly from the persistent Now-Playing bar.
 */
@Composable
fun TvVolumeAndAudioDialog(
    currentStation: DataRadioStation?,
    volumeNormalizationEnabled: Boolean,
    drcMode: DynamicRangeCompressionMode,
    onToggleNormalization: (Boolean) -> Unit,
    onOpenEqualizer: () -> Unit,
    onOpenDrc: () -> Unit,
    onOpenStationGain: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val audioManager = remember(context) {
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }
    val maxVol = remember(audioManager) {
        audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC)?.coerceAtLeast(1) ?: 15
    }
    var currentVol by remember(audioManager) {
        mutableIntStateOf(audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 0)
    }
    val volumeDownFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { volumeDownFocus.requestFocus() } }

    fun adjustVolume(delta: Int) {
        val target = (currentVol + delta).coerceIn(0, maxVol)
        runCatching {
            audioManager?.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
            currentVol = audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: target
        }
    }

    TvDialogFrame(
        title = stringResource(R.string.fcast_volume) + " & Audio",
        subtitle = currentStation?.Name,
        onDismiss = onDismiss
    ) {
        // System Media Volume stepper
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            TvIconButton(
                icon = Icons.AutoMirrored.Filled.VolumeDown,
                contentDescription = stringResource(R.string.image_button_less),
                onClick = { adjustVolume(-1) },
                modifier = Modifier.focusRequester(volumeDownFocus)
            )
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(stringResource(R.string.fcast_volume), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
                    Text("${(currentVol * 100) / maxVol}%", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                }
                Spacer(modifier = Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { currentVol.toFloat() / maxVol.toFloat() },
                    modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(2.dp)),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                )
            }
            TvIconButton(
                icon = Icons.AutoMirrored.Filled.VolumeUp,
                contentDescription = stringResource(R.string.image_button_more),
                onClick = { adjustVolume(1) }
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Volume Normalization toggle
        TvFocusableSurface(
            onClick = { onToggleNormalization(!volumeNormalizationEnabled) },
            modifier = Modifier.fillMaxWidth()
        ) { _ ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.settings_volume_normalization), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
                    Text(stringResource(R.string.settings_volume_normalization_desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
                }
                Spacer(modifier = Modifier.width(12.dp))
                Switch(
                    checked = volumeNormalizationEnabled,
                    onCheckedChange = null,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                        checkedTrackColor = MaterialTheme.colorScheme.primary
                    )
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            TvActionButton(
                label = stringResource(R.string.settings_equalizer),
                icon = Icons.Default.Equalizer,
                onClick = {
                    onDismiss()
                    onOpenEqualizer()
                },
                modifier = Modifier.weight(1f)
            )
            TvActionButton(
                label = drcModeLabel(drcMode),
                icon = Icons.Default.Compress,
                onClick = {
                    onDismiss()
                    onOpenDrc()
                },
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (currentStation != null) {
                TvActionButton(
                    label = stringResource(R.string.action_station_gain),
                    icon = Icons.Default.Tune,
                    onClick = {
                        onDismiss()
                        onOpenStationGain()
                    },
                    modifier = Modifier.weight(1f)
                )
            }
            TvActionButton(
                label = stringResource(R.string.action_audio_output),
                icon = Icons.Default.SpeakerGroup,
                onClick = { launchSystemAudioOutputSwitcher(context) },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

/**
 * Full-screen 10-foot Now Playing overlay with large cover art, ICY metadata, stream status,
 * and direct D-Pad transport controls.
 */
@Composable
fun TvFullscreenNowPlayingOverlay(
    playerState: PlayerViewModel.PlayerUiState,
    bandwidth: String,
    showRecorder: Boolean,
    isRecording: Boolean,
    isInPlaylist: Boolean,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onToggleFavorite: () -> Unit,
    onManagePlaylists: () -> Unit,
    onToggleRecord: () -> Unit,
    onShareTrack: () -> Unit,
    onOpenSleepTimer: () -> Unit,
    onOpenVolumeAudio: () -> Unit,
    onDismiss: () -> Unit
) {
    BackHandler { onDismiss() }

    val context = LocalContext.current
    val sharedPrefs = remember(context) {
        runCatching { PreferenceManager.getDefaultSharedPreferences(context) }.getOrNull()
    }
    var coverArtProvider by remember(sharedPrefs) {
        mutableStateOf(
            runCatching {
                CoverArtProvider.fromPrefValue(
                    sharedPrefs?.getString(
                        CoverArtLookupService.PREF_COVER_ART_PROVIDER,
                        CoverArtProvider.OFF.prefValue
                    )
                )
            }.getOrDefault(CoverArtProvider.OFF)
        )
    }
    DisposableEffect(sharedPrefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
            if (key == CoverArtLookupService.PREF_COVER_ART_PROVIDER) {
                coverArtProvider = runCatching {
                    CoverArtProvider.fromPrefValue(
                        prefs.getString(
                            CoverArtLookupService.PREF_COVER_ART_PROVIDER,
                            CoverArtProvider.OFF.prefValue
                        )
                    )
                }.getOrDefault(CoverArtProvider.OFF)
            }
        }
        runCatching { sharedPrefs?.registerOnSharedPreferenceChangeListener(listener) }
        onDispose {
            runCatching { sharedPrefs?.unregisterOnSharedPreferenceChangeListener(listener) }
        }
    }
    val isCoverArtOff = coverArtProvider == CoverArtProvider.OFF
    var showCoverArtDialog by remember { mutableStateOf(false) }

    val station = playerState.currentStation
    val liveInfo = playerState.liveInfo
    val artUrl = liveInfo.artUrl.ifBlank { liveInfo.streamArtUrl }.ifBlank { null }
    val hasPlaylist = station != null
    val hasRecord = showRecorder && station != null
    val hasShare = station != null || liveInfo.track.isNotBlank() || liveInfo.title.isNotBlank()

    val exitFocus = remember { FocusRequester() }
    val coverHintFocus = remember { FocusRequester() }
    val prevFocus = remember { FocusRequester() }
    val playPauseFocus = remember { FocusRequester() }
    val nextFocus = remember { FocusRequester() }
    val favoriteFocus = remember { FocusRequester() }
    val playlistFocus = remember { FocusRequester() }
    val recordFocus = remember { FocusRequester() }
    val shareFocus = remember { FocusRequester() }
    val sleepFocus = remember { FocusRequester() }
    val eqFocus = remember { FocusRequester() }
    var lastBottomFocus by remember { mutableStateOf(playPauseFocus) }

    LaunchedEffect(Unit) { runCatching { playPauseFocus.requestFocus() } }
    LaunchedEffect(showCoverArtDialog, isCoverArtOff) {
        if (!showCoverArtDialog && !isCoverArtOff) {
            runCatching { playPauseFocus.requestFocus() }
        }
    }
    LaunchedEffect(hasPlaylist, hasRecord, hasShare) {
        if ((!hasPlaylist && lastBottomFocus === playlistFocus) ||
            (!hasRecord && lastBottomFocus === recordFocus) ||
            (!hasShare && lastBottomFocus === shareFocus)
        ) {
            lastBottomFocus = playPauseFocus
        }
    }

    val statusText = when (playerState.playState) {
        PlayState.Playing -> stringResource(R.string.notify_play)
        PlayState.PrePlaying -> stringResource(R.string.notify_pre_play)
        PlayState.Paused -> stringResource(R.string.notify_paused)
        PlayState.Error -> playerState.errorMessageResId?.let { stringResource(it) } ?: stringResource(R.string.error_play_stream)
        PlayState.Idle -> stringResource(R.string.player_info_status_stopped)
    }

    val techLine = remember(station, bandwidth, statusText, playerState.sleepTimerRemainingMinutes) {
        buildList {
            add(statusText)
            if (station != null && station.Codec.isNotBlank()) add(station.Codec.uppercase())
            if (station != null && station.Bitrate > 0) add("${station.Bitrate} kbps")
            if (bandwidth.isNotBlank()) add(bandwidth)
            if (playerState.sleepTimerRemainingMinutes > 0) add("⏱ ${playerState.sleepTimerRemainingMinutes}m")
        }.joinToString("  •  ")
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = TvOverscanHorizontal, vertical = TvOverscanVertical)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "AMARadio",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                val resolvedBottomFocus = when {
                    lastBottomFocus === playlistFocus && !hasPlaylist -> playPauseFocus
                    lastBottomFocus === recordFocus && !hasRecord -> playPauseFocus
                    lastBottomFocus === shareFocus && !hasShare -> playPauseFocus
                    else -> lastBottomFocus
                }
                TvActionButton(
                    label = stringResource(R.string.action_exit_fullscreen),
                    icon = Icons.Default.FullscreenExit,
                    onClick = onDismiss,
                    modifier = Modifier
                        .focusRequester(exitFocus)
                        .focusProperties {
                            up = FocusRequester.Cancel
                            start = FocusRequester.Cancel
                            end = FocusRequester.Cancel
                            down = if (isCoverArtOff) coverHintFocus else resolvedBottomFocus
                            next = if (isCoverArtOff) coverHintFocus else prevFocus
                            previous = eqFocus
                        }
                )
            }

            // Center hero: Fixed-size Artwork + Static-position Station/Track info (never jumps on station/track change)
            val resolvedBottomFocusForHint = when {
                lastBottomFocus === playlistFocus && !hasPlaylist -> playPauseFocus
                lastBottomFocus === recordFocus && !hasRecord -> playPauseFocus
                lastBottomFocus === shareFocus && !hasShare -> playPauseFocus
                else -> lastBottomFocus
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(36.dp)
                ) {
                    Box(
                        modifier = Modifier.size(230.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        if (station != null) {
                            TrackOrStationArtwork(
                                artUrl = artUrl,
                                stationName = station.Name,
                                stationUuid = station.StationUuid,
                                stationIconUrl = station.IconUrl,
                                modifier = Modifier.fillMaxSize(),
                                cornerRadius = 6.dp
                            )
                        }
                    }

                    val stationNameText = station?.Name?.ifBlank { null } ?: stringResource(R.string.app_name)
                    val songTitle = liveInfo.track.ifBlank { liveInfo.title }.trim()
                    val artistName = liveInfo.artist.trim()
                    val countryTagsLine = remember(station?.Country, station?.TagsAll) {
                        listOfNotNull(
                            station?.Country?.takeIf { it.isNotBlank() },
                            station?.TagsAll?.takeIf { it.isNotBlank() }
                        ).joinToString("  •  ")
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .height(230.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // Slot 1: Station Name (fixed 1 line)
                        Text(
                            text = stationNameText,
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            minLines = 1,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        // Slot 2: Song Title (fixed 2 lines)
                        Text(
                            text = songTitle.ifEmpty { " " },
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            minLines = 2,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        // Slot 3: Artist (fixed 1 line)
                        Text(
                            text = artistName.ifEmpty { " " },
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            minLines = 1,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        // Slot 4: Country & Tags (fixed 1 line)
                        Text(
                            text = countryTagsLine.ifEmpty { " " },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            minLines = 1,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        // Slot 5: Stream Status & Tech Info (fixed 1 line)
                        Text(
                            text = techLine.ifEmpty { " " },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (playerState.playState == PlayState.Error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                            minLines = 1,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (isCoverArtOff) {
                    TvFocusableSurface(
                        onClick = { showCoverArtDialog = true },
                        shape = RoundedCornerShape(6.dp),
                        unfocusedColor = MaterialTheme.colorScheme.surfaceVariant,
                        selectedColor = MaterialTheme.colorScheme.surfaceVariant,
                        focusedColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(coverHintFocus)
                            .focusProperties {
                                up = exitFocus
                                down = resolvedBottomFocusForHint
                                start = FocusRequester.Cancel
                                end = FocusRequester.Cancel
                                previous = exitFocus
                                next = prevFocus
                            }
                    ) { _ ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Info,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = stringResource(R.string.cover_art_disabled_hint),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Icon(
                                imageVector = Icons.Default.ChevronRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
                }
            }

            // Bottom transport controls with explicit trapped D-Pad focus order
            val upFromBottomFocus = if (isCoverArtOff) coverHintFocus else exitFocus
            val afterFavoriteFocus = when {
                hasPlaylist -> playlistFocus
                hasShare -> shareFocus
                else -> sleepFocus
            }
            val afterPlaylistFocus = if (hasRecord) recordFocus else shareFocus
            val beforeShareFocus = when {
                hasRecord -> recordFocus
                hasPlaylist -> playlistFocus
                else -> favoriteFocus
            }
            val beforeSleepFocus = if (hasShare) shareFocus else favoriteFocus

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TvIconButton(
                    icon = Icons.Default.SkipPrevious,
                    contentDescription = stringResource(R.string.action_skip_to_previous),
                    onClick = onPrevious,
                    size = 56.dp,
                    modifier = Modifier
                        .focusRequester(prevFocus)
                        .onFocusChanged { if (it.isFocused) lastBottomFocus = prevFocus }
                        .focusProperties {
                            up = upFromBottomFocus
                            down = FocusRequester.Cancel
                            start = FocusRequester.Cancel
                            end = playPauseFocus
                            next = playPauseFocus
                            previous = upFromBottomFocus
                        }
                )
                Spacer(modifier = Modifier.width(16.dp))
                TvIconButton(
                    icon = if (playerState.playState == PlayState.Playing || playerState.playState == PlayState.PrePlaying) Icons.Default.PauseCircle else Icons.Default.PlayCircle,
                    contentDescription = stringResource(if (playerState.playState == PlayState.Playing) R.string.detail_pause else R.string.detail_play),
                    onClick = onPlayPause,
                    highlighted = true,
                    size = 68.dp,
                    iconSize = 48.dp,
                    modifier = Modifier
                        .focusRequester(playPauseFocus)
                        .onFocusChanged { if (it.isFocused) lastBottomFocus = playPauseFocus }
                        .focusProperties {
                            up = upFromBottomFocus
                            down = FocusRequester.Cancel
                            start = prevFocus
                            end = nextFocus
                            next = nextFocus
                            previous = prevFocus
                        }
                )
                Spacer(modifier = Modifier.width(16.dp))
                TvIconButton(
                    icon = Icons.Default.SkipNext,
                    contentDescription = stringResource(R.string.action_skip_to_next),
                    onClick = onNext,
                    size = 56.dp,
                    modifier = Modifier
                        .focusRequester(nextFocus)
                        .onFocusChanged { if (it.isFocused) lastBottomFocus = nextFocus }
                        .focusProperties {
                            up = upFromBottomFocus
                            down = FocusRequester.Cancel
                            start = playPauseFocus
                            end = favoriteFocus
                            next = favoriteFocus
                            previous = playPauseFocus
                        }
                )
                Spacer(modifier = Modifier.width(28.dp))
                TvIconButton(
                    icon = if (playerState.isFavorite) Icons.Filled.Star else Icons.Outlined.StarOutline,
                    contentDescription = stringResource(R.string.action_favorite),
                    onClick = onToggleFavorite,
                    highlighted = playerState.isFavorite,
                    size = 52.dp,
                    modifier = Modifier
                        .focusRequester(favoriteFocus)
                        .onFocusChanged { if (it.isFocused) lastBottomFocus = favoriteFocus }
                        .focusProperties {
                            up = upFromBottomFocus
                            down = FocusRequester.Cancel
                            start = nextFocus
                            end = afterFavoriteFocus
                            next = afterFavoriteFocus
                            previous = nextFocus
                        }
                )
                if (hasPlaylist) {
                    Spacer(modifier = Modifier.width(14.dp))
                    TvIconButton(
                        icon = Icons.AutoMirrored.Filled.PlaylistAdd,
                        contentDescription = stringResource(R.string.favorite_list_assign_title),
                        onClick = onManagePlaylists,
                        highlighted = isInPlaylist,
                        size = 52.dp,
                        modifier = Modifier
                            .focusRequester(playlistFocus)
                            .onFocusChanged { if (it.isFocused) lastBottomFocus = playlistFocus }
                            .focusProperties {
                                up = upFromBottomFocus
                                down = FocusRequester.Cancel
                                start = favoriteFocus
                                end = afterPlaylistFocus
                                next = afterPlaylistFocus
                                previous = favoriteFocus
                            }
                    )
                }
                if (hasRecord) {
                    Spacer(modifier = Modifier.width(14.dp))
                    TvIconButton(
                        icon = if (isRecording) Icons.Filled.Stop else Icons.Filled.RadioButtonChecked,
                        contentDescription = stringResource(if (isRecording) R.string.action_stop_recording else R.string.action_record),
                        onClick = onToggleRecord,
                        danger = isRecording,
                        size = 52.dp,
                        modifier = Modifier
                            .focusRequester(recordFocus)
                            .onFocusChanged { if (it.isFocused) lastBottomFocus = recordFocus }
                            .focusProperties {
                                up = upFromBottomFocus
                                down = FocusRequester.Cancel
                                start = playlistFocus
                                end = shareFocus
                                next = shareFocus
                                previous = playlistFocus
                            }
                    )
                }
                if (hasShare) {
                    Spacer(modifier = Modifier.width(14.dp))
                    TvIconButton(
                        icon = Icons.Default.Share,
                        contentDescription = stringResource(R.string.detail_share),
                        onClick = onShareTrack,
                        size = 52.dp,
                        modifier = Modifier
                            .focusRequester(shareFocus)
                            .onFocusChanged { if (it.isFocused) lastBottomFocus = shareFocus }
                            .focusProperties {
                                up = upFromBottomFocus
                                down = FocusRequester.Cancel
                                start = beforeShareFocus
                                end = sleepFocus
                                next = sleepFocus
                                previous = beforeShareFocus
                            }
                    )
                }
                Spacer(modifier = Modifier.width(14.dp))
                TvIconButton(
                    icon = Icons.Outlined.Bedtime,
                    contentDescription = stringResource(R.string.nav_item_add_sleep),
                    onClick = onOpenSleepTimer,
                    highlighted = playerState.sleepTimerRemainingMinutes > 0,
                    size = 52.dp,
                    modifier = Modifier
                        .focusRequester(sleepFocus)
                        .onFocusChanged { if (it.isFocused) lastBottomFocus = sleepFocus }
                        .focusProperties {
                            up = upFromBottomFocus
                            down = FocusRequester.Cancel
                            start = beforeSleepFocus
                            end = eqFocus
                            next = eqFocus
                            previous = beforeSleepFocus
                        }
                )
                Spacer(modifier = Modifier.width(14.dp))
                TvIconButton(
                    icon = Icons.Default.Equalizer,
                    contentDescription = stringResource(R.string.settings_equalizer),
                    onClick = onOpenVolumeAudio,
                    size = 52.dp,
                    modifier = Modifier
                        .focusRequester(eqFocus)
                        .onFocusChanged { if (it.isFocused) lastBottomFocus = eqFocus }
                        .focusProperties {
                            up = upFromBottomFocus
                            down = FocusRequester.Cancel
                            start = sleepFocus
                            end = FocusRequester.Cancel
                            next = exitFocus
                            previous = sleepFocus
                        }
                )
            }
        }
    }

    if (showCoverArtDialog) {
        TvCoverArtSettingsDialog(onDismiss = { showCoverArtDialog = false })
    }
}

/**
 * TV-native Online Album Art Lookup dialog showing the required privacy notice
 * ([R.string.cover_art_privacy_notice]) and D-Pad selectable provider options.
 */
@Composable
fun TvCoverArtSettingsDialog(
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val sharedPrefs = remember(context) {
        runCatching { PreferenceManager.getDefaultSharedPreferences(context) }.getOrNull()
    }
    var currentProvider by remember(sharedPrefs) {
        mutableStateOf(
            runCatching {
                CoverArtProvider.fromPrefValue(
                    sharedPrefs?.getString(
                        CoverArtLookupService.PREF_COVER_ART_PROVIDER,
                        CoverArtProvider.OFF.prefValue
                    )
                )
            }.getOrDefault(CoverArtProvider.OFF)
        )
    }

    fun applyProvider(provider: CoverArtProvider) {
        currentProvider = provider
        runCatching {
            sharedPrefs?.edit {
                putString(CoverArtLookupService.PREF_COVER_ART_PROVIDER, provider.prefValue)
                if (provider != CoverArtProvider.OFF) {
                    putString("settings_cover_art_last_provider", provider.prefValue)
                }
            }
        }
    }

    val options = listOf(
        CoverArtProvider.OFF to stringResource(R.string.cover_art_provider_off),
        CoverArtProvider.AUTO to stringResource(R.string.cover_art_provider_auto),
        CoverArtProvider.MUSICBRAINZ to stringResource(R.string.cover_art_provider_musicbrainz),
        CoverArtProvider.ITUNES to stringResource(R.string.cover_art_provider_itunes)
    )
    val initialFocusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        runCatching { initialFocusRequester.requestFocus() }
    }

    TvDialogFrame(
        title = stringResource(R.string.settings_cover_art_lookup),
        onDismiss = onDismiss,
        maxWidth = 680.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            options.forEach { (provider, label) ->
                val isSelected = currentProvider == provider
                TvFocusableSurface(
                    onClick = { applyProvider(provider) },
                    selected = isSelected,
                    shape = RoundedCornerShape(4.dp),
                    unfocusedColor = MaterialTheme.colorScheme.surfaceVariant,
                    selectedColor = MaterialTheme.colorScheme.surfaceVariant,
                    focusedColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (isSelected) Modifier.focusRequester(initialFocusRequester) else Modifier)
                ) { isFocused ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = if (isSelected || isFocused) FontWeight.Bold else FontWeight.SemiBold,
                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            // Privacy Notice Card
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                tonalElevation = 0.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.PrivacyTip,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .padding(top = 2.dp)
                            .size(18.dp)
                    )
                    Text(
                        text = stringResource(R.string.cover_art_privacy_notice),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            TvActionButton(
                label = stringResource(R.string.action_ok),
                primary = true,
                onClick = onDismiss
            )
        }
    }
}

/**
 * TV-native 5-band Equalizer dialog adhering strictly to the AMARadio TV design schema:
 * crisp minimal radii, solid theme colors (no gray text), white D-Pad focus border,
 * amber active accent, and direct D-Pad Left/Right band level control.
 */
@Composable
fun TvEqualizerDialog(
    station: DataRadioStation? = null,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val eqManager = remember(context) {
        (context.applicationContext as AMARadioApp).inAppEqualizerManager
    }
    val uiState by eqManager.uiState.collectAsStateWithLifecycle()
    val stationUuid = station?.StationUuid
    val toggleFocusRequester = remember { FocusRequester() }

    DisposableEffect(eqManager, stationUuid) {
        eqManager.onDialogOpened(PlayerServiceUtil.getAudioSessionId(), stationUuid)
        onDispose {
            eqManager.onDialogClosed()
        }
    }

    LaunchedEffect(Unit) {
        runCatching { toggleFocusRequester.requestFocus() }
    }

    val presetRows = remember { EqualizerPreset.entries.chunked(3) }
    val canReset = uiState.enabled && (
        uiState.bands.any { it.levelMb != 0.toShort() } ||
            uiState.activePreset != EqualizerPreset.FLAT
        )

    TvDialogFrame(
        title = stringResource(R.string.settings_equalizer),
        subtitle = station?.Name,
        onDismiss = onDismiss
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Enable / Disable Toggle
            item(key = "eq_toggle") {
                TvFocusableSurface(
                    onClick = {
                        eqManager.setEnabled(
                            !uiState.enabled,
                            PlayerServiceUtil.getAudioSessionId(),
                            stationUuid
                        )
                    },
                    selected = uiState.enabled,
                    shape = RoundedCornerShape(4.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(toggleFocusRequester)
                ) { _ ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = stringResource(
                                if (station != null) R.string.eq_station_override else R.string.eq_enable
                            ),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f).padding(end = 12.dp)
                        )
                        Switch(
                            checked = uiState.enabled,
                            onCheckedChange = null,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                                checkedTrackColor = MaterialTheme.colorScheme.primary
                            )
                        )
                    }
                }
            }

            if (!uiState.isSupported) {
                item(key = "eq_unsupported") {
                    Text(
                        text = stringResource(R.string.eq_not_supported),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            } else {
                // Presets Header
                item(key = "eq_presets_header") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.eq_presets_label),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (uiState.enabled && uiState.activePreset == null) {
                            Text(
                                text = stringResource(R.string.eq_preset_custom),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }

                // 2x3 Presets Grid
                items(presetRows.size, key = { "eq_preset_row_$it" }) { rowIndex ->
                    val rowPresets = presetRows[rowIndex]
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        rowPresets.forEach { preset ->
                            val isSelected = uiState.activePreset == preset
                            val presetLabel = equalizerPresetLabel(preset)
                            val activeSelected = isSelected && uiState.enabled
                            TvFocusableSurface(
                                onClick = {
                                    eqManager.selectPreset(
                                        preset = preset,
                                        audioSessionId = PlayerServiceUtil.getAudioSessionId(),
                                        stationUuid = stationUuid
                                    )
                                },
                                enabled = uiState.enabled,
                                selected = activeSelected,
                                shape = RoundedCornerShape(4.dp),
                                unfocusedColor = if (uiState.enabled) {
                                    MaterialTheme.colorScheme.surfaceVariant
                                } else {
                                    MaterialTheme.colorScheme.surface
                                },
                                selectedColor = MaterialTheme.colorScheme.surfaceVariant,
                                focusedColor = if (uiState.enabled) {
                                    MaterialTheme.colorScheme.surfaceVariant
                                } else {
                                    MaterialTheme.colorScheme.surface
                                },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 9.dp),
                                modifier = Modifier.weight(1f)
                            ) { _ ->
                                Box(
                                    modifier = Modifier.fillMaxWidth(),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = presetLabel,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = if (activeSelected) FontWeight.Bold else FontWeight.Normal,
                                        color = when {
                                            !uiState.enabled -> MaterialTheme.colorScheme.outline
                                            activeSelected -> MaterialTheme.colorScheme.primary
                                            else -> MaterialTheme.colorScheme.onSurface
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                // Band Level Rows (D-Pad Left / Right adjusts in 1 dB steps)
                items(uiState.bands, key = { "eq_band_${it.index}" }) { band ->
                    val freqLabel = remember(band.centerFreqHz) {
                        "${InAppEqualizerManager.formatFrequency(band.centerFreqHz)} Hz"
                    }
                    val roundedDb = (band.levelMb / 100f).roundToInt()
                    val dbText = if (roundedDb > 0) "+$roundedDb dB" else "$roundedDb dB"

                    fun stepBand(deltaMb: Int) {
                        if (!uiState.enabled) return
                        val nextMb = (band.levelMb + deltaMb)
                            .coerceIn(band.minMb.toInt(), band.maxMb.toInt())
                            .toShort()
                        if (nextMb != band.levelMb) {
                            eqManager.setBandLevel(
                                bandIndex = band.index,
                                levelMb = nextMb,
                                audioSessionId = PlayerServiceUtil.getAudioSessionId(),
                                stationUuid = stationUuid
                            )
                        }
                    }

                    val trackColor = MaterialTheme.colorScheme.surfaceVariant
                    val activeBarColor = if (uiState.enabled) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.outline
                    }
                    val centerMarkColor = if (uiState.enabled) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.outline
                    }

                    TvFocusableSurface(
                        onClick = {},
                        enabled = uiState.enabled,
                        shape = RoundedCornerShape(4.dp),
                        unfocusedColor = if (uiState.enabled) {
                            MaterialTheme.colorScheme.surfaceContainer
                        } else {
                            MaterialTheme.colorScheme.surface
                        },
                        focusedColor = MaterialTheme.colorScheme.surfaceContainer,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 9.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .onPreviewKeyEvent { keyEvent ->
                                if (!uiState.enabled || keyEvent.type != KeyEventType.KeyDown) {
                                    return@onPreviewKeyEvent false
                                }
                                when (keyEvent.key) {
                                    Key.DirectionLeft, Key.Minus -> {
                                        stepBand(-100)
                                        true
                                    }
                                    Key.DirectionRight, Key.Equals, Key.Plus -> {
                                        stepBand(100)
                                        true
                                    }
                                    else -> false
                                }
                            }
                    ) { isFocused ->
                        val textColor = if (uiState.enabled) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.outline
                        }
                        val valueColor = when {
                            !uiState.enabled -> MaterialTheme.colorScheme.outline
                            roundedDb != 0 -> MaterialTheme.colorScheme.primary
                            else -> MaterialTheme.colorScheme.onSurface
                        }
                        val thumbColor = when {
                            !uiState.enabled -> MaterialTheme.colorScheme.outline
                            isFocused -> MaterialTheme.colorScheme.onSurface
                            else -> MaterialTheme.colorScheme.primary
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = freqLabel,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                                color = textColor,
                                maxLines = 1,
                                modifier = Modifier.width(64.dp)
                            )

                            Icon(
                                imageVector = Icons.Default.Remove,
                                contentDescription = stringResource(R.string.image_button_less),
                                tint = textColor,
                                modifier = Modifier
                                    .size(20.dp)
                                    .focusProperties { canFocus = false }
                                    .clickable(
                                        enabled = uiState.enabled,
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        onClick = { stepBand(-100) }
                                    )
                            )

                            Canvas(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(14.dp)
                            ) {
                                val span = (band.maxMb - band.minMb).coerceAtLeast(1).toFloat()
                                val valFraction = ((band.levelMb - band.minMb).toFloat() / span).coerceIn(0f, 1f)
                                val zeroFraction = ((0 - band.minMb).toFloat() / span).coerceIn(0f, 1f)

                                val barHeight = 6.dp.toPx()
                                val barTop = (size.height - barHeight) / 2f
                                val corner = CornerRadius(2.dp.toPx(), 2.dp.toPx())

                                // Track
                                drawRoundRect(
                                    color = trackColor,
                                    topLeft = Offset(0f, barTop),
                                    size = Size(size.width, barHeight),
                                    cornerRadius = corner
                                )

                                // Bipolar fill from 0 dB center to current band level
                                val startX = min(zeroFraction, valFraction) * size.width
                                val endX = max(zeroFraction, valFraction) * size.width
                                if (endX > startX) {
                                    drawRoundRect(
                                        color = activeBarColor,
                                        topLeft = Offset(startX, barTop),
                                        size = Size(endX - startX, barHeight),
                                        cornerRadius = corner
                                    )
                                }

                                // 0 dB center marker
                                val zeroX = zeroFraction * size.width
                                val markWidth = 2.dp.toPx()
                                drawRect(
                                    color = centerMarkColor,
                                    topLeft = Offset((zeroX - markWidth / 2f).coerceIn(0f, size.width - markWidth), barTop - 1.dp.toPx()),
                                    size = Size(markWidth, barHeight + 2.dp.toPx())
                                )

                                // Thumb indicator
                                val thumbWidth = 4.dp.toPx()
                                val thumbX = (valFraction * size.width - thumbWidth / 2f).coerceIn(0f, size.width - thumbWidth)
                                drawRoundRect(
                                    color = thumbColor,
                                    topLeft = Offset(thumbX, 0f),
                                    size = Size(thumbWidth, size.height),
                                    cornerRadius = corner
                                )
                            }

                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = stringResource(R.string.image_button_more),
                                tint = textColor,
                                modifier = Modifier
                                    .size(20.dp)
                                    .focusProperties { canFocus = false }
                                    .clickable(
                                        enabled = uiState.enabled,
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        onClick = { stepBand(100) }
                                    )
                            )

                            Text(
                                text = dbText,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                                color = valueColor,
                                textAlign = TextAlign.End,
                                maxLines = 1,
                                modifier = Modifier.width(54.dp)
                            )
                        }
                    }
                }

                val statusResId = when {
                    station != null && !uiState.enabled -> R.string.eq_using_global
                    !uiState.isAttachedToSession && uiState.enabled -> R.string.eq_active_on_playback
                    else -> null
                }
                if (statusResId != null) {
                    item(key = "eq_status") {
                        Text(
                            text = stringResource(statusResId),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)
        ) {
            TvActionButton(
                label = stringResource(R.string.action_reset),
                enabled = canReset,
                onClick = {
                    eqManager.reset(PlayerServiceUtil.getAudioSessionId(), stationUuid)
                }
            )
            TvActionButton(
                label = stringResource(R.string.action_ok),
                primary = true,
                onClick = onDismiss
            )
        }
    }
}
