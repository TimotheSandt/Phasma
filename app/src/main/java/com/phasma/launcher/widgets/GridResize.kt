package com.phasma.launcher.widgets

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Smallest spans an item accepts when resized: [minWidth] × [minHeight] cells. A [square] item
 * (pinned app) always keeps as many columns as rows.
 */
data class SpanLimits(val minWidth: Int = 1, val minHeight: Int = 1, val square: Boolean = false) {
    companion object {
        /** Pinned app: square, at least one cell. */
        val APP = SpanLimits(square = true)
    }
}

/**
 * Resizing by the bottom-right corner (Q-22). Pure logic, unit tested on the JVM. The top-left
 * cell never moves; the size snaps to whole cells, never below [SpanLimits] nor past the grid.
 */
object GridResize {

    /**
     * Horizontal finger movement [dxPx] (screen pixels) in grid direction: the grid is laid out
     * from the start edge, so in a right-to-left layout a move to the left goes towards higher
     * columns. Used for every drop and resize computed from a drag.
     */
    fun alongLayout(dxPx: Float, rtl: Boolean): Float = if (rtl) -dxPx else dxPx

    /** Span after dragging the edge of a [startSpan]-cell item by [dragPx], rounded to the nearest cell. */
    fun spanAt(startSpan: Int, dragPx: Float, cellPx: Float): Int =
        if (cellPx <= 0f) startSpan else ((startSpan * cellPx + dragPx) / cellPx).roundToInt()

    /**
     * Size of [rect] while its corner is dragged by ([dxPx], [dyPx]): snapped to cells, clamped
     * to [limits] and to the grid. A square item takes the larger of the two spans. When the
     * limits cannot fit in the grid from this cell, [rect] is returned unchanged.
     */
    fun resize(
        rect: GridRect,
        dxPx: Float,
        dyPx: Float,
        cellWidthPx: Float,
        cellHeightPx: Float,
        limits: SpanLimits,
        grid: GridSize,
    ): GridRect {
        val maxWidth = grid.columns - rect.x
        val maxHeight = grid.rows - rect.y
        val width = spanAt(rect.width, dxPx, cellWidthPx)
        val height = spanAt(rect.height, dyPx, cellHeightPx)
        if (limits.square) {
            val low = max(1, max(limits.minWidth, limits.minHeight))
            val high = min(maxWidth, maxHeight)
            if (high < low) return rect
            val n = max(width, height).coerceIn(low, high)
            return rect.copy(width = n, height = n)
        }
        val minWidth = max(1, limits.minWidth)
        val minHeight = max(1, limits.minHeight)
        if (maxWidth < minWidth || maxHeight < minHeight) return rect
        return rect.copy(width = width.coerceIn(minWidth, maxWidth), height = height.coerceIn(minHeight, maxHeight))
    }

    /** End of a corner drag: [target] if it fits among [others], otherwise [rect] (it goes back). */
    fun drop(rect: GridRect, target: GridRect, others: Collection<GridRect>, grid: GridSize): GridRect =
        if (WidgetGrid.canPlace(target, others, grid)) target else rect

    /** "Agrandir" (TalkBack): one cell more in both directions if it fits, else in one; null if none fits. */
    fun grow(rect: GridRect, limits: SpanLimits, others: Collection<GridRect>, grid: GridSize): GridRect? {
        val candidates = if (limits.square) {
            listOf(rect.copy(width = rect.width + 1, height = rect.height + 1))
        } else {
            listOf(
                rect.copy(width = rect.width + 1, height = rect.height + 1),
                rect.copy(width = rect.width + 1),
                rect.copy(height = rect.height + 1),
            )
        }
        return candidates.firstOrNull { WidgetGrid.canPlace(it, others, grid) }
    }

    /** "Réduire" (TalkBack): one cell less in both directions if allowed, else in one; null at the minimum. */
    fun shrink(rect: GridRect, limits: SpanLimits): GridRect? {
        val minWidth = max(1, limits.minWidth)
        val minHeight = max(1, limits.minHeight)
        val candidates = if (limits.square) {
            listOf(rect.copy(width = rect.width - 1, height = rect.height - 1))
        } else {
            listOf(
                rect.copy(width = rect.width - 1, height = rect.height - 1),
                rect.copy(width = rect.width - 1),
                rect.copy(height = rect.height - 1),
            )
        }
        return candidates.firstOrNull { it.width >= minWidth && it.height >= minHeight }
    }
}
