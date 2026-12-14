package com.ounben.amaradio.ui

import android.app.Activity
import android.content.ClipData
import android.content.ClipDescription
import android.content.Context
import android.content.ContextWrapper
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import android.view.DragEvent
import android.view.View
import androidx.compose.foundation.border
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropSourceModifierNode
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.DragAndDropTransferData
import androidx.compose.ui.draganddrop.mimeTypes
import androidx.compose.ui.draganddrop.toAndroidDragEvent
import androidx.compose.ui.draw.CacheDrawModifierNode
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.SuspendingPointerInputModifierNode
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.node.DelegatingNode
import androidx.compose.ui.node.LayoutAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.PointerInputModifierNode
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import com.ounben.amaradio.AMARadioApp
import com.ounben.amaradio.InMemoryStationQueue
import com.ounben.amaradio.R
import com.ounben.amaradio.favorites.FavoritePlaylistM3U
import com.ounben.amaradio.service.PlaybackSource
import com.ounben.amaradio.service.PlayerServiceUtil
import com.ounben.amaradio.station.DataRadioStation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val DND_TAG = "AdaptiveDragAndDrop"

const val MIME_AMARADIO_STATION = "application/vnd.com.ounben.amaradio.station"

private val PLAYLIST_MIME_TYPES = setOf(
    "audio/x-mpegurl",
    "audio/mpegurl",
    "application/vnd.apple.mpegurl",
    "application/x-mpegurl",
    "audio/x-scpls",
    "application/pls+xml",
)

private val HTTP_URL_REGEX = Regex("""https?://\S+""", RegexOption.IGNORE_CASE)

/**
 * Tracks whether an in-app AMARadio station drag is currently in flight so compact screens
 * (like single-pane Favorites) can reveal quick playlist drop chips during drag operations.
 */
object StationDragSessionState {
    var isDraggingStation by mutableStateOf(false)
        internal set
}

private tailrec fun Context.findActivityForDnd(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivityForDnd()
    else -> null
}

/**
 * Formats a station for cross-app drag-and-drop (`text/plain`, e.g. Chat / Notes apps):
 * `"Station Name – https://stream.example.org/live.mp3"`.
 */
fun formatStationDragText(station: DataRadioStation): String {
    val name = station.Name.trim()
    val url = station.StreamUrl.trim()
    return when {
        name.isNotEmpty() && url.isNotEmpty() -> "$name – $url"
        url.isNotEmpty() -> url
        else -> name
    }
}

/**
 * Builds [DragAndDropTransferData] carrying both:
 * - Cross-app `text/plain` (`"Station Name – Stream-URL"`) with [View.DRAG_FLAG_GLOBAL]
 * - Machine-readable station UUID as second [ClipData.Item] and [MIME_AMARADIO_STATION]
 * - In-process [localState] = [DataRadioStation] for instant zero-copy drops (including Multi-Instance)
 */
fun buildStationDragTransferData(station: DataRadioStation): DragAndDropTransferData {
    val description = ClipDescription(
        station.Name.ifBlank { "Radio Station" },
        arrayOf(ClipDescription.MIMETYPE_TEXT_PLAIN, MIME_AMARADIO_STATION),
    )
    val clipData = ClipData(description, ClipData.Item(formatStationDragText(station))).apply {
        addItem(ClipData.Item(station.StationUuid))
    }
    return DragAndDropTransferData(
        clipData = clipData,
        localState = station,
        flags = View.DRAG_FLAG_GLOBAL,
    )
}

/**
 * Marks a composable (such as a station icon) as a Drag & Drop source for [station],
 * supporting both touch/stylus long-press drags and mouse drags WITHOUT consuming
 * regular taps/clicks so the parent row/card `combinedClickable` still starts playback
 * when tapping directly on the station favicon.
 */
fun Modifier.stationDragSource(station: DataRadioStation): Modifier =
    this
        .pointerHoverIcon(PointerIcon.Hand)
        .then(StationDragSourceElement(station))

private data class StationDragSourceElement(
    val station: DataRadioStation,
) : ModifierNodeElement<StationDragSourceNode>() {
    override fun create(): StationDragSourceNode = StationDragSourceNode(station)

    override fun update(node: StationDragSourceNode) {
        node.station = station
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "stationDragSource"
        properties["stationUuid"] = station.StationUuid
    }
}

private class StationDragSourceNode(
    var station: DataRadioStation,
) : DelegatingNode(), LayoutAwareModifierNode {

    private var cachedLayer: GraphicsLayer? = null
    private var size: IntSize = IntSize.Zero

    init {
        delegate(
            CacheDrawModifierNode {
                val layer = obtainGraphicsLayer().apply {
                    record { drawContent() }
                }
                cachedLayer = layer
                onDrawWithContent { drawLayer(layer) }
            }
        )
    }

    private val dragAndDropModifierNode = delegate(
        DragAndDropSourceModifierNode { _ ->
            val transferData = buildStationDragTransferData(station)
            startDragAndDropTransfer(
                transferData = transferData,
                decorationSize = size.toSize(),
                drawDragDecoration = {
                    cachedLayer?.let { drawLayer(it) }
                },
            )
        }
    )

    private var inputModifierNode: PointerInputModifierNode? = null

    override fun onAttach() {
        if (dragAndDropModifierNode.isRequestDragAndDropTransferRequired) {
            inputModifierNode = delegate(
                SuspendingPointerInputModifierNode {
                    awaitEachGesture {
                        val down = awaitFirstDown(
                            requireUnconsumed = false,
                            pass = PointerEventPass.Initial,
                        )
                        val touchSlop = viewConfiguration.touchSlop
                        if (down.type == PointerType.Mouse) {
                            while (true) {
                                val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) break
                                if (change.isConsumed) break
                                if ((change.position - down.position).getDistance() > touchSlop) {
                                    change.consume()
                                    dragAndDropModifierNode.requestDragAndDropTransfer(down.position)
                                    break
                                }
                            }
                        } else {
                            // Fire slightly before parent combinedClickable's longPressTimeoutMillis
                            // so favicon long-press starts Drag & Drop cleanly without also opening
                            // the context menu, while short taps and scrolls pass through untouched.
                            val dragTimeoutMs = (viewConfiguration.longPressTimeoutMillis - 40L)
                                .coerceAtLeast(150L)
                            val cancelledBeforeLongPress = withTimeoutOrNull(dragTimeoutMs) {
                                while (true) {
                                    val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                                    val change = event.changes.firstOrNull { it.id == down.id }
                                        ?: return@withTimeoutOrNull true
                                    if (!change.pressed) return@withTimeoutOrNull true
                                    if (change.isConsumed) return@withTimeoutOrNull true
                                    if ((change.position - down.position).getDistance() > touchSlop) {
                                        return@withTimeoutOrNull true
                                    }
                                }
                                @Suppress("UNREACHABLE_CODE")
                                true
                            }
                            if (cancelledBeforeLongPress == null) {
                                dragAndDropModifierNode.requestDragAndDropTransfer(down.position)
                            }
                        }
                    }
                }
            )
        }
    }

    override fun onDetach() {
        inputModifierNode?.let { undelegate(it) }
        inputModifierNode = null
        cachedLayer = null
    }

    override fun onPlaced(coordinates: LayoutCoordinates) {
        dragAndDropModifierNode.onPlaced(coordinates)
    }

    override fun onRemeasured(size: IntSize) {
        this.size = size
        dragAndDropModifierNode.onRemeasured(size)
    }
}

fun isStationDragEvent(event: DragAndDropEvent): Boolean {
    val dragEvent = event.toAndroidDragEvent()
    if (dragEvent.localState is DataRadioStation) return true
    return event.mimeTypes().any { it.equals(MIME_AMARADIO_STATION, ignoreCase = true) }
}

fun extractDraggedStation(event: DragAndDropEvent): DataRadioStation? {
    val dragEvent = event.toAndroidDragEvent()
    (dragEvent.localState as? DataRadioStation)?.let { return it }

    val clipData = dragEvent.clipData ?: return null
    if (clipData.itemCount <= 0) return null
    val rawText = clipData.getItemAt(0)?.text?.toString()?.trim().orEmpty()
    val uuid = if (clipData.itemCount > 1) {
        clipData.getItemAt(1)?.text?.toString()?.trim().orEmpty()
    } else {
        ""
    }
    val urlMatch = HTTP_URL_REGEX.find(rawText)?.value?.trimEnd(',', '.', ')', ']') ?: return null
    val name = rawText.substringBefore(" – ").substringBefore(urlMatch).trim()
        .ifBlank { suggestStationNameFromUrl(urlMatch) }
    val resolvedUuid = uuid.ifBlank { com.ounben.amaradio.CustomStationManager.generateUuidFromUrl(urlMatch) }
    return DataRadioStation(
        Name = name,
        StationUuid = resolvedUuid,
        StreamUrl = urlMatch,
    )
}

/**
 * Drop target for in-app / multi-instance [DataRadioStation] drags with high-contrast
 * [AmaradioAmber] hover highlight.
 */
fun Modifier.stationDropTarget(
    enabled: Boolean = true,
    highlightShape: Shape = RectangleShape,
    onStationDropped: (DataRadioStation) -> Unit,
): Modifier = composed {
    if (!enabled) return@composed this
    var isHovered by remember { mutableStateOf(false) }

    val target = remember(onStationDropped) {
        object : DragAndDropTarget {
            override fun onStarted(event: DragAndDropEvent) {
                if (isStationDragEvent(event)) {
                    StationDragSessionState.isDraggingStation = true
                }
            }

            override fun onEntered(event: DragAndDropEvent) {
                if (isStationDragEvent(event)) {
                    isHovered = true
                }
            }

            override fun onExited(event: DragAndDropEvent) {
                isHovered = false
            }

            override fun onEnded(event: DragAndDropEvent) {
                isHovered = false
                StationDragSessionState.isDraggingStation = false
            }

            override fun onDrop(event: DragAndDropEvent): Boolean {
                isHovered = false
                StationDragSessionState.isDraggingStation = false
                val station = extractDraggedStation(event) ?: return false
                onStationDropped(station)
                return true
            }
        }
    }

    this
        .dragAndDropTarget(
            shouldStartDragAndDrop = { event -> isStationDragEvent(event) },
            target = target,
        )
        .then(
            if (isHovered) {
                Modifier
                    .border(2.dp, AmaradioAmber, highlightShape)
                    .drawWithContent {
                        drawContent()
                        drawRect(AmaradioAmber.copy(alpha = 0.16f))
                    }
            } else {
                Modifier
            }
        )
}

fun suggestStationNameFromUrl(url: String): String {
    return try {
        val uri = java.net.URI(url.trim())
        val rawPath = uri.path?.trimEnd('/').orEmpty()
        val lastSeg = rawPath
            .substringAfterLast('/', "")
            .replace(Regex("""\.(m3u8?|pls|mp3|aac|ogg|opus)$""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""[_-]+"""), " ")
            .trim()
        if (lastSeg.length >= 2) {
            lastSeg
        } else {
            uri.host?.removePrefix("www.")?.ifBlank { null } ?: "Radio Station"
        }
    } catch (_: Throwable) {
        "Radio Station"
    }
}

data class DroppedStreamUrl(
    val suggestedName: String,
    val streamUrl: String,
)

private fun shouldAcceptExternalDrop(event: DragAndDropEvent): Boolean {
    // Pure in-app station drags are handled by dedicated stationDropTarget zones
    if (isStationDragEvent(event)) return false
    val mimes = event.mimeTypes()
    if (mimes.isEmpty()) return true
    return mimes.any { raw ->
        val mime = raw.lowercase()
        mime.startsWith("text/") ||
            mime in PLAYLIST_MIME_TYPES ||
            mime == "application/octet-stream" ||
            mime == "*/*" ||
            mime.startsWith("audio/")
    }
}

private fun resolveUriDisplayName(context: Context, uri: Uri): String? {
    return try {
        context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME),
            null,
            null,
            null,
        )?.use { cursor ->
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

private fun isPlaylistUri(context: Context, uri: Uri): Boolean {
    val scheme = uri.scheme?.lowercase().orEmpty()
    if (scheme != "content" && scheme != "file") return false
    val mime = try {
        context.contentResolver.getType(uri)?.lowercase().orEmpty()
    } catch (_: Throwable) {
        ""
    }
    if (mime in PLAYLIST_MIME_TYPES) return true
    val name = resolveUriDisplayName(context, uri)?.lowercase().orEmpty()
    return name.endsWith(".m3u") || name.endsWith(".m3u8") || name.endsWith(".pls") ||
        mime == "application/octet-stream" || mime.startsWith("text/")
}

private fun handleDroppedPlaylistUris(
    context: Context,
    dragEvent: DragEvent,
    uris: List<Uri>,
    coroutineScope: CoroutineScope,
    onFirstStationReady: ((DataRadioStation) -> Unit)? = null,
) {
    val app = context.applicationContext as? AMARadioApp ?: return
    val activity = context.findActivityForDnd()
    val permissions = try {
        activity?.requestDragAndDropPermissions(dragEvent)
    } catch (t: Throwable) {
        Log.w(DND_TAG, "requestDragAndDropPermissions failed", t)
        null
    }

    coroutineScope.launch {
        try {
            var totalStationsImported = 0
            var firstStationToPlay: DataRadioStation? = null

            withContext(Dispatchers.IO) {
                for (uri in uris) {
                    try {
                        val displayName = resolveUriDisplayName(context, uri)
                        val imported = context.contentResolver.openInputStream(uri)?.use { stream ->
                            app.favouriteManager.importM3UWithMetadata(stream.bufferedReader(Charsets.UTF_8))
                        } ?: continue
                        val loadedStations = imported.stations
                        if (loadedStations.isEmpty()) continue

                        totalStationsImported += loadedStations.size
                        val playlistId = imported.amaradioPlaylistId
                        if (!playlistId.isNullOrBlank() && app.favoriteListManager.findListByIdSync(playlistId) == null) {
                            val fallbackName = FavoritePlaylistM3U.extractPlaylistNameFromFilename(displayName)
                                ?: context.getString(R.string.favorite_list_imported_default_name)
                            val resolvedName = imported.playlistName?.ifBlank { null } ?: fallbackName
                            val (importedListId, _) = app.favoriteListManager.importPlaylist(
                                requestedListId = playlistId,
                                playlistName = resolvedName,
                                stations = loadedStations,
                                replaceExisting = false,
                            )
                            if (firstStationToPlay == null) {
                                val isolated = loadedStations.map { s -> s.copy().apply { playableUrl = s.playableUrl } }
                                val queue = InMemoryStationQueue(
                                    context.applicationContext,
                                    isolated,
                                    source = PlaybackSource.SOURCE_FAVORITES,
                                    playlistId = importedListId,
                                )
                                firstStationToPlay = isolated.first().apply { this.queue = queue }
                            }
                        } else {
                            app.favouriteManager.addMultiple(loadedStations)
                            if (firstStationToPlay == null) {
                                firstStationToPlay = loadedStations.first().copy().apply {
                                    playableUrl = loadedStations.first().playableUrl
                                    queue = app.favouriteManager
                                }
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (t: Throwable) {
                        Log.w(DND_TAG, "Failed importing dropped playlist uri=$uri", t)
                    }
                }
            }

            if (totalStationsImported > 0) {
                val msg = try {
                    val template = context.getString(R.string.notify_load_playlist_ok)
                    String.format(
                        java.util.Locale.getDefault(),
                        template,
                        totalStationsImported,
                        "",
                        if (uris.size > 1) "(${uris.size})" else resolveUriDisplayName(context, uris.first()).orEmpty(),
                    )
                } catch (_: Throwable) {
                    "$totalStationsImported"
                }
                showAppToast(context, msg)
                firstStationToPlay?.let { station ->
                    if (onFirstStationReady != null) {
                        onFirstStationReady(station)
                    } else {
                        PlayerServiceUtil.play(station)
                    }
                }
            } else {
                showAppToast(context, R.string.notify_load_playlist_nok)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.e(DND_TAG, "Batch playlist drop failed", t)
            showAppToast(context, R.string.notify_load_playlist_nok)
        } finally {
            try {
                permissions?.release()
            } catch (t: Throwable) {
                Log.w(DND_TAG, "Failed releasing DragAndDropPermissions", t)
            }
        }
    }
}

/**
 * Cross-app Drag & Drop target (Tier 1 `Drag_Drop_Support` & `Stylus_Drag_Drop`):
 * - Accepts dropped `.m3u` / `.m3u8` / `.pls` files (single or multi-file batch) from external
 *   file managers using [Activity.requestDragAndDropPermissions].
 * - Accepts dropped HTTP(S) stream URLs (text or URI from browsers / notes apps) and delivers
 *   them via [onStreamUrlDropped].
 * - Also observes in-app station drag start/end to keep [StationDragSessionState.isDraggingStation]
 *   synchronized across the entire window.
 */
fun Modifier.externalMediaDropTarget(
    context: Context,
    coroutineScope: CoroutineScope,
    highlightShape: Shape = RectangleShape,
    onStreamUrlDropped: (DroppedStreamUrl) -> Unit,
    onPlaylistFirstStationReady: ((DataRadioStation) -> Unit)? = null,
): Modifier = composed {
    var isExternalHover by remember { mutableStateOf(false) }

    val target = remember(context, coroutineScope, onStreamUrlDropped, onPlaylistFirstStationReady) {
        object : DragAndDropTarget {
            override fun onStarted(event: DragAndDropEvent) {
                if (isStationDragEvent(event)) {
                    StationDragSessionState.isDraggingStation = true
                }
            }

            override fun onEntered(event: DragAndDropEvent) {
                if (shouldAcceptExternalDrop(event)) {
                    isExternalHover = true
                }
            }

            override fun onExited(event: DragAndDropEvent) {
                isExternalHover = false
            }

            override fun onEnded(event: DragAndDropEvent) {
                isExternalHover = false
                StationDragSessionState.isDraggingStation = false
            }

            override fun onDrop(event: DragAndDropEvent): Boolean {
                isExternalHover = false
                StationDragSessionState.isDraggingStation = false
                if (isStationDragEvent(event)) return false

                val dragEvent = event.toAndroidDragEvent()
                val clipData = dragEvent.clipData ?: return false
                if (clipData.itemCount <= 0) return false

                val playlistUris = mutableListOf<Uri>()
                var extractedUrl: DroppedStreamUrl? = null

                for (i in 0 until clipData.itemCount) {
                    val item = clipData.getItemAt(i) ?: continue
                    val uri = item.uri
                    if (uri != null) {
                        val scheme = uri.scheme?.lowercase().orEmpty()
                        if ((scheme == "http" || scheme == "https") && extractedUrl == null) {
                            val urlStr = uri.toString().trim()
                            extractedUrl = DroppedStreamUrl(
                                suggestedName = suggestStationNameFromUrl(urlStr),
                                streamUrl = urlStr,
                            )
                        } else if (isPlaylistUri(context, uri)) {
                            playlistUris.add(uri)
                        }
                    }

                    val text = item.text?.toString()?.trim().orEmpty()
                    if (text.isNotEmpty() && extractedUrl == null) {
                        val match = HTTP_URL_REGEX.find(text)
                        if (match != null) {
                            val urlStr = match.value.trimEnd(',', '.', ')', ']', ';', '"', '\'')
                            val prefixTitle = text.substring(0, match.range.first)
                                .trim()
                                .trimEnd('-', '–', '—', ':', '|')
                                .trim()
                            extractedUrl = DroppedStreamUrl(
                                suggestedName = prefixTitle.ifBlank { suggestStationNameFromUrl(urlStr) },
                                streamUrl = urlStr,
                            )
                        }
                    }
                }

                if (playlistUris.isNotEmpty()) {
                    handleDroppedPlaylistUris(
                        context = context,
                        dragEvent = dragEvent,
                        uris = playlistUris,
                        coroutineScope = coroutineScope,
                        onFirstStationReady = onPlaylistFirstStationReady,
                    )
                    return true
                }

                if (extractedUrl != null) {
                    onStreamUrlDropped(extractedUrl)
                    return true
                }

                return false
            }
        }
    }

    this
        .dragAndDropTarget(
            shouldStartDragAndDrop = { event ->
                isStationDragEvent(event) || shouldAcceptExternalDrop(event)
            },
            target = target,
        )
        .then(
            if (isExternalHover) {
                Modifier
                    .border(3.dp, AmaradioAmber, highlightShape)
                    .drawWithContent {
                        drawContent()
                        drawRect(AmaradioAmber.copy(alpha = 0.12f))
                    }
            } else {
                Modifier
            }
        )
}
