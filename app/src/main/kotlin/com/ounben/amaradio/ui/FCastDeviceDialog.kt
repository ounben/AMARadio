package com.ounben.amaradio.ui

import android.os.SystemClock
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ounben.amaradio.R
import com.ounben.amaradio.cast.fcast.FCastConnectionState
import com.ounben.amaradio.cast.fcast.FCastDevice
import com.ounben.amaradio.cast.fcast.FCastManager
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds

private const val VOLUME_THROTTLE_MS = 70L
private const val VOLUME_ECHO_SETTLE_MS = 250L

@Composable
fun FCastDeviceDialog(
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val fcastManager = remember(context) { FCastManager.getInstance(context.applicationContext) }
    val discoveredDevices by fcastManager.discoveredDevices.collectAsState()
    val isScanning by fcastManager.isScanning.collectAsState()
    val connectionState by fcastManager.connectionState.collectAsState()
    val connectedDevice by fcastManager.connectedDevice.collectAsState()
    val remoteVolume by fcastManager.volume.collectAsState()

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
        FCastConnectedDialog(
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

        AlertDialog(
            onDismissRequest = onDismiss,
            containerColor = MaterialTheme.colorScheme.surface,
            tonalElevation = 0.dp,
            title = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = stringResource(R.string.fcast_dialog_title),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = {
                            fcastManager.clearError()
                            fcastManager.stopDiscovery()
                            fcastManager.startDiscovery()
                        },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = stringResource(R.string.refresh),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            },
            text = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    when (val state = connectionState) {
                        is FCastConnectionState.Connecting -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 12.dp)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = AmaradioAmber
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = stringResource(R.string.fcast_connecting_to, state.device.name),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                        is FCastConnectionState.Error -> {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.errorContainer,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 12.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.fcast_connection_failed, state.message),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }
                        else -> Unit
                    }

                    if (discoveredDevices.isEmpty()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(vertical = 8.dp)
                        ) {
                            if (isScanning) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = AmaradioAmber
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                            }
                            Text(
                                text = if (isScanning) {
                                    stringResource(R.string.fcast_searching)
                                } else {
                                    stringResource(R.string.fcast_no_devices_found)
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 220.dp)
                        ) {
                            items(discoveredDevices, key = { it.id }) { device ->
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .clickable(enabled = connectionState !is FCastConnectionState.Connecting) {
                                            fcastManager.connect(device)
                                        }
                                        .padding(vertical = 10.dp),
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Text(
                                        text = device.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = device.endpoint,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 12.dp),
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
                    )

                    Text(
                        text = stringResource(R.string.fcast_manual_connect_label),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 6.dp)
                    )

                    OutlinedTextField(
                        value = manualInput,
                        onValueChange = {
                            manualInput = it
                            invalidManualAddress = false
                        },
                        singleLine = true,
                        isError = invalidManualAddress,
                        placeholder = {
                            Text(text = stringResource(R.string.fcast_manual_connect_hint))
                        },
                        supportingText = if (invalidManualAddress) {
                            { Text(text = stringResource(R.string.fcast_manual_invalid)) }
                        } else {
                            null
                        },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { triggerManualConnect() }),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = AmaradioAmber,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                            focusedTextColor = MaterialTheme.colorScheme.onSurface,
                            unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                            cursorColor = AmaradioAmber
                        ),
                        modifier = Modifier.fillMaxWidth().disableAutofillContextMenu()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = triggerManualConnect,
                    enabled = canManualConnect,
                    modifier = Modifier.heightIn(min = 48.dp),
                    colors = ButtonDefaults.textButtonColors(contentColor = AmaradioAmber)
                ) {
                    Text(
                        text = stringResource(R.string.fcast_connect),
                        fontWeight = FontWeight.Bold,
                        color = if (canManualConnect) {
                            AmaradioAmber
                        } else {
                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                        }
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.heightIn(min = 48.dp),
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
private fun FCastConnectedDialog(
    device: FCastDevice,
    volume: Float,
    onVolumeChange: (Float) -> Unit,
    onDisconnect: () -> Unit,
    onDismiss: () -> Unit
) {
    val initialVolume = if (volume.isFinite()) volume.coerceIn(0f, 1f) else 1f
    var sliderValue by remember(device.id) { mutableFloatStateOf(initialVolume) }
    var isDragging by remember(device.id) { mutableStateOf(false) }
    var lastSentTimeMs by remember(device.id) { mutableLongStateOf(0L) }
    var lastSentVolume by remember(device.id) { mutableFloatStateOf(initialVolume) }
    var pendingEchoUntilMs by remember(device.id) { mutableLongStateOf(0L) }

    LaunchedEffect(volume, isDragging) {
        if (isDragging || !volume.isFinite()) return@LaunchedEffect
        val remaining = pendingEchoUntilMs - SystemClock.elapsedRealtime()
        if (remaining > 0L) {
            delay(remaining.milliseconds)
        }
        if (!isDragging && volume.isFinite()) {
            sliderValue = volume.coerceIn(0f, 1f)
        }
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
                    text = stringResource(R.string.cast_backend_fcast),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = device.name,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = stringResource(R.string.fcast_connected_to, device.endpoint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val volumeLabel = stringResource(R.string.fcast_volume)
                val safeDisplayVolume = if (sliderValue.isFinite()) sliderValue.coerceIn(0f, 1f) else 1f
                val percentText = "${(safeDisplayVolume * 100f).roundToInt()}%"

                Row(
                    modifier = Modifier.clearAndSetSemantics {
                        contentDescription = "$volumeLabel: $percentText"
                    },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = percentText,
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                AmaradioSlider(
                    value = safeDisplayVolume,
                    onValueChange = { newValue ->
                        if (!newValue.isFinite()) return@AmaradioSlider
                        val clamped = newValue.coerceIn(0f, 1f)
                        sliderValue = clamped
                        val now = SystemClock.elapsedRealtime()
                        pendingEchoUntilMs = now + VOLUME_ECHO_SETTLE_MS
                        if (lastSentTimeMs == 0L ||
                            (now - lastSentTimeMs >= VOLUME_THROTTLE_MS && abs(clamped - lastSentVolume) >= 0.005f)
                        ) {
                            lastSentTimeMs = now
                            lastSentVolume = clamped
                            onVolumeChange(clamped)
                        }
                    },
                    onValueChangeFinished = {
                        if (!sliderValue.isFinite()) return@AmaradioSlider
                        val finalValue = sliderValue.coerceIn(0f, 1f)
                        val now = SystemClock.elapsedRealtime()
                        pendingEchoUntilMs = now + VOLUME_ECHO_SETTLE_MS
                        if (finalValue != lastSentVolume) {
                            lastSentTimeMs = now
                            lastSentVolume = finalValue
                            onVolumeChange(finalValue)
                        }
                    },
                    onDragStateChanged = { isDragging = it },
                    debugTag = "fcast_vol",
                    modifier = Modifier.semantics {
                        contentDescription = volumeLabel
                        stateDescription = percentText
                    }
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = onDisconnect,
                    modifier = Modifier.heightIn(min = 48.dp),
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant)
                ) {
                    Text(
                        text = stringResource(R.string.fcast_disconnect),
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
