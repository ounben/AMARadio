package com.ounben.amaradio.tv

import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.core.net.toUri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.Tracks
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.mp3.Mp3Extractor
import androidx.media3.extractor.ts.AdtsExtractor
import com.ounben.amaradio.AMARadioApp
import com.ounben.amaradio.R
import com.ounben.amaradio.audio.DynamicRangeCompressionMode
import com.ounben.amaradio.audio.StationAudioManager
import com.ounben.amaradio.cast.fcast.FCastConnectionState
import com.ounben.amaradio.cast.fcast.FCastDevice
import com.ounben.amaradio.cast.fcast.FCastManager
import com.ounben.amaradio.database.user.RecordEntity
import com.ounben.amaradio.players.exoplayer.VolumeNormalizationAudioProcessor
import com.ounben.amaradio.recorder.formatPlaybackSpeed
import com.ounben.amaradio.recorder.nextPlaybackSpeed
import com.ounben.amaradio.service.PlayerServiceUtil
import com.ounben.amaradio.station.DataRadioStation
import com.ounben.amaradio.ui.StationIcon
import com.ounben.amaradio.ui.drcModeDescription
import com.ounben.amaradio.ui.drcModeLabel
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds

private const val TV_DIALOGS_TAG = "TvAudioDeviceDialogs"
private const val TV_FCAST_VOLUME_STEP = 0.05f
private const val TV_FCAST_VOLUME_ECHO_SETTLE_MS = 250L
private const val TV_RECORDING_SEEK_JUMP_MS = 15_000L

/**
 * TV-native Dynamic Range Compression (DRC) dialog for global or per-station configuration.
 */
@Composable
fun TvDynamicRangeCompressionDialog(
    station: DataRadioStation? = null,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as? AMARadioApp }
    val stationAudioManager = remember(app) {
        try {
            app?.stationAudioManager
        } catch (t: Throwable) {
            Log.e(TV_DIALOGS_TAG, "StationAudioManager unavailable in TvDynamicRangeCompressionDialog", t)
            null
        }
    }
    val drcManager = remember(app) {
        try {
            app?.dynamicRangeCompressorManager
        } catch (t: Throwable) {
            Log.e(TV_DIALOGS_TAG, "DynamicRangeCompressorManager unavailable in TvDynamicRangeCompressionDialog", t)
            null
        }
    }
    if (stationAudioManager == null || drcManager == null) {
        LaunchedEffect(Unit) { onDismiss() }
        return
    }

    val globalMode by stationAudioManager.globalDrcMode.collectAsStateWithLifecycle()
    val stationDrcModes by stationAudioManager.stationDrcModes.collectAsStateWithLifecycle()
    val drcUiState by drcManager.uiState.collectAsStateWithLifecycle()

    val stationUuid = station?.StationUuid
    val currentStationOverride = stationUuid?.let { stationDrcModes[it] }
    val firstOptionFocusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        runCatching { firstOptionFocusRequester.requestFocus() }
    }

    TvDialogFrame(
        title = stringResource(R.string.settings_drc_title),
        subtitle = station?.Name,
        onDismiss = onDismiss
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item(key = "drc_desc") {
                Text(
                    text = stringResource(R.string.settings_drc_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            if (!drcUiState.isApiSupported || !drcUiState.isHardwareSupported) {
                item(key = "drc_unsupported") {
                    Text(
                        text = stringResource(R.string.drc_not_supported),
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }

            if (stationUuid != null) {
                item(key = "drc_use_global") {
                    val globalLabel = drcModeLabel(globalMode)
                    TvDrcOptionRow(
                        title = stringResource(R.string.drc_station_use_global),
                        description = stringResource(R.string.drc_station_use_global_summary, globalLabel),
                        selected = currentStationOverride == null,
                        onClick = {
                            try {
                                drcManager.setStationOverride(
                                    stationUuid = stationUuid,
                                    mode = null,
                                    audioSessionId = PlayerServiceUtil.getAudioSessionId()
                                )
                            } catch (t: Throwable) {
                                Log.e(TV_DIALOGS_TAG, "Failed to clear station DRC override for $stationUuid", t)
                            }
                        },
                        modifier = Modifier.focusRequester(firstOptionFocusRequester)
                    )
                }
            }

            items(DynamicRangeCompressionMode.entries.size, key = { "drc_mode_$it" }) { index ->
                val mode = DynamicRangeCompressionMode.entries[index]
                val isSelected = if (stationUuid != null) {
                    currentStationOverride == mode
                } else {
                    globalMode == mode
                }
                val itemModifier = if (stationUuid == null && index == 0) {
                    Modifier.focusRequester(firstOptionFocusRequester)
                } else {
                    Modifier
                }
                TvDrcOptionRow(
                    title = drcModeLabel(mode),
                    description = drcModeDescription(mode),
                    selected = isSelected,
                    onClick = {
                        try {
                            val sessionId = PlayerServiceUtil.getAudioSessionId()
                            if (stationUuid != null) {
                                drcManager.setStationOverride(
                                    stationUuid = stationUuid,
                                    mode = mode,
                                    audioSessionId = sessionId
                                )
                            } else {
                                drcManager.setGlobalMode(
                                    mode = mode,
                                    audioSessionId = sessionId
                                )
                            }
                        } catch (t: Throwable) {
                            Log.e(TV_DIALOGS_TAG, "Failed to apply DRC mode=$mode", t)
                        }
                    },
                    modifier = itemModifier
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TvActionButton(
                label = stringResource(R.string.action_ok),
                primary = true,
                onClick = onDismiss
            )
        }
    }
}

@Composable
private fun TvDrcOptionRow(
    title: String,
    description: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    TvFocusableSurface(
        onClick = onClick,
        selected = selected,
        shape = RoundedCornerShape(4.dp),
        unfocusedColor = MaterialTheme.colorScheme.surfaceContainer,
        selectedColor = MaterialTheme.colorScheme.surfaceContainer,
        focusedColor = MaterialTheme.colorScheme.surfaceContainer,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
        modifier = modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {
                contentDescription = "$title, $description"
            }
    ) { _ ->
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            RadioButton(
                selected = selected,
                onClick = null,
                colors = RadioButtonDefaults.colors(
                    selectedColor = MaterialTheme.colorScheme.primary,
                    unselectedColor = MaterialTheme.colorScheme.onSurface
                )
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

/**
 * TV-native per-station manual gain dialog with D-Pad Left/Right 0.5 dB adjustment and presets.
 */
@Composable
fun TvStationGainDialog(
    station: DataRadioStation,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val stationAudioManager = remember(context) {
        (context.applicationContext as AMARadioApp).stationAudioManager
    }
    val stationGains by stationAudioManager.stationGains.collectAsStateWithLifecycle()
    val currentGainDb = stationGains[station.StationUuid] ?: stationAudioManager.getManualGainDb(station.StationUuid)

    var gainDb by remember(station.StationUuid) { mutableFloatStateOf(currentGainDb) }
    LaunchedEffect(currentGainDb) {
        gainDb = currentGainDb
    }

    val formattedGain = remember(gainDb) { StationAudioManager.formatGainDb(gainDb) }
    val presets = remember { listOf(-6f, -3f, 0f, 3f, 6f) }
    val gainBarFocusRequester = remember { FocusRequester() }

    val minDb = VolumeNormalizationAudioProcessor.MIN_MANUAL_GAIN_DB
    val maxDb = VolumeNormalizationAudioProcessor.MAX_MANUAL_GAIN_DB

    fun applyGain(newGainDb: Float) {
        val clamped = newGainDb.coerceIn(minDb, maxDb)
        val normalized = StationAudioManager.normalizeGainStep(clamped)
        gainDb = normalized
        stationAudioManager.setManualGainDb(station.StationUuid, normalized)
    }

    LaunchedEffect(Unit) {
        runCatching { gainBarFocusRequester.requestFocus() }
    }

    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val activeBarColor = MaterialTheme.colorScheme.primary
    val centerMarkColor = MaterialTheme.colorScheme.onSurface

    TvDialogFrame(
        title = stringResource(R.string.action_station_gain),
        subtitle = station.Name,
        onDismiss = onDismiss
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = formattedGain,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = if (abs(gainDb) >= 0.01f) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurface
                }
            )

            TvFocusableSurface(
                onClick = {},
                shape = RoundedCornerShape(4.dp),
                unfocusedColor = MaterialTheme.colorScheme.surfaceContainer,
                focusedColor = MaterialTheme.colorScheme.surfaceContainer,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(gainBarFocusRequester)
                    .onPreviewKeyEvent { keyEvent ->
                        if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (keyEvent.key) {
                            Key.DirectionLeft, Key.Minus -> {
                                applyGain(gainDb - 0.5f)
                                true
                            }
                            Key.DirectionRight, Key.Equals, Key.Plus -> {
                                applyGain(gainDb + 0.5f)
                                true
                            }
                            else -> false
                        }
                    }
            ) { isFocused ->
                val thumbColor = if (isFocused) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.primary
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Remove,
                        contentDescription = stringResource(R.string.image_button_less),
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .size(22.dp)
                            .focusProperties { canFocus = false }
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = { applyGain(gainDb - 0.5f) }
                            )
                    )

                    Canvas(
                        modifier = Modifier
                            .weight(1f)
                            .height(16.dp)
                    ) {
                        val span = (maxDb - minDb).coerceAtLeast(1f)
                        val valFraction = ((gainDb - minDb) / span).coerceIn(0f, 1f)
                        val zeroFraction = ((0f - minDb) / span).coerceIn(0f, 1f)

                        val barHeight = 6.dp.toPx()
                        val barTop = (size.height - barHeight) / 2f
                        val corner = CornerRadius(2.dp.toPx(), 2.dp.toPx())

                        drawRoundRect(
                            color = trackColor,
                            topLeft = Offset(0f, barTop),
                            size = Size(size.width, barHeight),
                            cornerRadius = corner
                        )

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

                        val zeroX = zeroFraction * size.width
                        val markWidth = 2.dp.toPx()
                        drawRect(
                            color = centerMarkColor,
                            topLeft = Offset(
                                (zeroX - markWidth / 2f).coerceIn(0f, size.width - markWidth),
                                barTop - 1.dp.toPx()
                            ),
                            size = Size(markWidth, barHeight + 2.dp.toPx())
                        )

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
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .size(22.dp)
                            .focusProperties { canFocus = false }
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = { applyGain(gainDb + 0.5f) }
                            )
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "-12 dB",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "0 dB",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "+12 dB",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                presets.forEach { preset ->
                    val isSelected = abs(gainDb - preset) < 0.01f
                    val label = if (preset > 0f) "+${preset.toInt()} dB" else "${preset.toInt()} dB"
                    TvFocusableSurface(
                        onClick = { applyGain(preset) },
                        selected = isSelected,
                        shape = RoundedCornerShape(4.dp),
                        unfocusedColor = MaterialTheme.colorScheme.surfaceVariant,
                        selectedColor = MaterialTheme.colorScheme.surfaceVariant,
                        focusedColor = MaterialTheme.colorScheme.surfaceVariant,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                        modifier = Modifier.weight(1f)
                    ) { _ ->
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            Text(
                text = stringResource(R.string.station_gain_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.fillMaxWidth()
            )
        }

        Spacer(modifier = Modifier.height(14.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TvActionButton(
                label = stringResource(R.string.action_reset),
                enabled = abs(gainDb) >= 0.01f,
                onClick = { applyGain(0f) }
            )
            TvActionButton(
                label = stringResource(R.string.action_ok),
                primary = true,
                onClick = onDismiss
            )
        }
    }
}

/**
 * TV-native FCast discovery, manual host connection, and connected remote volume dialog.
 */
@Composable
fun TvFCastDeviceDialog(
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val fcastManager = remember(context) { FCastManager.getInstance(context.applicationContext) }
    val discoveredDevices by fcastManager.discoveredDevices.collectAsStateWithLifecycle()
    val isScanning by fcastManager.isScanning.collectAsStateWithLifecycle()
    val connectionState by fcastManager.connectionState.collectAsStateWithLifecycle()
    val connectedDevice by fcastManager.connectedDevice.collectAsStateWithLifecycle()
    val remoteVolume by fcastManager.volume.collectAsStateWithLifecycle()

    var manualInput by rememberSaveable { mutableStateOf(fcastManager.getLastManualHost()) }
    var invalidManualAddress by rememberSaveable { mutableStateOf(false) }

    DisposableEffect(connectedDevice) {
        if (connectedDevice == null) {
            fcastManager.startDiscovery()
        }
        onDispose {
            fcastManager.stopDiscovery()
        }
    }

    val activeDevice = connectedDevice
    if (activeDevice != null) {
        TvFCastConnectedDialog(
            device = activeDevice,
            volume = remoteVolume,
            onVolumeChange = { fcastManager.setVolume(it) },
            onDisconnect = {
                fcastManager.disconnect(stopPlayback = true)
                onDismiss()
            },
            onDismiss = onDismiss
        )
    } else {
        val canManualConnect = manualInput.isNotBlank() && connectionState !is FCastConnectionState.Connecting
        val triggerManualConnect = {
            if (canManualConnect) {
                val ok = fcastManager.connectManual(manualInput)
                invalidManualAddress = !ok
            }
        }
        val refreshFocusRequester = remember { FocusRequester() }
        LaunchedEffect(Unit) {
            runCatching { refreshFocusRequester.requestFocus() }
        }

        TvDialogFrame(
            title = stringResource(R.string.fcast_dialog_title),
            onDismiss = onDismiss
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item(key = "fcast_toolbar") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            when (val state = connectionState) {
                                is FCastConnectionState.Connecting -> {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = stringResource(R.string.fcast_connecting_to, state.device.name),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                else -> {
                                    if (isScanning) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(18.dp),
                                            strokeWidth = 2.dp,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = stringResource(R.string.fcast_searching),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    } else if (discoveredDevices.isEmpty()) {
                                        Text(
                                            text = stringResource(R.string.fcast_no_devices_found),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.width(12.dp))

                        TvActionButton(
                            label = stringResource(R.string.refresh),
                            icon = Icons.Default.Refresh,
                            onClick = {
                                fcastManager.clearError()
                                fcastManager.stopDiscovery()
                                fcastManager.startDiscovery()
                            },
                            modifier = Modifier.focusRequester(refreshFocusRequester)
                        )
                    }
                }

                val errorState = connectionState as? FCastConnectionState.Error
                if (errorState != null) {
                    item(key = "fcast_error") {
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = stringResource(R.string.fcast_connection_failed, errorState.message),
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                }

                if (discoveredDevices.isNotEmpty()) {
                    items(discoveredDevices, key = { it.id }) { device ->
                        TvFocusableSurface(
                            onClick = { fcastManager.connect(device) },
                            enabled = connectionState !is FCastConnectionState.Connecting,
                            shape = RoundedCornerShape(4.dp),
                            unfocusedColor = MaterialTheme.colorScheme.surfaceContainer,
                            focusedColor = MaterialTheme.colorScheme.surfaceContainer,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) { _ ->
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    text = device.name,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = device.endpoint,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                item(key = "fcast_manual_section") {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 4.dp),
                            color = MaterialTheme.colorScheme.outline
                        )
                        Text(
                            text = stringResource(R.string.fcast_manual_connect_label),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        TvDirectInputBar(
                            value = manualInput,
                            onValueChange = {
                                manualInput = it
                                invalidManualAddress = false
                            },
                            placeholder = stringResource(R.string.fcast_manual_connect_hint),
                            imeAction = ImeAction.Done,
                            onSubmit = triggerManualConnect
                        )
                        if (invalidManualAddress) {
                            Text(
                                text = stringResource(R.string.fcast_manual_invalid),
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outline)
            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TvActionButton(
                    label = stringResource(R.string.action_cancel),
                    onClick = onDismiss
                )
                TvActionButton(
                    label = stringResource(R.string.fcast_connect),
                    primary = true,
                    enabled = canManualConnect,
                    onClick = triggerManualConnect
                )
            }
        }
    }
}

@Composable
private fun TvFCastConnectedDialog(
    device: FCastDevice,
    volume: Float,
    onVolumeChange: (Float) -> Unit,
    onDisconnect: () -> Unit,
    onDismiss: () -> Unit
) {
    val initialVolume = if (volume.isFinite()) volume.coerceIn(0f, 1f) else 1f
    var currentVolume by remember(device.id) { mutableFloatStateOf(initialVolume) }
    var pendingEchoUntilMs by remember(device.id) { mutableLongStateOf(0L) }
    val volumeFocusRequester = remember { FocusRequester() }

    LaunchedEffect(volume) {
        if (!volume.isFinite()) return@LaunchedEffect
        val remaining = pendingEchoUntilMs - SystemClock.elapsedRealtime()
        if (remaining > 0L) {
            delay(remaining.milliseconds)
        }
        if (volume.isFinite()) {
            currentVolume = volume.coerceIn(0f, 1f)
        }
    }

    LaunchedEffect(Unit) {
        runCatching { volumeFocusRequester.requestFocus() }
    }

    fun stepVolume(delta: Float) {
        val next = ((currentVolume + delta) * 20f).roundToInt() / 20f
        val clamped = next.coerceIn(0f, 1f)
        currentVolume = clamped
        pendingEchoUntilMs = SystemClock.elapsedRealtime() + TV_FCAST_VOLUME_ECHO_SETTLE_MS
        onVolumeChange(clamped)
    }

    val safeVolume = if (currentVolume.isFinite()) currentVolume.coerceIn(0f, 1f) else 1f
    val percentText = "${(safeVolume * 100f).roundToInt()}%"
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val activeBarColor = MaterialTheme.colorScheme.primary

    TvDialogFrame(
        title = stringResource(R.string.cast_backend_fcast),
        subtitle = "${device.name} • ${stringResource(R.string.fcast_connected_to, device.endpoint)}",
        onDismiss = onDismiss
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                    contentDescription = stringResource(R.string.fcast_volume),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp)
                )
                Text(
                    text = percentText,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            TvFocusableSurface(
                onClick = {},
                shape = RoundedCornerShape(4.dp),
                unfocusedColor = MaterialTheme.colorScheme.surfaceContainer,
                focusedColor = MaterialTheme.colorScheme.surfaceContainer,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(volumeFocusRequester)
                    .onPreviewKeyEvent { keyEvent ->
                        if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (keyEvent.key) {
                            Key.DirectionLeft, Key.Minus -> {
                                stepVolume(-TV_FCAST_VOLUME_STEP)
                                true
                            }
                            Key.DirectionRight, Key.Equals, Key.Plus -> {
                                stepVolume(TV_FCAST_VOLUME_STEP)
                                true
                            }
                            else -> false
                        }
                    }
            ) { isFocused ->
                val thumbColor = if (isFocused) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.primary
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.VolumeDown,
                        contentDescription = stringResource(R.string.image_button_less),
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .size(22.dp)
                            .focusProperties { canFocus = false }
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = { stepVolume(-TV_FCAST_VOLUME_STEP) }
                            )
                    )

                    Canvas(
                        modifier = Modifier
                            .weight(1f)
                            .height(16.dp)
                    ) {
                        val barHeight = 6.dp.toPx()
                        val barTop = (size.height - barHeight) / 2f
                        val corner = CornerRadius(2.dp.toPx(), 2.dp.toPx())

                        drawRoundRect(
                            color = trackColor,
                            topLeft = Offset(0f, barTop),
                            size = Size(size.width, barHeight),
                            cornerRadius = corner
                        )

                        val fillWidth = (safeVolume * size.width).coerceIn(0f, size.width)
                        if (fillWidth > 0f) {
                            drawRoundRect(
                                color = activeBarColor,
                                topLeft = Offset(0f, barTop),
                                size = Size(fillWidth, barHeight),
                                cornerRadius = corner
                            )
                        }

                        val thumbWidth = 4.dp.toPx()
                        val thumbX = (safeVolume * size.width - thumbWidth / 2f).coerceIn(0f, size.width - thumbWidth)
                        drawRoundRect(
                            color = thumbColor,
                            topLeft = Offset(thumbX, 0f),
                            size = Size(thumbWidth, size.height),
                            cornerRadius = corner
                        )
                    }

                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                        contentDescription = stringResource(R.string.image_button_more),
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .size(22.dp)
                            .focusProperties { canFocus = false }
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = { stepVolume(TV_FCAST_VOLUME_STEP) }
                            )
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TvActionButton(
                label = stringResource(R.string.fcast_disconnect),
                danger = true,
                onClick = onDisconnect
            )
            TvActionButton(
                label = stringResource(R.string.action_ok),
                primary = true,
                onClick = onDismiss
            )
        }
    }
}

/**
 * TV-native recording playback dialog powered by Media3 ExoPlayer with D-Pad seek & speed controls.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
fun TvRecordingPlayerDialog(
    record: RecordEntity,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var isPlaying by remember { mutableStateOf(false) }
    var currentPositionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(record.durationMs.coerceAtLeast(0L)) }
    var playbackSpeed by remember(record.fileUri) { mutableFloatStateOf(1.0f) }
    var playerErrorRes by remember { mutableStateOf<Int?>(null) }
    val playPauseFocusRequester = remember { FocusRequester() }

    val exoPlayer: ExoPlayer? = remember(record.fileUri) {
        try {
            val extractorsFactory = DefaultExtractorsFactory().apply {
                setMp3ExtractorFlags(
                    Mp3Extractor.FLAG_ENABLE_CONSTANT_BITRATE_SEEKING or
                        Mp3Extractor.FLAG_DISABLE_ID3_METADATA
                )
                setAdtsExtractorFlags(
                    AdtsExtractor.FLAG_ENABLE_CONSTANT_BITRATE_SEEKING
                )
                setConstantBitrateSeekingAlwaysEnabled(false)
            }
            val mediaSourceFactory = ProgressiveMediaSource.Factory(
                DefaultDataSource.Factory(context),
                extractorsFactory
            )

            val renderersFactory = object : DefaultRenderersFactory(context) {
                override fun buildAudioSink(
                    ctx: android.content.Context,
                    enableFloatOutput: Boolean,
                    enableAudioTrackPlaybackParams: Boolean
                ): AudioSink {
                    return DefaultAudioSink.Builder(ctx)
                        .setEnableFloatOutput(false)
                        .build()
                }
            }.apply {
                setEnableDecoderFallback(true)
            }

            ExoPlayer.Builder(context, renderersFactory)
                .setLooper(Looper.getMainLooper())
                .setMediaSourceFactory(mediaSourceFactory)
                .build().apply {
                    try {
                        trackSelectionParameters = trackSelectionParameters
                            .buildUpon()
                            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true)
                            .build()
                        Log.d(TV_DIALOGS_TAG, "Video tracks disabled for TV recording playback: ${record.fileUri}")
                    } catch (t: Throwable) {
                        Log.w(TV_DIALOGS_TAG, "Failed to disable video tracks on TV recording ExoPlayer", t)
                    }
                    setMediaItem(MediaItem.fromUri(record.fileUri.toUri()))
                    setPlaybackSpeed(1.0f)
                    prepare()
                    playWhenReady = true
                }
        } catch (t: Throwable) {
            Log.e(TV_DIALOGS_TAG, "Failed to initialize ExoPlayer for ${record.fileUri}", t)
            null
        }
    }

    LaunchedEffect(exoPlayer) {
        if (exoPlayer == null) {
            playerErrorRes = R.string.error_cannot_open_file
        }
    }

    LaunchedEffect(Unit) {
        runCatching { playPauseFocusRequester.requestFocus() }
    }

    fun applyPlaybackSpeed(newSpeed: Float) {
        playbackSpeed = newSpeed
        try {
            exoPlayer?.setPlaybackSpeed(newSpeed)
        } catch (t: Throwable) {
            Log.e(TV_DIALOGS_TAG, "Failed to set playback speed $newSpeed", t)
        }
    }

    fun syncDurationFromPlayer() {
        val player = exoPlayer ?: return
        try {
            val exDuration = player.duration
            if (exDuration == C.TIME_UNSET || exDuration <= 0L) return

            val isOggFormat = record.format.equals("ogg", ignoreCase = true) ||
                record.format.equals("oga", ignoreCase = true)
            val isSuspiciousLegacyOggDuration = isOggFormat &&
                record.durationMs > 0L &&
                exDuration > maxOf(record.durationMs * 3L, record.durationMs + 60_000L)

            if (!isSuspiciousLegacyOggDuration) {
                durationMs = exDuration
            } else if (durationMs <= 0L) {
                durationMs = record.durationMs
            }
        } catch (t: Throwable) {
            Log.w(TV_DIALOGS_TAG, "Failed to sync duration from ExoPlayer", t)
        }
    }

    fun seekToClamped(targetMs: Long, maxDuration: Long) {
        try {
            val clamped = targetMs.coerceIn(0L, maxDuration)
            currentPositionMs = clamped
            exoPlayer?.seekTo(clamped)
        } catch (t: Throwable) {
            Log.w(TV_DIALOGS_TAG, "Failed to seek recording to ${targetMs}ms", t)
        }
    }

    DisposableEffect(exoPlayer) {
        val player = exoPlayer
        if (player == null) {
            onDispose { }
        } else {
            val listener = object : Player.Listener {
                override fun onIsPlayingChanged(playing: Boolean) {
                    isPlaying = playing
                }

                override fun onTimelineChanged(timeline: Timeline, reason: Int) {
                    syncDurationFromPlayer()
                }

                override fun onPositionDiscontinuity(
                    oldPosition: Player.PositionInfo,
                    newPosition: Player.PositionInfo,
                    reason: Int
                ) {
                    val pos = newPosition.positionMs.coerceAtLeast(0L)
                    currentPositionMs = pos
                    if (pos > durationMs) {
                        durationMs = pos
                    }
                }

                override fun onPlaybackStateChanged(state: Int) {
                    try {
                        if (state == Player.STATE_READY) {
                            syncDurationFromPlayer()
                        } else if (state == Player.STATE_ENDED) {
                            isPlaying = false
                            player.playWhenReady = false
                            player.seekTo(0L)
                            currentPositionMs = 0L
                        }
                    } catch (t: Throwable) {
                        Log.w(TV_DIALOGS_TAG, "onPlaybackStateChanged handling failed (state=$state)", t)
                    }
                }

                override fun onTracksChanged(tracks: Tracks) {
                    try {
                        val videoGroups = tracks.groups.count { it.type == C.TRACK_TYPE_VIDEO }
                        if (videoGroups > 0) {
                            val hasSelectedAudio = tracks.groups.any { it.type == C.TRACK_TYPE_AUDIO && it.isSelected }
                            val hasSelectedVideo = tracks.groups.any { it.type == C.TRACK_TYPE_VIDEO && it.isSelected }
                            if (hasSelectedVideo || !hasSelectedAudio) {
                                Log.w(
                                    TV_DIALOGS_TAG,
                                    "TV recording video track selection anomaly (videoGroups=$videoGroups, videoSelected=$hasSelectedVideo, audioSelected=$hasSelectedAudio, uri=${record.fileUri})"
                                )
                            } else {
                                Log.i(
                                    TV_DIALOGS_TAG,
                                    "Ignored $videoGroups video track group(s) in TV recording; playing audio-only (${record.fileUri})"
                                )
                            }
                        }
                    } catch (t: Throwable) {
                        Log.w(TV_DIALOGS_TAG, "onTracksChanged diagnostics failed for ${record.fileUri}", t)
                    }
                }

                override fun onPlayerError(error: PlaybackException) {
                    Log.e(TV_DIALOGS_TAG, "ExoPlayer playback error for ${record.fileUri}", error)
                    playerErrorRes = R.string.error_cannot_open_file
                    isPlaying = false
                }
            }
            try {
                player.addListener(listener)
            } catch (t: Throwable) {
                Log.e(TV_DIALOGS_TAG, "Failed to attach Player.Listener", t)
            }
            onDispose {
                try {
                    player.removeListener(listener)
                    player.playWhenReady = false
                    player.stop()
                    player.clearMediaItems()
                    player.release()
                } catch (t: Throwable) {
                    Log.w(TV_DIALOGS_TAG, "Failed to release ExoPlayer on dispose", t)
                }
            }
        }
    }

    LaunchedEffect(isPlaying, exoPlayer) {
        val player = exoPlayer ?: return@LaunchedEffect
        while (isPlaying) {
            syncDurationFromPlayer()
            try {
                val pos = player.currentPosition.coerceAtLeast(0L)
                currentPositionMs = pos
                if (pos > durationMs) {
                    durationMs = pos
                }
            } catch (t: Throwable) {
                Log.w(TV_DIALOGS_TAG, "Failed to poll ExoPlayer position", t)
            }
            delay(100.milliseconds)
        }
    }

    val handleDismiss = {
        try {
            exoPlayer?.stop()
        } catch (t: Throwable) {
            Log.w(TV_DIALOGS_TAG, "Failed to stop ExoPlayer on dismiss", t)
        }
        onDismiss()
    }

    val maxDuration = maxOf(durationMs, currentPositionMs, 1L)
    val displayPosition = currentPositionMs.coerceIn(0L, maxDuration)
    val progressFraction = (displayPosition.toFloat() / maxDuration.toFloat()).coerceIn(0f, 1f)
    val speedLabel = formatPlaybackSpeed(playbackSpeed)
    val isCustomSpeed = abs(playbackSpeed - 1.0f) > 0.01f
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val activeBarColor = MaterialTheme.colorScheme.primary

    TvDialogFrame(
        title = record.Name,
        subtitle = "${record.format.uppercase(Locale.ROOT)} • ${formatTvRecordingDuration(maxDuration)}",
        onDismiss = handleDismiss
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            StationIcon(
                stationName = record.Name,
                stationUuid = record.StationUuid,
                iconUrl = record.Favicon.ifEmpty { null },
                modifier = Modifier.size(84.dp),
                cornerRadius = 4.dp
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                playerErrorRes?.let { errorRes ->
                    Text(
                        text = stringResource(errorRes),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                TvFocusableSurface(
                    onClick = {},
                    shape = RoundedCornerShape(4.dp),
                    unfocusedColor = MaterialTheme.colorScheme.surfaceContainer,
                    focusedColor = MaterialTheme.colorScheme.surfaceContainer,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .onPreviewKeyEvent { keyEvent ->
                            if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (keyEvent.key) {
                                Key.DirectionLeft -> {
                                    seekToClamped(displayPosition - TV_RECORDING_SEEK_JUMP_MS, maxDuration)
                                    true
                                }
                                Key.DirectionRight -> {
                                    seekToClamped(displayPosition + TV_RECORDING_SEEK_JUMP_MS, maxDuration)
                                    true
                                }
                                else -> false
                            }
                        }
                ) { isFocused ->
                    val thumbColor = if (isFocused) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.primary
                    }

                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(16.dp)
                    ) {
                        val barHeight = 6.dp.toPx()
                        val barTop = (size.height - barHeight) / 2f
                        val corner = CornerRadius(2.dp.toPx(), 2.dp.toPx())

                        drawRoundRect(
                            color = trackColor,
                            topLeft = Offset(0f, barTop),
                            size = Size(size.width, barHeight),
                            cornerRadius = corner
                        )

                        val fillWidth = (progressFraction * size.width).coerceIn(0f, size.width)
                        if (fillWidth > 0f) {
                            drawRoundRect(
                                color = activeBarColor,
                                topLeft = Offset(0f, barTop),
                                size = Size(fillWidth, barHeight),
                                cornerRadius = corner
                            )
                        }

                        val thumbWidth = 4.dp.toPx()
                        val thumbX = (progressFraction * size.width - thumbWidth / 2f)
                            .coerceIn(0f, size.width - thumbWidth)
                        drawRoundRect(
                            color = thumbColor,
                            topLeft = Offset(thumbX, 0f),
                            size = Size(thumbWidth, size.height),
                            cornerRadius = corner
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = formatTvRecordingDuration(displayPosition),
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Bold,
                        color = if (isPlaying) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        }
                    )
                    Text(
                        text = formatTvRecordingDuration(maxDuration),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TvIconButton(
                icon = Icons.Default.FastRewind,
                contentDescription = stringResource(R.string.action_rewind_15s),
                onClick = { seekToClamped(displayPosition - TV_RECORDING_SEEK_JUMP_MS, maxDuration) },
                size = 50.dp,
                iconSize = 26.dp
            )

            TvIconButton(
                icon = if (isPlaying) Icons.Default.PauseCircle else Icons.Default.PlayCircle,
                contentDescription = stringResource(
                    if (isPlaying) R.string.action_pause_recording else R.string.action_play_recording
                ),
                onClick = {
                    val player = exoPlayer ?: return@TvIconButton
                    try {
                        if (player.playbackState == Player.STATE_ENDED ||
                            (durationMs > 0L && currentPositionMs >= durationMs)
                        ) {
                            seekToClamped(0L, maxDuration)
                            player.play()
                        } else if (isPlaying) {
                            player.pause()
                        } else {
                            player.play()
                        }
                    } catch (t: Throwable) {
                        Log.e(TV_DIALOGS_TAG, "Play/Pause toggle failed", t)
                    }
                },
                highlighted = true,
                size = 60.dp,
                iconSize = 40.dp,
                modifier = Modifier.focusRequester(playPauseFocusRequester)
            )

            TvIconButton(
                icon = Icons.Default.FastForward,
                contentDescription = stringResource(R.string.action_forward_15s),
                onClick = { seekToClamped(displayPosition + TV_RECORDING_SEEK_JUMP_MS, maxDuration) },
                size = 50.dp,
                iconSize = 26.dp
            )

            val speedContentDesc = stringResource(R.string.accessibility_playback_speed, speedLabel)
            TvFocusableSurface(
                onClick = { applyPlaybackSpeed(nextPlaybackSpeed(playbackSpeed)) },
                onLongClick = {
                    if (isCustomSpeed) {
                        applyPlaybackSpeed(1.0f)
                    }
                },
                selected = isCustomSpeed,
                shape = RoundedCornerShape(4.dp),
                unfocusedColor = MaterialTheme.colorScheme.surfaceVariant,
                selectedColor = MaterialTheme.colorScheme.surfaceVariant,
                focusedColor = MaterialTheme.colorScheme.surfaceVariant,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                modifier = Modifier
                    .defaultMinSize(minWidth = 64.dp, minHeight = 50.dp)
                    .semantics { contentDescription = speedContentDesc }
            ) { _ ->
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = speedLabel,
                        style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.Bold,
                        color = if (isCustomSpeed) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        maxLines = 1
                    )
                }
            }
        }
    }
}

private fun formatTvRecordingDuration(ms: Long): String {
    val safeMs = ms.coerceAtLeast(0L)
    val seconds = (safeMs / 1000L) % 60L
    val minutes = (safeMs / (1000L * 60L)) % 60L
    val hours = safeMs / (1000L * 60L * 60L)
    return if (hours > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }
}
