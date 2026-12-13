package com.ounben.amaradio.ui

import android.content.Context
import android.content.Intent
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaRouter2
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BluetoothAudio
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Speaker
import androidx.compose.material.icons.filled.SpeakerGroup
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ounben.amaradio.R
import com.ounben.amaradio.Utils

private const val AUDIO_SWITCHER_TAG = "AudioOutputSwitcher"

private data class AudioOutputDeviceUi(
    val name: String,
    val type: Int,
)

private fun queryOutputDevices(context: Context): List<AudioOutputDeviceUi> {
    return try {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return emptyList()
        val raw = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        val filtered = raw.filter { device ->
            when (device.type) {
                AudioDeviceInfo.TYPE_BUILTIN_SPEAKER,
                AudioDeviceInfo.TYPE_WIRED_HEADSET,
                AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
                AudioDeviceInfo.TYPE_USB_DEVICE,
                AudioDeviceInfo.TYPE_USB_HEADSET,
                AudioDeviceInfo.TYPE_HDMI,
                AudioDeviceInfo.TYPE_LINE_ANALOG,
                AudioDeviceInfo.TYPE_LINE_DIGITAL,
                AudioDeviceInfo.TYPE_BLE_HEADSET,
                AudioDeviceInfo.TYPE_BLE_SPEAKER,
                AudioDeviceInfo.TYPE_HEARING_AID -> true
                else -> false
            }
        }
        filtered.map { device ->
            val label = device.productName?.toString()?.trim().orEmpty().ifBlank {
                fallbackDeviceLabel(device.type)
            }
            AudioOutputDeviceUi(name = label, type = device.type)
        }.distinctBy { "${it.type}:${it.name}" }
    } catch (t: Throwable) {
        Log.w(AUDIO_SWITCHER_TAG, "Failed querying output audio devices", t)
        emptyList()
    }
}

private fun fallbackDeviceLabel(type: Int): String = when (type) {
    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
    AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
    AudioDeviceInfo.TYPE_BLE_HEADSET,
    AudioDeviceInfo.TYPE_BLE_SPEAKER -> "Bluetooth"
    AudioDeviceInfo.TYPE_WIRED_HEADSET,
    AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "Headphones"
    AudioDeviceInfo.TYPE_USB_DEVICE,
    AudioDeviceInfo.TYPE_USB_HEADSET -> "USB Audio"
    AudioDeviceInfo.TYPE_HDMI -> "HDMI"
    else -> "Speaker"
}

private fun iconForDeviceType(type: Int): ImageVector = when (type) {
    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
    AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
    AudioDeviceInfo.TYPE_BLE_HEADSET,
    AudioDeviceInfo.TYPE_BLE_SPEAKER -> Icons.Default.BluetoothAudio
    AudioDeviceInfo.TYPE_WIRED_HEADSET,
    AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> Icons.Default.Headphones
    AudioDeviceInfo.TYPE_USB_DEVICE,
    AudioDeviceInfo.TYPE_USB_HEADSET -> Icons.Default.Usb
    else -> Icons.Default.Speaker
}

private fun primaryOutputIcon(devices: List<AudioOutputDeviceUi>): ImageVector {
    val hasBluetooth = devices.any {
        it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
            it.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
            it.type == AudioDeviceInfo.TYPE_BLE_SPEAKER
    }
    val hasWired = devices.any {
        it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
            it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
            it.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
            it.type == AudioDeviceInfo.TYPE_USB_DEVICE
    }
    return when {
        hasBluetooth -> Icons.Default.BluetoothAudio
        hasWired -> Icons.Default.Headphones
        else -> Icons.Default.SpeakerGroup
    }
}

/**
 * Triggers the native Android System Audio Output Switcher (MediaRouter2 on Android 14+ / API 34+,
 * or SystemUI output dialog on older devices). Returns `true` if a system switcher was launched.
 */
fun launchSystemAudioOutputSwitcher(context: Context): Boolean {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        try {
            val router = MediaRouter2.getInstance(context)
            if (router.showSystemOutputSwitcher()) {
                return true
            }
        } catch (t: Throwable) {
            Log.w(AUDIO_SWITCHER_TAG, "MediaRouter2.showSystemOutputSwitcher() failed", t)
        }
    }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        try {
            val sysUiIntent = Intent("com.android.systemui.action.LAUNCH_MEDIA_OUTPUT_DIALOG").apply {
                setPackage("com.android.systemui")
                putExtra("package_name", context.packageName)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (sysUiIntent.resolveActivity(context.packageManager) != null) {
                context.startActivity(sysUiIntent)
                return true
            }
        } catch (t: Throwable) {
            Log.d(AUDIO_SWITCHER_TAG, "SystemUI media output dialog unavailable", t)
        }
    }

    return false
}

/**
 * Adaptive Audio Output Switcher button (`Audio_Switcher`, Tier 1).
 * Works across both FOSS and Play flavors using Android's native [MediaRouter2.showSystemOutputSwitcher]
 * with a clean fallback dialog on older OS versions or devices without SystemUI output switcher.
 */
@Composable
fun AudioOutputSwitcherButton(
    modifier: Modifier = Modifier,
    iconSize: Dp = 24.dp,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    tooltipAbove: Boolean = true,
) {
    val context = LocalContext.current
    val isInPreview = androidx.compose.ui.platform.LocalInspectionMode.current
    var deviceRefreshTick by remember { mutableIntStateOf(0) }
    var showFallbackDialog by remember { mutableStateOf(false) }

    if (!isInPreview) {
        DisposableEffect(context) {
            val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            val callback = object : AudioDeviceCallback() {
                override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
                    deviceRefreshTick++
                }

                override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
                    deviceRefreshTick++
                }
            }
            try {
                audioManager?.registerAudioDeviceCallback(callback, null)
            } catch (t: Throwable) {
                Log.w(AUDIO_SWITCHER_TAG, "Failed registering AudioDeviceCallback", t)
            }
            onDispose {
                try {
                    audioManager?.unregisterAudioDeviceCallback(callback)
                } catch (t: Throwable) {
                    Log.w(AUDIO_SWITCHER_TAG, "Failed unregistering AudioDeviceCallback", t)
                }
            }
        }
    }

    val outputDevices = remember(context, deviceRefreshTick, isInPreview) {
        if (isInPreview) emptyList() else queryOutputDevices(context)
    }
    val actionLabel = stringResource(R.string.action_audio_output)

    AmaradioTooltip(text = actionLabel, above = tooltipAbove) {
        IconButton(
            onClick = {
                if (!launchSystemAudioOutputSwitcher(context)) {
                    showFallbackDialog = true
                }
            },
            modifier = modifier
                .size(48.dp)
                .amaradioFocusHover(shape = CircleShape)
                .clearAndSetSemantics { contentDescription = actionLabel },
        ) {
            Icon(
                imageVector = primaryOutputIcon(outputDevices),
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(iconSize),
            )
        }
    }

    if (showFallbackDialog) {
        AudioOutputFallbackDialog(
            devices = outputDevices,
            onOpenVolumePanel = {
                showFallbackDialog = false
                try {
                    val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        Intent(Settings.Panel.ACTION_VOLUME)
                    } else {
                        Intent(Settings.ACTION_SOUND_SETTINGS)
                    }
                    Utils.applyAdjacentMultiWindowFlags(context, intent)
                    Utils.safeStartActivity(context, intent)
                } catch (t: Throwable) {
                    Log.w(AUDIO_SWITCHER_TAG, "Failed opening volume panel", t)
                }
            },
            onOpenBluetoothSettings = {
                showFallbackDialog = false
                try {
                    val intent = Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
                    Utils.applyAdjacentMultiWindowFlags(context, intent)
                    Utils.safeStartActivity(context, intent)
                } catch (t: Throwable) {
                    Log.w(AUDIO_SWITCHER_TAG, "Failed opening Bluetooth settings", t)
                }
            },
            onDismiss = { showFallbackDialog = false },
        )
    }
}

@Composable
private fun AudioOutputFallbackDialog(
    devices: List<AudioOutputDeviceUi>,
    onOpenVolumePanel: () -> Unit,
    onOpenBluetoothSettings: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.widthIn(max = MAX_DIALOG_WIDTH),
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        title = {
            Text(
                text = stringResource(R.string.action_audio_output),
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                devices.forEach { device ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = iconForDeviceType(device.type),
                            contentDescription = null,
                            tint = AmaradioAmber,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = device.name,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                if (devices.isNotEmpty()) {
                    HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)
                }

                TextButton(
                    onClick = onOpenVolumePanel,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.VolumeUp,
                        contentDescription = null,
                        tint = AmaradioAmber,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.action_audio_output),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                }

                TextButton(
                    onClick = onOpenBluetoothSettings,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.BluetoothAudio,
                        contentDescription = null,
                        tint = AmaradioAmber,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.audio_output_open_system_settings),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    text = stringResource(R.string.action_ok),
                    fontWeight = FontWeight.Bold,
                    color = AmaradioAmber,
                )
            }
        },
    )
}
