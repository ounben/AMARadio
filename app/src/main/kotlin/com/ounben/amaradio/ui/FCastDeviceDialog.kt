package com.ounben.amaradio.ui

import android.os.SystemClock
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.CastConnected
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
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

    var manualInput by remember { mutableStateOf(fcastManager.getLastManualHost()) }
    var invalidManualAddress by remember { mutableStateOf(false) }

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
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Cast,
                            contentDescription = null,
                            tint = AmaradioAmber,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = stringResource(R.string.fcast_dialog_title),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    IconButton(
                        onClick = {
                            fcastManager.clearError()
                            fcastManager.stopDiscovery()
                            fcastManager.startDiscovery()
                        },
                        modifier = Modifier.size(48.dp)
                    ) {
                        if (isScanning) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = AmaradioAmber
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = stringResource(R.string.refresh),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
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
                        Text(
                            text = if (isScanning) {
                                stringResource(R.string.fcast_searching)
                            } else {
                                stringResource(R.string.fcast_no_devices_found)
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 220.dp)
                        ) {
                            items(discoveredDevices, key = { it.id }) { device ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable(enabled = connectionState !is FCastConnectionState.Connecting) {
                                            fcastManager.connect(device)
                                        }
                                        .padding(vertical = 12.dp, horizontal = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Cast,
                                        contentDescription = null,
                                        tint = AmaradioAmber,
                                        modifier = Modifier.size(22.dp)
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = device.name,
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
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
                    }

                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 12.dp),
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)
                    )

                    Text(
                        text = stringResource(R.string.fcast_manual_connect_label),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 6.dp)
                    )

                    val triggerManualConnect = {
                        val ok = fcastManager.connectManual(manualInput)
                        invalidManualAddress = !ok
                    }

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
                            cursorColor = AmaradioAmber
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    OutlinedButton(
                        onClick = triggerManualConnect,
                        enabled = manualInput.isNotBlank() && connectionState !is FCastConnectionState.Connecting,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = AmaradioAmber)
                    ) {
                        Text(
                            text = stringResource(R.string.fcast_connect),
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(
                    onClick = onDismiss,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant)
                ) {
                    Text(text = stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

@Composable
private fun FCastConnectedDialog(
    device: FCastDevice,
    volume: Float,
    onVolumeChange: (Float) -> Unit,
    onDisconnect: () -> Unit,
    onDismiss: () -> Unit
) {
    var sliderValue by remember(device.id) { mutableFloatStateOf(volume) }
    var isDragging by remember(device.id) { mutableStateOf(false) }
    var lastSentTimeMs by remember(device.id) { mutableLongStateOf(0L) }
    var lastSentVolume by remember(device.id) { mutableFloatStateOf(volume) }
    var pendingEchoUntilMs by remember(device.id) { mutableLongStateOf(0L) }

    LaunchedEffect(volume, isDragging) {
        if (isDragging) return@LaunchedEffect
        val remaining = pendingEchoUntilMs - SystemClock.elapsedRealtime()
        if (remaining > 0L) {
            delay(remaining.milliseconds)
        }
        sliderValue = volume
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.CastConnected,
                    contentDescription = null,
                    tint = AmaradioAmber,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = device.name,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = stringResource(R.string.fcast_connected_to, device.endpoint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Slider(
                        value = sliderValue,
                        onValueChange = { newValue ->
                            isDragging = true
                            sliderValue = newValue
                            val now = SystemClock.elapsedRealtime()
                            if (lastSentTimeMs == 0L ||
                                (now - lastSentTimeMs >= VOLUME_THROTTLE_MS && abs(newValue - lastSentVolume) >= 0.005f)
                            ) {
                                lastSentTimeMs = now
                                lastSentVolume = newValue
                                onVolumeChange(newValue)
                            }
                        },
                        onValueChangeFinished = {
                            isDragging = false
                            val finalValue = sliderValue
                            val now = SystemClock.elapsedRealtime()
                            pendingEchoUntilMs = now + VOLUME_ECHO_SETTLE_MS
                            if (finalValue != lastSentVolume) {
                                lastSentTimeMs = now
                                lastSentVolume = finalValue
                                onVolumeChange(finalValue)
                            }
                        },
                        valueRange = 0f..1f,
                        colors = SliderDefaults.colors(
                            thumbColor = AmaradioAmber,
                            activeTrackColor = AmaradioAmber
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "${(sliderValue * 100f).roundToInt()}%",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDisconnect,
                colors = ButtonDefaults.textButtonColors(contentColor = AmaradioAmber)
            ) {
                Text(
                    text = stringResource(R.string.fcast_disconnect),
                    fontWeight = FontWeight.Bold
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant)
            ) {
                Text(text = stringResource(R.string.action_ok))
            }
        }
    )
}
