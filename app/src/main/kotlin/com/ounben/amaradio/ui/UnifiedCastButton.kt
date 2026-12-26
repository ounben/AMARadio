package com.ounben.amaradio.ui

import android.Manifest
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.CastConnected
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.preference.PreferenceManager
import com.ounben.amaradio.R
import com.ounben.amaradio.cast.CastBackend
import com.ounben.amaradio.cast.CastManager
import com.ounben.amaradio.cast.fcast.FCastManager

@Composable
fun CastButton(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val sharedPref = remember(context) {
        try {
            PreferenceManager.getDefaultSharedPreferences(context.applicationContext)
        } catch (t: Throwable) {
            Log.w("ama_fcast_ui", "Failed to access SharedPreferences in CastButton", t)
            null
        }
    }
    var activeBackend by remember {
        mutableStateOf(
            CastBackend.resolve(
                try { sharedPref?.getString(CastBackend.PREF_KEY, null) } catch (_: Throwable) { null },
                CastManager.isGoogleCastSupported
            )
        )
    }

    DisposableEffect(sharedPref) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
            if (key == CastBackend.PREF_KEY || key == null) {
                activeBackend = CastBackend.resolve(
                    try { prefs.getString(CastBackend.PREF_KEY, null) } catch (_: Throwable) { null },
                    CastManager.isGoogleCastSupported
                )
            }
        }
        try {
            sharedPref?.registerOnSharedPreferenceChangeListener(listener)
        } catch (t: Throwable) {
            Log.w("ama_fcast_ui", "Failed to register cast backend listener", t)
        }
        onDispose {
            try {
                sharedPref?.unregisterOnSharedPreferenceChangeListener(listener)
            } catch (t: Throwable) {
                Log.w("ama_fcast_ui", "Failed to unregister cast backend listener", t)
            }
        }
    }

    when (activeBackend) {
        CastBackend.GOOGLE_CAST -> GoogleCastButton(modifier)
        CastBackend.FCAST -> FCastButton(modifier)
        CastBackend.UPNP -> FCastButton(modifier) // Fallback until UPnP backend is implemented
        CastBackend.NONE -> Unit
    }
}

@Composable
private fun FCastButton(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val fcastManager = remember(context) { FCastManager.getInstance(context.applicationContext) }
    val isCasting by fcastManager.isCasting.collectAsState()

    val requiredPermission = if (Build.VERSION.SDK_INT >= 37) {
        Manifest.permission.ACCESS_LOCAL_NETWORK
    } else null

    fun permissionGranted(): Boolean = try {
        requiredPermission == null ||
            ContextCompat.checkSelfPermission(context, requiredPermission) == PackageManager.PERMISSION_GRANTED
    } catch (t: Throwable) {
        Log.w("ama_fcast_ui", "Failed checking local network permission", t)
        false
    }

    var hasPermission by remember { mutableStateOf(permissionGranted()) }
    var showDeviceDialog by remember { mutableStateOf(false) }
    var showExplanation by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasPermission = granted
        if (granted) {
            showSettings = false
            showDeviceDialog = true
        } else {
            showSettings = true
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        hasPermission = permissionGranted()
        if (hasPermission) {
            showSettings = false
        }
    }

    IconButton(
        onClick = {
            if (hasPermission) {
                showDeviceDialog = true
            } else {
                showExplanation = true
            }
        },
        modifier = modifier.size(48.dp)
    ) {
        Icon(
            imageVector = if (isCasting) Icons.Default.CastConnected else Icons.Default.Cast,
            contentDescription = stringResource(
                if (isCasting) R.string.fcast_connected_content_desc else R.string.fcast_dialog_title
            ),
            tint = if (isCasting) AmaradioAmber else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(24.dp)
        )
    }

    if (showDeviceDialog) {
        FCastDeviceDialog(onDismiss = { showDeviceDialog = false })
    }

    if (showExplanation || showSettings) {
        AlertDialog(
            onDismissRequest = {
                showExplanation = false
                showSettings = false
            },
            containerColor = MaterialTheme.colorScheme.surface,
            tonalElevation = 0.dp,
            title = {
                Text(
                    text = stringResource(R.string.cast_network_title),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            },
            text = {
                Text(
                    text = stringResource(if (showSettings) R.string.cast_network_denied else R.string.cast_network_reason),
                    color = MaterialTheme.colorScheme.onSurface
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val openSettings = showSettings
                        showExplanation = false
                        showSettings = false
                        if (openSettings) {
                            try {
                                val settingsIntent = Intent(
                                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.parse("package:${context.packageName}")
                                )
                                com.ounben.amaradio.Utils.safeStartActivity(context, settingsIntent)
                            } catch (t: Throwable) {
                                Log.w("ama_fcast_ui", "Failed to open app details settings", t)
                            }
                        } else {
                            requiredPermission?.let {
                                try {
                                    permissionLauncher.launch(it)
                                } catch (t: Throwable) {
                                    Log.w("ama_fcast_ui", "Failed to launch local network permission request", t)
                                }
                            }
                        }
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = AmaradioAmber)
                ) {
                    Text(
                        text = stringResource(if (showSettings) R.string.cast_network_settings else R.string.action_ok),
                        color = AmaradioAmber,
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showExplanation = false
                        showSettings = false
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant)
                ) {
                    Text(
                        text = stringResource(R.string.action_cancel),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        )
    }
}
