package com.ounben.amaradio.favorites

import android.app.Activity
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.ounben.amaradio.backup.BackupFileHelper
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ounben.amaradio.AMARadioApp
import com.ounben.amaradio.R
import com.ounben.amaradio.Utils
import com.ounben.amaradio.database.user.FavoriteListEntity
import com.ounben.amaradio.station.DataRadioStation
import com.ounben.amaradio.ui.AmaradioAmber
import com.ounben.amaradio.ui.BindListScrollRangeAccessibility
import com.ounben.amaradio.ui.DialogScrollNavigationRow
import com.ounben.amaradio.ui.StationDragSessionState
import com.ounben.amaradio.ui.StationIcon
import com.ounben.amaradio.ui.listItemSemantics
import com.ounben.amaradio.ui.stationDropTarget
import com.ounben.amaradio.ui.verticalScrollbar
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.ounben.amaradio.ui.ReorderableItem
import com.ounben.amaradio.ui.rememberReorderableLazyListState

@Composable
fun FavoritePlaylistFilterBar(
    lists: List<FavoriteListEntity>,
    selectedListId: String?,
    totalFavoritesCount: Int,
    listItemCounts: Map<String, Int>,
    onSelectList: (String?) -> Unit,
    onCreateListClick: () -> Unit,
    onImportListClick: () -> Unit = {},
    onManageListsClick: () -> Unit,
    onStationDroppedOnList: ((DataRadioStation, String?) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var showDropdown by remember { mutableStateOf(false) }

    val allLabel = stringResource(R.string.favorite_list_all)
    val selectedList = remember(lists, selectedListId) {
        lists.find { it.id == selectedListId }
    }
    val isFiltered = selectedList != null
    val displayLabel = selectedList?.name ?: allLabel
    val filterSemanticsDesc = stringResource(R.string.accessibility_filter_playlist, displayLabel)

    Surface(
        tonalElevation = 0.dp,
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.secondary
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(modifier = Modifier.weight(1f)) {
                FilterChip(
                    selected = isFiltered,
                    onClick = { showDropdown = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .stationDropTarget(
                            enabled = onStationDroppedOnList != null,
                            highlightShape = RoundedCornerShape(8.dp),
                            onStationDropped = { station ->
                                onStationDroppedOnList?.invoke(station, selectedListId)
                            },
                        )
                        .semantics(mergeDescendants = true) {
                            contentDescription = filterSemanticsDesc
                        },
                    label = {
                        Text(
                            text = displayLabel,
                            fontWeight = if (isFiltered) FontWeight.Bold else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.clearAndSetSemantics { }
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.PlaylistPlay,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    trailingIcon = {
                        Icon(
                            imageVector = Icons.Default.ArrowDropDown,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = isFiltered,
                        borderColor = MaterialTheme.colorScheme.outline,
                        selectedBorderColor = AmaradioAmber,
                        borderWidth = 1.dp,
                        selectedBorderWidth = 1.5.dp
                    ),
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        labelColor = MaterialTheme.colorScheme.onSurface,
                        iconColor = MaterialTheme.colorScheme.onSurface,
                        selectedContainerColor = MaterialTheme.colorScheme.surface,
                        selectedLabelColor = AmaradioAmber,
                        selectedLeadingIconColor = AmaradioAmber,
                        selectedTrailingIconColor = AmaradioAmber
                    )
                )

                DropdownMenu(
                    expanded = showDropdown,
                    onDismissRequest = { showDropdown = false },
                    modifier = Modifier.background(MaterialTheme.colorScheme.surface)
                ) {
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = "$allLabel ($totalFavoritesCount)",
                                fontWeight = if (!isFiltered) FontWeight.Bold else FontWeight.Normal,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        },
                        onClick = {
                            onSelectList(null)
                            showDropdown = false
                        }
                    )

                    if (lists.isNotEmpty()) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline, thickness = 0.5.dp)
                        lists.forEach { list ->
                            val count = listItemCounts[list.id] ?: 0
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "${list.name} ($count)",
                                        fontWeight = if (selectedListId == list.id) FontWeight.Bold else FontWeight.Normal,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                },
                                onClick = {
                                    onSelectList(list.id)
                                    showDropdown = false
                                }
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline, thickness = 0.5.dp)
                    DropdownMenuItem(
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        },
                        text = {
                            Text(
                                text = stringResource(R.string.favorite_list_create),
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        },
                        onClick = {
                            showDropdown = false
                            onCreateListClick()
                        }
                    )
                    DropdownMenuItem(
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.FileDownload,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        },
                        text = {
                            Text(
                                text = stringResource(R.string.favorite_list_import),
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        },
                        onClick = {
                            showDropdown = false
                            onImportListClick()
                        }
                    )
                }
            }

            IconButton(
                onClick = onManageListsClick,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Settings,
                    contentDescription = stringResource(R.string.favorite_list_manage),
                    modifier = Modifier.size(20.dp),
                    tint = MaterialTheme.colorScheme.onSecondary
                )
            }

            IconButton(
                onClick = { onSelectList(null) },
                enabled = isFiltered,
                modifier = Modifier.size(48.dp),
                colors = IconButtonDefaults.iconButtonColors(
                    contentColor = AmaradioAmber,
                    disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                )
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = stringResource(R.string.action_clear_playlist_filter),
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        AnimatedVisibility(
            visible = onStationDroppedOnList != null &&
                StationDragSessionState.isDraggingStation &&
                lists.isNotEmpty()
        ) {
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp),
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                items(lists, key = { it.id }) { list ->
                    FilterChip(
                        selected = selectedListId == list.id,
                        onClick = { onSelectList(list.id) },
                        modifier = Modifier.stationDropTarget(
                            highlightShape = RoundedCornerShape(8.dp),
                            onStationDropped = { station ->
                                onStationDroppedOnList?.invoke(station, list.id)
                            },
                        ),
                        label = {
                            Text(
                                text = list.name,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.PlaylistAdd,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = MaterialTheme.colorScheme.surface,
                            labelColor = MaterialTheme.colorScheme.onSurface,
                            iconColor = AmaradioAmber,
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = AmaradioAmber,
                            selectedLeadingIconColor = AmaradioAmber,
                        ),
                    )
                }
            }
        }
        }
    }
}

@Composable
fun CreateEditFavoriteListDialog(
    initialName: String = "",
    isRename: Boolean = false,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var text by rememberSaveable(initialName) { mutableStateOf(initialName) }
    val trimmed = text.trim()

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        title = {
            Text(
                text = stringResource(if (isRename) R.string.favorite_list_rename else R.string.favorite_list_create),
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
        },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text(stringResource(R.string.favorite_list_name_hint)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = AmaradioAmber,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                    focusedTextColor = MaterialTheme.colorScheme.onSurface,
                    unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                    focusedLabelColor = AmaradioAmber,
                    unfocusedLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    cursorColor = AmaradioAmber
                )
            )
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (trimmed.isNotEmpty()) {
                        onConfirm(trimmed)
                    }
                },
                enabled = trimmed.isNotEmpty(),
                modifier = Modifier.heightIn(min = 48.dp),
                colors = ButtonDefaults.textButtonColors(
                    contentColor = AmaradioAmber,
                    disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                )
            ) {
                Text(
                    text = stringResource(R.string.action_save),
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
                    text = stringResource(R.string.action_cancel),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    )
}

@Composable
fun ManageFavoriteListsDialog(
    lists: List<FavoriteListEntity>,
    listItemCounts: Map<String, Int>,
    onReorder: (List<FavoriteListEntity>) -> Unit,
    onRename: (FavoriteListEntity) -> Unit,
    onEditStations: (FavoriteListEntity) -> Unit,
    onExport: (FavoriteListEntity) -> Unit,
    onDelete: (FavoriteListEntity) -> Unit,
    onCreateNew: () -> Unit,
    onImport: () -> Unit,
    onDismiss: () -> Unit
) {
    val listsLocal = remember { mutableStateListOf<FavoriteListEntity>() }
    var listToMove by remember { mutableStateOf<Pair<Int, FavoriteListEntity>?>(null) }
    var isDraggingAny by remember { mutableStateOf(false) }
    var hasPendingDragOrder by remember { mutableStateOf(false) }
    var lastSubmittedIds by remember { mutableStateOf<List<String>?>(null) }

    val commitListsOrder: (List<FavoriteListEntity>) -> Unit = { newOrder ->
        lastSubmittedIds = newOrder.map { it.id }
        onReorder(newOrder)
    }

    LaunchedEffect(lists, isDraggingAny) {
        if (isDraggingAny) return@LaunchedEffect
        val incomingIds = lists.map { it.id }
        val pendingIds = lastSubmittedIds
        if (pendingIds != null) {
            if (incomingIds == pendingIds) {
                lastSubmittedIds = null
            } else if (incomingIds.size == pendingIds.size && incomingIds.toSet() == pendingIds.toSet()) {
                return@LaunchedEffect
            } else {
                lastSubmittedIds = null
            }
        }
        if (listsLocal.toList() != lists) {
            listsLocal.clear()
            listsLocal.addAll(lists)
        }
    }

    val moveListSafely: (fromIndex: Int, toIndex: Int, source: String) -> Boolean = { fromIndex, toIndex, source ->
        if (fromIndex !in listsLocal.indices || toIndex !in listsLocal.indices) {
            Log.w(
                "ManageFavoriteListsDialog",
                "Ignoring out-of-bounds playlist reorder ($source): from=$fromIndex, to=$toIndex, size=${listsLocal.size}"
            )
            false
        } else if (fromIndex == toIndex) {
            false
        } else {
            listsLocal.add(toIndex, listsLocal.removeAt(fromIndex))
            true
        }
    }

    val lazyListState = rememberLazyListState()
    val reorderableState = rememberReorderableLazyListState(lazyListState) { from, to ->
        if (moveListSafely(from.index, to.index, "drag")) {
            hasPendingDragOrder = true
        }
    }

    val moveToTopLabel = stringResource(R.string.action_move_to_top)
    val moveUpLabel = stringResource(R.string.action_move_up)
    val moveDownLabel = stringResource(R.string.action_move_down)

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        title = {
            Text(
                text = stringResource(R.string.favorite_list_manage),
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                if (listsLocal.isEmpty()) {
                    Text(
                        text = stringResource(R.string.favorite_list_none_yet),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                } else {
                    BindListScrollRangeAccessibility(listState = lazyListState, enabled = listsLocal.isNotEmpty())
                    LazyColumn(
                        state = lazyListState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 360.dp)
                            .verticalScrollbar(lazyListState)
                    ) {
                        itemsIndexed(listsLocal, key = { _, item -> item.id }) { index, list ->
                            ReorderableItem(reorderableState, key = list.id) { isDragging ->
                                val itemScope = this
                                val elevation by animateDpAsState(if (isDragging) 8.dp else 0.dp)
                                val count = listItemCounts[list.id] ?: 0
                                val reorderLabel = stringResource(R.string.accessibility_reorder_station, list.name)

                                val customActionsList = remember(index, listsLocal.size, moveToTopLabel, moveUpLabel, moveDownLabel) {
                                    val actions = mutableListOf<CustomAccessibilityAction>()
                                    if (index > 0) {
                                        actions.add(CustomAccessibilityAction(label = moveToTopLabel) {
                                            if (moveListSafely(index, 0, "a11y_top")) {
                                                commitListsOrder(listsLocal.toList())
                                            }
                                            true
                                        })
                                        actions.add(CustomAccessibilityAction(label = moveUpLabel) {
                                            if (moveListSafely(index, index - 1, "a11y_up")) {
                                                commitListsOrder(listsLocal.toList())
                                            }
                                            true
                                        })
                                    }
                                    if (index < listsLocal.lastIndex) {
                                        actions.add(CustomAccessibilityAction(label = moveDownLabel) {
                                            if (moveListSafely(index, index + 1, "a11y_down")) {
                                                commitListsOrder(listsLocal.toList())
                                            }
                                            true
                                        })
                                    }
                                    actions
                                }

                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .graphicsLayer {
                                            scaleX = if (isDragging) 1.03f else 1f
                                            scaleY = if (isDragging) 1.03f else 1f
                                        },
                                    color = if (isDragging) {
                                        MaterialTheme.colorScheme.surfaceVariant
                                    } else {
                                        MaterialTheme.colorScheme.surface
                                    },
                                    shadowElevation = elevation,
                                    tonalElevation = 0.dp
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 8.dp, bottom = 2.dp)
                                    ) {
                                        Text(
                                            text = "${list.name} ($count)",
                                            style = MaterialTheme.typography.bodyLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .listItemSemantics(index)
                                                .padding(horizontal = 4.dp)
                                        )
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            IconButton(
                                                onClick = { onEditStations(list) },
                                                modifier = Modifier.size(48.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.AutoMirrored.Filled.PlaylistAdd,
                                                    contentDescription = stringResource(R.string.accessibility_playlist_edit_stations, list.name),
                                                    tint = MaterialTheme.colorScheme.onSurface
                                                )
                                            }
                                            IconButton(
                                                onClick = { onRename(list) },
                                                modifier = Modifier.size(48.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Edit,
                                                    contentDescription = stringResource(R.string.accessibility_playlist_rename, list.name),
                                                    tint = MaterialTheme.colorScheme.onSurface
                                                )
                                            }
                                            IconButton(
                                                onClick = { onExport(list) },
                                                modifier = Modifier.size(48.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.FileUpload,
                                                    contentDescription = stringResource(R.string.accessibility_playlist_export, list.name),
                                                    tint = MaterialTheme.colorScheme.onSurface
                                                )
                                            }
                                            IconButton(
                                                onClick = { onDelete(list) },
                                                modifier = Modifier.size(48.dp)
                                            ) {
                                                Icon(
                                                    painter = painterResource(R.drawable.delete_24),
                                                    contentDescription = stringResource(R.string.accessibility_playlist_delete, list.name),
                                                    tint = MaterialTheme.colorScheme.onSurface
                                                )
                                            }
                                            Spacer(modifier = Modifier.weight(1f))
                                            with(itemScope) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(48.dp)
                                                        .clickable(role = Role.Button) { listToMove = index to list }
                                                        .draggableHandle(
                                                            onDragStarted = {
                                                                isDraggingAny = true
                                                                hasPendingDragOrder = false
                                                            },
                                                            onDragStopped = {
                                                                isDraggingAny = false
                                                                if (hasPendingDragOrder) {
                                                                    hasPendingDragOrder = false
                                                                    commitListsOrder(listsLocal.toList())
                                                                }
                                                            }
                                                        )
                                                        .semantics(mergeDescendants = true) {
                                                            contentDescription = reorderLabel
                                                            customActions = customActionsList
                                                        },
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.DragHandle,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.onSurface,
                                                        modifier = Modifier.size(24.dp)
                                                    )
                                                }
                                            }
                                        }
                                        if (index < listsLocal.lastIndex) {
                                            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                HorizontalDivider(
                    modifier = Modifier.padding(top = 8.dp),
                    thickness = 0.5.dp,
                    color = MaterialTheme.colorScheme.outline
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clickable(role = Role.Button, onClick = onCreateNew)
                                .padding(horizontal = 4.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = stringResource(R.string.favorite_list_create),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clickable(role = Role.Button, onClick = onImport)
                                .padding(horizontal = 4.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.FileDownload,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = stringResource(R.string.favorite_list_import),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    if (listsLocal.size > 1) {
                        DialogScrollNavigationRow(
                            listState = lazyListState,
                            modifier = Modifier.padding(start = 8.dp, bottom = 4.dp)
                        )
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
                    text = stringResource(R.string.accessibility_close),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    )

    listToMove?.let { (currentIndex, list) ->
        PlaylistPositionPickerDialog(
            list = list,
            currentIndex = currentIndex,
            allLists = listsLocal.toList(),
            onPositionSelected = { targetIndex ->
                if (moveListSafely(currentIndex, targetIndex, "position_picker")) {
                    commitListsOrder(listsLocal.toList())
                }
                listToMove = null
            },
            onDismiss = { listToMove = null }
        )
    }
}

@Composable
fun PlaylistPositionPickerDialog(
    list: FavoriteListEntity,
    currentIndex: Int,
    allLists: List<FavoriteListEntity>,
    onPositionSelected: (targetIndex: Int) -> Unit,
    onDismiss: () -> Unit
) {
    val currentLabel = stringResource(R.string.label_current_position)
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (currentIndex - 2).coerceAtLeast(0))
    val firstItemFocusRequester = remember { FocusRequester() }
    val lastItemFocusRequester = remember { FocusRequester() }
    BindListScrollRangeAccessibility(listState = listState, enabled = allLists.isNotEmpty())

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        title = {
            Text(
                text = stringResource(R.string.dialog_move_to_position_title, list.name),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
        },
        text = {
            Box(modifier = Modifier.fillMaxWidth()) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .verticalScrollbar(listState),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    itemsIndexed(allLists) { idx, targetList ->
                        val isCurrent = idx == currentIndex
                        val itemText = "${idx + 1}. ${targetList.name}${if (isCurrent) " $currentLabel" else ""}"

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .then(
                                    when {
                                        allLists.size <= 1 -> Modifier
                                        idx == 0 -> Modifier.focusRequester(firstItemFocusRequester)
                                        idx == allLists.lastIndex -> Modifier.focusRequester(lastItemFocusRequester)
                                        else -> Modifier
                                    }
                                )
                                .selectable(
                                    selected = isCurrent,
                                    role = Role.RadioButton,
                                    onClick = {
                                        if (idx != currentIndex) {
                                            onPositionSelected(idx)
                                        } else {
                                            onDismiss()
                                        }
                                    }
                                )
                                .listItemSemantics(idx)
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = isCurrent,
                                onClick = null,
                                colors = RadioButtonDefaults.colors(
                                    selectedColor = AmaradioAmber,
                                    unselectedColor = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = itemText,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                                color = if (isCurrent) AmaradioAmber else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                if (allLists.size > 1) {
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
        },
        confirmButton = {},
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

@Composable
fun DeleteFavoriteListConfirmDialog(
    list: FavoriteListEntity,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val deleteRedColor = MaterialTheme.colorScheme.error

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        title = {
            Text(
                text = stringResource(R.string.favorite_list_delete_title),
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
        },
        text = {
            Text(
                text = stringResource(R.string.favorite_list_delete_message, list.name),
                style = MaterialTheme.typography.bodyMedium,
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
                    text = stringResource(R.string.action_delete),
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
                    text = stringResource(R.string.action_cancel),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    )
}

@Composable
fun AssignFavoriteListsDialog(
    station: DataRadioStation,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val favoriteListManager = remember(context) {
        (context.applicationContext as AMARadioApp).favoriteListManager
    }
    val lists by favoriteListManager.listsFlow.collectAsStateWithLifecycle()
    var selectedIds by remember(station.StationUuid) {
        mutableStateOf(favoriteListManager.getListIdsForStationSync(station.StationUuid))
    }
    var showCreateDialog by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        title = {
            Column {
                Text(
                    text = stringResource(R.string.favorite_list_assign_title),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = station.Name,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                if (lists.isEmpty()) {
                    Text(
                        text = stringResource(R.string.favorite_list_none_yet),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                } else {
                    val assignListState = rememberLazyListState()
                    BindListScrollRangeAccessibility(listState = assignListState, enabled = lists.isNotEmpty())
                    LazyColumn(
                        state = assignListState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 320.dp)
                            .verticalScrollbar(assignListState)
                    ) {
                        itemsIndexed(lists, key = { _, item -> item.id }) { index, list ->
                            val isChecked = list.id in selectedIds
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .toggleable(
                                        value = isChecked,
                                        role = Role.Checkbox,
                                        onValueChange = { checked ->
                                            selectedIds = if (checked) selectedIds + list.id else selectedIds - list.id
                                        }
                                    )
                                    .listItemSemantics(index)
                                    .padding(horizontal = 4.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = isChecked,
                                    onCheckedChange = null,
                                    colors = CheckboxDefaults.colors(
                                        checkedColor = AmaradioAmber,
                                        uncheckedColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        checkmarkColor = Color.Black
                                    )
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = list.name,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))
                TextButton(
                    onClick = { showCreateDialog = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Start,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.favorite_list_create),
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    favoriteListManager.setStationLists(station, selectedIds)
                    onDismiss()
                },
                modifier = Modifier.heightIn(min = 48.dp),
                colors = ButtonDefaults.textButtonColors(contentColor = AmaradioAmber)
            ) {
                Text(stringResource(R.string.action_save), fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp),
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant)
            ) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )

    if (showCreateDialog) {
        CreateEditFavoriteListDialog(
            onConfirm = { newName ->
                favoriteListManager.createList(newName) { createdId ->
                    selectedIds = selectedIds + createdId
                }
                showCreateDialog = false
            },
            onDismiss = { showCreateDialog = false }
        )
    }
}

@Composable
fun ManagePlaylistStationsDialog(
    list: FavoriteListEntity,
    allFavorites: List<DataRadioStation>,
    initialSelectedUuids: Set<String>,
    onSave: (Set<String>) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedUuids by remember(list.id, initialSelectedUuids) {
        mutableStateOf(initialSelectedUuids)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        title = {
            Column {
                Text(
                    text = list.name,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = stringResource(R.string.favorite_list_edit_stations),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        text = {
            if (allFavorites.isEmpty()) {
                Text(
                    text = stringResource(R.string.searchpreference_no_results),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                val stationsListState = rememberLazyListState()
                val firstStationFocusRequester = remember { FocusRequester() }
                val lastStationFocusRequester = remember { FocusRequester() }
                BindListScrollRangeAccessibility(listState = stationsListState, enabled = allFavorites.isNotEmpty())
                Box(modifier = Modifier.fillMaxWidth()) {
                    LazyColumn(
                        state = stationsListState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 360.dp)
                            .verticalScrollbar(stationsListState)
                    ) {
                        itemsIndexed(allFavorites, key = { _, item -> item.StationUuid }) { index, station ->
                            val isChecked = station.StationUuid in selectedUuids
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .then(
                                        when {
                                            allFavorites.size <= 1 -> Modifier
                                            index == 0 -> Modifier.focusRequester(firstStationFocusRequester)
                                            index == allFavorites.lastIndex -> Modifier.focusRequester(lastStationFocusRequester)
                                            else -> Modifier
                                        }
                                    )
                                    .toggleable(
                                        value = isChecked,
                                        role = Role.Checkbox,
                                        onValueChange = { checked ->
                                            selectedUuids = if (checked) {
                                                selectedUuids + station.StationUuid
                                            } else {
                                                selectedUuids - station.StationUuid
                                            }
                                        }
                                    )
                                    .listItemSemantics(index)
                                    .padding(vertical = 6.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = isChecked,
                                    onCheckedChange = null,
                                    colors = CheckboxDefaults.colors(
                                        checkedColor = AmaradioAmber,
                                        uncheckedColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        checkmarkColor = Color.Black
                                    )
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Box(modifier = Modifier.size(40.dp)) {
                                    StationIcon(
                                        stationName = station.Name,
                                        stationUuid = station.StationUuid,
                                        iconUrl = station.IconUrl,
                                        modifier = Modifier.size(40.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = station.Name,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                    if (allFavorites.size > 1) {
                        DialogScrollNavigationRow(
                            listState = stationsListState,
                            firstItemFocusRequester = firstStationFocusRequester,
                            lastItemFocusRequester = lastStationFocusRequester,
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(end = 8.dp, bottom = 8.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onSave(selectedUuids)
                    onDismiss()
                },
                modifier = Modifier.heightIn(min = 48.dp),
                colors = ButtonDefaults.textButtonColors(contentColor = AmaradioAmber)
            ) {
                Text(stringResource(R.string.action_save), fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp),
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant)
            ) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

@Composable
fun PlaylistImportConflictDialog(
    existingName: String,
    onReplace: () -> Unit,
    onImportAsCopy: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        title = {
            Text(
                text = stringResource(R.string.favorite_list_import_exists_title),
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = stringResource(R.string.favorite_list_import_exists_message, existingName),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(4.dp))
                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable(role = Role.Button, onClick = onReplace)
                        .padding(horizontal = 4.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.action_replace),
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Bold,
                        color = AmaradioAmber
                    )
                }
                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable(role = Role.Button, onClick = onImportAsCopy)
                        .padding(horizontal = 4.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.favorite_list_import_copy),
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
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
                    text = stringResource(R.string.action_cancel),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    )
}

@Composable
fun SelectPlaylistToExportDialog(
    lists: List<FavoriteListEntity>,
    totalFavoritesCount: Int,
    listItemCounts: Map<String, Int>,
    onSelectAll: () -> Unit,
    onSelect: (FavoriteListEntity) -> Unit,
    onDismiss: () -> Unit
) {
    val allLabel = stringResource(R.string.favorite_list_all)
    val listState = rememberLazyListState()
    val firstItemFocusRequester = remember { FocusRequester() }
    val lastItemFocusRequester = remember { FocusRequester() }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        title = {
            Text(
                text = stringResource(R.string.favorite_list_export),
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
        },
        text = {
            Box(modifier = Modifier.fillMaxWidth()) {
                BindListScrollRangeAccessibility(listState = listState, enabled = true)
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .verticalScrollbar(listState)
                ) {
                    item(key = "__all__") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .focusRequester(firstItemFocusRequester)
                                .clickable(role = Role.Button, onClick = onSelectAll)
                                .listItemSemantics(0)
                                .padding(horizontal = 4.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.FileUpload,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = "$allLabel ($totalFavoritesCount)",
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (lists.isNotEmpty()) {
                            HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outline)
                        }
                    }

                    itemsIndexed(lists, key = { _, item -> item.id }) { index, list ->
                        val count = listItemCounts[list.id] ?: 0
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .then(
                                    if (index == lists.lastIndex) {
                                        Modifier.focusRequester(lastItemFocusRequester)
                                    } else {
                                        Modifier
                                    }
                                )
                                .clickable(role = Role.Button) { onSelect(list) }
                                .listItemSemantics(index + 1)
                                .padding(horizontal = 4.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.PlaylistPlay,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = "${list.name} ($count)",
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (index < lists.lastIndex) {
                            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)
                        }
                    }
                }
                if (lists.isNotEmpty()) {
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
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp),
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant)
            ) {
                Text(
                    text = stringResource(R.string.action_cancel),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    )
}

@Composable
fun PlaylistImportTargetDialog(
    stationCount: Int,
    suggestedPlaylistName: String,
    onImportToAll: () -> Unit,
    onImportAsNewPlaylist: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        title = {
            Text(
                text = stringResource(R.string.favorite_list_import),
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = stringResource(R.string.favorite_list_import_target_message, stationCount),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(4.dp))
                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable(role = Role.Button, onClick = onImportToAll)
                        .padding(horizontal = 4.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.favorite_list_all),
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Bold,
                        color = AmaradioAmber
                    )
                }
                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable(role = Role.Button, onClick = onImportAsNewPlaylist)
                        .padding(horizontal = 4.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${stringResource(R.string.favorite_list_create)}: $suggestedPlaylistName",
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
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
                    text = stringResource(R.string.action_cancel),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    )
}

class PlaylistM3UActions(
    val exportPlaylist: (FavoriteListEntity) -> Unit,
    val importPlaylist: () -> Unit
)

private data class PendingPlaylistImport(
    val existingList: FavoriteListEntity,
    val requestedListId: String,
    val playlistName: String,
    val stations: List<DataRadioStation>
)

private data class PendingImportTarget(
    val playlistName: String,
    val stations: List<DataRadioStation>
)

private val M3U_IMPORT_MIME_TYPES = arrayOf(
    "audio/x-mpegurl",
    "audio/mpegurl",
    "application/vnd.apple.mpegurl",
    "application/x-mpegurl",
    "text/plain",
    "application/octet-stream",
    "*/*"
)

@Composable
fun rememberPlaylistM3UActions(
    askTargetWhenNoPlaylistId: Boolean = false,
    onPlaylistImported: ((String) -> Unit)? = null
): PlaylistM3UActions {
    val context = LocalContext.current
    val defaultImportedPlaylistName = stringResource(R.string.favorite_list_imported_default_name)
    val exportPlaylistTitle = stringResource(R.string.favorite_list_export)
    val importPlaylistTitle = stringResource(R.string.favorite_list_import)
    val exportOkMessage = stringResource(R.string.notify_save_playlist_ok)
    val coroutineScope = androidx.compose.runtime.rememberCoroutineScope()

    var listToExport by remember { mutableStateOf<FavoriteListEntity?>(null) }
    var pendingImportConflict by remember { mutableStateOf<PendingPlaylistImport?>(null) }
    var pendingImportTarget by remember { mutableStateOf<PendingImportTarget?>(null) }

    val exportPlaylistLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val uri: Uri? = if (result.resultCode == Activity.RESULT_OK) result.data?.data else null
        val targetList = listToExport
        listToExport = null
        if (uri == null || targetList == null) return@rememberLauncherForActivityResult
        val app = context.applicationContext as? AMARadioApp
        if (app == null) {
            Log.e("PlaylistM3UActions", "Playlist M3U export failed: application is not AMARadioApp")
            Utils.showToast(context, R.string.notify_save_playlist_nok)
            return@rememberLauncherForActivityResult
        }
        coroutineScope.launch {
            Log.i("PlaylistM3UActions", "Starting playlist M3U export for listId=${targetList.id} to uri=$uri")
            try {
                val success = withContext(Dispatchers.IO) {
                    try {
                        val orderedStations = app.favoriteListManager.getOrderedStationsForListFromDb(targetList.id)
                        val os = BackupFileHelper.openTruncatingOutputStream(context, uri)
                        if (os == null) {
                            Log.e("PlaylistM3UActions", "Failed to open output stream for playlist M3U export (listId=${targetList.id}, uri=$uri)")
                            false
                        } else {
                            os.use { stream ->
                                app.favouriteManager.exportM3U(
                                    writer = stream.bufferedWriter(Charsets.UTF_8),
                                    stations = orderedStations,
                                    playlistId = targetList.id,
                                    playlistName = targetList.name
                                )
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (t: Throwable) {
                        Log.e("PlaylistM3UActions", "Playlist M3U export failed for listId=${targetList.id}, uri=$uri", t)
                        false
                    }
                }
                if (success) {
                    Log.i("PlaylistM3UActions", "Playlist M3U export succeeded for listId=${targetList.id}")
                } else {
                    Log.w("PlaylistM3UActions", "Playlist M3U export returned false for listId=${targetList.id}, uri=$uri")
                }
                Utils.showToast(
                    context,
                    if (success) R.string.notify_save_playlist_ok else R.string.notify_save_playlist_nok
                )
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.e("PlaylistM3UActions", "Playlist M3U export handler failed for listId=${targetList.id}", t)
                try {
                    Utils.showToast(context, R.string.notify_save_playlist_nok)
                } catch (toastError: Throwable) {
                    Log.w("PlaylistM3UActions", "Failed to show playlist export error toast", toastError)
                }
            }
        }
    }

    val importPlaylistLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val uri: Uri? = if (result.resultCode == Activity.RESULT_OK) result.data?.data else null
        if (uri == null) return@rememberLauncherForActivityResult
        val app = context.applicationContext as? AMARadioApp ?: return@rememberLauncherForActivityResult
        coroutineScope.launch {
            try {
                val displayName = withContext(Dispatchers.IO) {
                    queryDocumentDisplayName(context, uri)
                }
                val imported = withContext(Dispatchers.IO) {
                    try {
                        context.contentResolver.openInputStream(uri)?.use { stream ->
                            app.favouriteManager.importM3UWithMetadata(stream.bufferedReader(Charsets.UTF_8))
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (t: Throwable) {
                        Log.e("PlaylistM3UActions", "Playlist M3U import failed", t)
                        null
                    }
                }
                if (imported == null || imported.stations.isEmpty()) {
                    Utils.showToast(context, R.string.notify_load_playlist_nok)
                    return@launch
                }

                val fallbackName = FavoritePlaylistM3U.extractPlaylistNameFromFilename(displayName)
                    ?: defaultImportedPlaylistName
                val resolvedName = imported.playlistName?.ifBlank { null } ?: fallbackName
                val requestedId = imported.amaradioPlaylistId
                val existingList = requestedId?.let { app.favoriteListManager.findListByIdSync(it) }

                when {
                    existingList != null -> {
                        pendingImportConflict = PendingPlaylistImport(
                            existingList = existingList,
                            requestedListId = requestedId,
                            playlistName = resolvedName,
                            stations = imported.stations
                        )
                    }
                    requestedId == null && askTargetWhenNoPlaylistId -> {
                        pendingImportTarget = PendingImportTarget(
                            playlistName = resolvedName,
                            stations = imported.stations
                        )
                    }
                    else -> {
                        val (finalListId, finalName) = app.favoriteListManager.importPlaylist(
                            requestedListId = requestedId,
                            playlistName = resolvedName,
                            stations = imported.stations,
                            replaceExisting = false
                        )
                        onPlaylistImported?.invoke(finalListId)
                        Utils.showToast(
                            context,
                            context.resources.getString(R.string.notify_playlist_imported, finalName, imported.stations.size)
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.e("PlaylistM3UActions", "Playlist M3U import handler failed", t)
                Utils.showToast(context, R.string.notify_load_playlist_nok)
            }
        }
    }

    pendingImportTarget?.let { pending ->
        PlaylistImportTargetDialog(
            stationCount = pending.stations.size,
            suggestedPlaylistName = pending.playlistName,
            onImportToAll = {
                pendingImportTarget = null
                val app = context.applicationContext as? AMARadioApp ?: return@PlaylistImportTargetDialog
                coroutineScope.launch {
                    try {
                        app.favoriteListManager.addStationsToFavoritesPreservingOrder(pending.stations)
                        val msg = try {
                            val template = context.resources.getString(R.string.notify_load_playlist_ok)
                            String.format(
                                java.util.Locale.getDefault(),
                                template,
                                pending.stations.size,
                                "",
                                pending.playlistName
                            )
                        } catch (_: Throwable) {
                            "${pending.stations.size}"
                        }
                        Utils.showToast(context, msg)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (t: Throwable) {
                        Log.e("PlaylistM3UActions", "Failed to import stations to All favorites", t)
                        Utils.showToast(context, R.string.notify_load_playlist_nok)
                    }
                }
            },
            onImportAsNewPlaylist = {
                pendingImportTarget = null
                val app = context.applicationContext as? AMARadioApp ?: return@PlaylistImportTargetDialog
                coroutineScope.launch {
                    try {
                        val (finalListId, finalName) = app.favoriteListManager.importPlaylist(
                            requestedListId = null,
                            playlistName = pending.playlistName,
                            stations = pending.stations,
                            replaceExisting = false
                        )
                        onPlaylistImported?.invoke(finalListId)
                        Utils.showToast(
                            context,
                            context.resources.getString(R.string.notify_playlist_imported, finalName, pending.stations.size)
                        )
                    } catch (e: CancellationException) {
                        throw e
                    } catch (t: Throwable) {
                        Log.e("PlaylistM3UActions", "Failed to import as new playlist", t)
                        Utils.showToast(context, R.string.notify_load_playlist_nok)
                    }
                }
            },
            onDismiss = { pendingImportTarget = null }
        )
    }

    pendingImportConflict?.let { pending ->
        PlaylistImportConflictDialog(
            existingName = pending.existingList.name,
            onReplace = {
                pendingImportConflict = null
                val app = context.applicationContext as? AMARadioApp ?: return@PlaylistImportConflictDialog
                coroutineScope.launch {
                    try {
                        val (finalListId, finalName) = app.favoriteListManager.importPlaylist(
                            requestedListId = pending.requestedListId,
                            playlistName = pending.playlistName,
                            stations = pending.stations,
                            replaceExisting = true
                        )
                        onPlaylistImported?.invoke(finalListId)
                        Utils.showToast(
                            context,
                            context.resources.getString(R.string.notify_playlist_imported, finalName, pending.stations.size)
                        )
                    } catch (e: CancellationException) {
                        throw e
                    } catch (t: Throwable) {
                        Log.e("PlaylistM3UActions", "Failed to replace imported playlist", t)
                        Utils.showToast(context, R.string.notify_load_playlist_nok)
                    }
                }
            },
            onImportAsCopy = {
                pendingImportConflict = null
                val app = context.applicationContext as? AMARadioApp ?: return@PlaylistImportConflictDialog
                coroutineScope.launch {
                    try {
                        val (finalListId, finalName) = app.favoriteListManager.importPlaylist(
                            requestedListId = pending.requestedListId,
                            playlistName = pending.playlistName,
                            stations = pending.stations,
                            replaceExisting = false
                        )
                        onPlaylistImported?.invoke(finalListId)
                        Utils.showToast(
                            context,
                            context.resources.getString(R.string.notify_playlist_imported, finalName, pending.stations.size)
                        )
                    } catch (e: CancellationException) {
                        throw e
                    } catch (t: Throwable) {
                        Log.e("PlaylistM3UActions", "Failed to import playlist as copy", t)
                        Utils.showToast(context, R.string.notify_load_playlist_nok)
                    }
                }
            },
            onDismiss = { pendingImportConflict = null }
        )
    }

    return remember(
        exportPlaylistLauncher,
        importPlaylistLauncher,
        context,
        exportPlaylistTitle,
        importPlaylistTitle,
        exportOkMessage
    ) {
        PlaylistM3UActions(
            exportPlaylist = { list ->
                val suggestedName = FavoritePlaylistM3U.suggestExportFilename(list.name)
                listToExport = list
                val launched = BackupFileHelper.launchCreateDocument(
                    context = context,
                    mimeType = "audio/x-mpegurl",
                    fileName = suggestedName
                ) { intent ->
                    exportPlaylistLauncher.launch(intent)
                }
                if (!launched) {
                    listToExport = null
                    val app = context.applicationContext as? AMARadioApp
                    if (app == null) {
                        Log.e("PlaylistM3UActions", "Playlist M3U fallback export failed: application is not AMARadioApp")
                        Utils.showToast(context, R.string.notify_save_playlist_nok)
                    } else {
                        coroutineScope.launch {
                            Log.i("PlaylistM3UActions", "Starting playlist M3U fallback export for listId=${list.id} as $suggestedName")
                            try {
                                val result = BackupFileHelper.exportWithFallback(
                                    context = context,
                                    fileName = suggestedName,
                                    mimeType = "audio/x-mpegurl",
                                    chooserTitle = exportPlaylistTitle
                                ) { stream ->
                                    try {
                                        val orderedStations = app.favoriteListManager.getOrderedStationsForListFromDb(list.id)
                                        app.favouriteManager.exportM3U(
                                            writer = stream.bufferedWriter(Charsets.UTF_8),
                                            stations = orderedStations,
                                            playlistId = list.id,
                                            playlistName = list.name
                                        )
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (t: Throwable) {
                                        Log.e("PlaylistM3UActions", "Playlist M3U fallback export write failed for listId=${list.id}", t)
                                        false
                                    }
                                }
                                when (result) {
                                    is BackupFileHelper.FallbackExportResult.SavedToDownloads -> {
                                        Log.i("PlaylistM3UActions", "Playlist M3U fallback export saved to Downloads: ${result.displayPath} (listId=${list.id})")
                                        val msg = try {
                                            context.resources.getString(R.string.playlist_export_saved_downloads, result.displayPath)
                                        } catch (_: Throwable) {
                                            exportOkMessage
                                        }
                                        Utils.showToast(context, msg)
                                    }
                                    BackupFileHelper.FallbackExportResult.SharedViaChooser -> {
                                        Log.i("PlaylistM3UActions", "Playlist M3U fallback export shared via chooser (listId=${list.id})")
                                    }
                                    BackupFileHelper.FallbackExportResult.Failed -> {
                                        Log.w("PlaylistM3UActions", "Playlist M3U fallback export failed (listId=${list.id})")
                                        Utils.showToast(context, R.string.error_no_file_manager)
                                    }
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (t: Throwable) {
                                Log.e("PlaylistM3UActions", "Playlist M3U fallback export failed for listId=${list.id}", t)
                                try {
                                    Utils.showToast(context, R.string.notify_save_playlist_nok)
                                } catch (toastError: Throwable) {
                                    Log.w("PlaylistM3UActions", "Failed to show playlist fallback error toast", toastError)
                                }
                            }
                        }
                    }
                }
            },
            importPlaylist = {
                val launched = BackupFileHelper.launchOpenFileWithFallback(
                    context = context,
                    mimeType = "*/*",
                    extraMimeTypes = M3U_IMPORT_MIME_TYPES,
                    chooserTitle = importPlaylistTitle
                ) { intent ->
                    importPlaylistLauncher.launch(intent)
                }
                if (!launched) {
                    Utils.showToast(context, R.string.error_no_file_manager)
                }
            }
        )
    }
}

private fun queryDocumentDisplayName(context: Context, uri: Uri): String? {
    return try {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) cursor.getString(idx) else null
            } else {
                null
            }
        } ?: uri.lastPathSegment
    } catch (_: Throwable) {
        uri.lastPathSegment
    }
}
