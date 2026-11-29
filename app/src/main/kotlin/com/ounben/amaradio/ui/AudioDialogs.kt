package com.ounben.amaradio.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ounben.amaradio.AMARadioApp
import com.ounben.amaradio.R
import com.ounben.amaradio.audio.InAppEqualizerManager
import com.ounben.amaradio.audio.StationAudioManager
import com.ounben.amaradio.players.exoplayer.VolumeNormalizationAudioProcessor
import com.ounben.amaradio.service.PlayerServiceUtil
import com.ounben.amaradio.station.DataRadioStation
import kotlin.math.abs
import kotlin.math.roundToInt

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

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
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
                                .heightIn(min = 40.dp),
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
                    modifier = Modifier.heightIn(min = 48.dp),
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
                    modifier = Modifier.fillMaxWidth(),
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
                        onCheckedChange = { checked ->
                            eqManager.setEnabled(checked, PlayerServiceUtil.getAudioSessionId(), stationUuid)
                        },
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
                    // Presets Row
                    if (uiState.presetNames.isNotEmpty()) {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            item {
                                val isCustom = uiState.presetIndex < 0
                                FilterChip(
                                    selected = isCustom,
                                    enabled = uiState.enabled,
                                    onClick = {},
                                    label = {
                                        Text(
                                            text = stringResource(R.string.eq_preset_custom),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                    },
                                    border = BorderStroke(
                                        width = if (isCustom) 1.5.dp else 1.dp,
                                        color = if (isCustom && uiState.enabled) AmaradioAmber else MaterialTheme.colorScheme.outline
                                    ),
                                    colors = FilterChipDefaults.filterChipColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                        labelColor = MaterialTheme.colorScheme.onSurface,
                                        selectedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                                        selectedLabelColor = AmaradioAmber
                                    )
                                )
                            }
                            itemsIndexed(uiState.presetNames) { index, name ->
                                val isSelected = uiState.presetIndex == index
                                FilterChip(
                                    selected = isSelected,
                                    enabled = uiState.enabled,
                                    onClick = {
                                        eqManager.selectPreset(index, PlayerServiceUtil.getAudioSessionId(), stationUuid)
                                    },
                                    label = {
                                        Text(
                                            text = name,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                    },
                                    border = BorderStroke(
                                        width = if (isSelected) 1.5.dp else 1.dp,
                                        color = if (isSelected && uiState.enabled) AmaradioAmber else MaterialTheme.colorScheme.outline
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
                TextButton(
                    onClick = {
                        eqManager.reset(PlayerServiceUtil.getAudioSessionId(), stationUuid)
                    },
                    enabled = uiState.enabled && uiState.bands.any { it.levelMb != 0.toShort() },
                    modifier = Modifier.heightIn(min = 48.dp),
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant)
                ) {
                    Text(
                        text = stringResource(R.string.action_reset),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TextButton(
                    onClick = onDismiss,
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
