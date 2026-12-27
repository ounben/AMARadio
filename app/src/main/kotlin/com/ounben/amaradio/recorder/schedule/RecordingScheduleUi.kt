package com.ounben.amaradio.recorder.schedule

import android.text.format.DateFormat
import android.util.Log
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.BatteryAlert
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.TimeInputDefaults
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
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
import com.ounben.amaradio.ui.BindScrollNavigation
import com.ounben.amaradio.ui.DialogScrollNavigationRow
import com.ounben.amaradio.ui.MAX_BOTTOM_SHEET_WIDTH
import com.ounben.amaradio.ui.MAX_DIALOG_WIDTH
import com.ounben.amaradio.ui.StationIcon
import com.ounben.amaradio.ui.adaptiveHorizontalContentPadding
import com.ounben.amaradio.ui.amaradioFocusHover
import com.ounben.amaradio.ui.disableAutofillContextMenu
import com.ounben.amaradio.ui.listItemSemantics
import com.ounben.amaradio.ui.showAppToast
import com.ounben.amaradio.ui.verticalScrollbar
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.DateFormatSymbols
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.time.Duration.Companion.milliseconds

/**
 * Optional navigation hook provided by MainScreen so RecordButtonWithTimer in the top bar
 * and players can navigate directly to [RecordingScheduleScreen].
 */
val LocalOpenScheduledRecordings = compositionLocalOf<(() -> Unit)?> { null }

private sealed interface ScheduleEditorState {
    data object Closed : ScheduleEditorState
    data class Create(val prefillStation: DataRadioStation?) : ScheduleEditorState
    data class Edit(val schedule: RecordingSchedule) : ScheduleEditorState
}

/**
 * Dedicated full-screen scheduled recordings manager matching RadioAlarmScreen in AMARadio design.
 * Integrates with [BindScrollNavigation], shows AMARadio-styled bottom controls alongside
 * ScrollNavigationButtons, spacious cards with full TalkBack announcements, tap-to-edit,
 * and delete confirmation dialogs.
 */
@Composable
fun RecordingScheduleScreen(
    currentStation: DataRadioStation?,
    addButtonEndPadding: Dp = 132.dp,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val isRecorderEnabled = remember(context) { isRecordingFeatureEnabled(context) }
    if (!isRecorderEnabled) {
        LaunchedEffect(Unit) { onBack() }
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
    var editorState by remember { mutableStateOf<ScheduleEditorState>(ScheduleEditorState.Closed) }
    var scheduleToDelete by remember { mutableStateOf<RecordingSchedule?>(null) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        canExactAlarms = scheduleManager.canScheduleExactAlarms()
        isIgnoringBatteryOpt = scheduleManager.isIgnoringBatteryOptimizations()
        scheduleManager.pruneExpiredOneShotSchedules()
    }

    LaunchedEffect(upcomingSchedules) {
        scheduleManager.pruneExpiredOneShotSchedules()
        val now = System.currentTimeMillis()
        val nextElapsedAtMs = upcomingSchedules
            .asSequence()
            .filter { !it.isRepeating && !it.enabled && it.startTimeMs > now }
            .minOfOrNull { it.startTimeMs }
        if (nextElapsedAtMs != null) {
            delay(((nextElapsedAtMs - now).coerceAtLeast(0L) + 1_000L).milliseconds)
            scheduleManager.pruneExpiredOneShotSchedules()
        }
    }

    val listState = rememberLazyListState()
    val firstItemFocusRequester = remember { FocusRequester() }
    val hasItems = upcomingSchedules.isNotEmpty() || failedSchedules.isNotEmpty()

    BindScrollNavigation(
        listState = listState,
        firstItemFocusRequester = firstItemFocusRequester,
        enabled = hasItems
    )
    BindListScrollRangeAccessibility(
        listState = listState,
        enabled = hasItems
    )

    val weekdayShortLabels = stringArrayResource(R.array.weekdays).toList()
    val cancelledToast = stringResource(R.string.schedule_recording_cancelled)
    val errPermission = stringResource(R.string.schedule_recording_permission_title)
    val errGeneric = stringResource(R.string.schedule_recording_error_failed)

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Sub-screen Back Header (matches RadioAlarmScreen / AboutScreen)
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
                    text = stringResource(R.string.action_schedule_recording),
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
                }

                if (!isIgnoringBatteryOpt) {
                    item(key = "warn_battery_opt") {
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
                }

                if (!hasItems) {
                    item(key = "empty_schedules") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 48.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Schedule,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                                modifier = Modifier.size(64.dp)
                            )
                            Surface(
                                onClick = { editorState = ScheduleEditorState.Create(currentStation) },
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
                                        text = stringResource(R.string.action_schedule_recording),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = AmaradioAmber
                                    )
                                }
                            }
                        }
                    }
                } else {
                    if (upcomingSchedules.isNotEmpty()) {
                        itemsIndexed(items = upcomingSchedules, key = { _, item -> item.id }) { index, item ->
                            RecordingScheduleCard(
                                schedule = item,
                                is24Hour = is24Hour,
                                locale = locale,
                                weekdayShortLabels = weekdayShortLabels,
                                modifier = if (index == 0) {
                                    Modifier.focusRequester(firstItemFocusRequester)
                                } else {
                                    Modifier
                                },
                                onEdit = { editorState = ScheduleEditorState.Edit(item) },
                                onToggle = { checked ->
                                    when (scheduleManager.setScheduleEnabled(item.id, checked)) {
                                        RecordingScheduleManager.ScheduleResult.MissingExactAlarmPermission -> {
                                            canExactAlarms = false
                                            showAppToast(context, errPermission)
                                        }

                                        is RecordingScheduleManager.ScheduleResult.ValidationFailed,
                                        is RecordingScheduleManager.ScheduleResult.Failure -> {
                                            showAppToast(context, errGeneric)
                                        }

                                        else -> Unit
                                    }
                                },
                                onDelete = { scheduleToDelete = item }
                            )
                        }
                    }

                    if (failedSchedules.isNotEmpty()) {
                        if (upcomingSchedules.isNotEmpty()) {
                            item(key = "failed_divider") {
                                HorizontalDivider(
                                    modifier = Modifier.padding(vertical = 4.dp),
                                    color = MaterialTheme.colorScheme.outline
                                )
                            }
                        }
                        item(key = "failed_header") {
                            FailedScheduledRecordingsHeader(
                                count = failedSchedules.size,
                                onClearAll = { scheduleManager.clearFailures() }
                            )
                        }
                        itemsIndexed(
                            items = failedSchedules,
                            key = { _, failure -> "failed_${failure.id}" }
                        ) { index, failure ->
                            FailedScheduledRecordingCard(
                                failure = failure,
                                locale = locale,
                                onDismiss = { scheduleManager.dismissFailure(failure.id) },
                                modifier = if (upcomingSchedules.isEmpty() && index == 0) {
                                    Modifier.focusRequester(firstItemFocusRequester)
                                } else {
                                    Modifier
                                }
                            )
                        }
                    }
                }
            }
            }
        }

        // AMARadio-style Add button matching RadioAlarmScreen / CustomStationsTab / ScrollEdgeButton
        Surface(
            onClick = { editorState = ScheduleEditorState.Create(currentStation) },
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
                    contentDescription = stringResource(R.string.action_schedule_recording),
                    modifier = Modifier.size(28.dp),
                    tint = AmaradioAmber
                )
            }
        }
    }

    when (val state = editorState) {
        ScheduleEditorState.Closed -> Unit
        is ScheduleEditorState.Create -> {
            RecordingScheduleEditorSheet(
                initialStation = state.prefillStation,
                editingSchedule = null,
                showBatteryWarning = false,
                onDismiss = { editorState = ScheduleEditorState.Closed }
            )
        }

        is ScheduleEditorState.Edit -> {
            RecordingScheduleEditorSheet(
                initialStation = state.schedule.toDataRadioStation(),
                editingSchedule = state.schedule,
                showBatteryWarning = false,
                onDismiss = { editorState = ScheduleEditorState.Closed }
            )
        }
    }

    scheduleToDelete?.let { pendingDelete ->
        RecordingScheduleDeleteConfirmDialog(
            schedule = pendingDelete,
            weekdayShortLabels = weekdayShortLabels,
            locale = locale,
            onConfirm = {
                try {
                    if (scheduleManager.cancelSchedule(pendingDelete.id)) {
                        showAppToast(context, cancelledToast)
                    }
                } catch (t: Throwable) {
                    Log.e(RECORDING_SCHEDULE_TAG, "Failed cancelling item ${pendingDelete.id}", t)
                }
                scheduleToDelete = null
            },
            onDismiss = { scheduleToDelete = null }
        )
    }
}

@Composable
private fun RecordingScheduleCard(
    schedule: RecordingSchedule,
    is24Hour: Boolean,
    locale: Locale,
    weekdayShortLabels: List<String>,
    modifier: Modifier = Modifier,
    onEdit: () -> Unit,
    onToggle: (Boolean) -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    val scheduleLabel = stringResource(R.string.action_schedule_recording)
    val editLabel = stringResource(R.string.action_edit)
    val deleteLabel = stringResource(R.string.action_delete)
    val repeatLabel = stringResource(R.string.image_button_repeat)
    val playAudioLabel = stringResource(R.string.label_play_audio)
    val deviceEquivalentTemplate = stringResource(R.string.schedule_recording_tz_device_equivalent)

    val scheduleTimeZone = remember(schedule.timeZoneId) {
        schedule.effectiveTimeZone()
    }
    val isCustomTimeZone = remember(schedule.timeZoneId) {
        schedule.hasCustomTimeZone && !RecordingScheduleTimeZoneHelper.isSameTimeZone(schedule.timeZoneId)
    }
    val weekdayFullNames = remember(locale) {
        try {
            DateFormatSymbols.getInstance(locale).weekdays
        } catch (_: Throwable) {
            emptyArray()
        }
    }

    val clockRange = remember(schedule, is24Hour, locale, scheduleTimeZone) {
        val startHm = schedule.effectiveStartHourMinute(scheduleTimeZone)
        val endHm = schedule.effectiveEndHourMinute(scheduleTimeZone)
        val startClock = RecordingScheduleTimeCalculator.formatClockTime(startHm.first, startHm.second, is24Hour, locale)
        val endClock = RecordingScheduleTimeCalculator.formatClockTime(endHm.first, endHm.second, is24Hour, locale)
        "$startClock – $endClock"
    }

    val scheduleDetail = remember(schedule, weekdayShortLabels, locale, scheduleTimeZone) {
        RecordingScheduleTimeCalculator.formatScheduleDetail(schedule, weekdayShortLabels, locale, scheduleTimeZone)
    }
    val durationText = remember(schedule.durationMs, locale) {
        formatAccessibleDuration(schedule.durationMs, locale)
    }
    val tzShortLabel = remember(schedule.timeZoneId, schedule.startTimeMs, isCustomTimeZone) {
        if (isCustomTimeZone) {
            RecordingScheduleTimeZoneHelper.formatShortLabel(
                timeZoneId = schedule.timeZoneId,
                atMillis = schedule.startTimeMs
            )
        } else {
            null
        }
    }
    val localConversion = remember(
        schedule.startTimeMs,
        schedule.endTimeMs,
        schedule.isRepeating,
        schedule.repeatDays,
        scheduleTimeZone,
        isCustomTimeZone,
        is24Hour,
        locale,
        weekdayShortLabels
    ) {
        if (isCustomTimeZone) {
            RecordingScheduleTimeZoneHelper.formatDeviceLocalWindow(
                startTimeMs = schedule.startTimeMs,
                endTimeMs = schedule.endTimeMs,
                isRepeating = schedule.isRepeating,
                scheduleTimeZone = scheduleTimeZone,
                is24Hour = is24Hour,
                locale = locale,
                repeatDays = schedule.repeatDays,
                weekdayShortLabels = weekdayShortLabels,
                weekdayFullNames = weekdayFullNames
            )
        } else {
            null
        }
    }
    val accessibleWindow = remember(schedule, repeatLabel, locale, scheduleTimeZone) {
        RecordingScheduleTimeCalculator.formatScheduleAccessibility(
            context = context,
            schedule = schedule,
            repeatPrefix = repeatLabel,
            locale = locale,
            timeZone = scheduleTimeZone
        )
    }
    val timeSummaryDesc = buildString {
        append(accessibleWindow)
        if (localConversion != null) {
            append(", ")
            append(
                try {
                    String.format(locale, deviceEquivalentTemplate, localConversion.accessibleText)
                } catch (_: Throwable) {
                    localConversion.accessibleText
                }
            )
        }
        append(", $durationText, ${schedule.stationName}")
        if (schedule.playAudio) {
            append(", $playAudioLabel")
        }
    }
    val switchDesc = if (tzShortLabel != null) {
        "$scheduleLabel: $clockRange, $tzShortLabel, ${schedule.stationName}"
    } else {
        "$scheduleLabel: $clockRange, ${schedule.stationName}"
    }
    val stationEditDesc = "${schedule.stationName}, $clockRange"
    val deleteDesc = "$deleteLabel: $clockRange, ${schedule.stationName}"
    val contentColor = if (schedule.enabled) {
        MaterialTheme.colorScheme.onSurface
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Row 1: Large bold time window + repeat/date & duration on left, Switch on right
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
                        text = clockRange,
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = contentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = if (schedule.isRepeating) Icons.Default.Repeat else Icons.Default.Event,
                            contentDescription = null,
                            tint = contentColor,
                            modifier = Modifier.size(24.dp)
                        )
                        Text(
                            text = "$scheduleDetail · $durationText",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = contentColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (schedule.playAudio) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                                contentDescription = null,
                                tint = if (schedule.enabled) AmaradioAmber else contentColor,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    if (tzShortLabel != null) {
                        Spacer(modifier = Modifier.height(4.dp))
                        val tzInfoLine = if (localConversion != null) {
                            val localPart = try {
                                String.format(locale, deviceEquivalentTemplate, localConversion.visualText)
                            } catch (_: Throwable) {
                                localConversion.visualText
                            }
                            "$tzShortLabel · $localPart"
                        } else {
                            tzShortLabel
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Public,
                                contentDescription = null,
                                tint = if (schedule.enabled) AmaradioAmber else contentColor,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = tzInfoLine,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                color = if (schedule.enabled) AmaradioAmber else contentColor,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.width(12.dp))

                Switch(
                    checked = schedule.enabled,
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

            // Row 2: Station icon + name + Edit icon (tap to edit) on left, Delete icon on right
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
                        stationName = schedule.stationName,
                        stationUuid = schedule.stationUuid,
                        iconUrl = schedule.iconUrl,
                        cornerRadius = 8.dp,
                        modifier = Modifier
                            .size(34.dp)
                            .clearAndSetSemantics {}
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = schedule.stationName,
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
 * Full-width Material 3 bottom sheet for creating a new scheduled recording or editing an existing one.
 * Uses standard Material 3 DatePicker (with SelectableDates blocking past dates), accessible TimeInput/TimePicker,
 * and Duration presets + custom duration input with live-announced calculated end date/time.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecordingScheduleEditorSheet(
    initialStation: DataRadioStation?,
    editingSchedule: RecordingSchedule? = null,
    showBatteryWarning: Boolean = true,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val isRecorderEnabled = remember(context) { isRecordingFeatureEnabled(context) }
    if (!isRecorderEnabled) {
        LaunchedEffect(Unit) { onDismiss() }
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
    val recordingStorageGate = com.ounben.amaradio.recorder.rememberRecordingStorageGate()

    var canExactAlarms by remember { mutableStateOf(scheduleManager.canScheduleExactAlarms()) }
    var isIgnoringBatteryOpt by remember { mutableStateOf(scheduleManager.isIgnoringBatteryOptimizations()) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        canExactAlarms = scheduleManager.canScheduleExactAlarms()
        isIgnoringBatteryOpt = scheduleManager.isIgnoringBatteryOptimizations()
    }

    val initialSelection = remember(editingSchedule) {
        val initialTz = editingSchedule?.effectiveTimeZone() ?: TimeZone.getDefault()
        val defaultSelection = RecordingScheduleTimeCalculator.defaultSelection(timeZone = initialTz)
        if (editingSchedule == null) {
            defaultSelection
        } else {
            val startHm = editingSchedule.effectiveStartHourMinute(initialTz)
            val endHm = editingSchedule.effectiveEndHourMinute(initialTz)
            val now = System.currentTimeMillis()
            val oneShotDateUtc = if (!editingSchedule.isRepeating) {
                val baseMs = if (editingSchedule.startTimeMs > now + RecordingScheduleTimeCalculator.MIN_LEAD_TIME_MS) {
                    editingSchedule.startTimeMs
                } else {
                    RecordingScheduleTimeCalculator.computeNextOneShotWindow(
                        startHour = startHm.first,
                        startMinute = startHm.second,
                        endHour = endHm.first,
                        endMinute = endHm.second,
                        nowMs = now,
                        timeZone = initialTz
                    ).startTimeMs
                }
                RecordingScheduleTimeCalculator.dateUtcMillisFromLocalTimestamp(baseMs, timeZone = initialTz)
            } else {
                defaultSelection.dateUtcMillis
            }
            DefaultScheduleSelection(
                dateUtcMillis = oneShotDateUtc,
                startHour = startHm.first,
                startMinute = startHm.second,
                endHour = endHm.first,
                endMinute = endHm.second
            )
        }
    }

    val initialDurationMinutes = remember(editingSchedule?.id) {
        editingSchedule?.let { RecordingScheduleTimeCalculator.durationMinutesOf(it) }
            ?: RecordingScheduleTimeCalculator.DEFAULT_DURATION_MINUTES
    }

    var selectedStation by remember(editingSchedule?.id, initialStation) {
        mutableStateOf(editingSchedule?.toDataRadioStation() ?: initialStation)
    }
    var selectedTimeZoneId by remember(editingSchedule?.id) {
        mutableStateOf(editingSchedule?.timeZoneId)
    }
    val activeTimeZone = remember(selectedTimeZoneId) {
        RecordingScheduleTimeZoneHelper.resolveTimeZone(selectedTimeZoneId)
    }
    var selectedDateUtcMillis by remember(editingSchedule?.id) {
        val initialTz = editingSchedule?.effectiveTimeZone() ?: TimeZone.getDefault()
        mutableLongStateOf(
            initialSelection.dateUtcMillis.coerceAtLeast(
                RecordingScheduleTimeCalculator.todayUtcMidnightMillis(timeZone = initialTz)
            )
        )
    }
    var startHour by remember(editingSchedule?.id) {
        mutableIntStateOf(initialSelection.startHour)
    }
    var startMinute by remember(editingSchedule?.id) {
        mutableIntStateOf(initialSelection.startMinute)
    }
    var durationFieldValue by remember(editingSchedule?.id) {
        mutableStateOf(selectAllDurationFieldValue(initialDurationMinutes.toString()))
    }
    var isDurationFieldFocused by remember(editingSchedule?.id) { mutableStateOf(false) }
    val durationFocusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val durationMinutesText = durationFieldValue.text

    LaunchedEffect(isDurationFieldFocused) {
        if (isDurationFieldFocused) {
            val textAtFocus = durationFieldValue.text
            if (textAtFocus.isNotEmpty()) {
                withFrameNanos { }
                if (
                    isDurationFieldFocused &&
                    durationFieldValue.text == textAtFocus &&
                    durationFieldValue.selection != TextRange(0, textAtFocus.length)
                ) {
                    durationFieldValue = selectAllDurationFieldValue(textAtFocus)
                }
            }
        }
    }
    var repeatDays by remember(editingSchedule?.id) {
        mutableStateOf(editingSchedule?.repeatDays ?: emptySet())
    }
    var playAudio by remember(editingSchedule?.id) {
        mutableStateOf(editingSchedule?.playAudio ?: false)
    }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    var showStationPicker by remember { mutableStateOf(false) }
    var showTimeZonePicker by remember { mutableStateOf(false) }
    var showDatePicker by remember { mutableStateOf(false) }
    var showStartTimePicker by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    val stationTzSuggestion = remember(
        selectedStation?.StationUuid,
        selectedStation?.CountryCode,
        selectedStation?.State
    ) {
        RecordingScheduleTimeZoneHelper.suggestStationTimeZones(selectedStation)
    }

    fun applyTimeZoneSelection(newTimeZoneId: String?) {
        val normalized = RecordingScheduleTimeZoneHelper.normalizeTimeZoneId(newTimeZoneId)
        selectedTimeZoneId = normalized
        val nextTz = RecordingScheduleTimeZoneHelper.resolveTimeZone(normalized)
        val minDateInNextTz = RecordingScheduleTimeCalculator.todayUtcMidnightMillis(timeZone = nextTz)
        if (selectedDateUtcMillis < minDateInNextTz) {
            selectedDateUtcMillis = minDateInNextTz
        }
        errorMessage = null
    }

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
        RecordingScheduleTimeCalculator.orderedWeekdays(firstDayOfWeek)
    }
    val isRepeating = repeatDays.isNotEmpty()

    // Hoisted strings for safe access inside non-composable click lambdas and semantics
    val errNoStation = stringResource(R.string.schedule_recording_error_no_station)
    val errInvalidStation = stringResource(R.string.error_stream_url)
    val errPastTime = stringResource(R.string.schedule_recording_error_past_time)
    val errDurationShort = stringResource(R.string.schedule_recording_error_duration_short)
    val errDurationLong = stringResource(R.string.schedule_recording_error_duration_long)
    val errGeneric = stringResource(R.string.schedule_recording_error_failed)
    val errPermission = stringResource(R.string.schedule_recording_permission_message)
    val savedTemplate = stringResource(R.string.schedule_recording_saved)
    val cancelledToast = stringResource(R.string.schedule_recording_cancelled)

    val startDateLabel = stringResource(R.string.label_start_date)
    val startTimeLabel = stringResource(R.string.label_start_time)
    val endTimeLabel = stringResource(R.string.label_end_time)
    val durationLabel = stringResource(R.string.label_duration)
    val minutesLabel = stringResource(R.string.label_minutes)
    val timeZoneLabel = stringResource(R.string.label_time_zone)
    val deviceTimeLabel = stringResource(R.string.schedule_recording_tz_device)
    val deviceEquivalentTemplate = stringResource(R.string.schedule_recording_tz_device_equivalent)

    val parsedDurationMinutes: Int = durationMinutesText.toIntOrNull() ?: 0
    val durationError: String? = when {
        parsedDurationMinutes < RecordingScheduleTimeCalculator.MIN_DURATION_MINUTES -> errDurationShort
        parsedDurationMinutes > RecordingScheduleTimeCalculator.MAX_DURATION_MINUTES -> errDurationLong
        else -> null
    }
    val effectiveDurationMinutes = parsedDurationMinutes.coerceIn(
        RecordingScheduleTimeCalculator.MIN_DURATION_MINUTES,
        RecordingScheduleTimeCalculator.MAX_DURATION_MINUTES
    )
    val endHourMinute = remember(startHour, startMinute, effectiveDurationMinutes) {
        RecordingScheduleTimeCalculator.computeEndHourMinute(
            startHour = startHour,
            startMinute = startMinute,
            durationMinutes = effectiveDurationMinutes
        )
    }
    val endHour = endHourMinute.first
    val endMinute = endHourMinute.second

    val computedWindow = remember(selectedDateUtcMillis, startHour, startMinute, endHour, endMinute, repeatDays, activeTimeZone) {
        RecordingScheduleTimeCalculator.computeScheduleWindow(
            selectedDateUtcMillis = selectedDateUtcMillis,
            startHour = startHour,
            startMinute = startMinute,
            endHour = endHour,
            endMinute = endMinute,
            repeatDays = repeatDays,
            timeZone = activeTimeZone
        )
    }
    val isOneShotStartInPast = !isRepeating && RecordingScheduleTimeCalculator.isStartInPast(
        selectedDateUtcMillis = selectedDateUtcMillis,
        startHour = startHour,
        startMinute = startMinute,
        timeZone = activeTimeZone
    )

    val formattedDate = remember(selectedDateUtcMillis, locale) {
        RecordingScheduleTimeCalculator.formatDateUtc(selectedDateUtcMillis, locale)
    }
    val accessibleStartDate = remember(selectedDateUtcMillis, locale) {
        RecordingScheduleTimeCalculator.formatAccessibleDateUtc(selectedDateUtcMillis, locale)
    }
    val formattedStart = remember(startHour, startMinute, is24Hour, locale) {
        RecordingScheduleTimeCalculator.formatClockTime(startHour, startMinute, is24Hour, locale)
    }
    val formattedEnd = remember(endHour, endMinute, is24Hour, locale) {
        RecordingScheduleTimeCalculator.formatClockTime(endHour, endMinute, is24Hour, locale)
    }
    val formattedEndDate = remember(computedWindow.endTimeMs, locale, activeTimeZone) {
        RecordingScheduleTimeCalculator.formatLocalDate(computedWindow.endTimeMs, locale, activeTimeZone)
    }
    val accessibleEndDate = remember(computedWindow.endTimeMs, locale, activeTimeZone) {
        RecordingScheduleTimeCalculator.formatAccessibleLocalDate(computedWindow.endTimeMs, locale, activeTimeZone)
    }
    val durationText = remember(effectiveDurationMinutes, locale) {
        RecordingScheduleTimeCalculator.formatAccessibleMinutes(effectiveDurationMinutes, locale)
    }
    val durationSummaryText = stringResource(R.string.label_duration_summary, durationText)
    val nextDayNoteText = if (computedWindow.crossesMidnight) {
        stringResource(R.string.schedule_recording_next_day_note, formattedEndDate)
    } else {
        null
    }
    val localConversion = remember(
        computedWindow.startTimeMs,
        computedWindow.endTimeMs,
        isRepeating,
        selectedTimeZoneId,
        repeatDays,
        activeTimeZone,
        is24Hour,
        locale,
        weekdayShortLabels
    ) {
        if (selectedTimeZoneId == null) {
            null
        } else {
            RecordingScheduleTimeZoneHelper.formatDeviceLocalWindow(
                startTimeMs = computedWindow.startTimeMs,
                endTimeMs = computedWindow.endTimeMs,
                isRepeating = isRepeating,
                scheduleTimeZone = activeTimeZone,
                is24Hour = is24Hour,
                locale = locale,
                repeatDays = repeatDays,
                weekdayShortLabels = weekdayShortLabels,
                weekdayFullNames = weekdayFullNames
            )
        }
    }
    val localConversionVisual = localConversion?.let { preview ->
        try {
            String.format(locale, deviceEquivalentTemplate, preview.visualText)
        } catch (_: Throwable) {
            preview.visualText
        }
    }
    val localConversionAccessible = localConversion?.let { preview ->
        try {
            String.format(locale, deviceEquivalentTemplate, preview.accessibleText)
        } catch (_: Throwable) {
            preview.accessibleText
        }
    }
    val endDisplayValue = if (isRepeating) {
        formattedEnd
    } else {
        "$formattedEndDate, $formattedEnd"
    }
    val endSummaryAccessibleDesc = buildString {
        append(endTimeLabel)
        append(": ")
        if (isRepeating) {
            append(formattedEnd)
            if (nextDayNoteText != null) {
                append(", ")
                append(nextDayNoteText)
            }
        } else {
            append(accessibleEndDate)
            append(", ")
            append(formattedEnd)
        }
        append(". ")
        append(durationSummaryText)
        if (localConversionAccessible != null) {
            append(". ")
            append(localConversionAccessible)
        }
    }

    val displayedError = errorMessage ?: durationError ?: if (isOneShotStartInPast) errPastTime else null

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val sheetScrollState = rememberScrollState()
    val coroutineScope = rememberCoroutineScope()

    fun attemptSave() {
        try {
            val station = selectedStation
            if (station == null) {
                errorMessage = errNoStation
                coroutineScope.launch { sheetScrollState.animateScrollTo(0) }
                return
            }
            if (durationError != null) {
                errorMessage = durationError
                coroutineScope.launch { sheetScrollState.animateScrollTo(sheetScrollState.maxValue) }
                return
            }
            if (!scheduleManager.canScheduleExactAlarms()) {
                canExactAlarms = false
                errorMessage = errPermission
                coroutineScope.launch { sheetScrollState.animateScrollTo(0) }
                return
            }
            recordingStorageGate.runWithStorage {
                requestRecordingNotificationPermissionIfNeeded(context)
                when (
                    val result = scheduleManager.scheduleRecording(
                        station = station,
                        selectedDateUtcMillis = selectedDateUtcMillis,
                        startHour = startHour,
                        startMinute = startMinute,
                        endHour = endHour,
                        endMinute = endMinute,
                        repeatDays = repeatDays,
                        playAudio = playAudio,
                        timeZoneId = selectedTimeZoneId,
                        existingScheduleId = editingSchedule?.id
                    )
                ) {
                    is RecordingScheduleManager.ScheduleResult.Success -> {
                        errorMessage = null
                        val summary = RecordingScheduleTimeCalculator.formatScheduleSummary(
                            context = context,
                            schedule = result.schedule,
                            weekdayLabels = weekdayShortLabels,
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
                        coroutineScope.launch { sheetScrollState.animateScrollTo(sheetScrollState.maxValue) }
                    }

                    RecordingScheduleManager.ScheduleResult.MissingExactAlarmPermission -> {
                        canExactAlarms = false
                        errorMessage = errPermission
                        coroutineScope.launch { sheetScrollState.animateScrollTo(0) }
                    }

                    RecordingScheduleManager.ScheduleResult.InvalidStation -> {
                        errorMessage = errInvalidStation
                        coroutineScope.launch { sheetScrollState.animateScrollTo(sheetScrollState.maxValue) }
                    }

                    is RecordingScheduleManager.ScheduleResult.Failure -> {
                        errorMessage = errGeneric
                        coroutineScope.launch { sheetScrollState.animateScrollTo(sheetScrollState.maxValue) }
                    }
                }
            }
        } catch (t: Throwable) {
            Log.e(RECORDING_SCHEDULE_TAG, "Schedule save button failed", t)
            errorMessage = errGeneric
        }
    }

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
                .imePadding()
                .verticalScrollbar(sheetScrollState)
                .verticalScroll(sheetScrollState)
                .padding(horizontal = 20.dp)
                .padding(top = 12.dp, bottom = 24.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Sheet Header (Back + full-width Title)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .size(48.dp)
                        .amaradioFocusHover(shape = CircleShape)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.accessibility_back),
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
                Text(
                    text = stringResource(
                        if (editingSchedule != null) R.string.action_edit else R.string.action_schedule_recording
                    ),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .semantics { heading() }
                )
            }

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

            if (showBatteryWarning && !isIgnoringBatteryOpt) {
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

            // Time Zone Selector (placed before Date & Time so TalkBack reading order matches time interpretation)
            val deviceTzShort = remember(computedWindow.startTimeMs) {
                RecordingScheduleTimeZoneHelper.formatShortLabel(null, computedWindow.startTimeMs)
            }
            val deviceTzAccessible = remember(computedWindow.startTimeMs, locale) {
                RecordingScheduleTimeZoneHelper.formatAccessibleLabel(null, computedWindow.startTimeMs, locale)
            }
            val activeTzDisplay = remember(selectedTimeZoneId, computedWindow.startTimeMs, deviceTimeLabel, deviceTzShort) {
                if (selectedTimeZoneId == null) {
                    "$deviceTimeLabel · $deviceTzShort"
                } else {
                    RecordingScheduleTimeZoneHelper.formatShortLabel(selectedTimeZoneId, computedWindow.startTimeMs)
                }
            }
            val activeTzAccessible = remember(selectedTimeZoneId, computedWindow.startTimeMs, locale, deviceTimeLabel, deviceTzAccessible) {
                if (selectedTimeZoneId == null) {
                    "$deviceTimeLabel, $deviceTzAccessible"
                } else {
                    RecordingScheduleTimeZoneHelper.formatAccessibleLabel(selectedTimeZoneId, computedWindow.startTimeMs, locale)
                }
            }
            ScheduleSelectorRow(
                icon = Icons.Default.Public,
                label = timeZoneLabel,
                value = activeTzDisplay,
                accessibleValue = activeTzAccessible,
                valueColor = if (selectedTimeZoneId != null) AmaradioAmber else null,
                highlighted = selectedTimeZoneId != null,
                onClick = {
                    errorMessage = null
                    showTimeZonePicker = true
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
                value = formattedStart,
                valueColor = AmaradioAmber,
                highlighted = true,
                onClick = {
                    errorMessage = null
                    showStartTimePicker = true
                }
            )

            // Duration Selector (uniform field label + preset chips + custom minutes input)
            Column(
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = durationLabel,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp, bottom = 4.dp)
                )

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        RecordingScheduleTimeCalculator.DURATION_PRESET_MINUTES.forEach { presetMinutes ->
                            val isSelected = parsedDurationMinutes == presetMinutes
                            val shortLabel = "${presetMinutes}m"
                            val spokenPreset = remember(presetMinutes, locale) {
                                RecordingScheduleTimeCalculator.formatAccessibleMinutes(presetMinutes, locale)
                            }
                            val chipDescription = "$durationLabel: $spokenPreset"
                            FilterChip(
                                selected = isSelected,
                                onClick = {
                                    errorMessage = null
                                    durationFieldValue = selectAllDurationFieldValue(presetMinutes.toString())
                                },
                                label = {
                                    Text(
                                        text = shortLabel,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                        textAlign = TextAlign.Center,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.clearAndSetSemantics {}
                                    )
                                },
                                shape = RoundedCornerShape(8.dp),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = isSelected,
                                    borderColor = MaterialTheme.colorScheme.outline,
                                    selectedBorderColor = AmaradioAmber,
                                    borderWidth = 1.dp,
                                    selectedBorderWidth = 1.5.dp
                                ),
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                    labelColor = MaterialTheme.colorScheme.onSurface,
                                    iconColor = MaterialTheme.colorScheme.onSurface,
                                    selectedContainerColor = AmaradioAmber,
                                    selectedLabelColor = Color.Black,
                                    selectedLeadingIconColor = Color.Black
                                ),
                                horizontalArrangement = Arrangement.Center,
                                contentPadding = PaddingValues(horizontal = 4.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .amaradioFocusHover(shape = RoundedCornerShape(8.dp))
                                    .semantics {
                                        contentDescription = chipDescription
                                    }
                            )
                        }
                    }

                    val durationFieldColors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AmaradioAmber,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                        errorBorderColor = MaterialTheme.colorScheme.error,
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                        errorContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                        focusedLabelColor = AmaradioAmber,
                        unfocusedLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        errorLabelColor = MaterialTheme.colorScheme.error,
                        focusedTextColor = MaterialTheme.colorScheme.onSurface,
                        unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                        cursorColor = AmaradioAmber
                    )
                    OutlinedTextField(
                        value = durationFieldValue,
                        onValueChange = { incoming ->
                            durationFieldValue = sanitizeDurationFieldValue(incoming)
                            errorMessage = null
                        },
                        placeholder = { Text(text = minutesLabel) },
                        suffix = {
                            Text(
                                text = minutesLabel,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        },
                        trailingIcon = if (durationMinutesText.isNotEmpty()) {
                            {
                                IconButton(
                                    onClick = {
                                        durationFieldValue = TextFieldValue(
                                            text = "",
                                            selection = TextRange.Zero
                                        )
                                        errorMessage = null
                                        try {
                                            durationFocusRequester.requestFocus()
                                        } catch (_: Exception) {
                                            // Ignore if focus target is not yet attached
                                        }
                                    }
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Clear,
                                        contentDescription = stringResource(R.string.accessibility_clear_text),
                                        tint = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        } else null,
                        singleLine = true,
                        isError = durationError != null,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Number,
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(
                            onDone = { focusManager.clearFocus() }
                        ),
                        shape = RoundedCornerShape(8.dp),
                        colors = durationFieldColors,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .disableAutofillContextMenu()
                            .focusRequester(durationFocusRequester)
                            .onFocusChanged { focusState ->
                                val gainedFocus = focusState.isFocused && !isDurationFieldFocused
                                isDurationFieldFocused = focusState.isFocused
                                if (gainedFocus && durationFieldValue.text.isNotEmpty()) {
                                    durationFieldValue = selectAllDurationFieldValue(durationFieldValue.text)
                                }
                            }
                    )
                }
            }

            // Automatically calculated End Date & Time summary (uniform top label + live-announced card)
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = endTimeLabel,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .padding(start = 4.dp, bottom = 4.dp)
                        .clearAndSetSemantics {}
                )
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics(mergeDescendants = true) {
                            liveRegion = LiveRegionMode.Polite
                            contentDescription = endSummaryAccessibleDesc
                        }
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = endDisplayValue,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = durationSummaryText,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (nextDayNoteText != null) {
                            Text(
                                text = nextDayNoteText,
                                style = MaterialTheme.typography.bodySmall,
                                color = AmaradioAmber,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        if (localConversionVisual != null) {
                            Text(
                                text = localConversionVisual,
                                style = MaterialTheme.typography.bodySmall,
                                color = AmaradioAmber,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            // Direct Weekday Repeat Selector (uniform top label + single-row 7-day buttons)
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 4.dp, end = 4.dp, bottom = 4.dp)
                        .semantics(mergeDescendants = true) {},
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = stringResource(R.string.image_button_repeat),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = if (isRepeating) {
                            RecordingScheduleTimeCalculator.formatWeekdaySummary(
                                repeatDays = repeatDays,
                                weekdayLabels = weekdayShortLabels,
                                firstDayOfWeek = firstDayOfWeek
                            )
                        } else {
                            stringResource(R.string.image_button_dont_repeat)
                        },
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (isRepeating) FontWeight.Bold else FontWeight.Normal,
                        color = if (isRepeating) AmaradioAmber else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    orderedWeekdays.forEach { dayOfWeek ->
                        val isDaySelected = dayOfWeek in repeatDays
                        val shortLabel = weekdayShortLabels.getOrNull(dayOfWeek - 1).orEmpty()
                        val fullName = weekdayFullNames.getOrNull(dayOfWeek)
                            ?.takeIf { it.isNotBlank() }
                            ?: shortLabel
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (isDaySelected) AmaradioAmber else MaterialTheme.colorScheme.surfaceVariant,
                            border = BorderStroke(
                                width = if (isDaySelected) 1.5.dp else 1.dp,
                                color = if (isDaySelected) AmaradioAmber else MaterialTheme.colorScheme.outline
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .amaradioFocusHover(shape = RoundedCornerShape(8.dp))
                                .semantics {
                                    contentDescription = fullName
                                }
                                .toggleable(
                                    value = isDaySelected,
                                    role = Role.Checkbox,
                                    onValueChange = { checked ->
                                        errorMessage = null
                                        repeatDays = if (checked) {
                                            repeatDays + dayOfWeek
                                        } else {
                                            repeatDays - dayOfWeek
                                        }
                                    }
                                )
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .padding(horizontal = 2.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = shortLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isDaySelected) Color.Black else MaterialTheme.colorScheme.onSurface,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.clearAndSetSemantics {}
                                )
                            }
                        }
                    }
                }
            }

            // Play Audio While Recording Toggle (full-row 56dp+ TalkBack Switch target)
            val playAudioLabel = stringResource(R.string.label_play_audio)
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(
                    width = if (playAudio) 1.5.dp else 1.dp,
                    color = if (playAudio) AmaradioAmber else MaterialTheme.colorScheme.outline
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .amaradioFocusHover(shape = RoundedCornerShape(8.dp))
                    .semantics(mergeDescendants = true) {}
                    .toggleable(
                        value = playAudio,
                        role = Role.Switch,
                        onValueChange = { playAudio = it }
                    )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = if (playAudio) {
                            Icons.AutoMirrored.Filled.VolumeUp
                        } else {
                            Icons.AutoMirrored.Filled.VolumeOff
                        },
                        contentDescription = null,
                        tint = if (playAudio) AmaradioAmber else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = playAudioLabel,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = if (playAudio) AmaradioAmber else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(
                        checked = playAudio,
                        onCheckedChange = null,
                        modifier = Modifier.clearAndSetSemantics {},
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.Black,
                            checkedTrackColor = AmaradioAmber
                        )
                    )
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

            Spacer(modifier = Modifier.height(4.dp))

            // Bottom Action Buttons (matching AMARadio Filter Dialog: Delete/Cancel on left, Solid Amber Save on right)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (editingSchedule != null) {
                    Button(
                        onClick = { showDeleteConfirm = true },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFFB71C1C),
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .amaradioFocusHover(shape = RoundedCornerShape(8.dp))
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.delete_24),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.action_delete),
                            fontWeight = FontWeight.Bold
                        )
                    }
                } else {
                    OutlinedButton(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .amaradioFocusHover(shape = RoundedCornerShape(8.dp)),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Text(
                            text = stringResource(R.string.label_button_cancel),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                Button(
                    onClick = { attemptSave() },
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AmaradioAmber,
                        contentColor = Color.Black
                    ),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .amaradioFocusHover(shape = RoundedCornerShape(8.dp))
                ) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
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

    if (showTimeZonePicker) {
        ScheduleTimeZonePickerDialog(
            selectedTimeZoneId = selectedTimeZoneId,
            stationSuggestion = stationTzSuggestion,
            referenceTimeMs = computedWindow.startTimeMs,
            locale = locale,
            onSelect = { chosenZoneId ->
                applyTimeZoneSelection(chosenZoneId)
                showTimeZonePicker = false
            },
            onDismiss = { showTimeZonePicker = false }
        )
    }

    if (showDatePicker) {
        val todayUtcMillis = remember(activeTimeZone) {
            RecordingScheduleTimeCalculator.todayUtcMidnightMillis(timeZone = activeTimeZone)
        }
        val currentYear = remember(activeTimeZone) {
            Calendar.getInstance(activeTimeZone).get(Calendar.YEAR)
        }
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

    if (showStartTimePicker) {
        AccessibleTimePickerDialog(
            title = startTimeLabel,
            initialHour = startHour,
            initialMinute = startMinute,
            is24Hour = is24Hour,
            validateTime = if (!isRepeating) {
                { hour, minute ->
                    if (RecordingScheduleTimeCalculator.isStartInPast(
                            selectedDateUtcMillis = selectedDateUtcMillis,
                            startHour = hour,
                            startMinute = minute,
                            timeZone = activeTimeZone
                        )
                    ) {
                        errPastTime
                    } else {
                        null
                    }
                }
            } else {
                null
            },
            onConfirm = { h, m ->
                startHour = h
                startMinute = m
                errorMessage = null
                showStartTimePicker = false
            },
            onDismiss = { showStartTimePicker = false }
        )
    }

    if (showDeleteConfirm && editingSchedule != null) {
        RecordingScheduleDeleteConfirmDialog(
            schedule = editingSchedule,
            weekdayShortLabels = weekdayShortLabels,
            locale = locale,
            onConfirm = {
                try {
                    if (scheduleManager.cancelSchedule(editingSchedule.id)) {
                        showAppToast(context, cancelledToast)
                    }
                } catch (t: Throwable) {
                    Log.e(RECORDING_SCHEDULE_TAG, "Failed cancelling item ${editingSchedule.id}", t)
                }
                showDeleteConfirm = false
                onDismiss()
            },
            onDismiss = { showDeleteConfirm = false }
        )
    }
}

@Composable
private fun RecordingScheduleDeleteConfirmDialog(
    schedule: RecordingSchedule,
    weekdayShortLabels: List<String>,
    locale: Locale,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val deleteRedColor = MaterialTheme.colorScheme.error
    val summary = remember(schedule, weekdayShortLabels, locale) {
        RecordingScheduleTimeCalculator.formatScheduleSummary(
            context = context,
            schedule = schedule,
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
                text = "${schedule.stationName} ($summary)",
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
    val iconTint = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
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
    enabled: Boolean = true,
    disabledContentDescription: String? = null,
    accessibleValue: String = value,
    valueColor: Color? = null,
    highlighted: Boolean = valueColor == AmaradioAmber,
    leadingContent: (@Composable () -> Unit)? = null,
    onClick: () -> Unit
) {
    val description = "$label: $accessibleValue"
    val isAccent = enabled && highlighted
    val borderColor = when {
        !enabled -> MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
        isAccent -> AmaradioAmber
        else -> MaterialTheme.colorScheme.outline
    }
    val containerColor = if (enabled) {
        MaterialTheme.colorScheme.surfaceVariant
    } else {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
    }
    val labelColor = if (enabled) {
        MaterialTheme.colorScheme.onSurfaceVariant
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.42f)
    }
    val iconColor = when {
        !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.42f)
        isAccent -> AmaradioAmber
        else -> MaterialTheme.colorScheme.onSurface
    }
    val primaryColor = if (enabled) {
        valueColor ?: MaterialTheme.colorScheme.onSurface
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
    }
    val rowModifier = if (enabled) {
        Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .amaradioFocusHover(shape = RoundedCornerShape(8.dp))
            .semantics(mergeDescendants = true) {
                contentDescription = description
            }
            .clickable(role = Role.Button, onClick = onClick)
    } else {
        Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clearAndSetSemantics {
                contentDescription = disabledContentDescription ?: description
                disabled()
            }
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            color = labelColor,
            modifier = Modifier
                .padding(start = 4.dp, bottom = 4.dp)
                .clearAndSetSemantics {}
        )
        Surface(
            shape = RoundedCornerShape(8.dp),
            border = BorderStroke(width = if (isAccent) 1.5.dp else 1.dp, color = borderColor),
            color = containerColor,
            modifier = rowModifier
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
                        tint = iconColor,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = value,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (isAccent) FontWeight.Bold else FontWeight.SemiBold,
                    color = primaryColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = Icons.Default.ArrowDropDown,
                    contentDescription = null,
                    tint = if (enabled) MaterialTheme.colorScheme.onSurface else labelColor,
                    modifier = Modifier.size(22.dp)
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
    validateTime: ((hour: Int, minute: Int) -> String?)? = null,
    onConfirm: (Int, Int) -> Unit,
    onDismiss: () -> Unit
) {
    val timePickerState = rememberTimePickerState(
        initialHour = initialHour,
        initialMinute = initialMinute,
        is24Hour = is24Hour
    )
    var useKeyboardInput by remember { mutableStateOf(true) }
    val validationError = validateTime?.invoke(timePickerState.hour, timePickerState.minute)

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
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (useKeyboardInput) {
                    TimeInput(
                        state = timePickerState,
                        modifier = Modifier.disableAutofillContextMenu(),
                        colors = timeInputColors
                    )
                } else {
                    TimePicker(state = timePickerState, colors = timePickerColors)
                }
                if (validationError != null) {
                    Text(
                        text = validationError,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.semantics {
                            liveRegion = LiveRegionMode.Polite
                        }
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(timePickerState.hour, timePickerState.minute) },
                enabled = validationError == null,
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
    val customLabel = stringResource(R.string.label_custom)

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

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 0.dp,
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .widthIn(max = MAX_DIALOG_WIDTH)
                .fillMaxWidth()
                .fillMaxHeight(0.85f)
                .imePadding()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.action_choose_station),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .semantics { heading() }
                    )
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(48.dp)
                            .amaradioFocusHover(shape = CircleShape)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = stringResource(R.string.label_button_cancel),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                if (activeSource == null) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Text(
                            text = stringResource(R.string.schedule_recording_no_stations_available),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    val activeLabel = stationSourceLabel(
                        source = activeSource,
                        currentLabel = currentLabel,
                        favoritesLabel = favoritesLabel,
                        recentLabel = recentLabel,
                        customLabel = customLabel
                    )
                    val activeLabelWithCount = "$activeLabel (${activeSource.stations.size})"
                    val selectorDescription = "$sourceLabel: $activeLabelWithCount"

                    // Step 1: Source / Playlist selector dropdown (AMARadio surfaceVariant field)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(
                                width = if (sourceMenuExpanded) 1.5.dp else 1.dp,
                                color = if (sourceMenuExpanded) AmaradioAmber else MaterialTheme.colorScheme.outline
                            ),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .amaradioFocusHover(shape = RoundedCornerShape(8.dp))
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
                                    tint = AmaradioAmber,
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
                                            color = if (isCurrentSource) AmaradioAmber else MaterialTheme.colorScheme.onSurface,
                                            fontWeight = if (isCurrentSource) FontWeight.Bold else FontWeight.Normal,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = stationSourceIcon(source.type),
                                            contentDescription = null,
                                            tint = if (isCurrentSource) AmaradioAmber else MaterialTheme.colorScheme.onSurface
                                        )
                                    },
                                    trailingIcon = if (isCurrentSource) {
                                        {
                                            Icon(
                                                imageVector = Icons.Filled.Check,
                                                contentDescription = null,
                                                tint = AmaradioAmber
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

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    ) {
                        LazyColumn(
                            state = listState,
                            contentPadding = if (activeSource.stations.size > 1) {
                                PaddingValues(top = 4.dp, bottom = 112.dp)
                            } else {
                                PaddingValues(vertical = 4.dp)
                            },
                            modifier = Modifier
                                .fillMaxSize()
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
                                            color = if (isStationSelected) AmaradioAmber else MaterialTheme.colorScheme.onSurface,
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
                                                tint = AmaradioAmber
                                            )
                                        }
                                    } else {
                                        null
                                    },
                                    modifier = Modifier
                                        .heightIn(min = 52.dp)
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
                                HorizontalDivider(
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                    color = MaterialTheme.colorScheme.outline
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

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.heightIn(min = 48.dp),
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant)
                    ) {
                        Text(
                            text = stringResource(R.string.label_button_cancel),
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ScheduleTimeZonePickerDialog(
    selectedTimeZoneId: String?,
    stationSuggestion: StationTimeZoneSuggestion,
    referenceTimeMs: Long,
    locale: Locale,
    onSelect: (String?) -> Unit,
    onDismiss: () -> Unit
) {
    val focusManager = LocalFocusManager.current
    var searchQuery by remember { mutableStateOf("") }

    val deviceTimeLabel = stringResource(R.string.schedule_recording_tz_device)
    val stationSectionLabel = stringResource(R.string.schedule_recording_tz_section_station)
    val allSectionLabel = stringResource(R.string.schedule_recording_tz_section_all)

    val deviceTzShort = remember(referenceTimeMs) {
        RecordingScheduleTimeZoneHelper.formatShortLabel(null, referenceTimeMs)
    }
    val deviceTzAccessible = remember(referenceTimeMs, locale) {
        RecordingScheduleTimeZoneHelper.formatAccessibleLabel(null, referenceTimeMs, locale)
    }
    val deviceSearchable = remember(deviceTimeLabel, deviceTzShort, deviceTzAccessible, locale) {
        "$deviceTimeLabel $deviceTzShort $deviceTzAccessible ${TimeZone.getDefault().id}".lowercase(locale)
    }

    val allOptions = remember(referenceTimeMs, locale) {
        RecordingScheduleTimeZoneHelper.allSelectableTimeZones(referenceTimeMs, locale)
    }
    val stationOptions = remember(stationSuggestion, referenceTimeMs, locale) {
        stationSuggestion.candidateZoneIds.mapNotNull { zoneId ->
            RecordingScheduleTimeZoneHelper.buildTimeZoneOption(zoneId, referenceTimeMs, locale)
        }
    }

    val trimmedQuery = searchQuery.trim()
    val showDeviceOption = remember(trimmedQuery, deviceSearchable, locale) {
        trimmedQuery.isEmpty() || deviceSearchable.contains(trimmedQuery.lowercase(locale))
    }
    val filteredAllOptions = remember(allOptions, trimmedQuery, locale) {
        if (trimmedQuery.isEmpty()) {
            allOptions
        } else {
            allOptions.filter { RecordingScheduleTimeZoneHelper.matchesQuery(it, trimmedQuery, locale) }
        }
    }

    val stationOptionIds = remember(stationOptions) { stationOptions.map { it.id }.toSet() }
    val remainingAllOptions = remember(filteredAllOptions, trimmedQuery, stationOptionIds) {
        if (trimmedQuery.isEmpty() && stationOptionIds.isNotEmpty()) {
            filteredAllOptions.filterNot { it.id in stationOptionIds }
        } else {
            filteredAllOptions
        }
    }

    val listState = rememberLazyListState()
    val firstItemFocusRequester = remember { FocusRequester() }
    val lastItemFocusRequester = remember { FocusRequester() }

    LaunchedEffect(trimmedQuery) {
        listState.scrollToItem(0)
    }

    val totalSelectableCount = (if (showDeviceOption) 1 else 0) +
        (if (trimmedQuery.isEmpty()) stationOptions.size else 0) +
        remainingAllOptions.size

    // Matching AMARadio FilterScreen SearchableSelectionDialog
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 0.dp,
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .widthIn(max = MAX_DIALOG_WIDTH)
                .fillMaxWidth()
                .fillMaxHeight(0.85f)
                .imePadding()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.schedule_recording_tz_picker_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .semantics { heading() }
                    )
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(48.dp)
                            .amaradioFocusHover(shape = CircleShape)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = stringResource(R.string.label_button_cancel),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text(stringResource(R.string.searchpreference_search)) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = null,
                            tint = AmaradioAmber
                        )
                    },
                    trailingIcon = if (searchQuery.isNotEmpty()) {
                        {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(
                                    imageVector = Icons.Default.Clear,
                                    contentDescription = stringResource(R.string.accessibility_clear_text),
                                    tint = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    } else {
                        null
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(8.dp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AmaradioAmber,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                        focusedTextColor = MaterialTheme.colorScheme.onSurface,
                        unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                        cursorColor = AmaradioAmber
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp)
                        .disableAutofillContextMenu()
                )

                if (totalSelectableCount == 0) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.TopStart
                    ) {
                        Text(
                            text = stringResource(R.string.searchpreference_no_results),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .padding(vertical = 12.dp)
                                .semantics { liveRegion = LiveRegionMode.Polite }
                        )
                    }
                } else {
                    BindListScrollRangeAccessibility(
                        listState = listState,
                        enabled = totalSelectableCount > 0
                    )
                    var runningIndex = 0
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    ) {
                        LazyColumn(
                            state = listState,
                            contentPadding = if (totalSelectableCount > 1) {
                                PaddingValues(top = 4.dp, bottom = 112.dp)
                            } else {
                                PaddingValues(vertical = 4.dp)
                            },
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScrollbar(listState)
                        ) {
                            if (showDeviceOption) {
                                val itemIdx = runningIndex++
                                val isSelected = selectedTimeZoneId == null
                                item(key = "tz_device") {
                                    TimeZonePickerOptionRow(
                                        headline = deviceTimeLabel,
                                        supporting = deviceTzShort,
                                        accessibleDescription = "$deviceTimeLabel, $deviceTzAccessible",
                                        isSelected = isSelected,
                                        listIndex = itemIdx,
                                        modifier = when {
                                            totalSelectableCount <= 1 -> Modifier
                                            itemIdx == 0 -> Modifier.focusRequester(firstItemFocusRequester)
                                            itemIdx == totalSelectableCount - 1 -> Modifier.focusRequester(lastItemFocusRequester)
                                            else -> Modifier
                                        },
                                        onClick = { onSelect(null) }
                                    )
                                }
                            }

                            if (trimmedQuery.isEmpty() && stationOptions.isNotEmpty()) {
                                item(key = "tz_header_station") {
                                    Text(
                                        text = stationSectionLabel,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = AmaradioAmber,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 8.dp)
                                            .semantics { heading() }
                                    )
                                }
                                val stationStartIdx = runningIndex
                                runningIndex += stationOptions.size
                                itemsIndexed(
                                    items = stationOptions,
                                    key = { _, opt -> "tz_station_${opt.id}" }
                                ) { offset, option ->
                                    val itemIdx = stationStartIdx + offset
                                    val isSelected = selectedTimeZoneId == option.id
                                    val accessibleDesc = RecordingScheduleTimeZoneHelper.formatAccessibleLabel(
                                        option.id,
                                        referenceTimeMs,
                                        locale
                                    )
                                    TimeZonePickerOptionRow(
                                        headline = option.city,
                                        supporting = "${option.displayName} · ${option.utcOffsetLabel}",
                                        accessibleDescription = accessibleDesc,
                                        isSelected = isSelected,
                                        listIndex = itemIdx,
                                        modifier = when {
                                            totalSelectableCount <= 1 -> Modifier
                                            itemIdx == 0 -> Modifier.focusRequester(firstItemFocusRequester)
                                            itemIdx == totalSelectableCount - 1 -> Modifier.focusRequester(lastItemFocusRequester)
                                            else -> Modifier
                                        },
                                        onClick = { onSelect(option.id) }
                                    )
                                }
                            }

                            if (remainingAllOptions.isNotEmpty()) {
                                if (trimmedQuery.isEmpty()) {
                                    item(key = "tz_header_all") {
                                        Text(
                                            text = allSectionLabel,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp, vertical = 8.dp)
                                                .semantics { heading() }
                                        )
                                    }
                                }
                                val allStartIdx = runningIndex
                                itemsIndexed(
                                    items = remainingAllOptions,
                                    key = { _, opt -> "tz_all_${opt.id}" }
                                ) { offset, option ->
                                    val itemIdx = allStartIdx + offset
                                    val isSelected = selectedTimeZoneId == option.id
                                    val accessibleDesc = RecordingScheduleTimeZoneHelper.formatAccessibleLabel(
                                        option.id,
                                        referenceTimeMs,
                                        locale
                                    )
                                    TimeZonePickerOptionRow(
                                        headline = option.city,
                                        supporting = "${option.displayName} · ${option.utcOffsetLabel}",
                                        accessibleDescription = accessibleDesc,
                                        isSelected = isSelected,
                                        listIndex = itemIdx,
                                        modifier = when {
                                            totalSelectableCount <= 1 -> Modifier
                                            itemIdx == 0 -> Modifier.focusRequester(firstItemFocusRequester)
                                            itemIdx == totalSelectableCount - 1 -> Modifier.focusRequester(lastItemFocusRequester)
                                            else -> Modifier
                                        },
                                        onClick = { onSelect(option.id) }
                                    )
                                }
                            }
                        }

                        if (totalSelectableCount > 1) {
                            DialogScrollNavigationRow(
                                listState = listState,
                                firstItemFocusRequester = firstItemFocusRequester,
                                lastItemFocusRequester = lastItemFocusRequester,
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(end = 8.dp, bottom = 8.dp)
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.heightIn(min = 48.dp),
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant)
                    ) {
                        Text(
                            text = stringResource(R.string.label_button_cancel),
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TimeZonePickerOptionRow(
    headline: String,
    supporting: String,
    accessibleDescription: String,
    isSelected: Boolean,
    listIndex: Int,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        ListItem(
            headlineContent = {
                Text(
                    text = headline,
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (isSelected) AmaradioAmber else MaterialTheme.colorScheme.onSurface,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.clearAndSetSemantics {}
                )
            },
            supportingContent = {
                Text(
                    text = supporting,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.clearAndSetSemantics {}
                )
            },
            trailingContent = if (isSelected) {
                {
                    Icon(
                        imageVector = Icons.Filled.Check,
                        contentDescription = null,
                        tint = AmaradioAmber
                    )
                }
            } else {
                null
            },
            modifier = modifier
                .heightIn(min = 52.dp)
                .listItemSemantics(listIndex)
                .semantics(mergeDescendants = true) {
                    contentDescription = accessibleDescription
                }
                .selectable(
                    selected = isSelected,
                    role = Role.RadioButton,
                    onClick = onClick
                ),
            colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface)
        )
        HorizontalDivider(
            modifier = Modifier.padding(horizontal = 16.dp),
            color = MaterialTheme.colorScheme.outline
        )
    }
}

internal fun selectAllDurationFieldValue(text: String): TextFieldValue =
    TextFieldValue(text = text, selection = TextRange(0, text.length))

internal fun sanitizeDurationFieldValue(
    incoming: TextFieldValue,
    maxDigits: Int = 4
): TextFieldValue {
    val raw = incoming.text
    if (raw.length <= maxDigits && raw.all { it.isDigit() }) {
        return incoming
    }
    val filtered = buildString(minOf(raw.length, maxDigits)) {
        for (ch in raw) {
            if (ch.isDigit() && length < maxDigits) {
                append(ch)
            }
        }
    }
    fun mapOffset(offset: Int): Int {
        val clamped = offset.coerceIn(0, raw.length)
        var digitsBefore = 0
        for (i in 0 until clamped) {
            if (raw[i].isDigit()) {
                digitsBefore++
            }
        }
        return digitsBefore.coerceAtMost(filtered.length)
    }
    return TextFieldValue(
        text = filtered,
        selection = TextRange(
            start = mapOffset(incoming.selection.start),
            end = mapOffset(incoming.selection.end)
        )
    )
}
