package com.ounben.amaradio.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import com.ounben.amaradio.station.DataRadioStation
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.media3.common.util.UnstableApi
import androidx.compose.ui.text.intl.Locale
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.unit.dp
import com.ounben.amaradio.recorder.formatAccessibleDuration
import com.ounben.amaradio.utils.LocaleUtils
import androidx.compose.ui.unit.sp
import com.ounben.amaradio.R

@OptIn(ExperimentalMaterial3Api::class, UnstableApi::class)
@Composable
fun MainTopBar(
    isSearching: Boolean,
    searchQuery: String,
    isLoading: Boolean,
    onSearchQueryChange: (String) -> Unit,
    onSearchToggle: (Boolean) -> Unit,
    onFilterClick: () -> Unit,
    onSleepTimerClick: () -> Unit,
    onDeleteClick: () -> Unit,
    onViewToggleClick: () -> Unit,
    isGridView: Boolean,
    sleepTimerRemainingMinutes: Int = 0,
    isDeleteVisible: Boolean,
    deleteTitleRes: Int,
    currentStation: DataRadioStation? = null,
    hasActiveAlarm: Boolean = false,
    onAlarmClick: () -> Unit = {},
    showScheduleRecording: Boolean = false,
    hasScheduledRecording: Boolean = false,
    onScheduleRecordingClick: () -> Unit = {},
    onEqualizerClick: () -> Unit = {},
    onExportPlaylist: () -> Unit = {},
    onImportPlaylist: () -> Unit = {},
    onExportBackup: () -> Unit = {},
    onImportBackup: () -> Unit = {},
    onOpenInNewWindow: () -> Unit = {},
    searchFocusTrigger: Int = 0,
    onSearchFieldFocusChanged: (Boolean) -> Unit = {},
) {
    val focusManager = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }

    var textFieldValue by remember(isSearching) {
        mutableStateOf(
            TextFieldValue(
                text = searchQuery,
                selection = TextRange(searchQuery.length)
            )
        )
    }

    LaunchedEffect(isSearching, searchFocusTrigger) {
        if (isSearching) {
            runCatching { focusRequester.requestFocus() }
        } else {
            onSearchFieldFocusChanged(false)
        }
    }

    Box(modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface)) {
        TopAppBar(
            title = {
                if (isSearching) {
                    TextField(
                        value = textFieldValue,
                        onValueChange = { newValue ->
                            textFieldValue = newValue
                            if (newValue.text != searchQuery) {
                                onSearchQueryChange(newValue.text)
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .disableAutofillContextMenu()
                            .focusRequester(focusRequester)
                            .onFocusChanged { onSearchFieldFocusChanged(it.isFocused) },
                        placeholder = { Text(stringResource(R.string.searchpreference_search), color = MaterialTheme.colorScheme.onSurfaceVariant) },
                        singleLine = true,
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.colorScheme.surface,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                            cursorColor = AmaradioAmber
                        ),
                        keyboardOptions = KeyboardOptions(
                            imeAction = ImeAction.Search,
                            hintLocales = LocaleUtils.getLatinHintLocales()
                        ),
                        keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() })
                    )
                } else {
                    val titleText = stringResource(R.string.app_name)
                    val titleStyle = LocalTextStyle.current.copy(
                        color = AmaradioAmber,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp
                    )
                    val textMeasurer = rememberTextMeasurer()
                    val textWidthPx = remember(titleText, titleStyle, textMeasurer) {
                        textMeasurer.measure(
                            text = titleText,
                            style = titleStyle,
                            maxLines = 1,
                            softWrap = false
                        ).size.width
                    }

                    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                        val requiredWidthPx = with(LocalDensity.current) {
                            28.dp.roundToPx() +
                                6.dp.roundToPx() +
                                textWidthPx
                        }
                        val showTitleText = requiredWidthPx <= constraints.maxWidth

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                painter = painterResource(R.drawable.ic_cat_face),
                                contentDescription = if (showTitleText) null else titleText,
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(RoundedCornerShape(6.dp)),
                                tint = Color.Unspecified
                            )
                            if (showTitleText) {
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = titleText,
                                    style = titleStyle,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Clip
                                )
                            }
                        }
                    }
                }
            },
            navigationIcon = {
                if (isSearching) {
                    val backDesc = stringResource(R.string.accessibility_search_back)
                    AmaradioTooltip(text = backDesc) {
                        IconButton(
                            onClick = { onSearchToggle(false) },
                            modifier = Modifier
                                .size(48.dp)
                                .amaradioFocusHover(shape = CircleShape)
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = backDesc,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                }
            },
            actions = {
                if (isSearching) {
                    if (searchQuery.isNotEmpty()) {
                        val clearDesc = stringResource(R.string.accessibility_clear_text)
                        AmaradioTooltip(text = clearDesc) {
                            IconButton(
                                onClick = {
                                    textFieldValue = TextFieldValue("", TextRange(0))
                                    onSearchQueryChange("")
                                },
                                modifier = Modifier
                                    .size(48.dp)
                                    .amaradioFocusHover(shape = CircleShape)
                            ) {
                                Icon(
                                    Icons.Default.Clear,
                                    contentDescription = clearDesc,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }
                    }
                } else {
                    Row(
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val searchDesc = stringResource(R.string.action_search)
                        AmaradioTooltip(text = "$searchDesc (Ctrl+F)") {
                            IconButton(
                                onClick = { onSearchToggle(true) },
                                modifier = Modifier
                                    .size(48.dp)
                                    .amaradioFocusHover(shape = CircleShape)
                            ) {
                                Icon(
                                    Icons.Default.Search,
                                    contentDescription = searchDesc,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }

                        // Record Button with Timer
                        com.ounben.amaradio.recorder.RecordButtonWithTimer(
                            currentStation = currentStation,
                            iconSize = 24.dp,
                            modifier = Modifier.size(48.dp).amaradioFocusHover(shape = CircleShape)
                        )

                        if (!androidx.compose.ui.platform.LocalInspectionMode.current) {
                            CastButton(modifier = Modifier.size(48.dp).amaradioFocusHover(shape = CircleShape))
                        }

                        var showMenu by remember { mutableStateOf(false) }
                        val menuDesc = stringResource(R.string.accessibility_menu)
                        val isSleepTimerActive = sleepTimerRemainingMinutes > 0
                        val configuration = LocalConfiguration.current
                        val locale = remember(configuration) {
                            configuration.locales.takeIf { !it.isEmpty }?.get(0) ?: java.util.Locale.getDefault()
                        }
                        val remainingDuration = remember(sleepTimerRemainingMinutes, locale) {
                            if (sleepTimerRemainingMinutes > 0) {
                                formatAccessibleDuration(sleepTimerRemainingMinutes.toLong() * 60_000L, locale)
                            } else {
                                null
                            }
                        }
                        val sleepTimerStateDescription = if (remainingDuration != null) {
                            stringResource(
                                R.string.accessibility_sleep_timer_active_remaining,
                                remainingDuration
                            )
                        } else {
                            null
                        }
                        val sleepTimerLabel = stringResource(R.string.nav_item_add_sleep)
                        Box {
                            AmaradioTooltip(text = menuDesc) {
                                IconButton(
                                    onClick = { showMenu = true },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .amaradioFocusHover(shape = CircleShape)
                                ) {
                                    Icon(
                                        Icons.Default.MoreVert,
                                        contentDescription = menuDesc,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                            }

                            DropdownMenu(
                                expanded = showMenu,
                                onDismissRequest = { showMenu = false },
                                modifier = Modifier.background(MaterialTheme.colorScheme.surface)
                            ) {
                        val menuItemColors = MenuDefaults.itemColors(
                            leadingIconColor = MaterialTheme.colorScheme.onSurface,
                            trailingIconColor = MaterialTheme.colorScheme.onSurface
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(if (isGridView) R.string.action_list_view else R.string.action_grid_view)) },
                            leadingIcon = { Icon(if (isGridView) Icons.AutoMirrored.Filled.List else Icons.Default.GridView, contentDescription = null) },
                            colors = menuItemColors,
                            onClick = {
                                onViewToggleClick()
                                showMenu = false
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.action_filter)) },
                            leadingIcon = { Icon(Icons.Default.FilterList, contentDescription = null) },
                            colors = menuItemColors,
                            onClick = {
                                onFilterClick()
                                showMenu = false
                            }
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = if (remainingDuration != null) {
                                        "$sleepTimerLabel ($remainingDuration)"
                                    } else {
                                        sleepTimerLabel
                                    }
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Outlined.Bedtime,
                                    contentDescription = null,
                                    tint = if (isSleepTimerActive) AmaradioAmber else MaterialTheme.colorScheme.onSurface
                                )
                            },
                            colors = menuItemColors,
                            modifier = Modifier.semantics {
                                if (sleepTimerStateDescription != null) {
                                    stateDescription = sleepTimerStateDescription
                                }
                            },
                            onClick = {
                                onSleepTimerClick()
                                showMenu = false
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.action_alarm)) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Outlined.Alarm,
                                    contentDescription = null,
                                    tint = if (hasActiveAlarm) AmaradioAmber else MaterialTheme.colorScheme.onSurface
                                )
                            },
                            colors = menuItemColors,
                            onClick = {
                                onAlarmClick()
                                showMenu = false
                            }
                        )
                        if (showScheduleRecording) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.action_schedule_recording)) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Outlined.Schedule,
                                        contentDescription = null,
                                        tint = if (hasScheduledRecording) AmaradioAmber else MaterialTheme.colorScheme.onSurface
                                    )
                                },
                                colors = menuItemColors,
                                onClick = {
                                    onScheduleRecordingClick()
                                    showMenu = false
                                }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.settings_equalizer)) },
                            leadingIcon = { Icon(Icons.Default.Equalizer, contentDescription = null) },
                            colors = menuItemColors,
                            onClick = {
                                onEqualizerClick()
                                showMenu = false
                            }
                        )
                        val topBarContext = androidx.compose.ui.platform.LocalContext.current
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.action_audio_output)) },
                            leadingIcon = { Icon(Icons.Default.SpeakerGroup, contentDescription = null) },
                            colors = menuItemColors,
                            onClick = {
                                showMenu = false
                                if (!launchSystemAudioOutputSwitcher(topBarContext)) {
                                    val volIntent = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                                        android.content.Intent(android.provider.Settings.Panel.ACTION_VOLUME)
                                    } else {
                                        android.content.Intent(android.provider.Settings.ACTION_SOUND_SETTINGS)
                                    }
                                    com.ounben.amaradio.Utils.safeStartActivity(topBarContext, volIntent)
                                }
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.action_open_in_new_window)) },
                            leadingIcon = { Icon(Icons.Default.OpenInNew, contentDescription = null) },
                            colors = menuItemColors,
                            onClick = {
                                showMenu = false
                                onOpenInNewWindow()
                            }
                        )
                        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.outline)
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.favorite_list_export)) },
                            leadingIcon = { Icon(Icons.Default.FileUpload, contentDescription = null) },
                            colors = menuItemColors,
                            onClick = {
                                onExportPlaylist()
                                showMenu = false
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.favorite_list_import)) },
                            leadingIcon = { Icon(Icons.Default.FileDownload, contentDescription = null) },
                            colors = menuItemColors,
                            onClick = {
                                onImportPlaylist()
                                showMenu = false
                            }
                        )
                        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.outline)
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.settings_export_backup)) },
                            leadingIcon = { Icon(Icons.Default.CloudUpload, contentDescription = null) },
                            colors = menuItemColors,
                            onClick = {
                                onExportBackup()
                                showMenu = false
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.settings_import_backup)) },
                            leadingIcon = { Icon(Icons.Default.CloudDownload, contentDescription = null) },
                            colors = menuItemColors,
                            onClick = {
                                onImportBackup()
                                showMenu = false
                            }
                        )
                        if (isDeleteVisible) {
                            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.outline)
                            DropdownMenuItem(
                                text = { Text(stringResource(deleteTitleRes)) },
                                leadingIcon = { Icon(painter = painterResource(R.drawable.delete_24), contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                                colors = menuItemColors,
                                onClick = {
                                    onDeleteClick()
                                    showMenu = false
                                }
                            )
                        }
                            }
                        }
                    }
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.surface,
                titleContentColor = MaterialTheme.colorScheme.onSurface,
                actionIconContentColor = MaterialTheme.colorScheme.onSurface,
                navigationIconContentColor = MaterialTheme.colorScheme.onSurface
            )
        )
        
        if (isLoading && isSearching) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().align(Alignment.BottomCenter).height(2.dp),
                color = AmaradioAmber,
                trackColor = MaterialTheme.colorScheme.surface
            )
        }
    }
}
