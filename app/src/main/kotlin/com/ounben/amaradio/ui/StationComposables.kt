package com.ounben.amaradio.ui

import androidx.lifecycle.viewmodel.compose.viewModel

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.DragAndDropTransferData
import androidx.compose.ui.draganddrop.mimeTypes
import androidx.compose.ui.draganddrop.toAndroidDragEvent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.zIndex
import android.content.ClipDescription
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.time.Duration.Companion.milliseconds
import android.content.ClipData
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.VerticalAlignTop
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.ui.unit.DpOffset
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.core.graphics.drawable.toBitmap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CollectionItemInfo
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.collectionInfo
import androidx.compose.ui.semantics.collectionItemInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.paging.compose.LazyPagingItems
import coil.compose.AsyncImage
import coil.compose.AsyncImagePainter
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.ounben.amaradio.R
import com.ounben.amaradio.Utils
import com.ounben.amaradio.data.DataCategory
import com.ounben.amaradio.history.TrackHistoryEntry
import com.ounben.amaradio.station.DataRadioStation
import com.ounben.amaradio.utils.EmojiUtils
import com.ounben.amaradio.utils.StationIconProvider
import com.ounben.amaradio.utils.StationPlaceholderUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream
import android.util.Log
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.unit.toSize
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.milliseconds

private val stationIconCacheExceptionHandler = CoroutineExceptionHandler { _, throwable ->
    Log.w("StationComposables", "Unhandled error caching station icon", throwable)
}
private val stationIconCacheScope = CoroutineScope(Dispatchers.IO + SupervisorJob() + stationIconCacheExceptionHandler)

@Composable
fun StationIcon(
    stationName: String,
    stationUuid: String,
    iconUrl: String?,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 8.dp
) {
    val context = LocalContext.current
    val placeholderText = remember(stationName) { StationPlaceholderUtils.extractPlaceholderText(stationName) }
    val placeholderColor = remember(stationUuid) { Color(StationPlaceholderUtils.getPlaceholderColor(stationUuid)) }
    val loadIcons by Utils.observeLoadIcons(context).collectAsStateWithLifecycle()
    val isLocalIcon = Utils.isLocalIconUrl(iconUrl)

    if (androidx.compose.ui.platform.LocalInspectionMode.current || (!loadIcons && !isLocalIcon)) {
        Box(
            modifier = modifier
                .clip(RoundedCornerShape(cornerRadius))
                .background(placeholderColor),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = placeholderText,
                color = Color.White,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        }
        return
    }

    val finalIconUri = remember(stationUuid, iconUrl, loadIcons) {
        try {
            val iconDir = File(context.filesDir, "station_icons")
            val iconFile = File(iconDir, "$stationUuid.jpg")

            if (isLocalIcon && !iconUrl.isNullOrBlank()) {
                android.net.Uri.parse(iconUrl)
            } else if (iconFile.exists()) {
                StationIconProvider.getIconUri(stationUuid, stationName)
            } else if (Utils.isRemoteIconUrl(iconUrl)) {
                android.net.Uri.parse(iconUrl)
            } else {
                StationIconProvider.getIconUri(stationUuid, stationName)
            }
        } catch (t: Throwable) {
            Log.w("StationComposables", "Failed to resolve icon URI for $stationUuid", t)
            StationIconProvider.getIconUri(stationUuid, stationName)
        }
    }

    var isLoading by remember(finalIconUri) { mutableStateOf(true) }
    var isError by remember(finalIconUri) { mutableStateOf(false) }

    val imageRequest = remember(finalIconUri, stationUuid) {
        ImageRequest.Builder(context)
            .data(finalIconUri)
            .size(512, 512)
            .allowHardware(false)
            .crossfade(true)
            .listener(
                onSuccess = { _, result ->
                    if (stationUuid.isNotEmpty()) {
                        val appFilesDir = context.applicationContext.filesDir
                        stationIconCacheScope.launch {
                            var whiteBitmap: android.graphics.Bitmap? = null
                            var generatedSource: android.graphics.Bitmap? = null
                            try {
                                val iconDir = File(appFilesDir, "station_icons")
                                val iconFile = File(iconDir, "$stationUuid.jpg")
                                if (!iconDir.exists()) iconDir.mkdirs()
                                val existingBitmap = (result.drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap
                                    ?.takeUnless { it.isRecycled }
                                val sourceBitmap = existingBitmap ?: result.drawable.toBitmap(
                                    512,
                                    512,
                                    android.graphics.Bitmap.Config.ARGB_8888
                                ).also { generatedSource = it }
                                if (sourceBitmap.isRecycled) return@launch
                                whiteBitmap = android.graphics.Bitmap.createBitmap(
                                    sourceBitmap.width.coerceAtLeast(1),
                                    sourceBitmap.height.coerceAtLeast(1),
                                    android.graphics.Bitmap.Config.ARGB_8888
                                )
                                val canvas = android.graphics.Canvas(whiteBitmap)
                                canvas.drawColor(android.graphics.Color.WHITE)
                                canvas.drawBitmap(sourceBitmap, 0f, 0f, null)
                                FileOutputStream(iconFile).use { out ->
                                    whiteBitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, out)
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (t: Throwable) {
                                Log.w("StationComposables", "Failed to cache station icon for $stationUuid", t)
                            } finally {
                                try { whiteBitmap?.recycle() } catch (_: Throwable) {}
                                try { generatedSource?.recycle() } catch (_: Throwable) {}
                            }
                        }
                    }
                }
            )
            .build()
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(cornerRadius))
            .background(if (isError || isLoading) placeholderColor else Color.White),
        contentAlignment = Alignment.Center
    ) {
        if (isLoading || isError) {
            Text(
                text = placeholderText,
                color = Color.White,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        }
        
        AsyncImage(
            model = imageRequest,
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
            onState = { state ->
                isLoading = state is AsyncImagePainter.State.Loading
                isError = state is AsyncImagePainter.State.Error
            }
        )
    }
}

/**
 * Displays online-resolved track album art when [artUrl] is present, seamlessly falling back
 * to the station's [StationIcon] while loading, on error, or when no album art is available.
 */
@Composable
fun TrackOrStationArtwork(
    artUrl: String?,
    stationName: String,
    stationUuid: String,
    stationIconUrl: String?,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 8.dp
) {
    if (artUrl.isNullOrBlank()) {
        StationIcon(
            stationName = stationName,
            stationUuid = stationUuid,
            iconUrl = stationIconUrl,
            modifier = modifier,
            cornerRadius = cornerRadius
        )
        return
    }

    val context = LocalContext.current
    var showCover by remember(artUrl) { mutableStateOf(false) }

    val coverRequest = remember(artUrl) {
        ImageRequest.Builder(context)
            .data(artUrl)
            .size(512, 512)
            .crossfade(true)
            .build()
    }

    Box(modifier = modifier.clip(RoundedCornerShape(cornerRadius)), contentAlignment = Alignment.Center) {
        if (!showCover) {
            StationIcon(
                stationName = stationName,
                stationUuid = stationUuid,
                iconUrl = stationIconUrl,
                modifier = Modifier.fillMaxSize(),
                cornerRadius = cornerRadius
            )
        }
        AsyncImage(
            model = coverRequest,
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
            onState = { state ->
                showCover = state is AsyncImagePainter.State.Success
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StationListTemplate(
    stations: List<DataRadioStation>,
    isGrid: Boolean,
    isLoading: Boolean = false,
    error: String? = null,
    emptyMessage: String = "No stations found",
    onRetry: (() -> Unit)? = null,
    onRefresh: (() -> Unit)? = null,
    onStationClick: (DataRadioStation) -> Unit,
    onFavoriteClick: (DataRadioStation) -> Unit,
    isFavorite: (String) -> Boolean,
    onDeleteClick: ((DataRadioStation) -> Unit)? = null,
    queueSource: String? = null,
    queueFilterId: String? = null,
    modifier: Modifier = Modifier
) {
    PullToRefreshBox(
        isRefreshing = isLoading,
        onRefresh = { onRefresh?.invoke() },
        modifier = modifier.fillMaxSize()
    ) {
        if (isLoading && stations.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = AmaradioAmber)
            }
        } else if (error != null) {
            Column(
                modifier = Modifier.align(Alignment.Center).background(MaterialTheme.colorScheme.background),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(text = error, color = MaterialTheme.colorScheme.error)
                if (onRetry != null) {
                    Button(onClick = onRetry, modifier = Modifier.padding(top = 8.dp)) {
                        Text("Retry")
                    }
                }
            }
        } else if (stations.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background), contentAlignment = Alignment.Center) {
                Text(
                    text = emptyMessage,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        } else {
            StationList(
                stations = stations,
                isGrid = isGrid,
                onStationClick = onStationClick,
                onFavoriteClick = onFavoriteClick,
                isFavorite = isFavorite,
                onDeleteClick = onDeleteClick,
                queueSource = queueSource,
                queueFilterId = queueFilterId
            )
        }
    }
}

@Composable
fun StationList(
    stations: List<DataRadioStation>,
    isGrid: Boolean,
    onStationClick: (DataRadioStation) -> Unit,
    onFavoriteClick: (DataRadioStation) -> Unit,
    isFavorite: (String) -> Boolean,
    onDeleteClick: ((DataRadioStation) -> Unit)? = null,
    queueSource: String? = null,
    queueFilterId: String? = null,
    modifier: Modifier = Modifier,
    playerViewModel: PlayerViewModel = viewModel()
) {
    val context = LocalContext.current
    val playerUiState by playerViewModel.uiState.collectAsStateWithLifecycle()
    val playingStationUuid = playerUiState.currentStation?.StationUuid
    var stationWithOptions by rememberSaveable { mutableStateOf<DataRadioStation?>(null) }

    val activeQueue = remember(stations, queueSource, queueFilterId) {
        com.ounben.amaradio.InMemoryStationQueue(
            context,
            stations,
            source = queueSource,
            filterId = queueFilterId
        )
    }

    val listState = rememberLazyListState()
    val gridState = rememberLazyGridState()
    val firstItemFocusRequester = remember { FocusRequester() }

    BindScrollNavigation(
        gridState = gridState,
        firstItemFocusRequester = firstItemFocusRequester,
        enabled = isGrid && stations.isNotEmpty()
    )
    BindScrollNavigation(
        listState = listState,
        firstItemFocusRequester = firstItemFocusRequester,
        enabled = !isGrid && stations.isNotEmpty()
    )

    BindGridScrollRangeAccessibility(
        gridState = gridState,
        enabled = isGrid && stations.isNotEmpty()
    )
    BindListScrollRangeAccessibility(
        listState = listState,
        enabled = !isGrid && stations.isNotEmpty()
    )

    if (isGrid) {
        val columnCount = rememberGridColumnCount(gridState)
        LazyVerticalGrid(
            state = gridState,
            columns = GridCells.Adaptive(140.dp),
            modifier = modifier
                .fillMaxSize()
                .clipToBounds()
                .background(MaterialTheme.colorScheme.background)
                .verticalScrollbar(gridState)
                .semantics { collectionInfo = gridCollectionInfo(stations.size, columnCount) },
            contentPadding = PaddingValues(top = 8.dp, start = 8.dp, end = 8.dp, bottom = 16.dp)
        ) {
            itemsIndexed(
                items = stations, 
                key = { _, station -> station.StationUuid },
                contentType = { _, _ -> "station" }
            ) { index, station ->
                StationGridItem(
                    station = station,
                    isFavorite = isFavorite(station.StationUuid),
                    isPlaying = station.StationUuid == playingStationUuid,
                    onClick = {
                        station.queue = activeQueue
                        onStationClick(station)
                    },
                    onFavoriteClick = { onFavoriteClick(station) },
                    onLongClick = { stationWithOptions = station },
                    focusRequester = if (index == 0) firstItemFocusRequester else null,
                    itemCollectionInfo = gridItemCollectionInfo(index, columnCount)
                )
            }
        }
    } else {
        BoxWithConstraints(modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            val horizontalPadding = adaptiveHorizontalContentPadding(availableWidth = maxWidth)
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .clipToBounds()
                    .verticalScrollbar(listState),
                contentPadding = PaddingValues(start = horizontalPadding, end = horizontalPadding, bottom = 16.dp)
            ) {
                itemsIndexed(
                    items = stations, 
                    key = { _, station -> station.StationUuid },
                    contentType = { _, _ -> "station" }
                ) { index, station ->
                    StationListItem(
                        station = station,
                        isFavorite = isFavorite(station.StationUuid),
                        isPlaying = station.StationUuid == playingStationUuid,
                        onClick = {
                            station.queue = activeQueue
                            onStationClick(station)
                        },
                        onFavoriteClick = { onFavoriteClick(station) },
                        onLongClick = { stationWithOptions = station },
                        focusRequester = if (index == 0) firstItemFocusRequester else null,
                        itemCollectionInfo = listItemCollectionInfo(index)
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 12.dp), thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)
                }
            }
        }
    }

    stationWithOptions?.let { station ->
        StationOptionsDialog(
            station = station,
            isFavorite = isFavorite(station.StationUuid),
            onFavoriteClick = { onFavoriteClick(station) },
            onDeleteClick = onDeleteClick?.let { { it(station) } },
            onDismiss = { stationWithOptions = null }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrackList(
    tracks: LazyPagingItems<TrackHistoryEntry>,
    onTrackClick: (TrackHistoryEntry) -> Unit,
    onTrackLongClick: (TrackHistoryEntry) -> Unit,
    modifier: Modifier = Modifier
) {
    val isRefreshing = tracks.loadState.refresh is androidx.paging.LoadState.Loading
    val listState = rememberLazyListState()
    val firstItemFocusRequester = remember { FocusRequester() }

    BindScrollNavigation(
        listState = listState,
        firstItemFocusRequester = firstItemFocusRequester,
        enabled = tracks.itemCount > 0
    )
    BindListScrollRangeAccessibility(
        listState = listState,
        enabled = tracks.itemCount > 0
    )

    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = { tracks.refresh() },
        modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val horizontalPadding = adaptiveHorizontalContentPadding(availableWidth = maxWidth)
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .clipToBounds()
                    .verticalScrollbar(listState),
                contentPadding = PaddingValues(start = horizontalPadding, end = horizontalPadding, bottom = 16.dp)
            ) {
                items(
                    count = tracks.itemCount,
                    key = { index -> 
                        val track = tracks.peek(index)
                        if (track != null) "${track.uid}_$index" else "placeholder_$index"
                    },
                    contentType = { "track" }
                ) { index ->
                    tracks[index]?.let { track ->
                        TrackListItem(
                            track = track, 
                            onClick = { onTrackClick(track) },
                            onLongClick = { onTrackLongClick(track) },
                            focusRequester = if (index == 0) firstItemFocusRequester else null,
                            itemCollectionInfo = listItemCollectionInfo(index)
                        )
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 12.dp), thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TrackListItem(
    track: TrackHistoryEntry,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    focusRequester: FocusRequester? = null,
    itemCollectionInfo: CollectionItemInfo? = null
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    var contextMenuOffset by remember { mutableStateOf<Offset?>(null) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .onSecondaryClick { offset -> contextMenuOffset = offset }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                .amaradioFocusHover(shape = RoundedCornerShape(6.dp))
                .combinedClickable(
                    onClickLabel = stringResource(R.string.detail_share),
                    onClick = onClick,
                    onLongClick = onLongClick
                )
                .then(
                    if (itemCollectionInfo != null) {
                        Modifier.semantics { collectionItemInfo = itemCollectionInfo }
                    } else Modifier
                )
                .padding(vertical = 8.dp, horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(modifier = Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                TrackOrStationArtwork(
                    artUrl = track.artUrl,
                    stationName = track.stationName.ifEmpty { track.stationUuid },
                    stationUuid = track.stationUuid,
                    stationIconUrl = track.stationIconUrl,
                    modifier = Modifier.fillMaxSize()
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                val displayTitle = track.track.ifBlank { track.title }
                val displayArtist = if (track.track.isNotBlank()) track.artist else ""

                Text(
                    text = displayTitle,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (displayArtist.isNotBlank() && displayArtist != displayTitle) {
                    Text(
                        text = displayArtist,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Text(
                text = track.getFormattedTime(context),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        contextMenuOffset?.let { offset ->
            val dpOffset = with(density) { DpOffset(offset.x.toDp(), offset.y.toDp()) }
            DropdownMenu(
                expanded = true,
                onDismissRequest = { contextMenuOffset = null },
                offset = dpOffset,
                modifier = Modifier.background(MaterialTheme.colorScheme.surface)
            ) {
                val formatted = remember(track) { formatTrackInfo(track) }
                DropdownMenuItem(
                    text = { Text(stringResource(android.R.string.copy)) },
                    leadingIcon = { Icon(Icons.Default.ContentCopy, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface) },
                    onClick = {
                        val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                        clipboard?.setPrimaryClip(ClipData.newPlainText("Track", formatted))
                        showAppToast(context, R.string.notify_track_info_copied)
                        contextMenuOffset = null
                    }
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.detail_share)) },
                    leadingIcon = { Icon(Icons.Default.Share, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface) },
                    onClick = {
                        contextMenuOffset = null
                        onLongClick()
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun StationListItem(
    station: DataRadioStation,
    isFavorite: Boolean,
    onClick: () -> Unit,
    onFavoriteClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    useInternalClickable: Boolean = true,
    dragHandle: (@Composable (Modifier) -> Unit)? = null,
    isPlaying: Boolean = false,
    showFavoriteIcon: Boolean = true,
    focusRequester: FocusRequester? = null,
    itemCollectionInfo: CollectionItemInfo? = null
) {
    val context = LocalContext.current
    val flagEmoji = remember(station.CountryCode) { EmojiUtils.getFlagEmoji(station.CountryCode) ?: "" }
    val details = remember(station.ClickCount, station.Votes, station.Language, station.Bitrate, station.Codec) { 
        station.getShortDetails(context) 
    }

    val countryName = remember(station.CountryCode, station.Country) {
        val code = station.CountryCode.trim().uppercase(java.util.Locale.ROOT)
        val normalizedCode = if (code == "UK") "GB" else code
        if (normalizedCode.length == 2 && normalizedCode[0] in 'A'..'Z' && normalizedCode[1] in 'A'..'Z') {
            val loc = try { java.util.Locale.Builder().setRegion(normalizedCode).build() } catch (_: Exception) { null }
            val displayCountry = loc?.getDisplayCountry(java.util.Locale.getDefault()) ?: ""
            if (displayCountry.isNotEmpty() && !displayCountry.equals(normalizedCode, ignoreCase = true)) {
                return@remember displayCountry
            }
        }
        station.Country
    }
    val accessibilityDesc = remember(station, countryName, details) {
        val parts = mutableListOf<String>()
        if (station.Name.isNotBlank()) parts.add(station.Name.trim())
        if (countryName.isNotBlank()) parts.add(countryName.trim())
        if (details.isNotBlank()) parts.add(details.trim())
        if (station.TagsAll.isNotBlank()) parts.add(station.TagsAll.trim())
        parts.joinToString(", ")
    }
    
    val density = LocalDensity.current
    var contextMenuOffset by remember { mutableStateOf<Offset?>(null) }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .onSecondaryClick { offset -> contextMenuOffset = offset }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
                .padding(vertical = 8.dp, horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(8.dp))
                    .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                    .amaradioFocusHover(shape = RoundedCornerShape(8.dp))
                    .then(
                        if (useInternalClickable) {
                            Modifier.combinedClickable(
                                onClick = onClick,
                                onLongClick = onLongClick
                            )
                        } else Modifier.focusable()
                    )
                    .clearAndSetSemantics {
                        contentDescription = accessibilityDesc
                        if (itemCollectionInfo != null) {
                            collectionItemInfo = itemCollectionInfo
                        }
                    },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .stationDragSource(station),
                    contentAlignment = Alignment.Center
                ) {
                    StationIcon(
                        stationName = station.Name,
                        stationUuid = station.StationUuid,
                        iconUrl = station.IconUrl,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = station.Name,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = if (isPlaying) AmaradioAmber else MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (flagEmoji.isNotEmpty()) "$flagEmoji $details" else details,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        modifier = Modifier.clearAndSetSemantics {}
                    )
                    if (station.TagsAll.isNotEmpty()) {
                        Text(
                            text = station.TagsAll,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            
            if (dragHandle != null) {
                dragHandle(Modifier.fillMaxHeight())
            }

            if (showFavoriteIcon) {
                val favTooltip = stringResource(
                    if (isFavorite) R.string.accessibility_favorite_selected
                    else R.string.accessibility_favorite_not_selected
                )
                AmaradioTooltip(text = favTooltip, above = true) {
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(48.dp)
                            .clip(CircleShape)
                            .amaradioFocusHover(shape = CircleShape)
                            .semantics { contentDescription = favTooltip }
                            .combinedClickable(
                                role = Role.Button,
                                onClick = { 
                                    if (!isFavorite) onFavoriteClick() 
                                },
                                onLongClick = onLongClick
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isFavorite) Icons.Filled.Star else Icons.Outlined.StarOutline,
                            contentDescription = null,
                            tint = if (isFavorite) AmaradioAmber else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }

        contextMenuOffset?.let { offset ->
            StationContextMenuDropdown(
                station = station,
                isFavorite = isFavorite,
                offset = with(density) { DpOffset(offset.x.toDp(), offset.y.toDp()) },
                onPlay = onClick,
                onFavoriteClick = onFavoriteClick,
                onMoreOptions = onLongClick,
                onDismiss = { contextMenuOffset = null },
            )
        }
    }
}

@Composable
private fun StationContextMenuDropdown(
    station: DataRadioStation,
    isFavorite: Boolean,
    offset: DpOffset,
    onPlay: () -> Unit,
    onFavoriteClick: () -> Unit,
    onMoreOptions: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    DropdownMenu(
        expanded = true,
        onDismissRequest = onDismiss,
        offset = offset,
        modifier = Modifier.background(MaterialTheme.colorScheme.surface),
    ) {
        DropdownMenuItem(
            text = { Text(stringResource(R.string.detail_play)) },
            leadingIcon = { Icon(Icons.Default.PlayCircle, contentDescription = null, tint = AmaradioAmber) },
            onClick = {
                onDismiss()
                onPlay()
            },
        )
        DropdownMenuItem(
            text = {
                Text(
                    stringResource(
                        if (isFavorite) R.string.action_starred_remove else R.string.action_starred_add
                    )
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = if (isFavorite) Icons.Filled.Star else Icons.Outlined.StarOutline,
                    contentDescription = null,
                    tint = if (isFavorite) AmaradioAmber else MaterialTheme.colorScheme.onSurface,
                )
            },
            onClick = {
                onDismiss()
                onFavoriteClick()
            },
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.action_station_share)) },
            leadingIcon = { Icon(Icons.Default.Share, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface) },
            onClick = {
                onDismiss()
                com.ounben.amaradio.station.StationActions.share(context, station)
            },
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outline, thickness = 0.5.dp)
        DropdownMenuItem(
            text = { Text(stringResource(R.string.accessibility_menu)) },
            leadingIcon = { Icon(Icons.Default.MoreVert, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface) },
            onClick = {
                onDismiss()
                onMoreOptions()
            },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun StationGridItem(
    station: DataRadioStation,
    isFavorite: Boolean,
    onClick: () -> Unit,
    onFavoriteClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    useInternalClickable: Boolean = true,
    dragHandle: (@Composable (Modifier) -> Unit)? = null,
    isPlaying: Boolean = false,
    showFavoriteIcon: Boolean = true,
    focusRequester: FocusRequester? = null,
    itemCollectionInfo: CollectionItemInfo? = null
) {
    val countryName = remember(station.CountryCode, station.Country) {
        val code = station.CountryCode.trim().uppercase(java.util.Locale.ROOT)
        val normalizedCode = if (code == "UK") "GB" else code
        if (normalizedCode.length == 2 && normalizedCode[0] in 'A'..'Z' && normalizedCode[1] in 'A'..'Z') {
            val loc = try { java.util.Locale.Builder().setRegion(normalizedCode).build() } catch (_: Exception) { null }
            val displayCountry = loc?.getDisplayCountry(java.util.Locale.getDefault()) ?: ""
            if (displayCountry.isNotEmpty() && !displayCountry.equals(normalizedCode, ignoreCase = true)) {
                return@remember displayCountry
            }
        }
        station.Country
    }
    val context = LocalContext.current
    val density = LocalDensity.current
    var contextMenuOffset by remember { mutableStateOf<Offset?>(null) }
    val details = remember(station.ClickCount, station.Votes, station.Language, station.Bitrate, station.Codec) { 
        station.getShortDetails(context) 
    }
    val accessibilityDesc = remember(station, countryName, details) {
        val parts = mutableListOf<String>()
        if (station.Name.isNotBlank()) parts.add(station.Name.trim())
        if (countryName.isNotBlank()) parts.add(countryName.trim())
        if (details.isNotBlank()) parts.add(details.trim())
        if (station.TagsAll.isNotBlank()) parts.add(station.TagsAll.trim())
        parts.joinToString(", ")
    }

    Card(
        modifier = modifier
            .padding(4.dp)
            .height(IntrinsicSize.Min)
            .onSecondaryClick { offset -> contextMenuOffset = offset },
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        shape = RoundedCornerShape(12.dp)
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                    .amaradioFocusHover(shape = RoundedCornerShape(12.dp))
                    .then(
                        if (useInternalClickable) {
                            Modifier.combinedClickable(
                                onClick = onClick,
                                onLongClick = onLongClick
                            )
                        } else Modifier.focusable()
                    )
                    .clearAndSetSemantics {
                        contentDescription = accessibilityDesc
                        if (itemCollectionInfo != null) {
                            collectionItemInfo = itemCollectionInfo
                        }
                    }
                    .padding(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(80.dp)
                        .stationDragSource(station),
                    contentAlignment = Alignment.Center
                ) {
                    StationIcon(
                        stationName = station.Name,
                        stationUuid = station.StationUuid,
                        iconUrl = station.IconUrl,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                Text(
                    text = station.Name,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 32.dp),
                    color = if (isPlaying) AmaradioAmber else MaterialTheme.colorScheme.onSurface
                )
            }

            if (dragHandle != null) {
                Box(modifier = Modifier.align(Alignment.TopStart)) {
                    dragHandle(Modifier)
                }
            }

            if (showFavoriteIcon) {
                val favTooltip = stringResource(
                    if (isFavorite) R.string.accessibility_favorite_selected
                    else R.string.accessibility_favorite_not_selected
                )
                AmaradioTooltip(
                    text = favTooltip,
                    modifier = Modifier.align(Alignment.TopEnd),
                    above = true,
                ) {
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(48.dp)
                            .clip(CircleShape)
                            .amaradioFocusHover(shape = CircleShape)
                            .semantics { contentDescription = favTooltip }
                            .combinedClickable(
                                role = Role.Button,
                                onClick = {
                                    if (!isFavorite) onFavoriteClick()
                                },
                                onLongClick = onLongClick
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isFavorite) Icons.Filled.Star else Icons.Outlined.StarOutline,
                            contentDescription = null,
                            tint = if (isFavorite) AmaradioAmber else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            contextMenuOffset?.let { offset ->
                StationContextMenuDropdown(
                    station = station,
                    isFavorite = isFavorite,
                    offset = with(density) { DpOffset(offset.x.toDp(), offset.y.toDp()) },
                    onPlay = onClick,
                    onFavoriteClick = onFavoriteClick,
                    onMoreOptions = onLongClick,
                    onDismiss = { contextMenuOffset = null },
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ReorderableStationList(
    stations: List<DataRadioStation>,
    isGrid: Boolean,
    onStationClick: (DataRadioStation) -> Unit,
    onFavoriteClick: (DataRadioStation) -> Unit,
    isFavorite: (String) -> Boolean,
    onReorder: (List<DataRadioStation>) -> Unit,
    reorderEnabled: Boolean = true,
    onDeleteClick: ((DataRadioStation) -> Unit)? = null,
    onLongClick: ((DataRadioStation) -> Unit)? = null,
    activePlaylistName: String? = null,
    onRemoveFromPlaylistClick: ((DataRadioStation) -> Unit)? = null,
    modifier: Modifier = Modifier,
    playerViewModel: PlayerViewModel = viewModel(),
    showFavoriteIcon: Boolean = true,
    scrollNavigationBottomOffset: androidx.compose.ui.unit.Dp = 0.dp
) {
    val playerUiState by playerViewModel.uiState.collectAsStateWithLifecycle()
    val playingStationUuid = playerUiState.currentStation?.StationUuid
    val stationsLocal = remember { mutableStateListOf<DataRadioStation>() }
    var stationWithOptions by rememberSaveable { mutableStateOf<DataRadioStation?>(null) }
    var stationToMove by remember { mutableStateOf<Pair<Int, DataRadioStation>?>(null) }
    var isDraggingAny by remember { mutableStateOf(false) }
    var hasPendingDragOrder by remember { mutableStateOf(false) }
    var lastSubmittedOrderUuids by remember { mutableStateOf<List<String>?>(null) }
    
    val listState = rememberLazyListState()
    val gridState = rememberLazyGridState()
    val firstItemFocusRequester = remember { FocusRequester() }

    val commitOrder: (List<DataRadioStation>) -> Unit = { newOrder ->
        if (reorderEnabled) {
            lastSubmittedOrderUuids = newOrder.map { it.StationUuid }
            onReorder(newOrder)
        }
    }

    val moveStationSafely: (fromIndex: Int, toIndex: Int, source: String) -> Boolean = { fromIndex, toIndex, source ->
        if (fromIndex !in stationsLocal.indices || toIndex !in stationsLocal.indices) {
            android.util.Log.w(
                "ReorderableStationList",
                "Ignoring out-of-bounds station reorder ($source): from=$fromIndex, to=$toIndex, size=${stationsLocal.size}"
            )
            false
        } else if (fromIndex == toIndex) {
            false
        } else {
            stationsLocal.add(toIndex, stationsLocal.removeAt(fromIndex))
            true
        }
    }

    LaunchedEffect(stations, isDraggingAny) {
        if (isDraggingAny) return@LaunchedEffect
        val incomingUuids = stations.map { it.StationUuid }
        val pendingUuids = lastSubmittedOrderUuids
        if (pendingUuids != null) {
            if (incomingUuids == pendingUuids) {
                lastSubmittedOrderUuids = null
            } else if (incomingUuids.size == pendingUuids.size && incomingUuids.toSet() == pendingUuids.toSet()) {
                // Waiting for our just-submitted order to round-trip through ViewModel
                return@LaunchedEffect
            } else {
                // Membership changed (added/removed/filtered), accept incoming list
                lastSubmittedOrderUuids = null
            }
        }
        if (stationsLocal.toList() != stations) {
            stationsLocal.clear()
            stationsLocal.addAll(stations)
        }
    }

    BindScrollNavigation(
        gridState = gridState,
        firstItemFocusRequester = firstItemFocusRequester,
        enabled = isGrid && stationsLocal.isNotEmpty(),
        extraBottomOffset = scrollNavigationBottomOffset
    )
    BindScrollNavigation(
        listState = listState,
        firstItemFocusRequester = firstItemFocusRequester,
        enabled = !isGrid && stationsLocal.isNotEmpty(),
        extraBottomOffset = scrollNavigationBottomOffset
    )

    BindGridScrollRangeAccessibility(
        gridState = gridState,
        enabled = isGrid && stationsLocal.isNotEmpty()
    )
    BindListScrollRangeAccessibility(
        listState = listState,
        enabled = !isGrid && stationsLocal.isNotEmpty()
    )

    val moveToTopLabel = stringResource(R.string.action_move_to_top)
    val moveUpLabel = stringResource(R.string.action_move_up)
    val moveDownLabel = stringResource(R.string.action_move_down)

    if (isGrid) {
        val reorderableState = rememberReorderableLazyGridState(gridState) { from, to ->
            if (!reorderEnabled) return@rememberReorderableLazyGridState
            if (moveStationSafely(from.index, to.index, "grid_drag")) {
                hasPendingDragOrder = true
            }
        }
        val columnCount = rememberGridColumnCount(gridState)

        LazyVerticalGrid(
            state = gridState,
            columns = GridCells.Adaptive(140.dp),
            modifier = modifier
                .fillMaxSize()
                .verticalScrollbar(gridState)
                .semantics { collectionInfo = gridCollectionInfo(stationsLocal.size, columnCount) },
            contentPadding = PaddingValues(8.dp)
        ) {
            itemsIndexed(stationsLocal, key = { _, s -> s.StationUuid }) { index, station ->
                ReorderableItem(reorderableState, key = station.StationUuid, enabled = reorderEnabled) { isDragging ->
                    val itemScope = this
                    val reorderLabel = stringResource(R.string.accessibility_reorder_station, station.Name)
                    val customActionsList = remember(index, stationsLocal.size, moveToTopLabel, moveUpLabel, moveDownLabel, reorderEnabled) {
                        val list = mutableListOf<CustomAccessibilityAction>()
                        if (reorderEnabled) {
                            if (index > 0) {
                                list.add(CustomAccessibilityAction(label = moveToTopLabel) {
                                    if (moveStationSafely(index, 0, "grid_a11y_top")) {
                                        commitOrder(stationsLocal.toList())
                                    }
                                    true
                                })
                                list.add(CustomAccessibilityAction(label = moveUpLabel) {
                                    if (moveStationSafely(index, index - 1, "grid_a11y_up")) {
                                        commitOrder(stationsLocal.toList())
                                    }
                                    true
                                })
                            }
                            if (index < stationsLocal.lastIndex) {
                                list.add(CustomAccessibilityAction(label = moveDownLabel) {
                                    if (moveStationSafely(index, index + 1, "grid_a11y_down")) {
                                        commitOrder(stationsLocal.toList())
                                    }
                                    true
                                })
                            }
                        }
                        list
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(2.dp)
                            .graphicsLayer {
                                scaleX = if (isDragging) 1.05f else 1f
                                scaleY = if (isDragging) 1.05f else 1f
                                alpha = if (isDragging) 0.8f else 1f
                            }
                    ) {
                        StationGridItem(
                            station = station,
                            isFavorite = isFavorite(station.StationUuid),
                            isPlaying = station.StationUuid == playingStationUuid,
                            onClick = { onStationClick(station) },
                            onFavoriteClick = { onFavoriteClick(station) },
                            onLongClick = { 
                                if (onLongClick != null) onLongClick.invoke(station) 
                                else stationWithOptions = station 
                            },
                            useInternalClickable = true,
                            showFavoriteIcon = showFavoriteIcon,
                            focusRequester = if (index == 0) firstItemFocusRequester else null,
                            itemCollectionInfo = gridItemCollectionInfo(index, columnCount),
                            dragHandle = if (reorderEnabled) {
                                { dragModifier ->
                                    with(itemScope) {
                                        Box(
                                            modifier = dragModifier
                                                .size(48.dp)
                                                .clickable(role = Role.Button) { stationToMove = index to station }
                                                .draggableHandle(
                                                    onDragStarted = {
                                                        isDraggingAny = true
                                                        hasPendingDragOrder = false
                                                    },
                                                    onDragStopped = {
                                                        isDraggingAny = false
                                                        if (hasPendingDragOrder) {
                                                            hasPendingDragOrder = false
                                                            commitOrder(stationsLocal.toList())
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
                            } else {
                                null
                            }
                        )
                    }
                }
            }
        }
    } else {
        val reorderableState = rememberReorderableLazyListState(listState) { from, to ->
            if (!reorderEnabled) return@rememberReorderableLazyListState
            if (moveStationSafely(from.index, to.index, "list_drag")) {
                hasPendingDragOrder = true
            }
        }

        BoxWithConstraints(modifier = modifier.fillMaxSize()) {
            val horizontalPadding = adaptiveHorizontalContentPadding(availableWidth = maxWidth)
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScrollbar(listState),
                contentPadding = PaddingValues(start = horizontalPadding, end = horizontalPadding, bottom = 80.dp)
            ) {
            itemsIndexed(stationsLocal, key = { _, s -> s.StationUuid }) { index, station ->
                ReorderableItem(reorderableState, key = station.StationUuid, enabled = reorderEnabled) { isDragging ->
                    val itemScope = this
                    val elevation by animateDpAsState(if (isDragging) 8.dp else 0.dp)
                    val reorderLabel = stringResource(R.string.accessibility_reorder_station, station.Name)

                    val customActionsList = remember(index, stationsLocal.size, moveToTopLabel, moveUpLabel, moveDownLabel, reorderEnabled) {
                        val list = mutableListOf<CustomAccessibilityAction>()
                        if (reorderEnabled) {
                            if (index > 0) {
                                list.add(CustomAccessibilityAction(label = moveToTopLabel) {
                                    if (moveStationSafely(index, 0, "list_a11y_top")) {
                                        commitOrder(stationsLocal.toList())
                                    }
                                    true
                                })
                                list.add(CustomAccessibilityAction(label = moveUpLabel) {
                                    if (moveStationSafely(index, index - 1, "list_a11y_up")) {
                                        commitOrder(stationsLocal.toList())
                                    }
                                    true
                                })
                            }
                            if (index < stationsLocal.lastIndex) {
                                list.add(CustomAccessibilityAction(label = moveDownLabel) {
                                    if (moveStationSafely(index, index + 1, "list_a11y_down")) {
                                        commitOrder(stationsLocal.toList())
                                    }
                                    true
                                })
                            }
                        }
                        list
                    }

                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer {
                                scaleX = if (isDragging) 1.03f else 1f
                                scaleY = if (isDragging) 1.03f else 1f
                            },
                        shadowElevation = elevation,
                        tonalElevation = elevation
                    ) {
                        Column {
                            StationListItem(
                                station = station,
                                isFavorite = isFavorite(station.StationUuid),
                                isPlaying = station.StationUuid == playingStationUuid,
                                onClick = { onStationClick(station) },
                                onFavoriteClick = { onFavoriteClick(station) },
                                onLongClick = { 
                                    if (onLongClick != null) onLongClick.invoke(station) 
                                    else stationWithOptions = station 
                                },
                                useInternalClickable = true,
                                showFavoriteIcon = showFavoriteIcon,
                                focusRequester = if (index == 0) firstItemFocusRequester else null,
                                itemCollectionInfo = listItemCollectionInfo(index),
                                dragHandle = if (reorderEnabled) {
                                    { dragModifier ->
                                        with(itemScope) {
                                            Box(
                                                modifier = dragModifier
                                                    .width(56.dp)
                                                    .heightIn(min = 48.dp)
                                                    .clickable(role = Role.Button) { stationToMove = index to station }
                                                    .draggableHandle(
                                                        onDragStarted = {
                                                            isDraggingAny = true
                                                            hasPendingDragOrder = false
                                                        },
                                                        onDragStopped = {
                                                            isDraggingAny = false
                                                            if (hasPendingDragOrder) {
                                                                hasPendingDragOrder = false
                                                                commitOrder(stationsLocal.toList())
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
                                } else {
                                    null
                                }
                            )
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = 12.dp),
                                thickness = 0.5.dp,
                                color = MaterialTheme.colorScheme.outline
                            )
                        }
                    }
                }
            }
        }
        }
    }

    stationToMove?.let { (currentIndex, station) ->
        PositionPickerDialog(
            station = station,
            currentIndex = currentIndex,
            allStations = stationsLocal.toList(),
            onPositionSelected = { targetIndex ->
                if (moveStationSafely(currentIndex, targetIndex, "position_picker")) {
                    commitOrder(stationsLocal.toList())
                }
                stationToMove = null
            },
            onDismiss = { stationToMove = null }
        )
    }

    stationWithOptions?.let { station ->
        StationOptionsDialog(
            station = station,
            isFavorite = isFavorite(station.StationUuid),
            onFavoriteClick = { onFavoriteClick(station) },
            onDeleteClick = onDeleteClick?.let { { it(station) } },
            activePlaylistName = activePlaylistName,
            onRemoveFromPlaylistClick = onRemoveFromPlaylistClick?.let { { it(station) } },
            onDismiss = { stationWithOptions = null }
        )
    }
}

@Composable
fun PositionPickerDialog(
    station: DataRadioStation,
    currentIndex: Int,
    allStations: List<DataRadioStation>,
    onPositionSelected: (targetIndex: Int) -> Unit,
    onDismiss: () -> Unit
) {
    val currentLabel = stringResource(R.string.label_current_position)
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (currentIndex - 2).coerceAtLeast(0))
    val firstItemFocusRequester = remember { FocusRequester() }
    val lastItemFocusRequester = remember { FocusRequester() }
    BindListScrollRangeAccessibility(listState = listState, enabled = allStations.isNotEmpty())

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        title = {
            Text(
                text = stringResource(R.string.dialog_move_to_position_title, station.Name),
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
                    itemsIndexed(allStations) { idx, targetStation ->
                        val isCurrent = idx == currentIndex
                        val itemText = "${idx + 1}. ${targetStation.Name}${if (isCurrent) " $currentLabel" else ""}"

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .then(
                                    when {
                                        allStations.size <= 1 -> Modifier
                                        idx == 0 -> Modifier.focusRequester(firstItemFocusRequester)
                                        idx == allStations.lastIndex -> Modifier.focusRequester(lastItemFocusRequester)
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
                                colors = RadioButtonDefaults.colors(selectedColor = AmaradioAmber)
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
                if (allStations.size > 1) {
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
fun CategoryList(
    categories: List<DataCategory>,
    isGrid: Boolean,
    onCategoryClick: (DataCategory) -> Unit,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    val gridState = rememberLazyGridState()
    val firstItemFocusRequester = remember { FocusRequester() }

    BindScrollNavigation(
        gridState = gridState,
        firstItemFocusRequester = firstItemFocusRequester,
        enabled = isGrid && categories.isNotEmpty()
    )
    BindScrollNavigation(
        listState = listState,
        firstItemFocusRequester = firstItemFocusRequester,
        enabled = !isGrid && categories.isNotEmpty()
    )
    BindGridScrollRangeAccessibility(
        gridState = gridState,
        enabled = isGrid && categories.isNotEmpty()
    )
    BindListScrollRangeAccessibility(
        listState = listState,
        enabled = !isGrid && categories.isNotEmpty()
    )

    if (isGrid) {
        val columnCount = rememberGridColumnCount(gridState)
        LazyVerticalGrid(
            state = gridState,
            columns = GridCells.Adaptive(100.dp),
            modifier = modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .verticalScrollbar(gridState)
                .semantics { collectionInfo = gridCollectionInfo(categories.size, columnCount) },
            contentPadding = PaddingValues(8.dp)
        ) {
            itemsIndexed(
                items = categories,
                key = { index, category -> "${category.Name}_$index" },
                contentType = { _, _ -> "category" }
            ) { index, category ->
                CategoryGridItem(
                    category = category,
                    onClick = { onCategoryClick(category) },
                    focusRequester = if (index == 0) firstItemFocusRequester else null,
                    itemCollectionInfo = gridItemCollectionInfo(index, columnCount)
                )
            }
        }
    } else {
        BoxWithConstraints(modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            val horizontalPadding = adaptiveHorizontalContentPadding(availableWidth = maxWidth)
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScrollbar(listState),
                contentPadding = PaddingValues(horizontal = horizontalPadding)
            ) {
                itemsIndexed(
                    items = categories,
                    key = { index, category -> "${category.Name}_$index" },
                    contentType = { _, _ -> "category" }
                ) { index, category ->
                    CategoryListItem(
                        category = category,
                        onClick = { onCategoryClick(category) },
                        focusRequester = if (index == 0) firstItemFocusRequester else null,
                        itemCollectionInfo = listItemCollectionInfo(index)
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 12.dp), thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline)
                }
            }
        }
    }
}

@Composable
fun CategoryListItem(
    category: DataCategory,
    onClick: () -> Unit,
    focusRequester: FocusRequester? = null,
    itemCollectionInfo: CollectionItemInfo? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .amaradioFocusHover(shape = RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .then(
                if (itemCollectionInfo != null) {
                    Modifier.semantics { collectionItemInfo = itemCollectionInfo }
                } else Modifier
            )
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CategoryIcon(category = category, modifier = Modifier.size(24.dp))
        Spacer(modifier = Modifier.width(16.dp))
        Text(
            text = category.Name,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f)
        )
        if (category.UsedCount > 0) {
            Text(
                text = category.UsedCount.toString(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun CategoryGridItem(
    category: DataCategory,
    onClick: () -> Unit,
    focusRequester: FocusRequester? = null,
    itemCollectionInfo: CollectionItemInfo? = null
) {
    Card(
        modifier = Modifier
            .padding(4.dp)
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .clickable(onClick = onClick)
            .then(
                if (itemCollectionInfo != null) {
                    Modifier.semantics { collectionItemInfo = itemCollectionInfo }
                } else Modifier
            ),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            CategoryIcon(category = category, modifier = Modifier.size(32.dp))
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = category.Name,
                style = MaterialTheme.typography.labelSmall,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun CategoryIcon(category: DataCategory, modifier: Modifier = Modifier) {
    val emoji = remember(category.Name) {
        if (category.Name.length == 2) EmojiUtils.getFlagEmoji(category.Name) else null
    }
    
    if (emoji != null) {
        Text(text = emoji, modifier = modifier, textAlign = TextAlign.Center)
    } else {
        Icon(
            imageVector = Icons.Default.Folder,
            contentDescription = null,
            modifier = modifier,
            tint = MaterialTheme.colorScheme.onSurface
        )
    }
}
