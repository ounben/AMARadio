package com.ounben.amaradio.ui

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ReorderableLazyTest {

    // -------------------------------------------------------------------------
    // 1D List Hit-Testing & Hysteresis
    // -------------------------------------------------------------------------

    @Test
    fun `list drag does not swap before crossing neighbor center`() {
        val items = listOf(
            ReorderableRect(0, "a", 0f, 0f, 300f, 100f),
            ReorderableRect(1, "b", 0f, 100f, 300f, 200f),
            ReorderableRect(2, "c", 0f, 200f, 300f, 300f)
        )

        // Dragged center is at 149f (< 150f center of item 1)
        val target = findListSwapTarget(
            dragged = items[0],
            draggedVisualTop = 99f,
            draggedVisualBottom = 199f,
            visibleItems = items
        )
        assertNull(target)
    }

    @Test
    fun `list drag swaps down and up once neighbor center is crossed`() {
        val items = listOf(
            ReorderableRect(0, "a", 0f, 0f, 300f, 100f),
            ReorderableRect(1, "b", 0f, 100f, 300f, 200f),
            ReorderableRect(2, "c", 0f, 200f, 300f, 300f)
        )

        val downTarget = findListSwapTarget(
            dragged = items[0],
            draggedVisualTop = 100f,
            draggedVisualBottom = 200f, // center = 150f == items[1].centerY
            visibleItems = items
        )
        assertEquals(1, downTarget?.index)

        val upTarget = findListSwapTarget(
            dragged = items[2],
            draggedVisualTop = 100f,
            draggedVisualBottom = 200f, // center = 150f == items[1].centerY
            visibleItems = items
        )
        assertEquals(1, upTarget?.index)
    }

    @Test
    fun `list fast drag across multiple items picks furthest crossed item`() {
        val items = (0..4).map { idx ->
            ReorderableRect(idx, "item-$idx", 0f, idx * 100f, 300f, (idx + 1) * 100f)
        }

        // Fast drag down from index 0 across 1, 2, 3 (visual center = 360f)
        val downTarget = findListSwapTarget(
            dragged = items[0],
            draggedVisualTop = 310f,
            draggedVisualBottom = 410f,
            visibleItems = items
        )
        assertEquals(3, downTarget?.index)

        // Fast drag up from index 4 across 3, 2, 1 (visual center = 140f)
        val upTarget = findListSwapTarget(
            dragged = items[4],
            draggedVisualTop = 90f,
            draggedVisualBottom = 190f,
            visibleItems = items
        )
        assertEquals(1, upTarget?.index)
    }

    @Test
    fun `list hysteresis prevents oscillation between differently sized items`() {
        // Small item (60px) dragged down over large item (180px)
        val beforeSwap = listOf(
            ReorderableRect(0, "small", 0f, 0f, 300f, 60f),
            ReorderableRect(1, "large", 0f, 60f, 300f, 240f) // center = 150f
        )

        val visualTop = 120f
        val visualBottom = 180f // center = 150f -> triggers swap!
        val firstSwap = findListSwapTarget(beforeSwap[0], visualTop, visualBottom, beforeSwap)
        assertEquals(1, firstSwap?.index)

        // Immediately after swap at the exact same finger position:
        val afterSwap = listOf(
            ReorderableRect(0, "large", 0f, 0f, 300f, 180f), // center = 90f
            ReorderableRect(1, "small", 0f, 180f, 300f, 240f)
        )
        val oscillationCheck = findListSwapTarget(afterSwap[1], visualTop, visualBottom, afterSwap)
        assertNull(oscillationCheck, "Should not oscillate back after swapping small item over large item")

        // Large item (180px) dragged down over small item (60px)
        val bigBefore = listOf(
            ReorderableRect(0, "large", 0f, 0f, 300f, 180f),
            ReorderableRect(1, "small", 0f, 180f, 300f, 240f) // center = 210f
        )
        val bigVisualTop = 120f
        val bigVisualBottom = 300f // center = 210f -> triggers swap!
        assertEquals(1, findListSwapTarget(bigBefore[0], bigVisualTop, bigVisualBottom, bigBefore)?.index)

        val bigAfter = listOf(
            ReorderableRect(0, "small", 0f, 0f, 300f, 60f), // center = 30f
            ReorderableRect(1, "large", 0f, 60f, 300f, 240f)
        )
        assertNull(
            findListSwapTarget(bigAfter[1], bigVisualTop, bigVisualBottom, bigAfter),
            "Should not oscillate back after swapping large item over small item"
        )
    }

    // -------------------------------------------------------------------------
    // 2D Grid Hit-Testing
    // -------------------------------------------------------------------------

    private fun build3ColGrid(count: Int, cellW: Float = 140f, cellH: Float = 160f, gap: Float = 8f): List<ReorderableRect> {
        return (0 until count).map { idx ->
            val col = idx % 3
            val row = idx / 3
            val left = col * (cellW + gap)
            val top = row * (cellH + gap)
            ReorderableRect(idx, "grid-$idx", left, top, left + cellW, top + cellH)
        }
    }

    @Test
    fun `grid drag swaps horizontally and vertically with center crossing`() {
        val grid = build3ColGrid(6)

        // Drag cell 0 right into cell 1 (cell 1 is x=148..288, centerX=218)
        // Before crossing centerX=218 -> null
        assertNull(
            findGridSwapTarget(
                dragged = grid[0],
                draggedVisualLeft = 130f, // centerX = 200 < 218
                draggedVisualTop = 0f,
                draggedVisualRight = 270f,
                draggedVisualBottom = 160f,
                visibleItems = grid
            )
        )

        // Past centerX=218 -> swaps to index 1
        val rightSwap = findGridSwapTarget(
            dragged = grid[0],
            draggedVisualLeft = 155f, // centerX = 225 >= 218
            draggedVisualTop = 0f,
            draggedVisualRight = 295f,
            draggedVisualBottom = 160f,
            visibleItems = grid
        )
        assertEquals(1, rightSwap?.index)

        // Drag cell 4 up into cell 1 (cell 1 is y=0..160, centerY=80)
        val upSwap = findGridSwapTarget(
            dragged = grid[4],
            draggedVisualLeft = 148f,
            draggedVisualTop = -5f, // centerY = 75 <= 80
            draggedVisualRight = 288f,
            draggedVisualBottom = 155f,
            visibleItems = grid
        )
        assertEquals(1, upSwap?.index)
    }

    @Test
    fun `grid fast diagonal drag jumps directly to target cell`() {
        val grid = build3ColGrid(6)
        // Cell 5 is row 1 col 2: left=296..436 (centerX=366), top=168..328 (centerY=248)
        val target = findGridSwapTarget(
            dragged = grid[0],
            draggedVisualLeft = 300f, // centerX = 370
            draggedVisualTop = 180f,  // centerY = 260
            draggedVisualRight = 440f,
            draggedVisualBottom = 340f,
            visibleItems = grid
        )
        assertEquals(5, target?.index)
    }

    @Test
    fun `grid drag into partial last row trailing space targets last item`() {
        // 5 items in 3-col grid: row 0 = [0,1,2], row 1 = [3,4, <empty>]
        val grid = build3ColGrid(5)
        // Drag cell 0 into empty col 2 of row 1 (x=310..450, y=168..328)
        val target = findGridSwapTarget(
            dragged = grid[0],
            draggedVisualLeft = 310f,
            draggedVisualTop = 175f,
            draggedVisualRight = 450f,
            draggedVisualBottom = 335f,
            visibleItems = grid
        )
        assertNotNull(target)
        assertEquals(4, target?.index)
    }

    @Test
    fun `grid drag into inter-cell gap still resolves via gap tolerance`() {
        val grid = build3ColGrid(6, gap = 12f)
        // Gap between row 0 (bottom=160) and row 1 (top=172) is y=160..172
        // Cell 4 is x=152..292, y=172..332. Drag cell 4 slightly above row 1 into gap at y=165 (centerY <= cell1.bottom=160? No, centerY=166 is in gap, wait test horizontal gap)
        // Horizontal gap between cell 0 (right=140) and cell 1 (left=152) is x=140..152.
        // Place dragCenter at x=298 (in gap between cell 1 right=292 and cell 2 left=304) moving right from cell 0?
        // Actually centerX=298 is < cell 2 centerX=374, so test gap between cell 1 (right=292) and cell 2 (left=304) moving LEFT from cell 2:
        // Cell 1 centerX = 222. Better: test vertical gap when dragging cell 1 down past cell 4's center?
        // Test dragging cell 3 up so center lands in gap y=166: cell 0 is y=0..160 (centerY=80), so dragging past centerY=80 lands inside cell 0.
        // Test horizontal drag of cell 0 right past cell 1 into gap between cell 1 (right=292) and cell 2 (left=304) at x=296 (centerX=296 >= cell 1 centerX=222!):
        val target = findGridSwapTarget(
            dragged = grid[0],
            draggedVisualLeft = 226f, // centerX = 296 (inside 12px gap right of cell 1, >= cell 1 centerX 222)
            draggedVisualTop = 0f,
            draggedVisualRight = 366f,
            draggedVisualBottom = 160f,
            visibleItems = grid,
            gapTolerancePx = 12f
        )
        assertEquals(1, target?.index)
    }

    // -------------------------------------------------------------------------
    // Auto-Scroll Velocity
    // -------------------------------------------------------------------------

    @Test
    fun `auto scroll is zero inside safe center zone`() {
        val v = calculateAutoScrollVelocityPxPerSec(
            draggedVisualStart = 200f,
            draggedVisualEnd = 300f,
            viewportStart = 0f,
            viewportEnd = 800f,
            canScrollBackward = true,
            canScrollForward = true,
            dragDeltaFromStart = 50f,
            lastNonZeroDelta = 5f,
            thresholdPx = 100f,
            maxSpeedPxPerSec = 1000f
        )
        assertEquals(0f, v)
    }

    @Test
    fun `auto scroll respects drag intent and scroll capability at edges`() {
        // Near top edge, canScrollBackward=true, but user is dragging DOWNWARD -> should NOT scroll up
        val suppressedUp = calculateAutoScrollVelocityPxPerSec(
            draggedVisualStart = 10f,
            draggedVisualEnd = 110f,
            viewportStart = 0f,
            viewportEnd = 800f,
            canScrollBackward = true,
            canScrollForward = true,
            dragDeltaFromStart = 12f,
            lastNonZeroDelta = 4f,
            thresholdPx = 100f,
            maxSpeedPxPerSec = 1000f
        )
        assertEquals(0f, suppressedUp)

        // Near top edge, dragging UPWARD -> scrolls backward (negative velocity)
        val slowUp = calculateAutoScrollVelocityPxPerSec(
            draggedVisualStart = 80f, // 20px into 100px threshold
            draggedVisualEnd = 180f,
            viewportStart = 0f,
            viewportEnd = 800f,
            canScrollBackward = true,
            canScrollForward = true,
            dragDeltaFromStart = -30f,
            lastNonZeroDelta = -5f,
            thresholdPx = 100f,
            maxSpeedPxPerSec = 1000f
        )
        val fastUp = calculateAutoScrollVelocityPxPerSec(
            draggedVisualStart = -10f, // past top edge -> max speed
            draggedVisualEnd = 90f,
            viewportStart = 0f,
            viewportEnd = 800f,
            canScrollBackward = true,
            canScrollForward = true,
            dragDeltaFromStart = -120f,
            lastNonZeroDelta = -5f,
            thresholdPx = 100f,
            maxSpeedPxPerSec = 1000f
        )
        assertTrue(slowUp < 0f, "Expected negative velocity near top edge, got $slowUp")
        assertTrue(fastUp < slowUp, "Expected faster upward scroll closer to edge ($fastUp < $slowUp)")
        assertEquals(-1000f, fastUp, 0.01f)

        // Near bottom edge, canScrollForward=false -> 0f
        val blockedDown = calculateAutoScrollVelocityPxPerSec(
            draggedVisualStart = 720f,
            draggedVisualEnd = 820f,
            viewportStart = 0f,
            viewportEnd = 800f,
            canScrollBackward = true,
            canScrollForward = false,
            dragDeltaFromStart = 100f,
            lastNonZeroDelta = 10f,
            thresholdPx = 100f,
            maxSpeedPxPerSec = 1000f
        )
        assertEquals(0f, blockedDown)
    }

    @Test
    fun `auto scroll clamps threshold on short dialog viewports`() {
        // Short 200px viewport with 100px requested threshold -> effective threshold = 50px (25%)
        // Item top at 60px is outside the 50px top edge zone -> velocity must be 0
        val v = calculateAutoScrollVelocityPxPerSec(
            draggedVisualStart = 60f,
            draggedVisualEnd = 120f,
            viewportStart = 0f,
            viewportEnd = 200f,
            canScrollBackward = true,
            canScrollForward = true,
            dragDeltaFromStart = -20f,
            lastNonZeroDelta = -2f,
            thresholdPx = 100f,
            maxSpeedPxPerSec = 1000f
        )
        assertEquals(0f, v)
    }
}
