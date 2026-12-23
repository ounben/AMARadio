package com.ounben.amaradio.ui

import android.util.Log
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridItemScope
import androidx.compose.foundation.lazy.grid.LazyGridLayoutInfo
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.hypot

private const val REORDER_TAG = "ReorderableLazy"

/**
 * Position descriptor passed to [onMove] callbacks when an item is reordered.
 */
data class ReorderableItemPosition(
    val index: Int,
    val key: Any
)

/**
 * Scope passed to [ReorderableItem] content to attach a drag handle modifier.
 */
interface ReorderableCollectionItemScope {
    fun Modifier.draggableHandle(
        enabled: Boolean = true,
        onDragStarted: () -> Unit = {},
        onDragStopped: () -> Unit = {}
    ): Modifier
}

internal data class ReorderableRect(
    val index: Int,
    val key: Any,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
    val centerX: Float get() = (left + right) * 0.5f
    val centerY: Float get() = (top + bottom) * 0.5f

    fun contains(x: Float, y: Float, padding: Float = 0f): Boolean {
        return x >= left - padding && x <= right + padding &&
            y >= top - padding && y <= bottom + padding
    }
}

/**
 * 1D vertical hit-testing for [LazyColumn] reordering.
 *
 * Uses strict center-crossing against each candidate's center (`dragCenterY >= candidate.centerY`
 * when moving down, `dragCenterY <= candidate.centerY` when moving up). For any two positive item
 * heights `a` and `b`, this guarantees a hysteresis gap equal to `a` (the dragged item's height),
 * preventing oscillation even between differently sized items, while selecting the furthest crossed
 * candidate so fast drags across multiple items resolve cleanly in one move.
 */
internal fun findListSwapTarget(
    dragged: ReorderableRect,
    draggedVisualTop: Float,
    draggedVisualBottom: Float,
    visibleItems: List<ReorderableRect>
): ReorderableRect? {
    val dragCenterY = (draggedVisualTop + draggedVisualBottom) * 0.5f
    return when {
        dragCenterY > dragged.centerY -> {
            visibleItems
                .asSequence()
                .filter { it.key != dragged.key && it.index > dragged.index && dragCenterY >= it.centerY }
                .maxByOrNull { it.index }
        }
        dragCenterY < dragged.centerY -> {
            visibleItems
                .asSequence()
                .filter { it.key != dragged.key && it.index < dragged.index && dragCenterY <= it.centerY }
                .minByOrNull { it.index }
        }
        else -> null
    }
}

/**
 * 2D hit-testing for [LazyVerticalGrid] reordering.
 *
 * Handles horizontal swaps within the same row, vertical/diagonal swaps across rows, inter-item
 * gaps via [gapTolerancePx], and dragging into the empty trailing area of an uneven last row.
 * Every swap candidate must satisfy center-crossing along the relevant axis to prevent oscillation.
 */
internal fun findGridSwapTarget(
    dragged: ReorderableRect,
    draggedVisualLeft: Float,
    draggedVisualTop: Float,
    draggedVisualRight: Float,
    draggedVisualBottom: Float,
    visibleItems: List<ReorderableRect>,
    gapTolerancePx: Float = 16f
): ReorderableRect? {
    val dragCenterX = (draggedVisualLeft + draggedVisualRight) * 0.5f
    val dragCenterY = (draggedVisualTop + draggedVisualBottom) * 0.5f

    fun passesCenterCrossing(candidate: ReorderableRect): Boolean {
        val sameRow = candidate.top < dragged.bottom - 1f && candidate.bottom > dragged.top + 1f
        return if (sameRow) {
            if (candidate.index > dragged.index) {
                dragCenterX >= candidate.centerX
            } else {
                dragCenterX <= candidate.centerX
            }
        } else {
            if (candidate.index > dragged.index) {
                dragCenterY >= candidate.centerY
            } else {
                dragCenterY <= candidate.centerY
            }
        }
    }

    val candidates = visibleItems.filter { it.key != dragged.key }
    if (candidates.isEmpty()) return null

    // 1. Direct bounding-box hit (with proven center-crossing check)
    val directHit = candidates
        .filter { it.contains(dragCenterX, dragCenterY) && passesCenterCrossing(it) }
        .minByOrNull { hypot((dragCenterX - it.centerX).toDouble(), (dragCenterY - it.centerY).toDouble()) }
    if (directHit != null) return directHit

    // 2. Gap-tolerant hit for inter-cell spacing / fast diagonal transitions
    if (gapTolerancePx > 0f) {
        val gapHit = candidates
            .filter { it.contains(dragCenterX, dragCenterY, padding = gapTolerancePx) && passesCenterCrossing(it) }
            .minByOrNull { hypot((dragCenterX - it.centerX).toDouble(), (dragCenterY - it.centerY).toDouble()) }
        if (gapHit != null) return gapHit
    }

    // 3. Partial last row / dragging past the last visible item (below or to its right in the last row)
    val lastVisible = visibleItems.maxByOrNull { it.index }
    if (lastVisible != null && lastVisible.key != dragged.key && lastVisible.index > dragged.index) {
        val inOrBelowLastRow = dragCenterY >= lastVisible.top
        val pastLastItem = dragCenterY >= lastVisible.bottom ||
            (dragCenterY >= lastVisible.centerY && dragCenterX >= lastVisible.centerX) ||
            (inOrBelowLastRow && dragCenterX >= lastVisible.right)
        if (inOrBelowLastRow && pastLastItem) {
            return lastVisible
        }
    }

    // 4. Dragging above the first visible item (or to its left in the first row)
    val firstVisible = visibleItems.minByOrNull { it.index }
    if (firstVisible != null && firstVisible.key != dragged.key && firstVisible.index < dragged.index) {
        val aboveOrBeforeFirst = dragCenterY <= firstVisible.top ||
            (dragCenterY <= firstVisible.centerY && dragCenterX <= firstVisible.centerX)
        if (aboveOrBeforeFirst) {
            return firstVisible
        }
    }

    return null
}

/**
 * Computes smooth, progressive auto-scroll speed (in pixels per second) near viewport edges.
 *
 * Returns a negative value to scroll backward (up), positive to scroll forward (down), or 0f
 * when inside the safe center zone or when the user is not dragging toward that edge.
 */
internal fun calculateAutoScrollVelocityPxPerSec(
    draggedVisualStart: Float,
    draggedVisualEnd: Float,
    viewportStart: Float,
    viewportEnd: Float,
    canScrollBackward: Boolean,
    canScrollForward: Boolean,
    dragDeltaFromStart: Float,
    lastNonZeroDelta: Float,
    thresholdPx: Float,
    maxSpeedPxPerSec: Float
): Float {
    val viewportSize = viewportEnd - viewportStart
    if (viewportSize <= 0f || thresholdPx <= 0f || maxSpeedPxPerSec <= 0f) return 0f

    val effectiveThreshold = minOf(thresholdPx, viewportSize * 0.25f)
    if (effectiveThreshold <= 0f) return 0f

    val topOvershoot = (viewportStart + effectiveThreshold) - draggedVisualStart
    val bottomOvershoot = draggedVisualEnd - (viewportEnd - effectiveThreshold)

    val movingUpIntent = dragDeltaFromStart < 0f || lastNonZeroDelta < 0f
    val movingDownIntent = dragDeltaFromStart > 0f || lastNonZeroDelta > 0f

    return when {
        topOvershoot > 0f && canScrollBackward && movingUpIntent -> {
            val fraction = (topOvershoot / effectiveThreshold).coerceIn(0f, 1f)
            -maxSpeedPxPerSec * (0.15f + 0.85f * fraction * fraction)
        }
        bottomOvershoot > 0f && canScrollForward && movingDownIntent -> {
            val fraction = (bottomOvershoot / effectiveThreshold).coerceIn(0f, 1f)
            maxSpeedPxPerSec * (0.15f + 0.85f * fraction * fraction)
        }
        else -> 0f
    }
}

/**
 * Shared state engine for native Compose drag-and-drop reordering in lazy lists and grids.
 */
@Stable
sealed class ReorderableLazyState(
    private val scope: CoroutineScope,
    private val scrollThresholdPx: Float,
    private val maxScrollSpeedPxPerSec: Float,
    private val onMove: (from: ReorderableItemPosition, to: ReorderableItemPosition) -> Unit
) {
    var draggingItemKey by mutableStateOf<Any?>(null)
        internal set

    private var desiredViewportOffset by mutableStateOf(Offset.Zero)
    private var initialViewportOffset: Offset = Offset.Zero
    private var lastKnownLayoutOffset: Offset = Offset.Zero
    private var draggingItemSize: IntSize = IntSize.Zero
    private var lastNonZeroDelta: Offset = Offset.Zero

    // Reference identity guard to avoid duplicate swaps within the same layout frame
    private var lastMoveLayoutInfoRef: Any? = null
    private var clearMoveGuardJob: Job? = null

    // Auto-scroll loop running smoothly on vsync frames
    private var autoScrollJob: Job? = null

    // Drop settle animation for the just-released item
    private var settlingItemKey by mutableStateOf<Any?>(null)
    private val settlingOffset = Animatable(Offset.Zero, Offset.VectorConverter)
    private var settleJob: Job? = null

    // Guaranteed single-fire callback for the active drag
    private var activeOnDragStopped: (() -> Unit)? = null

    internal abstract val currentLayoutInfoRef: Any
    internal abstract val viewportStart: Float
    internal abstract val viewportEnd: Float
    internal abstract val canScrollBackward: Boolean
    internal abstract val canScrollForward: Boolean
    internal abstract val firstVisibleItemIndex: Int
    internal abstract val firstVisibleItemScrollOffset: Int
    internal abstract val is2D: Boolean

    internal abstract fun visibleItemRects(): List<ReorderableRect>
    internal abstract fun findItemRect(key: Any): ReorderableRect?
    internal abstract suspend fun scrollByPx(delta: Float): Float
    internal abstract fun preserveScrollAnchor(index: Int, scrollOffset: Int)
    internal abstract fun findSwapTarget(
        dragged: ReorderableRect,
        visualLeft: Float,
        visualTop: Float,
        visualRight: Float,
        visualBottom: Float,
        visibleItems: List<ReorderableRect>
    ): ReorderableRect?

    internal fun isItemDragging(key: Any): Boolean = draggingItemKey == key

    internal fun isItemSettling(key: Any): Boolean = settlingItemKey == key

    /**
     * Visual translation offset for [key] relative to its current lazy layout slot.
     * Read inside `graphicsLayer { ... }` so drag frames do not trigger recomposition.
     */
    internal fun visualTranslationFor(key: Any): Offset {
        if (draggingItemKey == key) {
            val rect = findItemRect(key)
            val currentLayout = if (rect != null) {
                val layoutOffset = Offset(rect.left, rect.top)
                lastKnownLayoutOffset = layoutOffset
                draggingItemSize = IntSize(rect.width.toInt(), rect.height.toInt())
                layoutOffset
            } else {
                lastKnownLayoutOffset
            }
            val raw = desiredViewportOffset - currentLayout
            return if (is2D) raw else Offset(0f, raw.y)
        }
        if (settlingItemKey == key) {
            return settlingOffset.value
        }
        return Offset.Zero
    }

    internal fun onDragStart(
        key: Any,
        onDragStarted: () -> Unit,
        onDragStopped: () -> Unit
    ): Boolean {
        if (draggingItemKey != null) {
            // Ignore secondary pointer trying to drag another item simultaneously
            return false
        }
        val itemRect = findItemRect(key)
        if (itemRect == null) {
            Log.w(REORDER_TAG, "Cannot start drag: item with key=$key is not currently visible")
            return false
        }

        // Cancel any previous drop-settle animation immediately
        settleJob?.cancel()
        settleJob = null
        settlingItemKey = null

        val startOffset = Offset(itemRect.left, itemRect.top)
        draggingItemKey = key
        desiredViewportOffset = startOffset
        initialViewportOffset = startOffset
        lastKnownLayoutOffset = startOffset
        draggingItemSize = IntSize(itemRect.width.toInt(), itemRect.height.toInt())
        lastNonZeroDelta = Offset.Zero
        lastMoveLayoutInfoRef = null
        activeOnDragStopped = onDragStopped

        try {
            onDragStarted()
        } catch (t: Throwable) {
            Log.e(REORDER_TAG, "onDragStarted callback failed for key=$key", t)
        }
        startAutoScrollLoop()
        return true
    }

    internal fun onDragDelta(key: Any, delta: Offset) {
        if (draggingItemKey != key) return
        val adjustedDelta = if (is2D) delta else Offset(0f, delta.y)
        if (adjustedDelta == Offset.Zero) return

        desiredViewportOffset += adjustedDelta
        if (adjustedDelta.x != 0f || adjustedDelta.y != 0f) {
            lastNonZeroDelta = Offset(
                x = if (adjustedDelta.x != 0f) adjustedDelta.x else lastNonZeroDelta.x,
                y = if (adjustedDelta.y != 0f) adjustedDelta.y else lastNonZeroDelta.y
            )
        }
        checkForSwap()
    }

    internal fun onDragEnd(key: Any) {
        if (draggingItemKey != key) return
        val finalOffset = visualTranslationFor(key)
        finishDragInternal(animateSettleKey = key, startSettleOffset = finalOffset)
    }

    internal fun onDragCancel(key: Any) {
        if (draggingItemKey != key) return
        finishDragInternal(animateSettleKey = null, startSettleOffset = Offset.Zero)
    }

    internal fun cancelDragIfActive(key: Any) {
        if (draggingItemKey == key) {
            Log.d(REORDER_TAG, "Cancelling active drag because item key=$key left composition")
            finishDragInternal(animateSettleKey = null, startSettleOffset = Offset.Zero)
        }
    }

    private fun finishDragInternal(animateSettleKey: Any?, startSettleOffset: Offset) {
        autoScrollJob?.cancel()
        autoScrollJob = null
        clearMoveGuardJob?.cancel()
        clearMoveGuardJob = null
        lastMoveLayoutInfoRef = null

        val stoppedCallback = activeOnDragStopped
        activeOnDragStopped = null
        draggingItemKey = null

        if (animateSettleKey != null && startSettleOffset != Offset.Zero) {
            settleJob?.cancel()
            settlingItemKey = animateSettleKey
            settleJob = scope.launch {
                try {
                    settlingOffset.snapTo(startSettleOffset)
                    settlingOffset.animateTo(
                        targetValue = Offset.Zero,
                        animationSpec = spring(stiffness = Spring.StiffnessMediumLow)
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    Log.w(REORDER_TAG, "Drop settle animation interrupted", t)
                } finally {
                    if (settlingItemKey == animateSettleKey) {
                        settlingItemKey = null
                    }
                }
            }
        } else {
            settleJob?.cancel()
            settleJob = null
            settlingItemKey = null
        }

        if (stoppedCallback != null) {
            try {
                stoppedCallback()
            } catch (t: Throwable) {
                Log.e(REORDER_TAG, "onDragStopped callback failed", t)
            }
        }
    }

    private fun checkForSwap() {
        val key = draggingItemKey ?: return
        val layoutRef = currentLayoutInfoRef
        if (layoutRef === lastMoveLayoutInfoRef) {
            // Wait for Compose to complete layout for the swap just dispatched in this frame
            return
        }

        val visibleItems = visibleItemRects()
        if (visibleItems.size < 2) return

        val dragged = visibleItems.firstOrNull { it.key == key } ?: return
        lastKnownLayoutOffset = Offset(dragged.left, dragged.top)
        draggingItemSize = IntSize(dragged.width.toInt(), dragged.height.toInt())

        val visualLeft = if (is2D) desiredViewportOffset.x else dragged.left
        val visualTop = desiredViewportOffset.y
        val visualRight = visualLeft + dragged.width
        val visualBottom = visualTop + dragged.height

        val target = findSwapTarget(
            dragged = dragged,
            visualLeft = visualLeft,
            visualTop = visualTop,
            visualRight = visualRight,
            visualBottom = visualBottom,
            visibleItems = visibleItems
        ) ?: return

        if (target.index == dragged.index) return

        // Preserve scroll anchor when swapping near the top of the viewport to prevent LazyList/Grid jumps
        val anchorIndex = firstVisibleItemIndex
        val anchorOffset = firstVisibleItemScrollOffset
        val involvesTopAnchor = dragged.index <= anchorIndex || target.index <= anchorIndex

        lastMoveLayoutInfoRef = layoutRef
        scheduleClearMoveGuard(layoutRef)

        try {
            onMove(
                ReorderableItemPosition(index = dragged.index, key = dragged.key),
                ReorderableItemPosition(index = target.index, key = target.key)
            )
            if (involvesTopAnchor) {
                preserveScrollAnchor(anchorIndex, anchorOffset)
            }
        } catch (t: Throwable) {
            Log.e(REORDER_TAG, "onMove failed (from=${dragged.index}, to=${target.index})", t)
            lastMoveLayoutInfoRef = null
        }
    }

    private fun scheduleClearMoveGuard(guardedLayoutRef: Any) {
        clearMoveGuardJob?.cancel()
        clearMoveGuardJob = scope.launch {
            withFrameNanos { }
            if (lastMoveLayoutInfoRef === guardedLayoutRef) {
                lastMoveLayoutInfoRef = null
            }
        }
    }

    private fun startAutoScrollLoop() {
        autoScrollJob?.cancel()
        autoScrollJob = scope.launch {
            var lastFrameTimeNanos = 0L
            while (isActive && draggingItemKey != null) {
                val frameTimeNanos = withFrameNanos { it }
                if (lastFrameTimeNanos == 0L) {
                    lastFrameTimeNanos = frameTimeNanos
                    continue
                }
                val dtSeconds = ((frameTimeNanos - lastFrameTimeNanos) / 1_000_000_000f)
                    .coerceIn(0f, 0.05f)
                lastFrameTimeNanos = frameTimeNanos

                val key = draggingItemKey ?: break
                val itemHeight = draggingItemSize.height.toFloat()
                if (itemHeight <= 0f) continue

                val visualTop = desiredViewportOffset.y
                val visualBottom = visualTop + itemHeight
                val velocity = calculateAutoScrollVelocityPxPerSec(
                    draggedVisualStart = visualTop,
                    draggedVisualEnd = visualBottom,
                    viewportStart = viewportStart,
                    viewportEnd = viewportEnd,
                    canScrollBackward = canScrollBackward,
                    canScrollForward = canScrollForward,
                    dragDeltaFromStart = desiredViewportOffset.y - initialViewportOffset.y,
                    lastNonZeroDelta = lastNonZeroDelta.y,
                    thresholdPx = scrollThresholdPx,
                    maxSpeedPxPerSec = maxScrollSpeedPxPerSec
                )

                if (velocity != 0f && dtSeconds > 0f) {
                    val requestedScroll = velocity * dtSeconds
                    val consumed = try {
                        scrollByPx(requestedScroll)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (t: Throwable) {
                        Log.w(REORDER_TAG, "Auto-scroll failed for key=$key", t)
                        0f
                    }
                    if (consumed != 0f) {
                        // Re-evaluate swaps immediately as items slide underneath the held finger
                        checkForSwap()
                    }
                }
            }
        }
    }
}

@Stable
class ReorderableLazyListState internal constructor(
    private val lazyListState: LazyListState,
    scope: CoroutineScope,
    scrollThresholdPx: Float,
    maxScrollSpeedPxPerSec: Float,
    onMove: (from: ReorderableItemPosition, to: ReorderableItemPosition) -> Unit
) : ReorderableLazyState(scope, scrollThresholdPx, maxScrollSpeedPxPerSec, onMove) {

    private val layoutInfo: LazyListLayoutInfo
        get() = lazyListState.layoutInfo

    override val currentLayoutInfoRef: Any get() = layoutInfo
    override val viewportStart: Float get() = layoutInfo.viewportStartOffset.toFloat()
    override val viewportEnd: Float get() = layoutInfo.viewportEndOffset.toFloat()
    override val canScrollBackward: Boolean get() = lazyListState.canScrollBackward
    override val canScrollForward: Boolean get() = lazyListState.canScrollForward
    override val firstVisibleItemIndex: Int get() = lazyListState.firstVisibleItemIndex
    override val firstVisibleItemScrollOffset: Int get() = lazyListState.firstVisibleItemScrollOffset
    override val is2D: Boolean get() = false

    override fun visibleItemRects(): List<ReorderableRect> {
        return layoutInfo.visibleItemsInfo.map { item ->
            val top = item.offset.toFloat()
            ReorderableRect(
                index = item.index,
                key = item.key,
                left = 0f,
                top = top,
                right = 0f,
                bottom = top + item.size.toFloat()
            )
        }
    }

    override fun findItemRect(key: Any): ReorderableRect? {
        val item = layoutInfo.visibleItemsInfo.firstOrNull { it.key == key } ?: return null
        val top = item.offset.toFloat()
        return ReorderableRect(
            index = item.index,
            key = item.key,
            left = 0f,
            top = top,
            right = 0f,
            bottom = top + item.size.toFloat()
        )
    }

    override suspend fun scrollByPx(delta: Float): Float = lazyListState.scrollBy(delta)

    override fun preserveScrollAnchor(index: Int, scrollOffset: Int) {
        lazyListState.requestScrollToItem(index, scrollOffset)
    }

    override fun findSwapTarget(
        dragged: ReorderableRect,
        visualLeft: Float,
        visualTop: Float,
        visualRight: Float,
        visualBottom: Float,
        visibleItems: List<ReorderableRect>
    ): ReorderableRect? {
        return findListSwapTarget(
            dragged = dragged,
            draggedVisualTop = visualTop,
            draggedVisualBottom = visualBottom,
            visibleItems = visibleItems
        )
    }
}

@Stable
class ReorderableLazyGridState internal constructor(
    private val lazyGridState: LazyGridState,
    scope: CoroutineScope,
    scrollThresholdPx: Float,
    maxScrollSpeedPxPerSec: Float,
    private val gapTolerancePx: Float,
    onMove: (from: ReorderableItemPosition, to: ReorderableItemPosition) -> Unit
) : ReorderableLazyState(scope, scrollThresholdPx, maxScrollSpeedPxPerSec, onMove) {

    private val layoutInfo: LazyGridLayoutInfo
        get() = lazyGridState.layoutInfo

    override val currentLayoutInfoRef: Any get() = layoutInfo
    override val viewportStart: Float get() = layoutInfo.viewportStartOffset.toFloat()
    override val viewportEnd: Float get() = layoutInfo.viewportEndOffset.toFloat()
    override val canScrollBackward: Boolean get() = lazyGridState.canScrollBackward
    override val canScrollForward: Boolean get() = lazyGridState.canScrollForward
    override val firstVisibleItemIndex: Int get() = lazyGridState.firstVisibleItemIndex
    override val firstVisibleItemScrollOffset: Int get() = lazyGridState.firstVisibleItemScrollOffset
    override val is2D: Boolean get() = true

    override fun visibleItemRects(): List<ReorderableRect> {
        return layoutInfo.visibleItemsInfo.map { item ->
            val left = item.offset.x.toFloat()
            val top = item.offset.y.toFloat()
            ReorderableRect(
                index = item.index,
                key = item.key,
                left = left,
                top = top,
                right = left + item.size.width.toFloat(),
                bottom = top + item.size.height.toFloat()
            )
        }
    }

    override fun findItemRect(key: Any): ReorderableRect? {
        val item = layoutInfo.visibleItemsInfo.firstOrNull { it.key == key } ?: return null
        val left = item.offset.x.toFloat()
        val top = item.offset.y.toFloat()
        return ReorderableRect(
            index = item.index,
            key = item.key,
            left = left,
            top = top,
            right = left + item.size.width.toFloat(),
            bottom = top + item.size.height.toFloat()
        )
    }

    override suspend fun scrollByPx(delta: Float): Float = lazyGridState.scrollBy(delta)

    override fun preserveScrollAnchor(index: Int, scrollOffset: Int) {
        lazyGridState.requestScrollToItem(index, scrollOffset)
    }

    override fun findSwapTarget(
        dragged: ReorderableRect,
        visualLeft: Float,
        visualTop: Float,
        visualRight: Float,
        visualBottom: Float,
        visibleItems: List<ReorderableRect>
    ): ReorderableRect? {
        return findGridSwapTarget(
            dragged = dragged,
            draggedVisualLeft = visualLeft,
            draggedVisualTop = visualTop,
            draggedVisualRight = visualRight,
            draggedVisualBottom = visualBottom,
            visibleItems = visibleItems,
            gapTolerancePx = gapTolerancePx
        )
    }
}

@Composable
fun rememberReorderableLazyListState(
    lazyListState: LazyListState,
    onMove: (from: ReorderableItemPosition, to: ReorderableItemPosition) -> Unit
): ReorderableLazyListState {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val currentOnMove by rememberUpdatedState(onMove)
    val scrollThresholdPx = with(density) { 56.dp.toPx() }
    val maxScrollSpeedPxPerSec = with(density) { 520.dp.toPx() }

    return remember(lazyListState, scope, scrollThresholdPx, maxScrollSpeedPxPerSec) {
        ReorderableLazyListState(
            lazyListState = lazyListState,
            scope = scope,
            scrollThresholdPx = scrollThresholdPx,
            maxScrollSpeedPxPerSec = maxScrollSpeedPxPerSec,
            onMove = { from, to -> currentOnMove(from, to) }
        )
    }
}

@Composable
fun rememberReorderableLazyGridState(
    lazyGridState: LazyGridState,
    onMove: (from: ReorderableItemPosition, to: ReorderableItemPosition) -> Unit
): ReorderableLazyGridState {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val currentOnMove by rememberUpdatedState(onMove)
    val scrollThresholdPx = with(density) { 56.dp.toPx() }
    val maxScrollSpeedPxPerSec = with(density) { 520.dp.toPx() }
    val gapTolerancePx = with(density) { 12.dp.toPx() }

    return remember(lazyGridState, scope, scrollThresholdPx, maxScrollSpeedPxPerSec, gapTolerancePx) {
        ReorderableLazyGridState(
            lazyGridState = lazyGridState,
            scope = scope,
            scrollThresholdPx = scrollThresholdPx,
            maxScrollSpeedPxPerSec = maxScrollSpeedPxPerSec,
            gapTolerancePx = gapTolerancePx,
            onMove = { from, to -> currentOnMove(from, to) }
        )
    }
}

private class ReorderableCollectionItemScopeImpl(
    private val state: ReorderableLazyState,
    private val itemKey: Any,
    private val itemEnabled: Boolean
) : ReorderableCollectionItemScope {

    override fun Modifier.draggableHandle(
        enabled: Boolean,
        onDragStarted: () -> Unit,
        onDragStopped: () -> Unit
    ): Modifier = composed {
        val effectiveEnabled = itemEnabled && enabled
        val latestOnDragStarted by rememberUpdatedState(onDragStarted)
        val latestOnDragStopped by rememberUpdatedState(onDragStopped)
        var handleCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }

        if (!effectiveEnabled) {
            return@composed this
        }

        this
            .onGloballyPositioned { coords -> handleCoordinates = coords }
            .pointerInput(state, itemKey) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var dragStarted = false
                    var dragCompletedNormally = false

                    fun pointerDeltaInRootSpace(change: PointerInputChange): Offset {
                        val coords = handleCoordinates
                        return if (coords != null && coords.isAttached) {
                            coords.localToRoot(change.position) - coords.localToRoot(change.previousPosition)
                        } else {
                            change.positionChange()
                        }
                    }

                    try {
                        var initialSlopDelta = Offset.Zero
                        val dragStartChange = awaitTouchSlopOrCancellation(down.id) { change, over ->
                            change.consume()
                            initialSlopDelta = pointerDeltaInRootSpace(change).let { rootDelta ->
                                if (rootDelta != Offset.Zero) rootDelta else over
                            }
                        } ?: return@awaitEachGesture

                        dragStarted = state.onDragStart(
                            key = itemKey,
                            onDragStarted = { latestOnDragStarted() },
                            onDragStopped = { latestOnDragStopped() }
                        )
                        if (!dragStarted) return@awaitEachGesture

                        if (initialSlopDelta != Offset.Zero) {
                            state.onDragDelta(itemKey, initialSlopDelta)
                        }

                        dragCompletedNormally = drag(dragStartChange.id) { change ->
                            val delta = pointerDeltaInRootSpace(change)
                            change.consume()
                            if (delta != Offset.Zero) {
                                state.onDragDelta(itemKey, delta)
                            }
                        }
                    } finally {
                        if (dragStarted) {
                            if (dragCompletedNormally) {
                                state.onDragEnd(itemKey)
                            } else {
                                state.onDragCancel(itemKey)
                            }
                        }
                    }
                }
            }
    }
}

@Composable
fun LazyItemScope.ReorderableItem(
    state: ReorderableLazyListState,
    key: Any,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable ReorderableCollectionItemScope.(isDragging: Boolean) -> Unit
) {
    val isDragging = state.isItemDragging(key)
    val isSettling = state.isItemSettling(key)
    val itemScope = remember(state, key, enabled) {
        ReorderableCollectionItemScopeImpl(state = state, itemKey = key, itemEnabled = enabled)
    }

    DisposableEffect(state, key) {
        onDispose {
            state.cancelDragIfActive(key)
        }
    }

    val itemModifier = modifier
        .then(
            if (isDragging || isSettling) {
                Modifier
                    .zIndex(if (isDragging) 1f else 0.5f)
                    .graphicsLayer {
                        val offset = state.visualTranslationFor(key)
                        translationX = offset.x
                        translationY = offset.y
                    }
            } else {
                Modifier.animateItem(
                    fadeInSpec = null,
                    fadeOutSpec = null,
                    placementSpec = spring(stiffness = Spring.StiffnessMediumLow)
                )
            }
        )

    Box(modifier = itemModifier) {
        itemScope.content(isDragging)
    }
}

@Composable
fun LazyGridItemScope.ReorderableItem(
    state: ReorderableLazyGridState,
    key: Any,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable ReorderableCollectionItemScope.(isDragging: Boolean) -> Unit
) {
    val isDragging = state.isItemDragging(key)
    val isSettling = state.isItemSettling(key)
    val itemScope = remember(state, key, enabled) {
        ReorderableCollectionItemScopeImpl(state = state, itemKey = key, itemEnabled = enabled)
    }

    DisposableEffect(state, key) {
        onDispose {
            state.cancelDragIfActive(key)
        }
    }

    val itemModifier = modifier
        .then(
            if (isDragging || isSettling) {
                Modifier
                    .zIndex(if (isDragging) 1f else 0.5f)
                    .graphicsLayer {
                        val offset = state.visualTranslationFor(key)
                        translationX = offset.x
                        translationY = offset.y
                    }
            } else {
                Modifier.animateItem(
                    fadeInSpec = null,
                    fadeOutSpec = null,
                    placementSpec = spring(stiffness = Spring.StiffnessMediumLow)
                )
            }
        )

    Box(modifier = itemModifier) {
        itemScope.content(isDragging)
    }
}
