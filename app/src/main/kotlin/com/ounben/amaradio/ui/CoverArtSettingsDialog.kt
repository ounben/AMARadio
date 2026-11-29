package com.ounben.amaradio.ui

import android.content.SharedPreferences
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.preference.PreferenceManager
import com.ounben.amaradio.R
import com.ounben.amaradio.coverart.CoverArtLookupService
import com.ounben.amaradio.coverart.CoverArtProvider

private const val PREF_LAST_ACTIVE_COVER_ART_PROVIDER = "settings_cover_art_last_provider"

@Composable
fun coverArtProviderDisplayLabel(provider: CoverArtProvider): String {
    return when (provider) {
        CoverArtProvider.OFF -> stringResource(R.string.cover_art_provider_off)
        CoverArtProvider.AUTO -> stringResource(R.string.cover_art_provider_auto)
        CoverArtProvider.MUSICBRAINZ -> stringResource(R.string.cover_art_provider_musicbrainz)
        CoverArtProvider.ITUNES -> stringResource(R.string.cover_art_provider_itunes)
    }
}

@Composable
fun CoverArtSettingsDialog(
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val sharedPrefs = remember(context) {
        try {
            PreferenceManager.getDefaultSharedPreferences(context)
        } catch (_: Exception) {
            null
        }
    }

    fun readCurrentProvider(): CoverArtProvider = try {
        CoverArtProvider.fromPrefValue(
            sharedPrefs?.getString(CoverArtLookupService.PREF_COVER_ART_PROVIDER, CoverArtProvider.OFF.prefValue)
        )
    } catch (_: Exception) {
        CoverArtProvider.OFF
    }

    fun readLastActiveProvider(): CoverArtProvider {
        val saved = try {
            CoverArtProvider.fromPrefValue(
                sharedPrefs?.getString(PREF_LAST_ACTIVE_COVER_ART_PROVIDER, CoverArtProvider.AUTO.prefValue)
            )
        } catch (_: Exception) {
            CoverArtProvider.AUTO
        }
        return if (saved == CoverArtProvider.OFF) CoverArtProvider.AUTO else saved
    }

    var currentProvider by remember(sharedPrefs) { mutableStateOf(readCurrentProvider()) }
    var lastActiveProvider by remember(sharedPrefs) {
        val initial = readCurrentProvider()
        mutableStateOf(if (initial != CoverArtProvider.OFF) initial else readLastActiveProvider())
    }

    DisposableEffect(sharedPrefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == CoverArtLookupService.PREF_COVER_ART_PROVIDER) {
                try {
                    val updated = readCurrentProvider()
                    currentProvider = updated
                    if (updated != CoverArtProvider.OFF) {
                        lastActiveProvider = updated
                    }
                } catch (_: Exception) {}
            }
        }
        try { sharedPrefs?.registerOnSharedPreferenceChangeListener(listener) } catch (_: Exception) {}
        onDispose {
            try { sharedPrefs?.unregisterOnSharedPreferenceChangeListener(listener) } catch (_: Exception) {}
        }
    }

    val isEnabled = currentProvider != CoverArtProvider.OFF
    val activeSelection = if (isEnabled) currentProvider else lastActiveProvider

    fun applyProvider(provider: CoverArtProvider) {
        currentProvider = provider
        if (provider != CoverArtProvider.OFF) {
            lastActiveProvider = provider
        }
        try {
            sharedPrefs?.edit {
                putString(CoverArtLookupService.PREF_COVER_ART_PROVIDER, provider.prefValue)
                if (provider != CoverArtProvider.OFF) {
                    putString(PREF_LAST_ACTIVE_COVER_ART_PROVIDER, provider.prefValue)
                }
            }
        } catch (_: Exception) {}
    }

    val providerOptions = listOf(
        CoverArtProvider.AUTO to stringResource(R.string.cover_art_provider_auto),
        CoverArtProvider.MUSICBRAINZ to stringResource(R.string.cover_art_provider_musicbrainz),
        CoverArtProvider.ITUNES to stringResource(R.string.cover_art_provider_itunes)
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Album,
                    contentDescription = null,
                    tint = AmaradioAmber,
                    modifier = Modifier.size(24.dp)
                )
                Text(
                    text = stringResource(R.string.settings_cover_art_lookup),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Master On/Off Switch
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(
                        width = if (isEnabled) 1.5.dp else 1.dp,
                        color = if (isEnabled) AmaradioAmber else MaterialTheme.colorScheme.outline
                    ),
                    tonalElevation = 0.dp
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .toggleable(
                                value = isEnabled,
                                role = Role.Switch,
                                onValueChange = { checked ->
                                    applyProvider(if (checked) lastActiveProvider else CoverArtProvider.OFF)
                                }
                            )
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.cover_art_enable_label),
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Switch(
                            checked = isEnabled,
                            onCheckedChange = null
                        )
                    }
                }

                // Online Provider Selection
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .alpha(if (isEnabled) 1f else 0.45f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    providerOptions.forEach { (provider, label) ->
                        val selected = activeSelection == provider
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .selectable(
                                    selected = selected,
                                    enabled = isEnabled,
                                    role = Role.RadioButton,
                                    onClick = { applyProvider(provider) }
                                )
                                .padding(horizontal = 4.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = selected,
                                onClick = null,
                                enabled = isEnabled,
                                colors = RadioButtonDefaults.colors(
                                    selectedColor = AmaradioAmber,
                                    unselectedColor = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = label,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                // Privacy Notice Card
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    tonalElevation = 0.dp
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.PrivacyTip,
                            contentDescription = null,
                            tint = AmaradioAmber,
                            modifier = Modifier.padding(top = 2.dp).size(18.dp)
                        )
                        Text(
                            text = stringResource(R.string.cover_art_privacy_notice),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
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
