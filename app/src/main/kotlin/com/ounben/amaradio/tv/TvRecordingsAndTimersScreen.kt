package com.ounben.amaradio.tv

import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ounben.amaradio.R
import com.ounben.amaradio.alarm.RadioAlarm
import com.ounben.amaradio.alarm.RadioAlarmManager
import com.ounben.amaradio.alarm.RadioAlarmTimeCalculator
import com.ounben.amaradio.database.user.AMARadioUserDatabase
import com.ounben.amaradio.database.user.RecordEntity
import com.ounben.amaradio.recorder.RecordManager
import com.ounben.amaradio.recorder.RecordingPlayerDialog
import com.ounben.amaradio.recorder.schedule.RecordingSchedule
import com.ounben.amaradio.recorder.schedule.RecordingScheduleManager
import com.ounben.amaradio.recorder.schedule.RecordingScheduleTimeCalculator
import com.ounben.amaradio.station.DataRadioStation
import com.ounben.amaradio.ui.StationIcon
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File
import java.text.DateFormat
import java.util.Date
import java.util.Locale

@Composable
fun TvRecordingsAndTimersScreen(
    showRecorder: Boolean,
    currentStation: DataRadioStation?,
    sleepTimerRemainingMinutes: Int,
    contentFocusRequester: FocusRequester,
    railFocusRequester: FocusRequester,
    onOpenSleepTimer: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val dateFormat = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT) }
    val weekdayLabels = stringArrayResource(R.array.weekdays).toList()

    val recordManager = remember(context) { RecordManager.getInstance(context) }
    val recState by recordManager.recordingState.collectAsStateWithLifecycle()

    val recordDao = remember(context) { AMARadioUserDatabase.getDatabase(context).recordDao() }
    val recordings by recordDao.getAllRecordingsFlow().collectAsStateWithLifecycle(initialValue = emptyList())

    val scheduleManager = remember(context, showRecorder) {
        if (showRecorder) RecordingScheduleManager.getInstance(context) else null
    }
    val schedules by (scheduleManager?.schedules ?: remember { kotlinx.coroutines.flow.MutableStateFlow(emptyList()) })
        .collectAsStateWithLifecycle()

    val alarmManager = remember(context) { RadioAlarmManager.getInstance(context) }
    val alarms by alarmManager.alarms.collectAsStateWithLifecycle()

    // 0 = Recordings (FOSS), 1 = Scheduled Recordings (FOSS), 2 = Radio Alarms
    var selectedSubTab by rememberSaveable(showRecorder) { mutableIntStateOf(if (showRecorder) 0 else 2) }
    var playingRecord by remember { mutableStateOf<RecordEntity?>(null) }
    var recordToDelete by remember { mutableStateOf<RecordEntity?>(null) }
    var scheduleToDelete by remember { mutableStateOf<RecordingSchedule?>(null) }
    var alarmToDelete by remember { mutableStateOf<RadioAlarm?>(null) }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Live Status Cards (Sleep Timer + Active Recording + Alarms summary)
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            item(key = "card_sleep_timer") {
                TvFocusableSurface(
                    onClick = onOpenSleepTimer,
                    selected = sleepTimerRemainingMinutes > 0,
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
                    modifier = Modifier
                        .width(240.dp)
                        .focusRequester(contentFocusRequester)
                        .focusProperties { start = railFocusRequester }
                ) { _ ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Bedtime,
                            contentDescription = null,
                            modifier = Modifier.size(28.dp),
                            tint = if (sleepTimerRemainingMinutes > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                        )
                        Column {
                            Text(
                                text = stringResource(R.string.nav_item_add_sleep),
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1
                            )
                            Text(
                                text = if (sleepTimerRemainingMinutes > 0) {
                                    "$sleepTimerRemainingMinutes min"
                                } else {
                                    stringResource(R.string.drc_mode_off)
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (sleepTimerRemainingMinutes > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            if (showRecorder) {
                item(key = "card_active_recording") {
                    val isRec = recState.isRecording
                    TvFocusableSurface(
                        onClick = {
                            if (isRec) {
                                recordManager.stopRecording()
                            } else if (currentStation != null) {
                                recordManager.startRecording(currentStation)
                            }
                        },
                        selected = isRec,
                        unfocusedColor = MaterialTheme.colorScheme.surfaceContainer,
                        selectedColor = MaterialTheme.colorScheme.surfaceContainer,
                        focusedColor = MaterialTheme.colorScheme.surfaceContainer,
                        selectedBorderColor = if (isRec) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
                        modifier = Modifier.width(290.dp)
                    ) { _ ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = if (isRec) Icons.Filled.Stop else Icons.Filled.RadioButtonChecked,
                                contentDescription = null,
                                modifier = Modifier.size(28.dp),
                                tint = if (isRec) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(if (isRec) R.string.action_stop_recording else R.string.action_record),
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isRec) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1
                                )
                                Text(
                                    text = if (isRec) {
                                        "${recState.stationName} • ${formatDurationMs(recState.durationMs)}"
                                    } else {
                                        currentStation?.Name ?: stringResource(R.string.schedule_recording_no_station_selected)
                                    },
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

            item(key = "card_alarms_summary") {
                val enabledAlarms = alarms.count { it.enabled }
                TvFocusableSurface(
                    onClick = { selectedSubTab = 2 },
                    selected = enabledAlarms > 0,
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
                    modifier = Modifier.width(220.dp)
                ) { _ ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Alarm,
                            contentDescription = null,
                            modifier = Modifier.size(28.dp),
                            tint = if (enabledAlarms > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                        )
                        Column {
                            Text(
                                text = stringResource(R.string.action_alarm),
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1
                            )
                            Text(
                                text = "$enabledAlarms / ${alarms.size}",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (enabledAlarms > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }

        // 2. Sub-Section Tabs
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            if (showRecorder) {
                item(key = "subtab_recordings") {
                    TvChip(
                        label = "${stringResource(R.string.tab_recordings)} (${recordings.size})",
                        selected = selectedSubTab == 0,
                        icon = Icons.Filled.RadioButtonChecked,
                        onClick = { selectedSubTab = 0 },
                        modifier = Modifier.focusProperties { start = railFocusRequester }
                    )
                }
                item(key = "subtab_schedules") {
                    TvChip(
                        label = "${stringResource(R.string.schedule_recording_upcoming_title)} (${schedules.size})",
                        selected = selectedSubTab == 1,
                        icon = Icons.Outlined.Schedule,
                        onClick = { selectedSubTab = 1 }
                    )
                }
            }
            item(key = "subtab_alarms") {
                TvChip(
                    label = "${stringResource(R.string.action_alarm)} (${alarms.size})",
                    selected = selectedSubTab == 2,
                    icon = Icons.Outlined.Alarm,
                    onClick = { selectedSubTab = 2 },
                    modifier = if (!showRecorder) Modifier.focusProperties { start = railFocusRequester } else Modifier
                )
            }
        }

        // 3. Section Content List
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (selectedSubTab) {
                0 -> {
                    if (recordings.isEmpty()) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                text = stringResource(R.string.searchpreference_no_results),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    } else {
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(bottom = 12.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(recordings, key = { it.id }) { record ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    TvFocusableSurface(
                                        onClick = { playingRecord = record },
                                        onLongClick = { recordToDelete = record },
                                        shape = RoundedCornerShape(4.dp),
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .focusProperties { start = railFocusRequester }
                                    ) { _ ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                                        ) {
                                            StationIcon(
                                                stationName = record.Name,
                                                stationUuid = record.StationUuid,
                                                iconUrl = record.Favicon,
                                                modifier = Modifier.size(48.dp),
                                                cornerRadius = 4.dp
                                            )
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = record.Name,
                                                    style = MaterialTheme.typography.bodyLarge,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = "${dateFormat.format(Date(record.timestamp))} • ${formatDurationMs(record.durationMs)} • ${formatBytes(record.fileSizeBytes)} • ${record.format.uppercase()}",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            Icon(
                                                imageVector = Icons.Default.PlayArrow,
                                                contentDescription = stringResource(R.string.action_play_recording),
                                                tint = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    }

                                    TvIconButton(
                                        iconRes = R.drawable.delete_24,
                                        contentDescription = stringResource(R.string.action_delete),
                                        danger = true,
                                        onClick = { recordToDelete = record },
                                        size = 48.dp
                                    )
                                }
                            }
                        }
                    }
                }

                1 -> {
                    if (schedules.isEmpty()) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                text = stringResource(R.string.searchpreference_no_results),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    } else {
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(bottom = 12.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(schedules, key = { it.id }) { schedule ->
                                val summary = remember(schedule, weekdayLabels) {
                                    RecordingScheduleTimeCalculator.formatScheduleSummary(context, schedule, weekdayLabels)
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    TvFocusableSurface(
                                        onClick = {
                                            scheduleManager?.setScheduleEnabled(schedule.id, !schedule.enabled)
                                        },
                                        selected = schedule.enabled,
                                        modifier = Modifier
                                            .weight(1f)
                                            .focusProperties { start = railFocusRequester }
                                    ) { _ ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = schedule.stationName,
                                                    style = MaterialTheme.typography.bodyLarge,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = summary,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            Spacer(modifier = Modifier.width(12.dp))
                                            Switch(
                                                checked = schedule.enabled,
                                                onCheckedChange = null,
                                                colors = SwitchDefaults.colors(
                                                    checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                                                    checkedTrackColor = MaterialTheme.colorScheme.primary
                                                )
                                            )
                                        }
                                    }

                                    TvIconButton(
                                        iconRes = R.drawable.delete_24,
                                        contentDescription = stringResource(R.string.action_delete),
                                        danger = true,
                                        onClick = { scheduleToDelete = schedule },
                                        size = 48.dp
                                    )
                                }
                            }
                        }
                    }
                }

                else -> {
                    if (alarms.isEmpty()) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                text = stringResource(R.string.searchpreference_no_results),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    } else {
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(bottom = 12.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(alarms, key = { it.id }) { alarm ->
                                val summary = remember(alarm, weekdayLabels) {
                                    RadioAlarmTimeCalculator.formatAlarmSummary(context, alarm, weekdayLabels)
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    TvFocusableSurface(
                                        onClick = { alarmManager.setAlarmEnabled(alarm.id, !alarm.enabled) },
                                        selected = alarm.enabled,
                                        modifier = Modifier
                                            .weight(1f)
                                            .focusProperties { start = railFocusRequester }
                                    ) { _ ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = alarm.stationName,
                                                    style = MaterialTheme.typography.bodyLarge,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = summary,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            Spacer(modifier = Modifier.width(12.dp))
                                            Switch(
                                                checked = alarm.enabled,
                                                onCheckedChange = null,
                                                colors = SwitchDefaults.colors(
                                                    checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                                                    checkedTrackColor = MaterialTheme.colorScheme.primary
                                                )
                                            )
                                        }
                                    }

                                    TvIconButton(
                                        iconRes = R.drawable.delete_24,
                                        contentDescription = stringResource(R.string.action_delete),
                                        danger = true,
                                        onClick = { alarmToDelete = alarm },
                                        size = 48.dp
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    playingRecord?.let { rec ->
        RecordingPlayerDialog(
            record = rec,
            onDismiss = { playingRecord = null }
        )
    }

    recordToDelete?.let { rec ->
        TvConfirmDialog(
            title = stringResource(R.string.action_delete),
            message = rec.Name,
            confirmLabel = stringResource(R.string.action_delete),
            onConfirm = {
                scope.launch(Dispatchers.IO) {
                    runCatching {
                        val uriStr = rec.fileUri
                        if (uriStr.startsWith("content://")) {
                            context.contentResolver.delete(Uri.parse(uriStr), null, null)
                        } else if (uriStr.isNotBlank()) {
                            File(uriStr.removePrefix("file://")).delete()
                        }
                    }
                    runCatching { recordDao.deleteRecord(rec.id) }
                }
            },
            onDismiss = { recordToDelete = null }
        )
    }

    scheduleToDelete?.let { sched ->
        TvConfirmDialog(
            title = stringResource(R.string.action_delete),
            message = sched.stationName,
            confirmLabel = stringResource(R.string.action_delete),
            onConfirm = { scheduleManager?.cancelSchedule(sched.id) },
            onDismiss = { scheduleToDelete = null }
        )
    }

    alarmToDelete?.let { alarm ->
        TvConfirmDialog(
            title = stringResource(R.string.action_delete),
            message = alarm.stationName,
            confirmLabel = stringResource(R.string.action_delete),
            onConfirm = { alarmManager.deleteAlarm(alarm.id) },
            onDismiss = { alarmToDelete = null }
        )
    }
}

private fun formatDurationMs(durationMs: Long): String {
    val totalSeconds = (durationMs / 1000L).coerceAtLeast(0L)
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 KB"
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    return if (mb >= 1.0) String.format(Locale.US, "%.1f MB", mb)
    else String.format(Locale.US, "%.0f KB", kb)
}
