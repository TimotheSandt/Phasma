package com.phasma.launcher.launcher

import com.phasma.launcher.core.data.entity.HomeAppEntity
import com.phasma.launcher.widgets.GridRect
import com.phasma.launcher.widgets.GridSize

/**
 * Large folders (T-108, "Matrice" look): a folder of 2 × 2 cells or more is drawn as a square
 * grid of its apps, each one launched by a tap without opening the folder. When the apps do not
 * all fit, the last cell holds the rest as small icons ("+N" in its last slot) and opens the
 * folder. Same idea as the category tiles of the drawer ([com.phasma.launcher.launcher.categories.CategoryTileLayout]).
 * Pure, unit tested.
 */
object LargeFolders {

    /** Smallest side (in home cells) of a large folder. */
    const val MIN_SPAN = 2

    /** Cells per side at most: a larger folder keeps a 4 × 4 grid of bigger icons. */
    const val MAX_SIDE = 4

    /** Small icons in the rest cell (2 × 2). */
    const val REST_SLOTS = 4

    fun isLarge(span: Int): Boolean = span >= MIN_SPAN

    /**
     * [side] × [side] cells; [direct]: apps drawn as large icons (launched by a tap) in the first
     * cells; [restIcons] small icons in the last cell, [restMore] shown as "+N" in its last slot.
     * Direct + small + "+N" always count every app.
     */
    data class Grid(val side: Int, val direct: Int, val restIcons: Int, val restMore: Int) {
        val hasRest: Boolean get() = restIcons > 0 || restMore > 0
        val cells: Int get() = side * side
    }

    fun grid(appCount: Int, span: Int): Grid {
        val side = span.coerceIn(MIN_SPAN, MAX_SIDE)
        val count = appCount.coerceAtLeast(0)
        val cells = side * side
        if (count <= cells) return Grid(side, count, 0, 0)
        val rest = count - (cells - 1)
        return if (rest <= REST_SLOTS) Grid(side, cells - 1, rest, 0)
        else Grid(side, cells - 1, REST_SLOTS - 1, rest - (REST_SLOTS - 1))
    }

    /** What a tap in a large folder does. */
    sealed interface Tap {
        /** Launch the folder's app at [index]. */
        data class Launch(val index: Int) : Tap

        /** Open the folder (rest cell, empty cell, or the label under the grid). */
        data object Open : Tap
    }

    /**
     * Tap at ([x], [y]) in a grid of [sizePx] square px whose top left is at the origin: the
     * app of the cell under the finger, row by row, else [Tap.Open]. [rtl]: columns from the right.
     */
    fun tapAt(x: Float, y: Float, sizePx: Float, grid: Grid, rtl: Boolean = false): Tap {
        if (sizePx <= 0f || x < 0f || y < 0f || x >= sizePx || y >= sizePx) return Tap.Open
        val cell = sizePx / grid.side
        val column = (x / cell).toInt().coerceIn(0, grid.side - 1).let { if (rtl) grid.side - 1 - it else it }
        val row = (y / cell).toInt().coerceIn(0, grid.side - 1)
        val index = row * grid.side + column
        return if (index < grid.direct) Tap.Launch(index) else Tap.Open
    }

    /**
     * "Agrandir" / "Réduire" in one button (T-108): a one-cell item grows to 2 × 2 if the room is
     * free ([HomeAppGrid.grow]), a larger one goes back to one cell at its top left; null when it
     * cannot grow.
     */
    fun toggleSize(
        item: HomeAppEntity,
        apps: Collection<HomeAppEntity>,
        grid: GridSize,
        blocked: (Int) -> Collection<GridRect> = { emptyList() },
    ): GridRect? =
        if (item.spanX > 1 || item.spanY > 1) GridRect(item.cellX, item.cellY, 1, 1)
        else HomeAppGrid.grow(item, apps, grid, blocked)
}
