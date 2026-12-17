package com.ounben.amaradio.recorder

import android.content.Context
import android.os.Build
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ounben.amaradio.R
import com.ounben.amaradio.recorder.schedule.LocalOpenScheduledRecordings
import com.ounben.amaradio.recorder.schedule.RecordingScheduleEditorSheet
import com.ounben.amaradio.recorder.schedule.RecordingScheduleTimeCalculator
import com.ounben.amaradio.station.DataRadioStation
import com.ounben.amaradio.ui.AmaradioAmber
import com.ounben.amaradio.ui.AmaradioTooltip
import com.ounben.amaradio.ui.amaradioFocusHover
import java.util.Locale

@Composable
fun RecordButtonWithTimer(
    currentStation: DataRadioStation?,
    modifier: Modifier = Modifier,
    iconSize: Dp = 24.dp
) {
    val context = LocalContext.current
    val showRecorder = remember(context) {
        try {
            context.resources.getBoolean(R.bool.show_recorder_button)
        } catch (e: Exception) {
            Log.w("RecordButtonWithTimer", "Failed reading show_recorder_button resource", e)
            false
        }
    }

    if (!showRecorder) return

    if (androidx.compose.ui.platform.LocalInspectionMode.current) {
        IconButton(
            onClick = {},
            modifier = modifier.size(48.dp)
        ) {
            Icon(
                imageVector = Icons.Default.RadioButtonChecked,
                contentDescription = null,
                tint = androidx.compose.ui.graphics.Color(0xFFE53935),
                modifier = Modifier.size(iconSize)
            )
        }
        return
    }

    val recordManager = remember { RecordManager.getInstance(context) }
    val recordState by recordManager.recordingState.collectAsStateWithLifecycle()
    val recordingStorageGate = rememberRecordingStorageGate()
    val openScheduledRecordings = LocalOpenScheduledRecordings.current
    var showTimerMenu by remember { mutableStateOf(false) }
    var showScheduleDialog by remember { mutableStateOf(false) }
    var pendingReplaceRequest by remember { mutableStateOf<Pair<Long, String>?>(null) }

    val configuration = LocalConfiguration.current
    val locale = remember(configuration) {
        configuration.locales.takeIf { !it.isEmpty }?.get(0) ?: Locale.getDefault()
    }
    val infiniteLabel = stringResource(R.string.timer_infinite)

    val activeRemainingBadge = if (recordState.isRecording) {
        if (recordState.hasPlannedEnd) {
            val nowMs = System.currentTimeMillis()
            val endDisplay = RecordingScheduleTimeCalculator.formatEndTimeForContext(
                context = context,
                endTimeMs = recordState.plannedEndTimeMs,
                nowMs = nowMs,
                includeDateForTomorrow = false,
                locale = locale
            )
            val remCompact = RecordingScheduleTimeCalculator.formatRemainingCompact(
                recordState.remainingMs(nowMs) ?: 0L
            )
            stringResource(R.string.recording_ends_at_remaining, endDisplay, remCompact)
        } else {
            infiniteLabel
        }
    } else {
        null
    }

    val isThisStationRecording = recordState.isRecording &&
        (currentStation == null || recordState.stationUuid == currentStation.StationUuid)
    val isOtherStationRecording = recordState.isRecording &&
        currentStation != null && recordState.stationUuid != currentStation.StationUuid

    val recordActionLabel = stringResource(R.string.action_record)
    val stopActionLabel = stringResource(R.string.action_stop_recording)
    val quickUnlimitedRecordLabel = "$recordActionLabel ($infiniteLabel)"
    val canQuickRecordUnlimited = !isThisStationRecording && currentStation != null

    val tooltipText = if (recordState.isRecording) {
        "$stopActionLabel (Ctrl+R)"
    } else {
        "$recordActionLabel (Ctrl+R)"
    }

    Box(modifier = modifier) {
        AmaradioTooltip(text = tooltipText) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(48.dp)
                    .clip(CircleShape)
                    .amaradioFocusHover(shape = CircleShape)
                    .semantics {
                        contentDescription = if (recordState.isRecording) stopActionLabel else recordActionLabel
                    }
                    .combinedClickable(
                        role = Role.Button,
                        onClickLabel = if (isThisStationRecording) stopActionLabel else recordActionLabel,
                        onLongClickLabel = if (canQuickRecordUnlimited) quickUnlimitedRecordLabel else null,
                        onClick = {
                            try {
                                when {
                                    isThisStationRecording -> recordManager.stopRecording()
                                    else -> showTimerMenu = true
                                }
                            } catch (t: Throwable) {
                                Log.e("RecordButtonWithTimer", "Record button click failed", t)
                            }
                        },
                        onLongClick = if (canQuickRecordUnlimited) {
                            {
                                try {
                                    showTimerMenu = false
                                    val liveState = recordManager.recordingState.value
                                    if (liveState.isRecording && liveState.stationUuid != currentStation.StationUuid) {
                                        pendingReplaceRequest = Pair(0L, liveState.stationName)
                                    } else if (!liveState.isRecording) {
                                        recordingStorageGate.runWithStorage {
                                            requestRecordingNotificationPermissionIfNeeded(context)
                                            recordManager.startRecording(currentStation, 0L)
                                        }
                                    }
                                } catch (t: Throwable) {
                                    Log.e("RecordButtonWithTimer", "Quick unlimited recording long-click failed", t)
                                }
                            }
                        } else {
                            null
                        }
                    )
            ) {
                Icon(
                    imageVector = if (recordState.isRecording) Icons.Filled.Stop else Icons.Filled.RadioButtonChecked,
                    contentDescription = null,
                    modifier = Modifier.size(if (recordState.isRecording) iconSize * 1.22f else iconSize),
                    tint = if (recordState.isRecording) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                )
            }
        }

        DropdownMenu(
            expanded = showTimerMenu,
            onDismissRequest = { showTimerMenu = false },
            modifier = Modifier.background(MaterialTheme.colorScheme.surface)
        ) {
            if (isOtherStationRecording) {
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(
                                text = "${stringResource(R.string.action_stop_recording)}: ${recordState.stationName}",
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.error,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (activeRemainingBadge != null) {
                                Text(
                                    text = activeRemainingBadge,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.Stop,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error
                        )
                    },
                    onClick = {
                        showTimerMenu = false
                        try {
                            recordManager.stopRecording()
                        } catch (t: Throwable) {
                            Log.e("RecordButtonWithTimer", "Stop active recording failed", t)
                        }
                    }
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                Text(
                    text = "${stringResource(R.string.action_record)}: ${currentStation.Name}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }

            if (currentStation != null) {
                val timerOptions = listOf(
                    " 5 min" to 5 * 60 * 1000L,
                    "15 min" to 15 * 60 * 1000L,
                    "30 min" to 30 * 60 * 1000L,
                    " 1 h" to 60 * 60 * 1000L,
                    " 2 h" to 120 * 60 * 1000L,
                    " $infiniteLabel" to 0L
                )

                timerOptions.forEach { (label, durationMs) ->
                    val spokenLabel = remember(durationMs, infiniteLabel, locale) {
                        if (durationMs > 0L) formatAccessibleDuration(durationMs, locale) else infiniteLabel
                    }
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = label,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.clearAndSetSemantics {
                                    contentDescription = spokenLabel
                                }
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.Timer,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        },
                        onClick = {
                            showTimerMenu = false
                            try {
                                val liveState = recordManager.recordingState.value
                                if (liveState.isRecording && liveState.stationUuid != currentStation.StationUuid) {
                                    pendingReplaceRequest = Pair(durationMs, liveState.stationName)
                                } else if (!liveState.isRecording) {
                                    recordingStorageGate.runWithStorage {
                                        requestRecordingNotificationPermissionIfNeeded(context)
                                        recordManager.startRecording(currentStation, durationMs)
                                    }
                                }
                            } catch (t: Throwable) {
                                Log.e("RecordButtonWithTimer", "Starting recording failed", t)
                            }
                        }
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
            }

            // Final option: Schedule an exact-time recording
            DropdownMenuItem(
                text = {
                    Text(
                        text = stringResource(R.string.action_schedule_recording),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Outlined.Schedule,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                },
                onClick = {
                    showTimerMenu = false
                    if (openScheduledRecordings != null) {
                        openScheduledRecordings()
                    } else {
                        showScheduleDialog = true
                    }
                }
            )
        }
    }

    if (showScheduleDialog) {
        RecordingScheduleEditorSheet(
            initialStation = currentStation,
            editingSchedule = null,
            onDismiss = { showScheduleDialog = false }
        )
    }

    pendingReplaceRequest?.let { (durationMs, activeStationName) ->
        currentStation?.let { targetStation ->
            ReplaceRecordingWarningDialog(
                currentStationName = activeStationName,
                newStationName = targetStation.Name,
                currentRemainingInfo = activeRemainingBadge,
                onConfirm = {
                    pendingReplaceRequest = null
                    recordingStorageGate.runWithStorage {
                        try {
                            requestRecordingNotificationPermissionIfNeeded(context)
                            recordManager.replaceRecording(targetStation, durationMs)
                        } catch (t: Throwable) {
                            Log.e("RecordButtonWithTimer", "Replacing recording failed", t)
                        }
                    }
                },
                onDismiss = {
                    pendingReplaceRequest = null
                }
            )
        }
    }
}

@Composable
fun ReplaceRecordingWarningDialog(
    currentStationName: String,
    newStationName: String,
    currentRemainingInfo: String? = null,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        title = {
            Text(
                text = stringResource(R.string.dialog_replace_recording_title),
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(
                        R.string.dialog_replace_recording_message,
                        currentStationName,
                        newStationName
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (!currentRemainingInfo.isNullOrBlank()) {
                    Text(
                        text = stringResource(
                            R.string.dialog_replace_recording_remaining_info,
                            currentRemainingInfo
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    text = stringResource(R.string.yes),
                    fontWeight = FontWeight.Bold,
                    color = AmaradioAmber
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    text = stringResource(R.string.no),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    )
}

internal fun requestRecordingNotificationPermissionIfNeeded(context: Context) {
    try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (androidx.core.content.ContextCompat.checkSelfPermission(
                    context,
                    android.Manifest.permission.POST_NOTIFICATIONS
                ) != android.content.pm.PackageManager.PERMISSION_GRANTED
            ) {
                (context as? android.app.Activity)?.let { activity ->
                    androidx.core.app.ActivityCompat.requestPermissions(
                        activity,
                        arrayOf(android.Manifest.permission.POST_NOTIFICATIONS),
                        101
                    )
                }
            }
        }
    } catch (t: Throwable) {
        Log.w("RecordButtonWithTimer", "Failed requesting POST_NOTIFICATIONS permission", t)
    }
}
