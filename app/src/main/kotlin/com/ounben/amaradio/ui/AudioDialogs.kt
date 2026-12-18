package com.ounben.amaradio.ui

import android.util.Log
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ounben.amaradio.AMARadioApp
import com.ounben.amaradio.R
import com.ounben.amaradio.Utils
import com.ounben.amaradio.audio.DynamicRangeCompressionMode
import com.ounben.amaradio.audio.EqualizerPreset
import com.ounben.amaradio.audio.InAppEqualizerManager
import com.ounben.amaradio.audio.StationAudioManager
import com.ounben.amaradio.players.exoplayer.VolumeNormalizationAudioProcessor
import com.ounben.amaradio.service.PlayerServiceUtil
import com.ounben.amaradio.station.DataRadioStation
import kotlin.math.abs
import kotlin.math.roundToInt

private const val AUDIO_DIALOGS_TAG = "AudioDialogs"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StationGainDialog(
    station: DataRadioStation,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val stationAudioManager = remember(context) {
        (context.applicationContext as AMARadioApp).stationAudioManager
    }
    val stationGains by stationAudioManager.stationGains.collectAsStateWithLifecycle()
    val currentGainDb = stationGains[station.StationUuid] ?: stationAudioManager.getManualGainDb(station.StationUuid)

    var sliderValue by remember(station.StationUuid) { mutableFloatStateOf(currentGainDb) }
    val formattedGain = remember(sliderValue) { StationAudioManager.formatGainDb(sliderValue) }
    val presets = remember { listOf(-6f, -3f, 0f, 3f, 6f) }

    fun applyGain(newGainDb: Float) {
        val normalized = StationAudioManager.normalizeGainStep(newGainDb)
        sliderValue = normalized
        stationAudioManager.setManualGainDb(station.StationUuid, normalized)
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
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.action_station_gain),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = station.Name,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = formattedGain,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (abs(sliderValue) >= 0.01f) AmaradioAmber else MaterialTheme.colorScheme.onSurface
                )

                AmaradioSlider(
                    value = sliderValue,
                    onValueChange = { applyGain(it) },
                    valueRange = VolumeNormalizationAudioProcessor.MIN_MANUAL_GAIN_DB..VolumeNormalizationAudioProcessor.MAX_MANUAL_GAIN_DB,
                    steps = 47, // 0.5 dB steps from -12.0 to +12.0 dB
                    debugTag = "station_gain",
                    modifier = Modifier.semantics {
                        stateDescription = formattedGain
                    }
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "-12 dB",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "0 dB",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "+12 dB",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    presets.forEach { preset ->
                        val isSelected = abs(sliderValue - preset) < 0.01f
                        val label = if (preset > 0f) "+${preset.toInt()}" else "${preset.toInt()}"
                        FilterChip(
                            selected = isSelected,
                            onClick = { applyGain(preset) },
                            label = {
                                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1
                                    )
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 40.dp)
                                .amaradioFocusHover(shape = RoundedCornerShape(8.dp)),
                            border = BorderStroke(
                                width = if (isSelected) 1.5.dp else 1.dp,
                                color = if (isSelected) AmaradioAmber else MaterialTheme.colorScheme.outline
                            ),
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                labelColor = MaterialTheme.colorScheme.onSurface,
                                selectedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                                selectedLabelColor = AmaradioAmber
                            )
                        )
                    }
                }

                Text(
                    text = stringResource(R.string.station_gain_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = { applyGain(0f) },
                    enabled = abs(sliderValue) >= 0.01f,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .amaradioFocusHover(shape = RoundedCornerShape(8.dp)),
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant)
                ) {
                    Text(
                        text = stringResource(R.string.action_reset),
                        color = if (abs(sliderValue) >= 0.01f) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.outline
                        }
                    )
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .amaradioFocusHover(shape = RoundedCornerShape(8.dp)),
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InAppEqualizerDialog(
    station: DataRadioStation? = null,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val eqManager = remember(context) {
        (context.applicationContext as AMARadioApp).inAppEqualizerManager
    }
    val uiState by eqManager.uiState.collectAsStateWithLifecycle()
    val stationUuid = station?.StationUuid

    DisposableEffect(eqManager, stationUuid) {
        eqManager.onDialogOpened(PlayerServiceUtil.getAudioSessionId(), stationUuid)
        onDispose {
            eqManager.onDialogClosed()
        }
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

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
                .padding(horizontal = 20.dp)
                .padding(top = 20.dp, bottom = 16.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.settings_equalizer),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (station != null) {
                    Text(
                        text = station.Name,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            var activeDragCount by remember { mutableIntStateOf(0) }
            val scrollState = rememberScrollState()

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(scrollState, enabled = activeDragCount == 0),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Enable / Disable Switch (Global or Per-Station Override)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .amaradioFocusHover(shape = RoundedCornerShape(8.dp))
                        .toggleable(
                            value = uiState.enabled,
                            role = Role.Switch,
                            onValueChange = { checked ->
                                eqManager.setEnabled(checked, PlayerServiceUtil.getAudioSessionId(), stationUuid)
                            }
                        )
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = stringResource(
                            if (station != null) R.string.eq_station_override else R.string.eq_enable
                        ),
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f).padding(end = 12.dp)
                    )
                    Switch(
                        checked = uiState.enabled,
                        onCheckedChange = null,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.Black,
                            checkedTrackColor = AmaradioAmber
                        )
                    )
                }

                if (!uiState.isSupported) {
                    Text(
                        text = stringResource(R.string.eq_not_supported),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                } else {
                    // 2x3 International Equalizer Presets Grid
                    val presetRows = remember { EqualizerPreset.entries.chunked(3) }
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.eq_presets_label),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                            if (uiState.enabled && uiState.activePreset == null) {
                                Text(
                                    text = stringResource(R.string.eq_preset_custom),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = AmaradioAmber,
                                    maxLines = 1
                                )
                            }
                        }

                        presetRows.forEach { rowPresets ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                rowPresets.forEach { preset ->
                                    val isSelected = uiState.activePreset == preset
                                    val presetLabel = equalizerPresetLabel(preset)
                                    val presetContentDesc = stringResource(
                                        R.string.eq_preset_content_desc,
                                        presetLabel
                                    )
                                    FilterChip(
                                        selected = isSelected,
                                        onClick = {
                                            eqManager.selectPreset(
                                                preset = preset,
                                                audioSessionId = PlayerServiceUtil.getAudioSessionId(),
                                                stationUuid = stationUuid
                                            )
                                        },
                                        enabled = uiState.enabled,
                                        label = {
                                            Box(
                                                modifier = Modifier.fillMaxWidth(),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = presetLabel,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 40.dp)
                                            .amaradioFocusHover(shape = RoundedCornerShape(8.dp))
                                            .semantics {
                                                contentDescription = presetContentDesc
                                            },
                                        border = BorderStroke(
                                            width = if (isSelected && uiState.enabled) 1.5.dp else 1.dp,
                                            color = when {
                                                !uiState.enabled -> MaterialTheme.colorScheme.outline.copy(alpha = 0.38f)
                                                isSelected -> AmaradioAmber
                                                else -> MaterialTheme.colorScheme.outline
                                            }
                                        ),
                                        colors = FilterChipDefaults.filterChipColors(
                                            containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                            labelColor = MaterialTheme.colorScheme.onSurface,
                                            selectedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                                            selectedLabelColor = AmaradioAmber,
                                            disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                            disabledLabelColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                            disabledSelectedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                                        )
                                    )
                                }
                            }
                        }
                    }

                    // Band Sliders (5 bands typically: 60Hz, 230Hz, 910Hz, 3.6kHz, 14kHz)
                    uiState.bands.forEach { band ->
                        val freqLabel = remember(band.centerFreqHz) {
                            "${InAppEqualizerManager.formatFrequency(band.centerFreqHz)} Hz"
                        }
                        var dragLevelMb by remember(band.index) {
                            mutableFloatStateOf(band.levelMb.toFloat())
                        }
                        var isBandDragging by remember(band.index) {
                            mutableStateOf(false)
                        }
                        LaunchedEffect(band.levelMb, isBandDragging) {
                            if (!isBandDragging) {
                                dragLevelMb = band.levelMb.toFloat()
                            }
                        }
                        val bandSteps = remember(band.minMb, band.maxMb) {
                            (((band.maxMb - band.minMb) / 100) - 1).coerceAtLeast(0)
                        }
                        val dbVal = (dragLevelMb / 100f)
                        val dbText = remember(dragLevelMb) {
                            val rounded = dbVal.roundToInt()
                            if (rounded > 0) "+$rounded dB" else "$rounded dB"
                        }

                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = freqLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                                Text(
                                    text = dbText,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = if (uiState.enabled && dragLevelMb.roundToInt() != 0) {
                                        AmaradioAmber
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    maxLines = 1
                                )
                            }
                            AmaradioSlider(
                                value = dragLevelMb,
                                onValueChange = { rawMb ->
                                    dragLevelMb = rawMb
                                    val snapped = ((rawMb / 100f).roundToInt() * 100).toShort()
                                    if (snapped != band.levelMb) {
                                        eqManager.setBandLevel(
                                            bandIndex = band.index,
                                            levelMb = snapped,
                                            audioSessionId = PlayerServiceUtil.getAudioSessionId(),
                                            stationUuid = stationUuid
                                        )
                                    }
                                },
                                enabled = uiState.enabled,
                                valueRange = band.minMb.toFloat()..band.maxMb.toFloat(),
                                steps = bandSteps,
                                onDragStateChanged = { dragging ->
                                    if (dragging != isBandDragging) {
                                        isBandDragging = dragging
                                        activeDragCount = (activeDragCount + if (dragging) 1 else -1).coerceAtLeast(0)
                                    }
                                },
                                debugTag = "eq_$freqLabel",
                                modifier = Modifier.semantics {
                                    stateDescription = "$freqLabel $dbText"
                                }
                            )
                        }
                    }

                    val statusText = when {
                        station != null && !uiState.enabled -> stringResource(R.string.eq_using_global)
                        !uiState.isAttachedToSession && uiState.enabled -> stringResource(R.string.eq_active_on_playback)
                        else -> ""
                    }
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        minLines = 1,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val canReset = uiState.enabled && (
                    uiState.bands.any { it.levelMb != 0.toShort() } ||
                        uiState.activePreset != EqualizerPreset.FLAT
                    )
                TextButton(
                    onClick = {
                        eqManager.reset(PlayerServiceUtil.getAudioSessionId(), stationUuid)
                    },
                    enabled = canReset,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .amaradioFocusHover(shape = RoundedCornerShape(8.dp)),
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant)
                ) {
                    Text(
                        text = stringResource(R.string.action_reset),
                        color = if (canReset) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.outline
                        }
                    )
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .amaradioFocusHover(shape = RoundedCornerShape(8.dp)),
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
fun equalizerPresetLabel(preset: EqualizerPreset): String {
    return when (preset) {
        EqualizerPreset.FLAT -> stringResource(R.string.eq_preset_flat)
        EqualizerPreset.VOICE -> stringResource(R.string.eq_preset_voice)
        EqualizerPreset.BASS_BOOST -> stringResource(R.string.eq_preset_bass_boost)
        EqualizerPreset.CLARITY -> stringResource(R.string.eq_preset_clarity)
        EqualizerPreset.MUSIC -> stringResource(R.string.eq_preset_music)
        EqualizerPreset.NIGHT -> stringResource(R.string.eq_preset_night)
    }
}

@Composable
fun drcModeLabel(mode: DynamicRangeCompressionMode): String {
    return when (mode) {
        DynamicRangeCompressionMode.OFF -> stringResource(R.string.drc_mode_off)
        DynamicRangeCompressionMode.GENTLE -> stringResource(R.string.drc_mode_gentle)
        DynamicRangeCompressionMode.NIGHT -> stringResource(R.string.drc_mode_night)
    }
}

@Composable
fun drcModeDescription(mode: DynamicRangeCompressionMode): String {
    return when (mode) {
        DynamicRangeCompressionMode.OFF -> stringResource(R.string.drc_mode_off_desc)
        DynamicRangeCompressionMode.GENTLE -> stringResource(R.string.drc_mode_gentle_desc)
        DynamicRangeCompressionMode.NIGHT -> stringResource(R.string.drc_mode_night_desc)
    }
}

@Composable
fun StationDrcDialog(
    station: DataRadioStation,
    onDismiss: () -> Unit
) {
    DynamicRangeCompressionDialog(
        station = station,
        onDismiss = onDismiss
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DynamicRangeCompressionDialog(
    station: DataRadioStation? = null,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as? AMARadioApp }
    val stationAudioManager = remember(app) {
        try {
            app?.stationAudioManager
        } catch (t: Throwable) {
            Log.e(AUDIO_DIALOGS_TAG, "StationAudioManager unavailable in DynamicRangeCompressionDialog", t)
            null
        }
    }
    val drcManager = remember(app) {
        try {
            app?.dynamicRangeCompressorManager
        } catch (t: Throwable) {
            Log.e(AUDIO_DIALOGS_TAG, "DynamicRangeCompressorManager unavailable in DynamicRangeCompressionDialog", t)
            null
        }
    }
    if (stationAudioManager == null || drcManager == null) {
        Log.w(AUDIO_DIALOGS_TAG, "Cannot display DynamicRangeCompressionDialog: audio managers unavailable")
        LaunchedEffect(Unit) { onDismiss() }
        return
    }

    val globalMode by stationAudioManager.globalDrcMode.collectAsStateWithLifecycle()
    val stationDrcModes by stationAudioManager.stationDrcModes.collectAsStateWithLifecycle()
    val drcUiState by drcManager.uiState.collectAsStateWithLifecycle()

    val stationUuid = station?.StationUuid
    val currentStationOverride = stationUuid?.let { stationDrcModes[it] }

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
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.settings_drc_title),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (station != null) {
                    Text(
                        text = station.Name,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = stringResource(R.string.settings_drc_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }

            if (!drcUiState.isApiSupported || !drcUiState.isHardwareSupported) {
                Text(
                    text = stringResource(R.string.drc_not_supported),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .selectableGroup(),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (stationUuid != null) {
                    val globalLabel = drcModeLabel(globalMode)
                    DrcRadioOptionRow(
                        title = stringResource(R.string.drc_station_use_global),
                        description = stringResource(R.string.drc_station_use_global_summary, globalLabel),
                        selected = currentStationOverride == null,
                        onClick = {
                            try {
                                val sessionId = PlayerServiceUtil.getAudioSessionId()
                                if (Utils.isDebug) {
                                    Log.d(
                                        AUDIO_DIALOGS_TAG,
                                        "DRC dialog: clearing station override for stationUuid=$stationUuid (sessionId=$sessionId)"
                                    )
                                }
                                drcManager.setStationOverride(
                                    stationUuid = stationUuid,
                                    mode = null,
                                    audioSessionId = sessionId
                                )
                            } catch (t: Throwable) {
                                Log.e(AUDIO_DIALOGS_TAG, "Failed to clear station DRC override for $stationUuid", t)
                            }
                        }
                    )
                }

                DynamicRangeCompressionMode.entries.forEach { mode ->
                    val isSelected = if (stationUuid != null) {
                        currentStationOverride == mode
                    } else {
                        globalMode == mode
                    }
                    DrcRadioOptionRow(
                        title = drcModeLabel(mode),
                        description = drcModeDescription(mode),
                        selected = isSelected,
                        onClick = {
                            try {
                                val sessionId = PlayerServiceUtil.getAudioSessionId()
                                if (stationUuid != null) {
                                    if (Utils.isDebug) {
                                        Log.d(
                                            AUDIO_DIALOGS_TAG,
                                            "DRC dialog: setting station override stationUuid=$stationUuid, mode=$mode (sessionId=$sessionId)"
                                        )
                                    }
                                    drcManager.setStationOverride(
                                        stationUuid = stationUuid,
                                        mode = mode,
                                        audioSessionId = sessionId
                                    )
                                } else {
                                    if (Utils.isDebug) {
                                        Log.d(
                                            AUDIO_DIALOGS_TAG,
                                            "DRC dialog: setting global mode=$mode (sessionId=$sessionId)"
                                        )
                                    }
                                    drcManager.setGlobalMode(
                                        mode = mode,
                                        audioSessionId = sessionId
                                    )
                                }
                            } catch (t: Throwable) {
                                Log.e(
                                    AUDIO_DIALOGS_TAG,
                                    "Failed to apply DRC mode=$mode (stationUuid=$stationUuid)",
                                    t
                                )
                            }
                        }
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .amaradioFocusHover(shape = RoundedCornerShape(8.dp)),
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
private fun DrcRadioOptionRow(
    title: String,
    description: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(8.dp))
            .amaradioFocusHover(shape = RoundedCornerShape(8.dp))
            .selectable(
                selected = selected,
                onClick = onClick,
                role = Role.RadioButton
            )
            .semantics(mergeDescendants = true) {
                contentDescription = "$title, $description"
            }
            .padding(horizontal = 4.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(
            selected = selected,
            onClick = null,
            colors = RadioButtonDefaults.colors(
                selectedColor = AmaradioAmber,
                unselectedColor = MaterialTheme.colorScheme.onSurfaceVariant
            )
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) AmaradioAmber else MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
