package com.ounben.amaradio.ui

import android.content.SharedPreferences
import android.util.Log
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.preference.PreferenceManager
import com.ounben.amaradio.R
import com.ounben.amaradio.recorder.schedule.isRecordingFeatureEnabled
import com.ounben.amaradio.shake.ShakeActionMode
import com.ounben.amaradio.shake.ShakeConfig
import com.ounben.amaradio.shake.ShakeRandomSource
import com.ounben.amaradio.shake.ShakeSensitivity
import com.ounben.amaradio.shake.ShakeSettings

@Composable
fun shakeConfigSummaryLabel(config: ShakeConfig): String {
    if (!config.isEnabled) {
        return stringResource(R.string.shake_action_off)
    }
    val parts = mutableListOf<String>()
    parts += when (config.actionMode) {
        ShakeActionMode.OFF -> stringResource(R.string.shake_action_off)
        ShakeActionMode.NEXT -> stringResource(R.string.shake_action_next)
        ShakeActionMode.RANDOM -> stringResource(R.string.shake_action_random)
    }
    if (config.actionMode == ShakeActionMode.RANDOM) {
        parts += when (config.randomSource) {
            ShakeRandomSource.CURRENT_LIST -> stringResource(R.string.shake_random_source_current_list)
            ShakeRandomSource.ALL_STATIONS -> stringResource(R.string.shake_random_source_all_stations)
        }
    }
    parts += when (config.sensitivity) {
        ShakeSensitivity.LOW -> stringResource(R.string.label_low)
        ShakeSensitivity.MEDIUM -> stringResource(R.string.label_medium)
        ShakeSensitivity.HIGH -> stringResource(R.string.label_high)
    }
    if (config.workInBackground) {
        parts += stringResource(R.string.shake_scope_background_short)
    }
    return parts.joinToString(" · ")
}

private const val SHAKE_DIALOG_TAG = "ShakeSettingsDialog"

@Composable
fun ShakeSettingsDialog(
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val sharedPrefs = remember(context) {
        try {
            PreferenceManager.getDefaultSharedPreferences(context)
        } catch (t: Throwable) {
            Log.w(SHAKE_DIALOG_TAG, "Failed to obtain default SharedPreferences", t)
            null
        }
    }
    val showRecorderOption = remember(context) {
        try {
            isRecordingFeatureEnabled(context)
        } catch (t: Throwable) {
            Log.w(SHAKE_DIALOG_TAG, "Failed to check recording feature availability", t)
            false
        }
    }
    val hasVibrator = remember(context) {
        com.ounben.amaradio.shake.ShakeFeedback.isSupported(context)
    }

    var config by remember(sharedPrefs) { mutableStateOf(ShakeSettings.load(sharedPrefs)) }

    DisposableEffect(sharedPrefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
            if (key in ShakeSettings.ALL_PREF_KEYS) {
                try {
                    config = ShakeSettings.load(prefs)
                } catch (t: Throwable) {
                    Log.w(SHAKE_DIALOG_TAG, "Failed to reload shake settings on pref change ($key)", t)
                }
            }
        }
        try {
            sharedPrefs?.registerOnSharedPreferenceChangeListener(listener)
        } catch (t: Throwable) {
            Log.w(SHAKE_DIALOG_TAG, "Failed to register SharedPreferences listener", t)
        }
        onDispose {
            try {
                sharedPrefs?.unregisterOnSharedPreferenceChangeListener(listener)
            } catch (t: Throwable) {
                Log.w(SHAKE_DIALOG_TAG, "Failed to unregister SharedPreferences listener", t)
            }
        }
    }

    val isEnabled = config.isEnabled
    val isRandom = config.actionMode == ShakeActionMode.RANDOM

    val actionOptions = listOf(
        Triple(
            ShakeActionMode.OFF,
            stringResource(R.string.shake_action_off),
            null
        ),
        Triple(
            ShakeActionMode.NEXT,
            stringResource(R.string.shake_action_next),
            stringResource(R.string.shake_action_next_desc)
        ),
        Triple(
            ShakeActionMode.RANDOM,
            stringResource(R.string.shake_action_random),
            stringResource(R.string.shake_action_random_desc)
        )
    )

    val randomSourceOptions = listOf(
        Triple(
            ShakeRandomSource.CURRENT_LIST,
            stringResource(R.string.shake_random_source_current_list),
            stringResource(R.string.shake_random_source_current_list_desc)
        ),
        Triple(
            ShakeRandomSource.ALL_STATIONS,
            stringResource(R.string.shake_random_source_all_stations),
            stringResource(R.string.shake_random_source_all_stations_desc)
        )
    )

    val sensitivityOptions = listOf(
        Triple(
            ShakeSensitivity.LOW,
            stringResource(R.string.label_low),
            stringResource(R.string.shake_sensitivity_low_desc)
        ),
        Triple(
            ShakeSensitivity.MEDIUM,
            stringResource(R.string.label_medium),
            stringResource(R.string.shake_sensitivity_medium_desc)
        ),
        Triple(
            ShakeSensitivity.HIGH,
            stringResource(R.string.label_high),
            stringResource(R.string.shake_sensitivity_high_desc)
        )
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        title = {
            Text(
                text = stringResource(R.string.settings_shake_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
        },
        text = {
            val scrollState = rememberScrollState()
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScrollbar(scrollState)
                    .verticalScroll(scrollState)
                    .padding(end = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // 1. Shake Action
                ShakeSectionHeader(title = stringResource(R.string.shake_section_action))
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    actionOptions.forEach { (mode, label, desc) ->
                        ShakeRadioOptionRow(
                            label = label,
                            description = desc,
                            selected = config.actionMode == mode,
                            enabled = true,
                            onClick = {
                                config = config.copy(actionMode = mode)
                                ShakeSettings.saveActionMode(sharedPrefs, mode)
                            }
                        )
                    }
                }

                // 2. Random Station Source (relevant for ShakeActionMode.RANDOM)
                if (isRandom) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    ShakeSectionHeader(title = stringResource(R.string.shake_section_random_source))
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        randomSourceOptions.forEach { (source, label, desc) ->
                            ShakeRadioOptionRow(
                                label = label,
                                description = desc,
                                selected = config.randomSource == source,
                                enabled = true,
                                onClick = {
                                    config = config.copy(randomSource = source)
                                    ShakeSettings.saveRandomSource(sharedPrefs, source)
                                }
                            )
                        }
                    }
                }

                // 3. Sensitivity & Additional Options
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .alpha(if (isEnabled) 1f else 0.45f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ShakeSectionHeader(title = stringResource(R.string.label_sensitivity))
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        sensitivityOptions.forEach { (sensitivity, label, desc) ->
                            ShakeRadioOptionRow(
                                label = label,
                                description = desc,
                                selected = config.sensitivity == sensitivity,
                                enabled = isEnabled,
                                onClick = {
                                    config = config.copy(sensitivity = sensitivity)
                                    ShakeSettings.saveSensitivity(sharedPrefs, sensitivity)
                                }
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    ShakeSectionHeader(title = stringResource(R.string.shake_section_options))

                    ShakeSwitchOptionRow(
                        label = stringResource(R.string.shake_work_in_background),
                        description = stringResource(R.string.shake_work_in_background_desc),
                        checked = config.workInBackground,
                        enabled = isEnabled,
                        onCheckedChange = { checked ->
                            config = config.copy(workInBackground = checked)
                            ShakeSettings.saveWorkInBackground(sharedPrefs, checked)
                        }
                    )

                    if (showRecorderOption) {
                        ShakeSwitchOptionRow(
                            label = stringResource(R.string.shake_ignore_while_recording),
                            description = stringResource(R.string.shake_ignore_while_recording_desc),
                            checked = config.ignoreWhileRecording,
                            enabled = isEnabled,
                            onCheckedChange = { checked ->
                                config = config.copy(ignoreWhileRecording = checked)
                                ShakeSettings.saveIgnoreWhileRecording(sharedPrefs, checked)
                            }
                        )
                    }

                    if (hasVibrator) {
                        ShakeSwitchOptionRow(
                            label = stringResource(R.string.shake_haptic_feedback),
                            description = stringResource(R.string.shake_haptic_feedback_desc),
                            checked = config.hapticFeedback,
                            enabled = isEnabled,
                            onCheckedChange = { checked ->
                                config = config.copy(hapticFeedback = checked)
                                ShakeSettings.saveHapticFeedback(sharedPrefs, checked)
                                if (checked) {
                                    com.ounben.amaradio.shake.ShakeFeedback.performHaptic(context)
                                }
                            }
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                colors = ButtonDefaults.textButtonColors(contentColor = AmaradioAmber)
            ) {
                Text(
                    text = stringResource(R.string.action_ok),
                    fontWeight = FontWeight.Bold,
                    color = AmaradioAmber
                )
            }
        }
    )
}

@Composable
private fun ShakeSectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier
            .padding(top = 2.dp)
            .semantics { heading() }
    )
}

@Composable
private fun ShakeRadioOptionRow(
    label: String,
    description: String?,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .selectable(
                selected = selected,
                enabled = enabled,
                role = Role.RadioButton,
                onClick = onClick
            )
            .padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(
            selected = selected,
            onClick = null,
            enabled = enabled,
            colors = RadioButtonDefaults.colors(
                selectedColor = AmaradioAmber,
                unselectedColor = MaterialTheme.colorScheme.onSurfaceVariant
            )
        )
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (!description.isNullOrBlank()) {
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun ShakeSwitchOptionRow(
    label: String,
    description: String?,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                onValueChange = onCheckedChange
            )
            .padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (!description.isNullOrBlank()) {
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(modifier = Modifier.width(8.dp))
        Switch(
            checked = checked,
            onCheckedChange = null,
            enabled = enabled
        )
    }
}
