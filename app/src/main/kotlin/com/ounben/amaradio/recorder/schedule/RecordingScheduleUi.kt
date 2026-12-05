package com.ounben.amaradio.recorder.schedule

import android.text.format.DateFormat
import android.util.Log
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.BatteryAlert
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ounben.amaradio.AMARadioApp
import com.ounben.amaradio.R
import com.ounben.amaradio.recorder.formatAccessibleDuration
import com.ounben.amaradio.recorder.requestRecordingNotificationPermissionIfNeeded
import com.ounben.amaradio.station.DataRadioStation
import com.ounben.amaradio.ui.AmaradioAmber
import com.ounben.amaradio.ui.showAppToast
import java.util.Locale

private enum class TimePickerTarget {
    START,
    END
}

/**
 * Standard, screen-reader-friendly dialog for scheduling an exact-time radio recording.
 * Uses standard Material 3 DatePickerDialog (calendar + keyboard input) and TimePicker with
 * one-tap switch to TimeInput (keyboard entry) for visually impaired accessibility.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecordingScheduleDialog(
    initialStation: DataRadioStation?,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val isRecorderEnabled = remember(context) { isRecordingFeatureEnabled(context) }
    if (!isRecorderEnabled) {
        onDismiss()
        return
    }
    val configuration = LocalConfiguration.current
    val locale = remember(configuration) {
        configuration.locales.takeIf { !it.isEmpty }?.get(0) ?: Locale.getDefault()
    }
    val is24Hour = remember(context) {
        try {
            DateFormat.is24HourFormat(context)
        } catch (_: Throwable) {
            true
        }
    }

    val scheduleManager = remember(context) { RecordingScheduleManager.getInstance(context) }
    val upcomingSchedules by scheduleManager.schedules.collectAsStateWithLifecycle()

    var canExactAlarms by remember { mutableStateOf(scheduleManager.canScheduleExactAlarms()) }
    var isIgnoringBatteryOpt by remember { mutableStateOf(scheduleManager.isIgnoringBatteryOptimizations()) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        canExactAlarms = scheduleManager.canScheduleExactAlarms()
        isIgnoringBatteryOpt = scheduleManager.isIgnoringBatteryOptimizations()
    }

    val defaultSelection = remember { RecordingScheduleTimeCalculator.defaultSelection() }
    var selectedStation by remember(initialStation) { mutableStateOf(initialStation) }
    var selectedDateUtcMillis by remember { mutableLongStateOf(defaultSelection.dateUtcMillis) }
    var startHour by remember { mutableIntStateOf(defaultSelection.startHour) }
    var startMinute by remember { mutableIntStateOf(defaultSelection.startMinute) }
    var endHour by remember { mutableIntStateOf(defaultSelection.endHour) }
    var endMinute by remember { mutableIntStateOf(defaultSelection.endMinute) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    var showStationPicker by remember { mutableStateOf(false) }
    var showDatePicker by remember { mutableStateOf(false) }
    var activeTimePickerTarget by remember { mutableStateOf<TimePickerTarget?>(null) }

    // Hoisted strings for safe access inside non-composable click lambdas
    val errNoStation = stringResource(R.string.schedule_recording_error_no_station)
    val errInvalidStation = stringResource(R.string.schedule_recording_error_invalid_station)
    val errPastTime = stringResource(R.string.schedule_recording_error_past_time)
    val errDurationShort = stringResource(R.string.schedule_recording_error_duration_short)
    val errDurationLong = stringResource(R.string.schedule_recording_error_duration_long)
    val errGeneric = stringResource(R.string.schedule_recording_error_failed)
    val errPermission = stringResource(R.string.schedule_recording_permission_message)
    val savedTemplate = stringResource(R.string.schedule_recording_saved)
    val cancelledToast = stringResource(R.string.schedule_recording_cancelled)

    val computedWindow = remember(selectedDateUtcMillis, startHour, startMinute, endHour, endMinute) {
        RecordingScheduleTimeCalculator.computeWindow(
            selectedDateUtcMillis = selectedDateUtcMillis,
            startHour = startHour,
            startMinute = startMinute,
            endHour = endHour,
            endMinute = endMinute
        )
    }
    val formattedDate = remember(selectedDateUtcMillis, locale) {
        RecordingScheduleTimeCalculator.formatDateUtc(selectedDateUtcMillis, locale)
    }
    val formattedStart = remember(startHour, startMinute, is24Hour, locale) {
        RecordingScheduleTimeCalculator.formatClockTime(startHour, startMinute, is24Hour, locale)
    }
    val formattedEnd = remember(endHour, endMinute, is24Hour, locale) {
        RecordingScheduleTimeCalculator.formatClockTime(endHour, endMinute, is24Hour, locale)
    }
    val durationText = remember(computedWindow.durationMs, locale) {
        formatAccessibleDuration(computedWindow.durationMs, locale)
    }
    val nextDayDateText = remember(computedWindow.endTimeMs, computedWindow.crossesMidnight, locale) {
        if (computedWindow.crossesMidnight) {
            RecordingScheduleTimeCalculator.formatLocalDate(computedWindow.endTimeMs, locale)
        } else {
            null
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        title = {
            Text(
                text = stringResource(R.string.schedule_recording_title),
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.semantics { heading() }
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (!canExactAlarms) {
                    ScheduleWarningCard(
                        icon = Icons.Filled.Warning,
                        title = stringResource(R.string.schedule_recording_permission_title),
                        message = stringResource(R.string.schedule_recording_permission_message),
                        buttonLabel = stringResource(R.string.schedule_recording_permission_open_settings),
                        isError = true,
                        onButtonClick = {
                            try {
                                context.startActivity(scheduleManager.buildExactAlarmSettingsIntent())
                            } catch (t: Throwable) {
                                Log.e(RECORDING_SCHEDULE_TAG, "Failed opening exact alarm settings", t)
                            }
                        }
                    )
                }

                if (!isIgnoringBatteryOpt) {
                    ScheduleWarningCard(
                        icon = Icons.Filled.BatteryAlert,
                        title = stringResource(R.string.schedule_recording_battery_title),
                        message = stringResource(R.string.schedule_recording_battery_message),
                        buttonLabel = stringResource(R.string.schedule_recording_battery_open_settings),
                        isError = false,
                        onButtonClick = {
                            try {
                                context.startActivity(scheduleManager.buildBatteryOptimizationSettingsIntent())
                            } catch (t: Throwable) {
                                Log.e(RECORDING_SCHEDULE_TAG, "Failed opening battery optimization settings", t)
                            }
                        }
                    )
                }

                // Station selector
                ScheduleSelectorRow(
                    icon = Icons.Filled.Radio,
                    label = stringResource(R.string.schedule_recording_station),
                    value = selectedStation?.Name?.ifBlank { null }
                        ?: stringResource(R.string.schedule_recording_no_station_selected),
                    onClick = {
                        errorMessage = null
                        showStationPicker = true
                    }
                )

                // Date selector
                ScheduleSelectorRow(
                    icon = Icons.Filled.CalendarMonth,
                    label = stringResource(R.string.schedule_recording_date),
                    value = formattedDate,
                    onClick = {
                        errorMessage = null
                        showDatePicker = true
                    }
                )

                // Start time selector
                ScheduleSelectorRow(
                    icon = Icons.Filled.Schedule,
                    label = stringResource(R.string.schedule_recording_start_time),
                    value = formattedStart,
                    onClick = {
                        errorMessage = null
                        activeTimePickerTarget = TimePickerTarget.START
                    }
                )

                // End time selector
                ScheduleSelectorRow(
                    icon = Icons.Filled.AccessTime,
                    label = stringResource(R.string.schedule_recording_end_time),
                    value = formattedEnd,
                    onClick = {
                        errorMessage = null
                        activeTimePickerTarget = TimePickerTarget.END
                    }
                )

                // Live duration & overnight summary
                Column(
                    modifier = Modifier.padding(horizontal = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = stringResource(R.string.schedule_recording_duration_summary, durationText),
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (nextDayDateText != null) {
                        Text(
                            text = stringResource(R.string.schedule_recording_next_day_note, nextDayDateText),
                            style = MaterialTheme.typography.bodySmall,
                            color = AmaradioAmber,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                if (errorMessage != null) {
                    Text(
                        text = errorMessage!!,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }

                // Upcoming scheduled recordings list
                if (upcomingSchedules.isNotEmpty()) {
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 4.dp),
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                    )
                    Text(
                        text = stringResource(R.string.schedule_recording_upcoming_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.semantics { heading() }
                    )
                    upcomingSchedules.forEach { item ->
                        val summary = remember(item.startTimeMs, item.endTimeMs, locale) {
                            RecordingScheduleTimeCalculator.formatScheduleSummary(
                                context = context,
                                startTimeMs = item.startTimeMs,
                                endTimeMs = item.endTimeMs,
                                locale = locale
                            )
                        }
                        val cancelDesc = stringResource(R.string.schedule_recording_cancel_item, item.stationName)
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.stationName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = summary,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        try {
                                            if (scheduleManager.cancelSchedule(item.id)) {
                                                showAppToast(context, cancelledToast)
                                            }
                                        } catch (t: Throwable) {
                                            Log.e(RECORDING_SCHEDULE_TAG, "Failed cancelling item ${item.id}", t)
                                        }
                                    },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Delete,
                                        contentDescription = cancelDesc,
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    try {
                        val station = selectedStation
                        if (station == null) {
                            errorMessage = errNoStation
                            return@Button
                        }
                        if (!scheduleManager.canScheduleExactAlarms()) {
                            canExactAlarms = false
                            errorMessage = errPermission
                            return@Button
                        }
                        val window = RecordingScheduleTimeCalculator.computeWindow(
                            selectedDateUtcMillis = selectedDateUtcMillis,
                            startHour = startHour,
                            startMinute = startMinute,
                            endHour = endHour,
                            endMinute = endMinute
                        )
                        requestRecordingNotificationPermissionIfNeeded(context)
                        when (val result = scheduleManager.scheduleRecording(station, window.startTimeMs, window.endTimeMs)) {
                            is RecordingScheduleManager.ScheduleResult.Success -> {
                                errorMessage = null
                                val summary = RecordingScheduleTimeCalculator.formatScheduleSummary(
                                    context = context,
                                    startTimeMs = result.schedule.startTimeMs,
                                    endTimeMs = result.schedule.endTimeMs,
                                    locale = locale
                                )
                                val msg = try {
                                    String.format(locale, savedTemplate, station.Name, summary)
                                } catch (_: Throwable) {
                                    "${station.Name} ($summary)"
                                }
                                showAppToast(context, msg)
                                onDismiss()
                            }

                            is RecordingScheduleManager.ScheduleResult.ValidationFailed -> {
                                errorMessage = when (result.error) {
                                    ScheduleValidationError.PAST_START_TIME -> errPastTime
                                    ScheduleValidationError.DURATION_TOO_SHORT -> errDurationShort
                                    ScheduleValidationError.DURATION_TOO_LONG -> errDurationLong
                                }
                            }

                            RecordingScheduleManager.ScheduleResult.MissingExactAlarmPermission -> {
                                canExactAlarms = false
                                errorMessage = errPermission
                            }

                            RecordingScheduleManager.ScheduleResult.InvalidStation -> {
                                errorMessage = errInvalidStation
                            }

                            is RecordingScheduleManager.ScheduleResult.Failure -> {
                                errorMessage = errGeneric
                            }
                        }
                    } catch (t: Throwable) {
                        Log.e(RECORDING_SCHEDULE_TAG, "Schedule confirm button failed", t)
                        errorMessage = errGeneric
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = AmaradioAmber)
            ) {
                Text(
                    text = stringResource(R.string.schedule_recording_save),
                    fontWeight = FontWeight.Bold
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    text = stringResource(R.string.label_button_cancel),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    )

    if (showStationPicker) {
        ScheduleStationPickerDialog(
            currentStation = initialStation,
            onSelect = { station ->
                selectedStation = station
                showStationPicker = false
            },
            onDismiss = { showStationPicker = false }
        )
    }

    if (showDatePicker) {
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = selectedDateUtcMillis)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        datePickerState.selectedDateMillis?.let { selectedDateUtcMillis = it }
                        showDatePicker = false
                    }
                ) {
                    Text(
                        text = stringResource(R.string.yes),
                        fontWeight = FontWeight.Bold,
                        color = AmaradioAmber
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text(
                        text = stringResource(R.string.label_button_cancel),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }

    activeTimePickerTarget?.let { target ->
        val initialHour = if (target == TimePickerTarget.START) startHour else endHour
        val initialMinute = if (target == TimePickerTarget.START) startMinute else endMinute
        val titleRes = if (target == TimePickerTarget.START) {
            R.string.schedule_recording_start_time
        } else {
            R.string.schedule_recording_end_time
        }
        AccessibleTimePickerDialog(
            title = stringResource(titleRes),
            initialHour = initialHour,
            initialMinute = initialMinute,
            is24Hour = is24Hour,
            onConfirm = { h, m ->
                if (target == TimePickerTarget.START) {
                    startHour = h
                    startMinute = m
                } else {
                    endHour = h
                    endMinute = m
                }
                activeTimePickerTarget = null
            },
            onDismiss = { activeTimePickerTarget = null }
        )
    }
}

@Composable
private fun ScheduleWarningCard(
    icon: ImageVector,
    title: String,
    message: String,
    buttonLabel: String,
    isError: Boolean,
    onButtonClick: () -> Unit
) {
    val accentColor = if (isError) MaterialTheme.colorScheme.error else AmaradioAmber
    Card(
        colors = CardDefaults.cardColors(
            containerColor = accentColor.copy(alpha = 0.12f)
        ),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedButton(
                onClick = onButtonClick,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(
                    text = buttonLabel,
                    fontWeight = FontWeight.Bold,
                    color = accentColor
                )
            }
        }
    }
}

@Composable
private fun ScheduleSelectorRow(
    icon: ImageVector,
    label: String,
    value: String,
    onClick: () -> Unit
) {
    val description = "$label: $value"
    Surface(
        shape = MaterialTheme.shapes.small,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = description
            }
            .clickable(role = Role.Button, onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = AmaradioAmber,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = value,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AccessibleTimePickerDialog(
    title: String,
    initialHour: Int,
    initialMinute: Int,
    is24Hour: Boolean,
    onConfirm: (Int, Int) -> Unit,
    onDismiss: () -> Unit
) {
    val timePickerState = rememberTimePickerState(
        initialHour = initialHour,
        initialMinute = initialMinute,
        is24Hour = is24Hour
    )
    var useKeyboardInput by remember { mutableStateOf(false) }

    val switchToInputDesc = stringResource(R.string.schedule_recording_time_picker_switch_to_input)
    val switchToClockDesc = stringResource(R.string.schedule_recording_time_picker_switch_to_clock)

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
                    text = title,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.semantics { heading() }
                )
                IconButton(
                    onClick = { useKeyboardInput = !useKeyboardInput },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = if (useKeyboardInput) Icons.Filled.AccessTime else Icons.Filled.Keyboard,
                        contentDescription = if (useKeyboardInput) switchToClockDesc else switchToInputDesc,
                        tint = AmaradioAmber
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (useKeyboardInput) {
                    TimeInput(state = timePickerState)
                } else {
                    TimePicker(state = timePickerState)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(timePickerState.hour, timePickerState.minute) }) {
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
                    text = stringResource(R.string.label_button_cancel),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    )
}

private sealed class StationPickerRow {
    data class SectionHeader(val title: String) : StationPickerRow()
    data class StationItem(val station: DataRadioStation) : StationPickerRow()
}

@Composable
private fun ScheduleStationPickerDialog(
    currentStation: DataRadioStation?,
    onSelect: (DataRadioStation) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as? AMARadioApp }
    val favorites by remember(app) {
        app?.favouriteManager?.stationsFlow
            ?: kotlinx.coroutines.flow.MutableStateFlow(emptyList())
    }.collectAsStateWithLifecycle()
    val history by remember(app) {
        app?.historyManager?.stationsFlow
            ?: kotlinx.coroutines.flow.MutableStateFlow(emptyList())
    }.collectAsStateWithLifecycle()
    val customStations by remember(app) {
        app?.customStationManager?.stationsFlow
            ?: kotlinx.coroutines.flow.MutableStateFlow(emptyList())
    }.collectAsStateWithLifecycle()

    val currentHeader = stringResource(R.string.schedule_recording_section_current)
    val favoritesHeader = stringResource(R.string.schedule_recording_section_favorites)
    val recentHeader = stringResource(R.string.schedule_recording_section_recent)
    val customHeader = stringResource(R.string.schedule_recording_section_custom)

    val rows = remember(currentStation, favorites, history, customStations, currentHeader, favoritesHeader, recentHeader, customHeader) {
        val seen = HashSet<String>()
        buildList {
            if (currentStation != null && currentStation.StationUuid.isNotBlank()) {
                seen.add(currentStation.StationUuid)
                add(StationPickerRow.SectionHeader(currentHeader))
                add(StationPickerRow.StationItem(currentStation))
            }
            val uniqueFavs = favorites.filter { it.StationUuid.isNotBlank() && seen.add(it.StationUuid) }
            if (uniqueFavs.isNotEmpty()) {
                add(StationPickerRow.SectionHeader(favoritesHeader))
                uniqueFavs.forEach { add(StationPickerRow.StationItem(it)) }
            }
            val uniqueHistory = history.filter { it.StationUuid.isNotBlank() && seen.add(it.StationUuid) }
            if (uniqueHistory.isNotEmpty()) {
                add(StationPickerRow.SectionHeader(recentHeader))
                uniqueHistory.forEach { add(StationPickerRow.StationItem(it)) }
            }
            val uniqueCustom = customStations.filter { it.StationUuid.isNotBlank() && seen.add(it.StationUuid) }
            if (uniqueCustom.isNotEmpty()) {
                add(StationPickerRow.SectionHeader(customHeader))
                uniqueCustom.forEach { add(StationPickerRow.StationItem(it)) }
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        title = {
            Text(
                text = stringResource(R.string.schedule_recording_choose_station),
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.semantics { heading() }
            )
        },
        text = {
            if (rows.isEmpty()) {
                Text(
                    text = stringResource(R.string.schedule_recording_no_stations_available),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                ) {
                    items(rows) { row ->
                        when (row) {
                            is StationPickerRow.SectionHeader -> {
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = row.title,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = AmaradioAmber,
                                    modifier = Modifier
                                        .padding(horizontal = 4.dp, vertical = 4.dp)
                                        .semantics { heading() }
                                )
                            }

                            is StationPickerRow.StationItem -> {
                                ListItem(
                                    headlineContent = {
                                        Text(
                                            text = row.station.Name,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    supportingContent = row.station.Country.takeIf { it.isNotBlank() }?.let { country ->
                                        {
                                            Text(
                                                text = country,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    },
                                    leadingContent = {
                                        Icon(
                                            imageVector = Icons.Filled.Radio,
                                            contentDescription = null,
                                            tint = AmaradioAmber
                                        )
                                    },
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .clickable(role = Role.Button) { onSelect(row.station) },
                                    colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface)
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    text = stringResource(R.string.label_button_cancel),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    )
}
