package com.ounben.amaradio.recorder.schedule

import android.text.format.DateFormat
import android.util.Log
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.BatteryAlert
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.TimeInputDefaults
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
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
import com.ounben.amaradio.ui.BindListScrollRangeAccessibility
import com.ounben.amaradio.ui.DialogScrollNavigationRow
import com.ounben.amaradio.ui.StationIcon
import com.ounben.amaradio.ui.listItemSemantics
import com.ounben.amaradio.ui.showAppToast
import com.ounben.amaradio.ui.verticalScrollbar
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
    val failedSchedules by scheduleManager.failures.collectAsStateWithLifecycle()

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
    val errInvalidStation = stringResource(R.string.error_stream_url)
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
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurface,
        tonalElevation = 0.dp,
        title = {
            Text(
                text = stringResource(R.string.action_schedule_recording),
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
                        buttonLabel = stringResource(R.string.battery_opt_open_settings),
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
                        buttonLabel = stringResource(R.string.battery_opt_open_settings),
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
                val activeSelectedStation = selectedStation
                ScheduleSelectorRow(
                    icon = Icons.Filled.Radio,
                    label = stringResource(R.string.schedule_recording_station),
                    value = activeSelectedStation?.Name?.ifBlank { null }
                        ?: stringResource(R.string.schedule_recording_no_station_selected),
                    leadingContent = activeSelectedStation?.let { station ->
                        {
                            StationIcon(
                                stationName = station.Name,
                                stationUuid = station.StationUuid,
                                iconUrl = station.IconUrl,
                                cornerRadius = 6.dp,
                                modifier = Modifier
                                    .size(32.dp)
                                    .clearAndSetSemantics {}
                            )
                        }
                    },
                    onClick = {
                        errorMessage = null
                        showStationPicker = true
                    }
                )

                // Date selector
                ScheduleSelectorRow(
                    icon = Icons.Filled.CalendarMonth,
                    label = stringResource(R.string.filter_date),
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
                        color = MaterialTheme.colorScheme.outline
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
                        val cancelDesc = "${stringResource(R.string.action_delete)}: ${item.stationName}"
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                StationIcon(
                                    stationName = item.stationName,
                                    stationUuid = item.stationUuid,
                                    iconUrl = item.iconUrl,
                                    cornerRadius = 6.dp,
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clearAndSetSemantics {}
                                )
                                Spacer(modifier = Modifier.width(10.dp))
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
                                        painter = painterResource(R.drawable.delete_24),
                                        contentDescription = cancelDesc,
                                        tint = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                }

                // Failed scheduled recordings log
                if (failedSchedules.isNotEmpty()) {
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 4.dp),
                        color = MaterialTheme.colorScheme.outline
                    )
                    FailedScheduledRecordingsHeader(
                        count = failedSchedules.size,
                        onClearAll = { scheduleManager.clearFailures() }
                    )
                    failedSchedules.forEach { failure ->
                        FailedScheduledRecordingCard(
                            failure = failure,
                            locale = locale,
                            onDismiss = { scheduleManager.dismissFailure(failure.id) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    try {
                        val station = selectedStation
                        if (station == null) {
                            errorMessage = errNoStation
                            return@TextButton
                        }
                        if (!scheduleManager.canScheduleExactAlarms()) {
                            canExactAlarms = false
                            errorMessage = errPermission
                            return@TextButton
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
                modifier = Modifier.heightIn(min = 48.dp),
                colors = ButtonDefaults.textButtonColors(contentColor = AmaradioAmber)
            ) {
                Text(
                    text = stringResource(R.string.action_save),
                    fontWeight = FontWeight.Bold,
                    color = AmaradioAmber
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
                    text = stringResource(R.string.label_button_cancel),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    )

    if (showStationPicker) {
        ScheduleStationPickerDialog(
            currentStation = initialStation,
            selectedStationUuid = selectedStation?.StationUuid,
            onSelect = { station ->
                selectedStation = station
                showStationPicker = false
            },
            onDismiss = { showStationPicker = false }
        )
    }

    if (showDatePicker) {
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = selectedDateUtcMillis)
        val datePickerColors = DatePickerDefaults.colors(
            containerColor = MaterialTheme.colorScheme.surface,
            titleContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            headlineContentColor = MaterialTheme.colorScheme.onSurface,
            weekdayContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            subheadContentColor = MaterialTheme.colorScheme.onSurface,
            navigationContentColor = MaterialTheme.colorScheme.onSurface,
            yearContentColor = MaterialTheme.colorScheme.onSurface,
            currentYearContentColor = AmaradioAmber,
            selectedYearContentColor = Color.Black,
            selectedYearContainerColor = AmaradioAmber,
            dayContentColor = MaterialTheme.colorScheme.onSurface,
            selectedDayContentColor = Color.Black,
            selectedDayContainerColor = AmaradioAmber,
            todayContentColor = AmaradioAmber,
            todayDateBorderColor = AmaradioAmber,
            dividerColor = MaterialTheme.colorScheme.outline,
            dateTextFieldColors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = AmaradioAmber,
                unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                focusedTextColor = MaterialTheme.colorScheme.onSurface,
                unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                focusedLabelColor = AmaradioAmber,
                unfocusedLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                cursorColor = AmaradioAmber
            )
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            tonalElevation = 0.dp,
            colors = datePickerColors,
            confirmButton = {
                TextButton(
                    onClick = {
                        datePickerState.selectedDateMillis?.let { selectedDateUtcMillis = it }
                        showDatePicker = false
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                    colors = ButtonDefaults.textButtonColors(contentColor = AmaradioAmber)
                ) {
                    Text(
                        text = stringResource(R.string.yes),
                        fontWeight = FontWeight.Bold,
                        color = AmaradioAmber
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDatePicker = false },
                    modifier = Modifier.heightIn(min = 48.dp),
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant)
                ) {
                    Text(
                        text = stringResource(R.string.label_button_cancel),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        ) {
            DatePicker(
                state = datePickerState,
                colors = datePickerColors
            )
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
fun FailedScheduledRecordingsHeader(
    count: Int,
    onClearAll: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = stringResource(R.string.recording_failed),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier
                .weight(1f)
                .semantics { heading() }
        )
        if (count > 1) {
            TextButton(
                onClick = onClearAll,
                modifier = Modifier.heightIn(min = 48.dp),
                colors = ButtonDefaults.textButtonColors(
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                )
            ) {
                Text(
                    text = stringResource(R.string.sleep_timer_clear),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun FailedScheduledRecordingCard(
    failure: RecordingScheduleFailure,
    locale: Locale,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val timeSummary = remember(failure.scheduledStartTimeMs, failure.scheduledEndTimeMs, failure.failedAtMs, locale) {
        if ((failure.scheduledStartTimeMs > 0L) && (failure.scheduledEndTimeMs > failure.scheduledStartTimeMs)) {
            RecordingScheduleTimeCalculator.formatScheduleSummary(
                context = context,
                startTimeMs = failure.scheduledStartTimeMs,
                endTimeMs = failure.scheduledEndTimeMs,
                locale = locale
            )
        } else {
            val date = RecordingScheduleTimeCalculator.formatLocalDate(failure.failedAtMs, locale)
            val clock = RecordingScheduleTimeCalculator.formatClockTime(context, failure.failedAtMs, locale)
            "$date, $clock"
        }
    }
    val failedLabel = stringResource(R.string.recording_failed)
    val reasonBase = stringResource(failure.reason.messageResId())
    val reasonText = when {
        reasonBase == failedLabel && failure.detail.isBlank() -> null
        reasonBase == failedLabel -> failure.detail
        failure.detail.isNotBlank() -> "$reasonBase (${failure.detail})"
        else -> reasonBase
    }
    val dismissDesc = "${stringResource(R.string.action_delete)}: ${failure.stationName}"

    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.Top
        ) {
            StationIcon(
                stationName = failure.stationName,
                stationUuid = failure.stationUuid,
                iconUrl = failure.iconUrl.ifBlank { null },
                cornerRadius = 6.dp,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(40.dp)
                    .clearAndSetSemantics {}
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Warning,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = failedLabel,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                Text(
                    text = failure.stationName,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = timeSummary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (reasonText != null) {
                    Text(
                        text = reasonText,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    painter = painterResource(R.drawable.delete_24),
                    contentDescription = dismissDesc,
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

@Composable
internal fun ScheduleWarningCard(
    icon: ImageVector,
    title: String,
    message: String,
    buttonLabel: String,
    isError: Boolean,
    onButtonClick: () -> Unit
) {
    val iconTint = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
    val borderColor = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outline
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        ),
        border = BorderStroke(1.dp, borderColor),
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
                    tint = iconTint,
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
            if (message.isNotBlank()) {
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            OutlinedButton(
                onClick = onButtonClick,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(
                    text = buttonLabel,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

@Composable
internal fun ScheduleSelectorRow(
    icon: ImageVector,
    label: String,
    value: String,
    leadingContent: (@Composable () -> Unit)? = null,
    onClick: () -> Unit
) {
    val description = "$label: $value"
    Surface(
        shape = MaterialTheme.shapes.small,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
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
            if (leadingContent != null) {
                leadingContent()
            } else {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp)
                )
            }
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
internal fun AccessibleTimePickerDialog(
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
    val timePickerColors = TimePickerDefaults.colors(
        clockDialColor = MaterialTheme.colorScheme.surfaceVariant,
        clockDialSelectedContentColor = Color.Black,
        clockDialContentColor = MaterialTheme.colorScheme.onSurface,
        selectorColor = AmaradioAmber,
        containerColor = MaterialTheme.colorScheme.surface,
        periodSelectorBorderColor = MaterialTheme.colorScheme.outline,
        periodSelectorSelectedContainerColor = AmaradioAmber,
        periodSelectorContainerColor = MaterialTheme.colorScheme.surfaceVariant,
        periodSelectorSelectedContentColor = Color.Black,
        periodSelectorContentColor = MaterialTheme.colorScheme.onSurface,
        timeSelectorSelectedContainerColor = AmaradioAmber,
        timeSelectorContainerColor = MaterialTheme.colorScheme.surfaceVariant,
        timeSelectorSelectedContentColor = Color.Black,
        timeSelectorContentColor = MaterialTheme.colorScheme.onSurface
    )

    val timeInputColors = TimeInputDefaults.colors(
        containerColor = MaterialTheme.colorScheme.surface,
        periodSelectorBorderColor = MaterialTheme.colorScheme.outline,
        periodSelectorSelectedContainerColor = AmaradioAmber,
        periodSelectorContainerColor = MaterialTheme.colorScheme.surfaceVariant,
        periodSelectorSelectedContentColor = Color.Black,
        periodSelectorContentColor = MaterialTheme.colorScheme.onSurface,
        timeTextFieldColors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = AmaradioAmber,
            unfocusedBorderColor = MaterialTheme.colorScheme.outline,
            focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
            focusedTextColor = MaterialTheme.colorScheme.onSurface,
            unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
            focusedLabelColor = AmaradioAmber,
            unfocusedLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
            cursorColor = AmaradioAmber
        )
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurface,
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
                        tint = MaterialTheme.colorScheme.onSurface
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
                    TimeInput(state = timePickerState, colors = timeInputColors)
                } else {
                    TimePicker(state = timePickerState, colors = timePickerColors)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(timePickerState.hour, timePickerState.minute) },
                modifier = Modifier.heightIn(min = 48.dp),
                colors = ButtonDefaults.textButtonColors(contentColor = AmaradioAmber)
            ) {
                Text(
                    text = stringResource(R.string.yes),
                    fontWeight = FontWeight.Bold,
                    color = AmaradioAmber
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
                    text = stringResource(R.string.label_button_cancel),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    )
}

private fun stationSourceIcon(type: ScheduleStationSourceType): ImageVector = when (type) {
    ScheduleStationSourceType.CURRENT -> Icons.Filled.PlayArrow
    ScheduleStationSourceType.FAVORITES -> Icons.Filled.Star
    ScheduleStationSourceType.PLAYLIST -> Icons.AutoMirrored.Filled.QueueMusic
    ScheduleStationSourceType.RECENT -> Icons.Filled.History
    ScheduleStationSourceType.CUSTOM -> Icons.Filled.Radio
}

private fun stationSourceLabel(
    source: ScheduleStationSource,
    currentLabel: String,
    favoritesLabel: String,
    recentLabel: String,
    customLabel: String
): String = when (source.type) {
    ScheduleStationSourceType.CURRENT -> currentLabel
    ScheduleStationSourceType.FAVORITES -> favoritesLabel
    ScheduleStationSourceType.PLAYLIST -> source.playlistName.orEmpty()
    ScheduleStationSourceType.RECENT -> recentLabel
    ScheduleStationSourceType.CUSTOM -> customLabel
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ScheduleStationPickerDialog(
    currentStation: DataRadioStation?,
    selectedStationUuid: String?,
    onSelect: (DataRadioStation) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as? AMARadioApp }
    val favorites by remember(app) {
        try {
            app?.favouriteManager?.stationsFlow
        } catch (t: Throwable) {
            Log.w(RECORDING_SCHEDULE_TAG, "Failed accessing favouriteManager in station picker", t)
            null
        } ?: kotlinx.coroutines.flow.MutableStateFlow(emptyList())
    }.collectAsStateWithLifecycle()
    val favoriteLists by remember(app) {
        try {
            app?.favoriteListManager?.listsFlow
        } catch (t: Throwable) {
            Log.w(RECORDING_SCHEDULE_TAG, "Failed accessing favoriteListManager.listsFlow in station picker", t)
            null
        } ?: kotlinx.coroutines.flow.MutableStateFlow(emptyList())
    }.collectAsStateWithLifecycle()
    val favoriteListItems by remember(app) {
        try {
            app?.favoriteListManager?.allItemsFlow
        } catch (t: Throwable) {
            Log.w(RECORDING_SCHEDULE_TAG, "Failed accessing favoriteListManager.allItemsFlow in station picker", t)
            null
        } ?: kotlinx.coroutines.flow.MutableStateFlow(emptyList())
    }.collectAsStateWithLifecycle()
    val history by remember(app) {
        try {
            app?.historyManager?.stationsFlow
        } catch (t: Throwable) {
            Log.w(RECORDING_SCHEDULE_TAG, "Failed accessing historyManager in station picker", t)
            null
        } ?: kotlinx.coroutines.flow.MutableStateFlow(emptyList())
    }.collectAsStateWithLifecycle()
    val customStations by remember(app) {
        try {
            app?.customStationManager?.stationsFlow
        } catch (t: Throwable) {
            Log.w(RECORDING_SCHEDULE_TAG, "Failed accessing customStationManager in station picker", t)
            null
        } ?: kotlinx.coroutines.flow.MutableStateFlow(emptyList())
    }.collectAsStateWithLifecycle()

    val sourceLabel = stringResource(R.string.nav_item_stations)
    val currentLabel = stringResource(R.string.accessibility_playing)
    val favoritesLabel = stringResource(R.string.nav_item_starred)
    val recentLabel = stringResource(R.string.nav_item_history)
    val customLabel = stringResource(R.string.tab_custom_stations)

    val sources = remember(
        currentStation,
        favorites,
        favoriteLists,
        favoriteListItems,
        history,
        customStations
    ) {
        ScheduleStationPickerHelper.buildSources(
            currentStation = currentStation,
            favorites = favorites,
            favoriteLists = favoriteLists,
            favoriteListItems = favoriteListItems,
            history = history,
            customStations = customStations
        )
    }

    var selectedSourceKey by remember { mutableStateOf<String?>(null) }
    var sourceMenuExpanded by remember { mutableStateOf(false) }

    val activeSource = remember(sources, selectedSourceKey) {
        sources.firstOrNull { it.key == selectedSourceKey }
            ?: sources.firstOrNull { it.key == ScheduleStationPickerHelper.defaultSourceKey(sources) }
            ?: sources.firstOrNull()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurface,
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
            if (activeSource == null) {
                Text(
                    text = stringResource(R.string.schedule_recording_no_stations_available),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val activeLabel = stationSourceLabel(
                        source = activeSource,
                        currentLabel = currentLabel,
                        favoritesLabel = favoritesLabel,
                        recentLabel = recentLabel,
                        customLabel = customLabel
                    )
                    val activeLabelWithCount = "$activeLabel (${activeSource.stations.size})"
                    val selectorDescription = "$sourceLabel: $activeLabelWithCount"

                    // Step 1: Source / Playlist selector dropdown
                    Box(modifier = Modifier.fillMaxWidth()) {
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            border = BorderStroke(
                                width = if (sourceMenuExpanded) 1.5.dp else 1.dp,
                                color = if (sourceMenuExpanded) AmaradioAmber else MaterialTheme.colorScheme.outline
                            ),
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .semantics(mergeDescendants = true) {
                                    contentDescription = selectorDescription
                                }
                                .clickable(
                                    enabled = sources.size > 1,
                                    role = Role.DropdownList
                                ) {
                                    sourceMenuExpanded = true
                                }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = stationSourceIcon(activeSource.type),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = sourceLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = activeLabelWithCount,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (sources.size > 1) {
                                    ExposedDropdownMenuDefaults.TrailingIcon(expanded = sourceMenuExpanded)
                                }
                            }
                        }

                        DropdownMenu(
                            expanded = sourceMenuExpanded,
                            onDismissRequest = { sourceMenuExpanded = false },
                            containerColor = MaterialTheme.colorScheme.surface,
                            tonalElevation = 0.dp,
                            modifier = Modifier.background(MaterialTheme.colorScheme.surface)
                        ) {
                            sources.forEach { source ->
                                val isCurrentSource = source.key == activeSource.key
                                val itemLabel = stationSourceLabel(
                                    source = source,
                                    currentLabel = currentLabel,
                                    favoritesLabel = favoritesLabel,
                                    recentLabel = recentLabel,
                                    customLabel = customLabel
                                )
                                val itemLabelWithCount = "$itemLabel (${source.stations.size})"
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = itemLabelWithCount,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            fontWeight = if (isCurrentSource) FontWeight.Bold else FontWeight.Normal,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = stationSourceIcon(source.type),
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    },
                                    trailingIcon = if (isCurrentSource) {
                                        {
                                            Icon(
                                                imageVector = Icons.Filled.Check,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    } else {
                                        null
                                    },
                                    onClick = {
                                        selectedSourceKey = source.key
                                        sourceMenuExpanded = false
                                    },
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .semantics { selected = isCurrentSource }
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                    // Step 2: Stations in the selected list/playlist
                    val listState = rememberLazyListState()
                    val firstStationFocusRequester = remember { FocusRequester() }
                    val lastStationFocusRequester = remember { FocusRequester() }
                    LaunchedEffect(activeSource.key) {
                        listState.scrollToItem(0)
                    }
                    BindListScrollRangeAccessibility(
                        listState = listState,
                        enabled = activeSource.stations.isNotEmpty()
                    )

                    Box(modifier = Modifier.fillMaxWidth()) {
                        LazyColumn(
                            state = listState,
                            contentPadding = if (activeSource.stations.size > 1) {
                                PaddingValues(bottom = 112.dp)
                            } else {
                                PaddingValues(0.dp)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 320.dp)
                                .verticalScrollbar(listState)
                        ) {
                            itemsIndexed(
                                items = activeSource.stations,
                                key = { _, station -> "${activeSource.key}:${station.StationUuid}" }
                            ) { index, station ->
                                val isStationSelected = !selectedStationUuid.isNullOrBlank() &&
                                    (station.StationUuid == selectedStationUuid)
                                ListItem(
                                    headlineContent = {
                                        Text(
                                            text = station.Name,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            fontWeight = if (isStationSelected) FontWeight.Bold else FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    supportingContent = station.Country.takeIf { it.isNotBlank() }?.let { country ->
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
                                        StationIcon(
                                            stationName = station.Name,
                                            stationUuid = station.StationUuid,
                                            iconUrl = station.IconUrl,
                                            modifier = Modifier
                                                .size(40.dp)
                                                .clearAndSetSemantics {}
                                        )
                                    },
                                    trailingContent = if (isStationSelected) {
                                        {
                                            Icon(
                                                imageVector = Icons.Filled.Check,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    } else {
                                        null
                                    },
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .then(
                                            when {
                                                activeSource.stations.size <= 1 -> Modifier
                                                index == 0 -> Modifier.focusRequester(firstStationFocusRequester)
                                                index == activeSource.stations.lastIndex -> Modifier.focusRequester(lastStationFocusRequester)
                                                else -> Modifier
                                            }
                                        )
                                        .listItemSemantics(index)
                                        .semantics { selected = isStationSelected }
                                        .clickable(role = Role.Button) { onSelect(station) },
                                    colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface)
                                )
                            }
                        }

                        if (activeSource.stations.size > 1) {
                            DialogScrollNavigationRow(
                                listState = listState,
                                firstItemFocusRequester = firstStationFocusRequester,
                                lastItemFocusRequester = lastStationFocusRequester,
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(end = 8.dp, bottom = 8.dp)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp),
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant)
            ) {
                Text(
                    text = stringResource(R.string.label_button_cancel),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    )
}
