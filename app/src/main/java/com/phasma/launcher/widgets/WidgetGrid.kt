package com.phasma.launcher.widgets

import com.phasma.launcher.core.data.entity.HomeAppEntity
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

/** Size of a home page's grid, in cells. */
data class GridSize(val columns: Int, val rows: Int) {
    /** True when [rect] has a positive size and lies entirely inside the grid. */
    fun contains(rect: GridRect): Boolean =
        rect.width >= 1 && rect.height >= 1 && rect.x >= 0 && rect.y >= 0 &&
            rect.right <= columns && rect.bottom <= rows
}

/**
 * Result of [WidgetGrid.resolve] / [WidgetGrid.resolveHome]: where each item of a page is drawn
 * (widgets by widget id, pinned apps by [WidgetGrid.appKey]). Items with an invalid stored
 * position (out of the grid, overlapping an earlier one) are moved to the first free area for
 * display only; those that fit nowhere are listed in [overflow].
 */
data class GridLayout(val placed: Map<String, GridRect>, val overflow: List<String>) {
    /** Rows actually used by the placed widgets (0 when there are none). */
    val usedRows: Int get() = placed.values.maxOfOrNull { it.bottom } ?: 0
}

/**
 * Magnetic grid of a home page (T-33, T-69). Pure logic, unit tested on the JVM.
 *
 * One grid per page, shared by widgets and pinned apps, on the whole page except the dock
 * (QUESTIONS.md Q-10): [COLUMNS] columns, rows of at least [CELL_HEIGHT_DP] dp. A cell holds one
 * item only. Widget positions are stored in [WidgetEntity.x] / [WidgetEntity.y] as whole cells,
 * app positions in [HomeAppEntity.cellX] / [HomeAppEntity.cellY]; no stored position overlaps
 * another one of the same page (checked under [WidgetPlacementLock] by every write).
 */
object WidgetGrid {

    const val COLUMNS = 4
    const val CELL_HEIGHT_DP = 80f

    /** Top of the page left free for the status bar. */
    const val TOP_RESERVE_DP = 32f

    /** Bottom of the page left free for the page indicator and the dock. */
    const val BOTTOM_RESERVE_DP = 120f

    /** Grid of a page on a screen [screenHeightDp] high: whole page minus the reserves, at least one row. */
    fun sizeFor(screenHeightDp: Float): GridSize = GridSize(
        COLUMNS,
        floor((screenHeightDp - TOP_RESERVE_DP - BOTTOM_RESERVE_DP) / CELL_HEIGHT_DP).toInt().coerceAtLeast(1),
    )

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

    /** Stored position of [widget] (coordinates rounded to whole cells). */
    fun rectOf(widget: WidgetEntity): GridRect =
        GridRect(widget.x.roundToInt(), widget.y.roundToInt(), widget.width, widget.height)

    /** Key of pinned app [id] in a [GridLayout] (widget ids start with `system:` or `json-`). */
    fun appKey(id: Long): String = "app:$id"

    /** True when [key] is an app key made by [appKey]. */
    fun isAppKey(key: String): Boolean = key.startsWith("app:")

    /** Id of the pinned app of [key] made by [appKey]; null for a widget key. */
    fun appIdOf(key: String): Long? = if (isAppKey(key)) key.removePrefix("app:").toLongOrNull() else null

    /** Stored area of a pinned app: its cell and its span. */
    fun appRect(app: HomeAppEntity): GridRect = GridRect(app.cellX, app.cellY, app.spanX, app.spanY)

    /**
     * Display layout of a page's [widgets], in their stored order of position (top to bottom,
     * left to right): a valid stored position is kept, otherwise the widget takes the first
     * free area of its size, otherwise it goes to [GridLayout.overflow].
     */
    fun resolve(widgets: List<WidgetEntity>, grid: GridSize): GridLayout = resolveHome(widgets, emptyList(), grid)

    /**
     * Display layout of a whole page: its [widgets] and pinned [apps] on one grid. Valid stored
     * positions are kept first (widgets, then apps, each in reading order), so a misplaced item
     * never takes the place of a valid one; misplaced items then take the first free area of
     * their size (widgets first), otherwise they go to [GridLayout.overflow].
     */
    fun resolveHome(widgets: List<WidgetEntity>, apps: List<HomeAppEntity>, grid: GridSize): GridLayout {
        val items = widgets.sortedWith(compareBy({ it.y }, { it.x })).map { it.widgetId to rectOf(it) } +
            apps.sortedWith(compareBy({ it.cellY }, { it.cellX })).map { appKey(it.id) to appRect(it) }
        val placed = LinkedHashMap<String, GridRect>()
        val misplaced = mutableListOf<Pair<String, GridRect>>()
        items.forEach { item ->
            if (canPlace(item.second, placed.values, grid)) placed[item.first] = item.second else misplaced += item
        }
        val overflow = mutableListOf<String>()
        misplaced.forEach { (key, rect) ->
            val spot = findFreeSpot(rect.width, rect.height, placed.values, grid)
            if (spot != null) placed[key] = spot else overflow += key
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
