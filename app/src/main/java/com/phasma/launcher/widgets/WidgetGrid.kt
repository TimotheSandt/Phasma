package com.phasma.launcher.widgets

import com.phasma.launcher.core.data.entity.WidgetEntity
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/** Area of the page grid taken by a widget, in whole cells: column [x], row [y], [width] × [height]. */
data class GridRect(val x: Int, val y: Int, val width: Int, val height: Int) {
    val right: Int get() = x + width
    val bottom: Int get() = y + height

    fun overlaps(other: GridRect): Boolean =
        x < other.right && other.x < right && y < other.bottom && other.y < bottom
}

/** Size of a page's widget grid, in cells. */
data class GridSize(val columns: Int, val rows: Int) {
    /** True when [rect] has a positive size and lies entirely inside the grid. */
    fun contains(rect: GridRect): Boolean =
        rect.width >= 1 && rect.height >= 1 && rect.x >= 0 && rect.y >= 0 &&
            rect.right <= columns && rect.bottom <= rows
}

/**
 * Result of [WidgetGrid.resolve]: where each widget of a page is drawn. Widgets with an invalid
 * stored position (out of the grid, overlapping an earlier one) are moved to the first free
 * area for display only; those that fit nowhere are listed in [overflow].
 */
data class GridLayout(val placed: Map<String, GridRect>, val overflow: List<String>) {
    /** Rows actually used by the placed widgets (0 when there are none). */
    val usedRows: Int get() = placed.values.maxOfOrNull { it.bottom } ?: 0
}

/**
 * Magnetic widget grid of a home page (T-33). Pure logic, unit tested on the JVM.
 *
 * The page keeps its widgets in a zone at the top, split into [COLUMNS] columns (as the app
 * grid) and [CELL_HEIGHT_DP] dp rows; the zone takes at most [MAX_ZONE_FRACTION] of the screen
 * height, the app icons use the rest of the page below it (QUESTIONS.md Q-10).
 * Positions are stored in [WidgetEntity.x] / [WidgetEntity.y] as whole cells.
 */
object WidgetGrid {

    const val COLUMNS = 4
    const val CELL_HEIGHT_DP = 80f
    const val MAX_ZONE_FRACTION = 0.5f

    /** Grid of a page on a screen [screenHeightDp] high: at least one row. */
    fun sizeFor(screenHeightDp: Float): GridSize =
        GridSize(COLUMNS, floor(screenHeightDp * MAX_ZONE_FRACTION / CELL_HEIGHT_DP).toInt().coerceAtLeast(1))

    /** Cell nearest to pixel offset [px] for cells [cellPx] wide (may be outside the grid). */
    fun cellAt(px: Float, cellPx: Float): Int =
        if (cellPx <= 0f) 0 else (px / cellPx).roundToInt()

    /** Pixel offset of the start of cell [cell]. */
    fun pixelOf(cell: Int, cellPx: Float): Float = cell * cellPx

    /** [rect] dragged by ([dxPx], [dyPx]) pixels, snapped to the nearest cell. */
    fun snap(rect: GridRect, dxPx: Float, dyPx: Float, cellWidthPx: Float, cellHeightPx: Float): GridRect =
        rect.copy(
            x = cellAt(pixelOf(rect.x, cellWidthPx) + dxPx, cellWidthPx),
            y = cellAt(pixelOf(rect.y, cellHeightPx) + dyPx, cellHeightPx),
        )

    /** True when [rect] is inside [grid] and overlaps none of [others]. */
    fun canPlace(rect: GridRect, others: Collection<GridRect>, grid: GridSize): Boolean =
        grid.contains(rect) && others.none { it.overlaps(rect) }

    /**
     * End of a drag: the snapped position if it is valid, otherwise [rect] itself (the last
     * valid position).
     */
    fun drop(
        rect: GridRect,
        dxPx: Float,
        dyPx: Float,
        cellWidthPx: Float,
        cellHeightPx: Float,
        others: Collection<GridRect>,
        grid: GridSize,
    ): GridRect {
        val target = snap(rect, dxPx, dyPx, cellWidthPx, cellHeightPx)
        return if (canPlace(target, others, grid)) target else rect
    }

    /** [rect] moved by whole cells, or null if that position is invalid (used by TalkBack actions). */
    fun moveBy(rect: GridRect, dx: Int, dy: Int, others: Collection<GridRect>, grid: GridSize): GridRect? =
        rect.copy(x = rect.x + dx, y = rect.y + dy).takeIf { canPlace(it, others, grid) }

    /** First free area of [width] × [height] cells, scanning rows top to bottom then columns; null if none. */
    fun findFreeSpot(width: Int, height: Int, occupied: Collection<GridRect>, grid: GridSize): GridRect? {
        for (y in 0..grid.rows - height) {
            for (x in 0..grid.columns - width) {
                val candidate = GridRect(x, y, width, height)
                if (canPlace(candidate, occupied, grid)) return candidate
            }
        }
        return null
    }

    /** Narrowest width tried for a new JSON widget before the import is refused. */
    const val MIN_JSON_WIDTH = 2

    /**
     * Area of a new JSON widget [height] cells high: full width if possible, otherwise the
     * widest free area down to [MIN_JSON_WIDTH] columns (its height is what its content needs).
     */
    fun findJsonSpot(height: Int, occupied: Collection<GridRect>, grid: GridSize): GridRect? =
        (grid.columns downTo minOf(MIN_JSON_WIDTH, grid.columns)).firstNotNullOfOrNull { width ->
            findFreeSpot(width, height, occupied, grid)
        }

    /** Sizes [rect] can take without moving its top-left cell, smallest first (includes its own size). */
    fun validSizes(rect: GridRect, others: Collection<GridRect>, grid: GridSize): List<GridRect> =
        (1..grid.rows).flatMap { h -> (1..grid.columns).map { w -> rect.copy(width = w, height = h) } }
            .filter { canPlace(it, others, grid) }
            .sortedWith(compareBy({ it.width * it.height }, { it.height }))

    /** Stored position of [widget] (coordinates rounded to whole cells). */
    fun rectOf(widget: WidgetEntity): GridRect =
        GridRect(widget.x.roundToInt(), widget.y.roundToInt(), widget.width, widget.height)

    /**
     * Display layout of a page's [widgets], in their stored order of position (top to bottom,
     * left to right): a valid stored position is kept, otherwise the widget takes the first
     * free area of its size, otherwise it goes to [GridLayout.overflow].
     */
    fun resolve(widgets: List<WidgetEntity>, grid: GridSize): GridLayout {
        val placed = LinkedHashMap<String, GridRect>()
        val misplaced = mutableListOf<WidgetEntity>()
        widgets.sortedWith(compareBy({ it.y }, { it.x })).forEach { widget ->
            val rect = rectOf(widget)
            if (canPlace(rect, placed.values, grid)) placed[widget.widgetId] = rect else misplaced += widget
        }
        val overflow = mutableListOf<String>()
        misplaced.forEach { widget ->
            val rect = rectOf(widget)
            val spot = findFreeSpot(rect.width, rect.height, placed.values, grid)
            if (spot != null) placed[widget.widgetId] = spot else overflow += widget.widgetId
        }
        return GridLayout(placed, overflow)
    }

    /**
     * Default height in cells of a JSON widget showing [fieldCount] fields (title, one label
     * and value per field, status line), clamped to the grid.
     */
    fun jsonWidgetHeight(fieldCount: Int, grid: GridSize): Int {
        val contentDp = 40f + 52f * fieldCount.coerceAtLeast(0) + 28f
        return ceil(contentDp / CELL_HEIGHT_DP).toInt().coerceIn(1, grid.rows)
    }
}

/** A new widget does not fit anywhere on its page: shown to the user as is. */
open class NoRoomForWidgetException(
    message: String = "Plus de place sur cette page pour ce widget",
) : IllegalStateException(message)

/** The target page no longer exists (the number of home pages was reduced meanwhile): nothing is added. */
class WidgetPageGoneException : NoRoomForWidgetException("Cette page n'existe plus : widget non ajouté")
