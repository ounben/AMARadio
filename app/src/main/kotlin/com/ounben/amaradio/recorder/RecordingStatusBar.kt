package com.ounben.amaradio.recorder

import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ounben.amaradio.R
import com.ounben.amaradio.recorder.schedule.RecordingScheduleTimeCalculator
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.util.Locale

private data class RecordingBannerSnapshot(
    val isRecording: Boolean = false,
    val stationName: String = "",
    val startTimeMs: Long = 0L,
    val plannedEndTimeMs: Long = 0L,
    val sizeText: String = "0 KB"
) {
    val hasPlannedEnd: Boolean
        get() = isRecording && plannedEndTimeMs > 0L
}

/**
 * Compact status bar shown above the player while a background recording is active.
 * Displays record icon, station name, live elapsed time, file size, planned end time & remaining
 * duration (or Unlimited), and opens a detailed accessible status dialog when tapped.
 */
@Composable
fun RecordingStatusBar(
    modifier: Modifier = Modifier
) {
    if (androidx.compose.ui.platform.LocalInspectionMode.current) return
    val context = LocalContext.current
    val showRecorder = remember(context) {
        try {
            context.resources.getBoolean(R.bool.show_recorder_button)
        } catch (e: Exception) {
            Log.w("RecordingStatusBar", "Failed reading show_recorder_button resource", e)
            false
        }
    }
    if (!showRecorder) return

    val recordManager = remember { RecordManager.getInstance(context) }
    val bannerState by remember(recordManager) {
        recordManager.recordingState
            .map { state ->
                RecordingBannerSnapshot(
                    isRecording = state.isRecording,
                    stationName = state.stationName,
                    startTimeMs = state.startTimeMs,
                    plannedEndTimeMs = state.plannedEndTimeMs,
                    sizeText = formatRecordingSize(state.fileSizeBytes)
                )
            }
            .distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = RecordingBannerSnapshot())

    if (!bannerState.isRecording) return

    var nowMs by remember(bannerState.startTimeMs) {
        mutableLongStateOf(System.currentTimeMillis())
    }
    var showDetailsDialog by remember { mutableStateOf(false) }

    LaunchedEffect(bannerState.isRecording, bannerState.startTimeMs) {
        while (true) {
            nowMs = System.currentTimeMillis()
            delay(1000L)
        }
    }

    val elapsedMs = if (bannerState.startTimeMs > 0L) {
        (nowMs - bannerState.startTimeMs).coerceAtLeast(0L)
    } else {
        0L
    }
    val remainingMs = if (bannerState.hasPlannedEnd) {
        (bannerState.plannedEndTimeMs - nowMs).coerceAtLeast(0L)
    } else {
        null
    }

    val configuration = LocalConfiguration.current
    val locale = remember(configuration) {
        configuration.locales.takeIf { !it.isEmpty }?.get(0) ?: Locale.getDefault()
    }
    val durationText = formatRecordingDuration(elapsedMs)
    val spokenDuration = formatAccessibleDuration(elapsedMs, locale)
    val recordLabel = stringResource(R.string.action_record)
    val stopLabel = stringResource(R.string.action_stop_recording)
    val unlimitedLabel = stringResource(R.string.timer_infinite)
    val openDetailsHint = stringResource(R.string.accessibility_recording_status_open_details)

    val currentDayKey = RecordingScheduleTimeCalculator.localDayKey(nowMs)
    val endCompactText = remember(bannerState.plannedEndTimeMs, currentDayKey, locale) {
        if (bannerState.hasPlannedEnd) {
            RecordingScheduleTimeCalculator.formatEndTimeForContext(
                context = context,
                endTimeMs = bannerState.plannedEndTimeMs,
                nowMs = nowMs,
                includeDateForTomorrow = false,
                locale = locale
            )
        } else {
            null
        }
    }
    val endDetailText = remember(bannerState.plannedEndTimeMs, currentDayKey, locale) {
        if (bannerState.hasPlannedEnd) {
            RecordingScheduleTimeCalculator.formatEndTimeForContext(
                context = context,
                endTimeMs = bannerState.plannedEndTimeMs,
                nowMs = nowMs,
                includeDateForTomorrow = true,
                locale = locale
            )
        } else {
            null
        }
    }
    val remainingCompactText = remainingMs?.let { RecordingScheduleTimeCalculator.formatRemainingCompact(it) }
    val endCompactBadge = if (endCompactText != null && remainingCompactText != null) {
        stringResource(R.string.recording_ends_at_remaining, endCompactText, remainingCompactText)
    } else {
        unlimitedLabel
    }
    val spokenEndInfo = if (endDetailText != null && remainingMs != null) {
        val spokenRem = formatAccessibleDuration(remainingMs, locale)
        "${stringResource(R.string.recording_ends_at, endDetailText)}, ${stringResource(R.string.recording_remaining, spokenRem)}"
    } else {
        "$unlimitedLabel, ${stringResource(R.string.recording_status_unlimited_detail)}"
    }

    val statusSummary = "$recordLabel: ${bannerState.stationName}, $spokenDuration, ${bannerState.sizeText}, $spokenEndInfo. $openDetailsHint"

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
    ) {
        HorizontalDivider(
            thickness = 1.dp,
            color = MaterialTheme.colorScheme.outline
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .padding(start = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .clickable(role = Role.Button) { showDetailsDialog = true }
                    .clearAndSetSemantics {
                        contentDescription = statusSummary
                    },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Filled.RadioButtonChecked,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = bannerState.stationName,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "$durationText • ${bannerState.sizeText}",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                    Text(
                        text = endCompactBadge,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            IconButton(
                onClick = {
                    try {
                        recordManager.stopRecording()
                    } catch (t: Throwable) {
                        Log.e("RecordingStatusBar", "Failed to stop recording from status bar", t)
                    }
                },
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Stop,
                    contentDescription = stopLabel,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }

    if (showDetailsDialog) {
        ActiveRecordingStatusDialog(
            stationName = bannerState.stationName,
            elapsedMs = elapsedMs,
            sizeText = bannerState.sizeText,
            endClockText = endDetailText,
            remainingMs = remainingMs,
            locale = locale,
            onStopRecording = {
                showDetailsDialog = false
                try {
                    recordManager.stopRecording()
                } catch (t: Throwable) {
                    Log.e("RecordingStatusBar", "Failed stopping recording from details dialog", t)
                }
            },
            onDismiss = { showDetailsDialog = false }
        )
    }
}

@Composable
fun ActiveRecordingStatusDialog(
    stationName: String,
    elapsedMs: Long,
    sizeText: String,
    endClockText: String?,
    remainingMs: Long?,
    locale: Locale,
    onStopRecording: () -> Unit,
    onDismiss: () -> Unit
) {
    val unlimitedLabel = stringResource(R.string.timer_infinite)
    val unlimitedDetail = stringResource(R.string.recording_status_unlimited_detail)
    val elapsedText = formatRecordingDuration(elapsedMs)
    val endsAtValue = endClockText ?: unlimitedLabel
    val remainingValue = if (remainingMs != null) {
        formatAccessibleDuration(remainingMs, locale)
    } else {
        unlimitedDetail
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurface,
        tonalElevation = 0.dp,
        title = {
            Text(
                text = stringResource(R.string.dialog_replace_recording_title),
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.semantics { heading() }
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stationName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                Text(
                    text = stringResource(R.string.recording_status_elapsed, elapsedText),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(R.string.recording_status_size, sizeText),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(R.string.recording_status_ends_at, endsAtValue),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(R.string.recording_status_remaining, remainingValue),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = onStopRecording,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(
                    text = stringResource(R.string.action_stop_recording),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.error
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(
                    text = stringResource(R.string.accessibility_close),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    )
}

private fun formatRecordingDuration(ms: Long): String {
    val totalSeconds = (ms / 1000L).coerceAtLeast(0L)
    val seconds = totalSeconds % 60
    val minutes = (totalSeconds / 60) % 60
    val hours = totalSeconds / 3600
    return if (hours > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }
}

private fun formatRecordingSize(bytes: Long): String {
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1.0) {
        String.format(Locale.US, "%.1f MB", mb)
    } else {
        val kb = bytes / 1024.0
        String.format(Locale.US, "%.0f KB", kb)
    }
}
