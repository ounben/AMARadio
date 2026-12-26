package com.ounben.amaradio.alarm

import android.text.format.DateFormat
import android.util.Log
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BatteryAlert
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ounben.amaradio.R
import com.ounben.amaradio.recorder.requestRecordingNotificationPermissionIfNeeded
import com.ounben.amaradio.recorder.schedule.AccessibleTimePickerDialog
import com.ounben.amaradio.recorder.schedule.RecordingScheduleTimeCalculator
import com.ounben.amaradio.recorder.schedule.ScheduleSelectorRow
import com.ounben.amaradio.recorder.schedule.ScheduleStationPickerDialog
import com.ounben.amaradio.recorder.schedule.ScheduleWarningCard
import com.ounben.amaradio.station.DataRadioStation
import com.ounben.amaradio.ui.AmaradioAmber
import com.ounben.amaradio.ui.BindListScrollRangeAccessibility
import com.ounben.amaradio.ui.BindScrollNavigation
import com.ounben.amaradio.ui.MAX_BOTTOM_SHEET_WIDTH
import com.ounben.amaradio.ui.StationIcon
import com.ounben.amaradio.ui.adaptiveHorizontalContentPadding
import com.ounben.amaradio.ui.disableAutofillContextMenu
import com.ounben.amaradio.ui.showAppToast
import com.ounben.amaradio.ui.verticalScrollbar
import java.text.DateFormatSymbols
import java.util.Calendar
import java.util.Locale

private sealed interface AlarmEditorState {
    data object Closed : AlarmEditorState
    data class Create(val prefillStation: DataRadioStation?) : AlarmEditorState
    data class Edit(val alarm: RadioAlarm) : AlarmEditorState
}

/**
 * Dedicated full-screen alarm manager in AMARadio design.
 * Integrates with [BindScrollNavigation], shows AMARadio-styled bottom controls alongside
 * ScrollNavigationButtons, spacious alarm cards with full TalkBack announcements, and tap-to-edit.
 */
@Composable
fun RadioAlarmScreen(
    currentStation: DataRadioStation?,
    addButtonEndPadding: Dp = 132.dp,
    onBack: () -> Unit
) {
    val context = LocalContext.current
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

    val alarmManager = remember(context) { RadioAlarmManager.getInstance(context) }
    val savedAlarms by alarmManager.alarms.collectAsStateWithLifecycle()

    var canExactAlarms by remember { mutableStateOf(alarmManager.canScheduleExactAlarms()) }
    var isIgnoringBatteryOpt by remember { mutableStateOf(alarmManager.isIgnoringBatteryOptimizations()) }
    var editorState by remember { mutableStateOf<AlarmEditorState>(AlarmEditorState.Closed) }
    var alarmToDelete by remember { mutableStateOf<RadioAlarm?>(null) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        canExactAlarms = alarmManager.canScheduleExactAlarms()
        isIgnoringBatteryOpt = alarmManager.isIgnoringBatteryOptimizations()
    }

    val listState = rememberLazyListState()
    val firstItemFocusRequester = remember { FocusRequester() }
    val hasAlarms = savedAlarms.isNotEmpty()

    BindScrollNavigation(
        listState = listState,
        firstItemFocusRequester = firstItemFocusRequester,
        enabled = hasAlarms
    )
    BindListScrollRangeAccessibility(
        listState = listState,
        enabled = hasAlarms
    )

    val weekdayShortLabels = stringArrayResource(R.array.weekdays).toList()
    val errPermission = stringResource(R.string.schedule_recording_permission_title)
    val errPlayStream = stringResource(R.string.error_play_stream)

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Sub-screen Back Header (matches AboutScreen / ServerInfoScreen)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.accessibility_back),
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
                Text(
                    text = stringResource(R.string.action_alarm),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.semantics { heading() }
                )
            }

            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                val horizontalPadding = adaptiveHorizontalContentPadding(
                    availableWidth = maxWidth,
                    baseHorizontalPadding = 16.dp,
                )
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScrollbar(listState),
                    contentPadding = PaddingValues(
                        start = horizontalPadding,
                        end = horizontalPadding,
                        top = 4.dp,
                        bottom = 84.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                if (!canExactAlarms) {
                    item(key = "warn_exact_alarm") {
                        ScheduleWarningCard(
                            icon = Icons.Filled.Warning,
                            title = stringResource(R.string.schedule_recording_permission_title),
                            message = "",
                            buttonLabel = stringResource(R.string.battery_opt_open_settings),
                            isError = true,
                            onButtonClick = {
                                try {
                                    context.startActivity(alarmManager.buildExactAlarmSettingsIntent())
                                } catch (t: Throwable) {
                                    Log.e(RADIO_ALARM_TAG, "Failed opening exact alarm settings", t)
                                }
                            }
                        )
                    }
                }

                if (!isIgnoringBatteryOpt) {
                    item(key = "warn_battery_opt") {
                        ScheduleWarningCard(
                            icon = Icons.Filled.BatteryAlert,
                            title = stringResource(R.string.schedule_recording_battery_title),
                            message = stringResource(R.string.settings_disable_battery_optimization_desc),
                            buttonLabel = stringResource(R.string.battery_opt_open_settings),
                            isError = false,
                            onButtonClick = {
                                try {
                                    context.startActivity(alarmManager.buildBatteryOptimizationSettingsIntent())
                                } catch (t: Throwable) {
                                    Log.e(RADIO_ALARM_TAG, "Failed opening battery optimization settings", t)
                                }
                            }
                        )
                    }
                }

                if (!hasAlarms) {
                    item(key = "empty_alarms") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 48.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Alarm,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                                modifier = Modifier.size(64.dp)
                            )
                            Surface(
                                onClick = { editorState = AlarmEditorState.Create(currentStation) },
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surface,
                                contentColor = AmaradioAmber,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                tonalElevation = 0.dp,
                                shadowElevation = 0.dp,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .semantics { role = Role.Button }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Add,
                                        contentDescription = null,
                                        tint = AmaradioAmber,
                                        modifier = Modifier.size(24.dp)
                                    )
                                    Text(
                                        text = stringResource(R.string.action_add_alarm),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = AmaradioAmber
                                    )
                                }
                            }
                        }
                    }
                } else {
                    itemsIndexed(items = savedAlarms, key = { _, alarm -> alarm.id }) { index, alarm ->
                        RadioAlarmCard(
                            alarm = alarm,
                            is24Hour = is24Hour,
                            locale = locale,
                            weekdayShortLabels = weekdayShortLabels,
                            modifier = if (index == 0) {
                                Modifier.focusRequester(firstItemFocusRequester)
                            } else {
                                Modifier
                            },
                            onEdit = { editorState = AlarmEditorState.Edit(alarm) },
                            onToggle = { checked ->
                                when (alarmManager.setAlarmEnabled(alarm.id, checked)) {
                                    RadioAlarmManager.AlarmScheduleResult.MissingExactAlarmPermission -> {
                                        canExactAlarms = false
                                        showAppToast(context, errPermission)
                                    }

                                    is RadioAlarmManager.AlarmScheduleResult.Failure -> {
                                        showAppToast(context, errPlayStream)
                                    }

                                    else -> Unit
                                }
                            },
                            onDelete = { alarmToDelete = alarm }
                        )
                    }
                }
            }
            }
        }

        // AMARadio-style Add button matching CustomStationsTab & ScrollEdgeButton
        Surface(
            onClick = { editorState = AlarmEditorState.Create(currentStation) },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = addButtonEndPadding, bottom = 12.dp)
                .size(48.dp)
                .semantics { role = Role.Button },
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.surface,
            contentColor = AmaradioAmber,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            tonalElevation = 0.dp,
            shadowElevation = 0.dp
        ) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = stringResource(R.string.action_add_alarm),
                    modifier = Modifier.size(28.dp),
                    tint = AmaradioAmber
                )
            }
        }
    }

    when (val state = editorState) {
        AlarmEditorState.Closed -> Unit
        is AlarmEditorState.Create -> {
            RadioAlarmEditorSheet(
                initialStation = state.prefillStation,
                editingAlarm = null,
                showBatteryWarning = false,
                onDismiss = { editorState = AlarmEditorState.Closed }
            )
        }

        is AlarmEditorState.Edit -> {
            RadioAlarmEditorSheet(
                initialStation = state.alarm.toDataRadioStation(),
                editingAlarm = state.alarm,
                showBatteryWarning = false,
                onDismiss = { editorState = AlarmEditorState.Closed }
            )
        }
    }

    alarmToDelete?.let { pendingDelete ->
        RadioAlarmDeleteConfirmDialog(
            alarm = pendingDelete,
            weekdayShortLabels = weekdayShortLabels,
            locale = locale,
            onConfirm = {
                alarmManager.deleteAlarm(pendingDelete.id)
                alarmToDelete = null
            },
            onDismiss = { alarmToDelete = null }
        )
    }
}

@Composable
private fun RadioAlarmCard(
    alarm: RadioAlarm,
    is24Hour: Boolean,
    locale: Locale,
    weekdayShortLabels: List<String>,
    modifier: Modifier = Modifier,
    onEdit: () -> Unit,
    onToggle: (Boolean) -> Unit,
    onDelete: () -> Unit
) {
    val alarmLabel = stringResource(R.string.action_alarm)
    val editLabel = stringResource(R.string.action_edit)
    val deleteLabel = stringResource(R.string.action_delete)
    val repeatLabel = stringResource(R.string.image_button_repeat)

    val clockText = remember(alarm.hour, alarm.minute, is24Hour, locale) {
        RecordingScheduleTimeCalculator.formatClockTime(alarm.hour, alarm.minute, is24Hour, locale)
    }
    val scheduleDetail = remember(alarm, weekdayShortLabels, locale) {
        RadioAlarmTimeCalculator.formatAlarmScheduleDetail(alarm, weekdayShortLabels, locale)
    }
    val scheduleAccessibility = remember(alarm, repeatLabel, locale) {
        RadioAlarmTimeCalculator.formatAlarmScheduleAccessibility(alarm, repeatLabel, locale)
    }
    val timeSummaryDesc = "$clockText, $scheduleAccessibility, ${alarm.stationName}"
    val switchDesc = "$alarmLabel: $clockText, ${alarm.stationName}"
    val stationEditDesc = "${alarm.stationName}, $clockText"
    val deleteDesc = "$deleteLabel: $clockText, ${alarm.stationName}"
    val contentColor = if (alarm.enabled) {
        MaterialTheme.colorScheme.onSurface
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(
            width = 1.dp,
            color = MaterialTheme.colorScheme.outline
        ),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Row 1: Large bold alarm time + schedule badge on the left, Switch cleanly on the right
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .semantics(mergeDescendants = true) {
                            contentDescription = timeSummaryDesc
                        }
                        .clickable(
                            role = Role.Button,
                            onClickLabel = editLabel,
                            onClick = onEdit
                        )
                ) {
                    Text(
                        text = clockText,
                        style = MaterialTheme.typography.displaySmall,
                        fontWeight = FontWeight.Bold,
                        color = if (alarm.enabled) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = if (alarm.isRepeating) Icons.Default.Repeat else Icons.Default.Event,
                            contentDescription = null,
                            tint = contentColor,
                            modifier = Modifier.size(24.dp)
                        )
                        Text(
                            text = scheduleDetail,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = contentColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Spacer(modifier = Modifier.width(12.dp))

                Switch(
                    checked = alarm.enabled,
                    onCheckedChange = onToggle,
                    modifier = Modifier.semantics {
                        contentDescription = switchDesc
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.Black,
                        checkedTrackColor = AmaradioAmber
                    )
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))

            // Row 2: Station icon + name + visual Edit icon (tap to edit) on the left, Delete on the right
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .semantics(mergeDescendants = true) {
                            contentDescription = stationEditDesc
                        }
                        .clickable(
                            role = Role.Button,
                            onClickLabel = editLabel,
                            onClick = onEdit
                        ),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StationIcon(
                        stationName = alarm.stationName,
                        stationUuid = alarm.stationUuid,
                        iconUrl = alarm.iconUrl,
                        cornerRadius = 8.dp,
                        modifier = Modifier
                            .size(34.dp)
                            .clearAndSetSemantics {}
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = alarm.stationName,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = contentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Icon(
                        imageVector = Icons.Default.Edit,
                        contentDescription = null,
                        tint = contentColor,
                        modifier = Modifier
                            .size(24.dp)
                            .clearAndSetSemantics {}
                    )
                }

                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        painter = painterResource(R.drawable.delete_24),
                        contentDescription = deleteDesc,
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
        }
    }
}

/**
 * Full-width Material 3 bottom sheet for creating a new radio alarm or editing an existing one.
 * Used both from [RadioAlarmScreen] and directly from StationOptionsDialog.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RadioAlarmEditorSheet(
    initialStation: DataRadioStation?,
    editingAlarm: RadioAlarm? = null,
    showBatteryWarning: Boolean = true,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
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

    val alarmManager = remember(context) { RadioAlarmManager.getInstance(context) }

    var canExactAlarms by remember { mutableStateOf(alarmManager.canScheduleExactAlarms()) }
    var isIgnoringBatteryOpt by remember { mutableStateOf(alarmManager.isIgnoringBatteryOptimizations()) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        canExactAlarms = alarmManager.canScheduleExactAlarms()
        isIgnoringBatteryOpt = alarmManager.isIgnoringBatteryOptimizations()
    }

    val initialSelection = remember(editingAlarm) {
        val defaultSelection = RadioAlarmTimeCalculator.defaultSelection()
        if (editingAlarm == null) {
            defaultSelection
        } else {
            val now = System.currentTimeMillis()
            val oneShotDateUtc = if (!editingAlarm.isRepeating) {
                val baseMs = if (editingAlarm.nextTriggerTimeMs > (now + RadioAlarmTimeCalculator.MIN_LEAD_TIME_MS)) {
                    editingAlarm.nextTriggerTimeMs
                } else {
                    RadioAlarmTimeCalculator.computeNextOneShotOccurrenceMs(
                        hour = editingAlarm.hour,
                        minute = editingAlarm.minute,
                        nowMs = now
                    )
                }
                RadioAlarmTimeCalculator.dateUtcMillisFromLocalTimestamp(baseMs)
            } else {
                defaultSelection.dateUtcMillis
            }
            AlarmDefaultSelection(
                dateUtcMillis = oneShotDateUtc,
                hour = editingAlarm.hour,
                minute = editingAlarm.minute
            )
        }
    }

    var selectedStation by remember(editingAlarm?.id, initialStation) {
        mutableStateOf(editingAlarm?.toDataRadioStation() ?: initialStation)
    }
    var selectedDateUtcMillis by remember(editingAlarm?.id) {
        mutableLongStateOf(
            initialSelection.dateUtcMillis.coerceAtLeast(
                RecordingScheduleTimeCalculator.todayUtcMidnightMillis()
            )
        )
    }
    var alarmHour by remember(editingAlarm?.id) {
        mutableIntStateOf(initialSelection.hour)
    }
    var alarmMinute by remember(editingAlarm?.id) {
        mutableIntStateOf(initialSelection.minute)
    }
    var repeatDays by remember(editingAlarm?.id) {
        mutableStateOf(editingAlarm?.repeatDays ?: emptySet())
    }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    var showStationPicker by remember { mutableStateOf(false) }
    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    val weekdayShortLabels = stringArrayResource(R.array.weekdays).toList()
    val weekdayFullNames = remember(locale) {
        try {
            DateFormatSymbols.getInstance(locale).weekdays
        } catch (_: Throwable) {
            emptyArray()
        }
    }
    val firstDayOfWeek = remember(locale) { Calendar.getInstance(locale).firstDayOfWeek }
    val orderedWeekdays = remember(firstDayOfWeek) {
        RadioAlarmTimeCalculator.orderedWeekdays(firstDayOfWeek)
    }

    val errNoStation = stringResource(R.string.schedule_recording_error_no_station)
    val errInvalidStation = stringResource(R.string.error_stream_url)
    val errPastTime = stringResource(R.string.schedule_recording_error_past_time)
    val errPermission = stringResource(R.string.schedule_recording_permission_title)
    val errPlayStream = stringResource(R.string.error_play_stream)

    val startDateLabel = stringResource(R.string.label_start_date)
    val startTimeLabel = stringResource(R.string.label_start_time)

    val formattedDate = remember(selectedDateUtcMillis, locale) {
        RecordingScheduleTimeCalculator.formatDateUtc(selectedDateUtcMillis, locale)
    }
    val accessibleStartDate = remember(selectedDateUtcMillis, locale) {
        RecordingScheduleTimeCalculator.formatAccessibleDateUtc(selectedDateUtcMillis, locale)
    }
    val formattedTime = remember(alarmHour, alarmMinute, is24Hour, locale) {
        RecordingScheduleTimeCalculator.formatClockTime(alarmHour, alarmMinute, is24Hour, locale)
    }
    val isRepeating = repeatDays.isNotEmpty()
    val isOneShotStartInPast = !isRepeating && RecordingScheduleTimeCalculator.isStartInPast(
        selectedDateUtcMillis = selectedDateUtcMillis,
        startHour = alarmHour,
        startMinute = alarmMinute
    )
    val displayedError = errorMessage ?: if (isOneShotStartInPast) errPastTime else null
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
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(top = 16.dp, bottom = 16.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Sheet Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(
                        if (editingAlarm != null) R.string.action_edit else R.string.action_add_alarm
                    ),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .weight(1f)
                        .semantics { heading() }
                )
                if (editingAlarm != null) {
                    IconButton(
                        onClick = { showDeleteConfirm = true },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.delete_24),
                            contentDescription = stringResource(R.string.action_delete),
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = stringResource(R.string.accessibility_close),
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }

            if (!canExactAlarms) {
                ScheduleWarningCard(
                    icon = Icons.Filled.Warning,
                    title = stringResource(R.string.schedule_recording_permission_title),
                    message = "",
                    buttonLabel = stringResource(R.string.battery_opt_open_settings),
                    isError = true,
                    onButtonClick = {
                        try {
                            context.startActivity(alarmManager.buildExactAlarmSettingsIntent())
                        } catch (t: Throwable) {
                            Log.e(RADIO_ALARM_TAG, "Failed opening exact alarm settings", t)
                        }
                    }
                )
            }

            if (showBatteryWarning && !isIgnoringBatteryOpt) {
                ScheduleWarningCard(
                    icon = Icons.Filled.BatteryAlert,
                    title = stringResource(R.string.schedule_recording_battery_title),
                    message = stringResource(R.string.settings_disable_battery_optimization_desc),
                    buttonLabel = stringResource(R.string.battery_opt_open_settings),
                    isError = false,
                    onButtonClick = {
                        try {
                            context.startActivity(alarmManager.buildBatteryOptimizationSettingsIntent())
                        } catch (t: Throwable) {
                            Log.e(RADIO_ALARM_TAG, "Failed opening battery optimization settings", t)
                        }
                    }
                )
            }

            // Station Selector
            val activeSelectedStation = selectedStation
            ScheduleSelectorRow(
                icon = Icons.Default.Radio,
                label = stringResource(R.string.label_station),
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
                                .size(34.dp)
                                .clearAndSetSemantics {}
                        )
                    }
                },
                onClick = {
                    errorMessage = null
                    showStationPicker = true
                }
            )

            // Start Date Selector (disabled when weekly repeat is active; full weekday announced to TalkBack)
            ScheduleSelectorRow(
                icon = Icons.Default.Event,
                label = startDateLabel,
                value = formattedDate,
                accessibleValue = accessibleStartDate,
                enabled = !isRepeating,
                disabledContentDescription = stringResource(R.string.accessibility_date_disabled_repeat),
                onClick = {
                    errorMessage = null
                    showDatePicker = true
                }
            )

            // Start Time Selector
            ScheduleSelectorRow(
                icon = Icons.Default.Schedule,
                label = startTimeLabel,
                value = formattedTime,
                valueColor = AmaradioAmber,
                onClick = {
                    errorMessage = null
                    showTimePicker = true
                }
            )

            // Direct Weekday Repeat Selector (Material 3 FilterChips with >= 48dp touch targets)
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics(mergeDescendants = true) {},
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = if (isRepeating) Icons.Default.Repeat else Icons.Default.Event,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(22.dp)
                        )
                        Text(
                            text = stringResource(R.string.image_button_repeat),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Text(
                        text = if (isRepeating) {
                            RadioAlarmTimeCalculator.formatWeekdaySummary(
                                repeatDays = repeatDays,
                                weekdayLabels = weekdayShortLabels,
                                firstDayOfWeek = firstDayOfWeek
                            )
                        } else {
                            stringResource(R.string.image_button_dont_repeat)
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isRepeating) AmaradioAmber else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    orderedWeekdays.forEach { dayOfWeek ->
                        val isDaySelected = dayOfWeek in repeatDays
                        val shortLabel = weekdayShortLabels.getOrNull(dayOfWeek - 1).orEmpty()
                        val fullName = weekdayFullNames.getOrNull(dayOfWeek)
                            ?.takeIf { it.isNotBlank() }
                            ?: shortLabel
                        FilterChip(
                            selected = isDaySelected,
                            onClick = {
                                errorMessage = null
                                repeatDays = if (isDaySelected) {
                                    repeatDays - dayOfWeek
                                } else {
                                    repeatDays + dayOfWeek
                                }
                            },
                            label = {
                                Text(
                                    text = shortLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.clearAndSetSemantics {}
                                )
                            },
                            shape = RoundedCornerShape(8.dp),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = isDaySelected,
                                borderColor = MaterialTheme.colorScheme.outline,
                                selectedBorderColor = AmaradioAmber,
                                borderWidth = 1.dp,
                                selectedBorderWidth = 1.dp
                            ),
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = MaterialTheme.colorScheme.surface,
                                labelColor = MaterialTheme.colorScheme.onSurface,
                                selectedContainerColor = AmaradioAmber,
                                selectedLabelColor = Color.Black
                            ),
                            horizontalArrangement = Arrangement.Center,
                            contentPadding = PaddingValues(horizontal = 4.dp),
                            modifier = Modifier
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .semantics {
                                    contentDescription = fullName
                                }
                        )
                    }
                }
            }

            if (displayedError != null) {
                Text(
                    text = displayedError,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier
                        .padding(horizontal = 4.dp)
                        .semantics {
                            liveRegion = LiveRegionMode.Polite
                        }
                )
            }

            // Bottom Action Buttons (AMARadio 8dp shape)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Text(
                        text = stringResource(R.string.label_button_cancel),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Button(
                    onClick = {
                        try {
                            val station = selectedStation
                            if (station == null) {
                                errorMessage = errNoStation
                                return@Button
                            }
                            if (!alarmManager.canScheduleExactAlarms()) {
                                canExactAlarms = false
                                errorMessage = errPermission
                                return@Button
                            }
                            requestRecordingNotificationPermissionIfNeeded(context)
                            when (
                                val result = alarmManager.scheduleAlarm(
                                    station = station,
                                    selectedDateUtcMillis = selectedDateUtcMillis,
                                    hour = alarmHour,
                                    minute = alarmMinute,
                                    repeatDays = repeatDays,
                                    existingAlarmId = editingAlarm?.id
                                )
                            ) {
                                is RadioAlarmManager.AlarmScheduleResult.Success -> {
                                    errorMessage = null
                                    val summary = RadioAlarmTimeCalculator.formatAlarmSummary(
                                        context = context,
                                        alarm = result.alarm,
                                        weekdayLabels = weekdayShortLabels,
                                        locale = locale
                                    )
                                    showAppToast(context, "${station.Name} ($summary)")
                                    onDismiss()
                                }

                                is RadioAlarmManager.AlarmScheduleResult.ValidationFailed -> {
                                    errorMessage = when (result.error) {
                                        AlarmValidationError.PAST_TIME -> errPastTime
                                    }
                                }

                                RadioAlarmManager.AlarmScheduleResult.MissingExactAlarmPermission -> {
                                    canExactAlarms = false
                                    errorMessage = errPermission
                                }

                                RadioAlarmManager.AlarmScheduleResult.InvalidStation -> {
                                    errorMessage = errInvalidStation
                                }

                                is RadioAlarmManager.AlarmScheduleResult.Failure -> {
                                    errorMessage = errPlayStream
                                }
                            }
                        } catch (t: Throwable) {
                            Log.e(RADIO_ALARM_TAG, "Alarm save button failed", t)
                            errorMessage = errPlayStream
                        }
                    },
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AmaradioAmber,
                        contentColor = Color.Black
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                ) {
                    Text(
                        text = stringResource(R.string.action_save),
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }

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
        val todayUtcMillis = remember { RecordingScheduleTimeCalculator.todayUtcMidnightMillis() }
        val currentYear = remember { Calendar.getInstance()[Calendar.YEAR] }
        val selectableDates = remember(todayUtcMillis, currentYear) {
            object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean =
                    utcTimeMillis >= todayUtcMillis

                override fun isSelectableYear(year: Int): Boolean =
                    year >= currentYear
            }
        }
        val datePickerState = rememberDatePickerState(
            initialSelectedDateMillis = selectedDateUtcMillis.coerceAtLeast(todayUtcMillis),
            yearRange = currentYear..(currentYear + 5),
            selectableDates = selectableDates
        )
        val datePickerColors = DatePickerDefaults.colors(
            containerColor = MaterialTheme.colorScheme.surface,
            titleContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            headlineContentColor = MaterialTheme.colorScheme.onSurface,
            weekdayContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            subheadContentColor = MaterialTheme.colorScheme.onSurface,
            navigationContentColor = MaterialTheme.colorScheme.onSurface,
            yearContentColor = MaterialTheme.colorScheme.onSurface,
            disabledYearContentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.32f),
            currentYearContentColor = AmaradioAmber,
            selectedYearContentColor = Color.Black,
            disabledSelectedYearContentColor = Color.Black.copy(alpha = 0.38f),
            selectedYearContainerColor = AmaradioAmber,
            disabledSelectedYearContainerColor = AmaradioAmber.copy(alpha = 0.38f),
            dayContentColor = MaterialTheme.colorScheme.onSurface,
            disabledDayContentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.32f),
            selectedDayContentColor = Color.Black,
            disabledSelectedDayContentColor = Color.Black.copy(alpha = 0.38f),
            selectedDayContainerColor = AmaradioAmber,
            disabledSelectedDayContainerColor = AmaradioAmber.copy(alpha = 0.38f),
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
        val candidateDateMillis = datePickerState.selectedDateMillis
        val isCandidateDateValid = candidateDateMillis != null && candidateDateMillis >= todayUtcMillis
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            tonalElevation = 0.dp,
            colors = datePickerColors,
            confirmButton = {
                TextButton(
                    onClick = {
                        if (candidateDateMillis != null && candidateDateMillis >= todayUtcMillis) {
                            selectedDateUtcMillis = candidateDateMillis
                            errorMessage = null
                        }
                        showDatePicker = false
                    },
                    enabled = isCandidateDateValid,
                    modifier = Modifier.heightIn(min = 48.dp),
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = AmaradioAmber,
                        disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                    )
                ) {
                    Text(
                        text = stringResource(R.string.action_ok),
                        fontWeight = FontWeight.Bold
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
                modifier = Modifier.disableAutofillContextMenu(),
                colors = datePickerColors
            )
        }
    }

    if (showTimePicker) {
        AccessibleTimePickerDialog(
            title = startTimeLabel,
            initialHour = alarmHour,
            initialMinute = alarmMinute,
            is24Hour = is24Hour,
            validateTime = if (!isRepeating) {
                { hour, minute ->
                    if (RecordingScheduleTimeCalculator.isStartInPast(selectedDateUtcMillis, hour, minute)) {
                        errPastTime
                    } else {
                        null
                    }
                }
            } else {
                null
            },
            onConfirm = { h, m ->
                alarmHour = h
                alarmMinute = m
                errorMessage = null
                showTimePicker = false
            },
            onDismiss = { showTimePicker = false }
        )
    }

    if (showDeleteConfirm && editingAlarm != null) {
        RadioAlarmDeleteConfirmDialog(
            alarm = editingAlarm,
            weekdayShortLabels = weekdayShortLabels,
            locale = locale,
            onConfirm = {
                alarmManager.deleteAlarm(editingAlarm.id)
                showDeleteConfirm = false
                onDismiss()
            },
            onDismiss = { showDeleteConfirm = false }
        )
    }
}

@Composable
private fun RadioAlarmDeleteConfirmDialog(
    alarm: RadioAlarm,
    weekdayShortLabels: List<String>,
    locale: Locale,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val deleteRedColor = MaterialTheme.colorScheme.error
    val summary = remember(alarm, weekdayShortLabels, locale) {
        RadioAlarmTimeCalculator.formatAlarmSummary(
            context = context,
            alarm = alarm,
            weekdayLabels = weekdayShortLabels,
            locale = locale
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        title = {
            Text(
                text = stringResource(R.string.action_delete),
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
        },
        text = {
            Text(
                text = "${alarm.stationName} ($summary)",
                color = MaterialTheme.colorScheme.onSurface
            )
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                modifier = Modifier.heightIn(min = 48.dp),
                colors = ButtonDefaults.textButtonColors(contentColor = deleteRedColor)
            ) {
                Text(
                    text = stringResource(R.string.yes),
                    fontWeight = FontWeight.Bold,
                    color = deleteRedColor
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
                    text = stringResource(R.string.no),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    )
}
