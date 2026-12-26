package com.ounben.amaradio.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.ounben.amaradio.AMARadioApp
import com.ounben.amaradio.R
import com.ounben.amaradio.Utils
import com.ounben.amaradio.players.PlayStationTask
import com.ounben.amaradio.players.selector.PlayerType
import com.ounben.amaradio.station.DataRadioStation
import com.ounben.amaradio.station.StationActions

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CustomStationsTab(
    viewModel: CustomStationsViewModel,
    onStationClick: (DataRadioStation) -> Unit,
    onFavoriteClick: (DataRadioStation) -> Unit,
    isFavorite: (String) -> Boolean
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var showAddDialog by rememberSaveable { mutableStateOf(false) }
    var droppedStreamName by rememberSaveable { mutableStateOf<String?>(null) }
    var droppedStreamUrl by rememberSaveable { mutableStateOf<String?>(null) }
    var stationToEdit by rememberSaveable { mutableStateOf<DataRadioStation?>(null) }
    var stationToDelete by rememberSaveable { mutableStateOf<DataRadioStation?>(null) }
    var stationWithOptions by rememberSaveable { mutableStateOf<DataRadioStation?>(null) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .externalMediaDropTarget(
                context = context,
                coroutineScope = coroutineScope,
                onStreamUrlDropped = { dropped ->
                    droppedStreamName = dropped.suggestedName
                    droppedStreamUrl = dropped.streamUrl
                    showAddDialog = true
                },
                onPlaylistFirstStationReady = onStationClick,
            )
    ) {
        if (uiState.filteredStations.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                Text(
                    text = stringResource(R.string.searchpreference_no_results),
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        } else {
            ReorderableStationList(
                stations = uiState.filteredStations,
                isGrid = uiState.isGrid,
                onStationClick = { station ->
                    val stationToPlay = station.copy().apply {
                        playableUrl = station.playableUrl
                        queue = (context.applicationContext as? AMARadioApp)?.customStationManager
                    }
                    onStationClick(stationToPlay)
                },
                onFavoriteClick = onFavoriteClick,
                isFavorite = isFavorite,
                onReorder = { viewModel.updateAllOrder(it) },
                onLongClick = { stationWithOptions = it },
                showFavoriteIcon = true
            )
        }

        Surface(
            onClick = { showAddDialog = true },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 132.dp, bottom = 12.dp)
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
                    contentDescription = stringResource(R.string.action_add_custom),
                    modifier = Modifier.size(24.dp),
                    tint = AmaradioAmber
                )
            }
        }
    }

    if (showAddDialog) {
        AddEditCustomStationDialog(
            initialName = droppedStreamName,
            initialUrl = droppedStreamUrl,
            onDismiss = {
                showAddDialog = false
                droppedStreamName = null
                droppedStreamUrl = null
            },
            onConfirm = { name, url, iconUri ->
                viewModel.addCustomStation(name, url, iconUri)
                showAddDialog = false
                droppedStreamName = null
                droppedStreamUrl = null
            },
            onPlayDirectly = { name, url ->
                val directStation = DataRadioStation(
                    Name = name.ifBlank { suggestStationNameFromUrl(url) },
                    StationUuid = com.ounben.amaradio.CustomStationManager.generateUuidFromUrl(url),
                    StreamUrl = url.trim(),
                )
                showAddDialog = false
                droppedStreamName = null
                droppedStreamUrl = null
                onStationClick(directStation)
            },
        )
    }

    stationToEdit?.let { station ->
        AddEditCustomStationDialog(
            station = station,
            onDismiss = { stationToEdit = null },
            onConfirm = { name, url, iconUri ->
                val updated = station.copy(Name = name, StreamUrl = url)
                viewModel.updateCustomStation(updated, iconUri)
                stationToEdit = null
            }
        )
    }

    stationToDelete?.let { station ->
        val isDark = isSystemInDarkTheme()
        val deleteRedColor = if (isDark) SolidRedError else SolidRedErrorLight

        AlertDialog(
            onDismissRequest = { stationToDelete = null },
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
                    text = station.Name,
                    color = MaterialTheme.colorScheme.onSurface
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.remove(station.StationUuid)
                        stationToDelete = null
                    },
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
                    onClick = { stationToDelete = null },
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

    stationWithOptions?.let { station ->
        CustomStationOptionsDialog(
            station = station,
            isFavorite = isFavorite(station.StationUuid),
            onFavoriteClick = { onFavoriteClick(station) },
            onDismiss = { stationWithOptions = null },
            onEdit = { 
                stationToEdit = station
                stationWithOptions = null
            },
            onDelete = {
                stationToDelete = station
                stationWithOptions = null
            }
        )
    }
}

@Composable
fun CustomStationOptionsDialog(
    station: DataRadioStation,
    isFavorite: Boolean,
    onFavoriteClick: () -> Unit,
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        title = { Text(station.Name, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface) },
        text = {
            Column {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.detail_play), color = MaterialTheme.colorScheme.onSurface) },
                    leadingContent = { Icon(Icons.Default.PlayCircle, contentDescription = null, tint = AmaradioAmber) },
                    modifier = Modifier.clickable {
                        StationActions.playInAMARadio(context, station)
                        onDismiss()
                    },
                    colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface)
                )
                ListItem(
                    headlineContent = { Text(stringResource(R.string.action_play_in_external), color = MaterialTheme.colorScheme.onSurface) },
                    leadingContent = { Icon(Icons.Default.PlayArrow, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface) },
                    modifier = Modifier.clickable {
                        Utils.playAndWarnIfMetered(context, station, PlayerType.EXTERNAL) {
                            PlayStationTask.playExternal(station, context).execute()
                        }
                        onDismiss()
                    },
                    colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface)
                )
                ListItem(
                    headlineContent = { 
                        Text(
                            text = stringResource(if (isFavorite) R.string.action_starred_remove else R.string.action_starred_add),
                            color = MaterialTheme.colorScheme.onSurface
                        ) 
                    },
                    leadingContent = { 
                        Icon(
                            imageVector = if (isFavorite) Icons.Filled.Star else Icons.Outlined.StarOutline, 
                            contentDescription = null, 
                            tint = if (isFavorite) AmaradioAmber else MaterialTheme.colorScheme.onSurface
                        ) 
                    },
                    modifier = Modifier.clickable {
                        onFavoriteClick()
                        onDismiss()
                    },
                    colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface)
                )
                
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp), thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)

                ListItem(
                    headlineContent = { Text(stringResource(R.string.action_edit), color = MaterialTheme.colorScheme.onSurface) },
                    leadingContent = { Icon(Icons.Default.Edit, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface) },
                    modifier = Modifier.clickable { onEdit() },
                    colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface)
                )

                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp), thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)

                ListItem(
                    headlineContent = { Text(stringResource(R.string.action_station_visit_website), color = MaterialTheme.colorScheme.onSurface) },
                    leadingContent = { Icon(Icons.Default.Language, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface) },
                    modifier = Modifier.clickable {
                        StationActions.openStationHomeUrl(context, station)
                        onDismiss()
                    },
                    colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface)
                )
                ListItem(
                    headlineContent = { Text(stringResource(R.string.action_station_share), color = MaterialTheme.colorScheme.onSurface) },
                    leadingContent = { Icon(Icons.Default.Share, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface) },
                    modifier = Modifier.clickable {
                        StationActions.share(context, station)
                        onDismiss()
                    },
                    colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface)
                )

                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp), thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)

                ListItem(
                    headlineContent = { Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error) },
                    leadingContent = { Icon(painter = painterResource(R.drawable.delete_24), contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                    modifier = Modifier.clickable { onDelete() },
                    colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface)
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { 
                Text(stringResource(R.string.action_cancel), color = MaterialTheme.colorScheme.onSurfaceVariant) 
            }
        }
    )
}

@Composable
fun AddEditCustomStationDialog(
    station: DataRadioStation? = null,
    initialName: String? = null,
    initialUrl: String? = null,
    onDismiss: () -> Unit,
    onConfirm: (String, String, Uri?) -> Unit,
    onPlayDirectly: ((String, String) -> Unit)? = null,
) {
    val stateKey = station?.StationUuid ?: initialUrl ?: ""
    var name by rememberSaveable(stateKey) { mutableStateOf(station?.Name ?: initialName ?: "") }
    var url by rememberSaveable(stateKey) { mutableStateOf(station?.StreamUrl ?: initialUrl ?: "") }
    var iconUri by rememberSaveable(stateKey) { mutableStateOf<Uri?>(null) }
    
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        iconUri = uri
    }
    val launchPhotoPicker: () -> Unit = {
        try {
            photoPickerLauncher.launch("image/*")
        } catch (t: Throwable) {
            android.util.Log.w("CustomStationsTab", "Failed to launch image picker", t)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        title = {
            Text(
                text = if (station == null) stringResource(R.string.action_add_custom) else stringResource(R.string.action_edit),
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
        },
        text = {
            Column(
                modifier = Modifier.disableAutofillContextMenu(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.station_name)) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AmaradioAmber,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                        focusedTextColor = MaterialTheme.colorScheme.onSurface,
                        unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                        focusedLabelColor = AmaradioAmber
                    )
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text(stringResource(R.string.stream_url)) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AmaradioAmber,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                        focusedTextColor = MaterialTheme.colorScheme.onSurface,
                        unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                        focusedLabelColor = AmaradioAmber
                    )
                )
                
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
                ) {
                    val dialogContext = LocalContext.current
                    val loadIcons by Utils.observeLoadIcons(dialogContext).collectAsStateWithLifecycle()
                    val model: Any? = iconUri ?: Utils.resolveEffectiveStationIconUrl(station?.IconUrl, loadIcons)
                    if (model != null) {
                        AsyncImage(
                            model = model,
                            contentDescription = null,
                            modifier = Modifier
                                .size(56.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
                                .clickable { launchPhotoPicker() },
                            contentScale = ContentScale.Crop
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(8.dp))
                                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
                                .clickable { launchPhotoPicker() },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.Image, 
                                contentDescription = null, 
                                modifier = Modifier.size(28.dp),
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                    
                    Spacer(modifier = Modifier.weight(1f))

                    TextButton(
                        onClick = { launchPhotoPicker() },
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant)
                    ) {
                        Text(
                            text = stringResource(R.string.select_image),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        },
        confirmButton = {
            val isEnabled = name.isNotBlank() && url.isNotBlank()
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (onPlayDirectly != null) {
                    TextButton(
                        onClick = { if (url.isNotBlank()) onPlayDirectly(name, url) },
                        enabled = url.isNotBlank(),
                        colors = ButtonDefaults.textButtonColors(
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            disabledContentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                        )
                    ) {
                        Text(
                            text = stringResource(R.string.detail_play),
                            fontWeight = FontWeight.Bold,
                            color = if (url.isNotBlank()) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                        )
                    }
                }
                TextButton(
                    onClick = { if (isEnabled) onConfirm(name, url, iconUri) },
                    enabled = isEnabled,
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = AmaradioAmber,
                        disabledContentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                    )
                ) {
                    Text(
                        text = stringResource(R.string.action_save),
                        fontWeight = FontWeight.Bold,
                        color = if (isEnabled) AmaradioAmber else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                    )
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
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
