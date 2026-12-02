package com.phasma.launcher.launcher

import com.phasma.launcher.core.data.entity.HomeAppEntity
import com.phasma.launcher.widgets.GridRect
import com.phasma.launcher.widgets.GridResize
import com.phasma.launcher.widgets.GridSize
import com.phasma.launcher.widgets.SpanLimits
import com.phasma.launcher.widgets.WidgetGrid

/** Launcher activity of an app (its ComponentName), as stored in [HomeAppEntity]. */
data class ComponentKey(val packageName: String, val className: String)

/** Cell of a home page: page index, column, row. */
data class HomeCell(val page: Int, val x: Int, val y: Int)

/** One pointer event of a press on a home app, before the long-press delay ([HomeAppGrid.pressStep]). */
enum class PressStep {
    /** Still pressed, not moved: keep waiting for the long press. */
    Continue,

    /** Released normally: launch the app. */
    Tap,

    /** Moved, or taken by another gesture (pager, drawer swipe): nothing to do. */
    Cancel,
}

/** One pointer event while a home app is dragged ([HomeAppGrid.dragStep]). */
enum class DragStep {
    /** Still pressed: follow the finger. */
    Move,

    /** Released normally: save the cell under the icon. */
    Drop,

    /** Gesture cancelled by the system or another gesture: put the icon back, save nothing. */
    Cancel,
}

/** Outcome of [HomeAppGrid.planPageCount]. */
sealed interface PageCountPlan {
    /** The new count can be applied once [moved] (apps of the removed pages, relocated) are saved. */
    data class Apply(val pageCount: Int, val moved: List<HomeAppEntity>) : PageCountPlan

    /** Pages ([pages], 0-based) to be removed still hold widgets: refused. */
    data class RefusedWidgets(val pages: List<Int>) : PageCountPlan

    /** [appsToMove] apps would have to move, the remaining pages only have [freeCells] free cells: refused. */
    data class RefusedNoRoom(val appsToMove: Int, val freeCells: Int) : PageCountPlan

    /**
     * [moved] apps were saved on the remaining pages, but the new count could not be saved: the
     * old pages are still shown (the removed ones now without apps). Asking again finishes it.
     */
    data class SaveFailed(val moved: List<HomeAppEntity>) : PageCountPlan
}

/**
 * Pinned apps on the home pages (T-69). Pure logic, unit tested on the JVM.
 *
 * Apps share each page's grid with the widgets ([WidgetGrid], QUESTIONS.md Q-10): the grid
 * covers the whole page except the dock, and a cell holds one item. The functions take the
 * page's apps and, through [blocked], the areas its widgets take on each page; an app is a
 * square of [HomeAppEntity.spanX] cells ([WidgetGrid.appRect]). Snapping, bounds and free-area
 * search are the grid's own rules. The last page of the pager is not a home page: it lists
 * every app ("Toutes les apps").
 */
object HomeAppGrid {

    const val COLUMNS = WidgetGrid.COLUMNS

    const val MIN_PAGES = 1
    const val MAX_PAGES = 9
    const val DEFAULT_PAGES = 3

    /** No widget on any page. */
    val NO_WIDGETS: (Int) -> Collection<GridRect> = { emptyList() }

    fun clampPageCount(count: Int): Int = count.coerceIn(MIN_PAGES, MAX_PAGES)

    fun keyOf(app: HomeAppEntity) = ComponentKey(app.packageName, app.className)

    fun rectOf(app: HomeAppEntity) = WidgetGrid.appRect(app)

    /** Areas taken on [page] by [apps] (except the app with id [exceptId]) and by [blocked] (its widgets). */
    fun occupied(
        apps: Collection<HomeAppEntity>,
        page: Int,
        exceptId: Long? = null,
        blocked: (Int) -> Collection<GridRect> = NO_WIDGETS,
    ): List<GridRect> =
        apps.filter { it.page == page && it.id != exceptId }.map(::rectOf) + blocked(page)

    /** First free area of [size] × [size] cells on [page], row by row then column by column; null if none. */
    fun firstFreeCell(
        apps: Collection<HomeAppEntity>,
        page: Int,
        grid: GridSize,
        blocked: (Int) -> Collection<GridRect> = NO_WIDGETS,
        size: Int = 1,
    ): GridRect? = WidgetGrid.findFreeSpot(size, size, occupied(apps, page, blocked = blocked), grid)

    /**
     * Pages tried for a new app: [currentPage], then the following ones, then the first ones
     * (wrapping around). The "all apps" page or any index out of range starts at page 0.
     */
    fun pageOrder(currentPage: Int, pageCount: Int): List<Int> {
        if (pageCount <= 0) return emptyList()
        val start = if (currentPage in 0 until pageCount) currentPage else 0
        return (0 until pageCount).map { (start + it) % pageCount }
    }

    /** Where a newly pinned app goes: first free cell of the first page of [pageOrder] with room; null if all are full. */
    fun placeNew(
        apps: Collection<HomeAppEntity>,
        currentPage: Int,
        pageCount: Int,
        grid: GridSize,
        blocked: (Int) -> Collection<GridRect> = NO_WIDGETS,
    ): HomeCell? =
        pageOrder(currentPage, pageCount).firstNotNullOfOrNull { page ->
            firstFreeCell(apps, page, grid, blocked)?.let { HomeCell(page, it.x, it.y) }
        }

    /**
     * End of a drag of [app] by ([dxPx], [dyPx]) pixels: the nearest area if it is inside the
     * grid and free, otherwise its own area (it goes back).
     */
    fun drop(
        app: HomeAppEntity,
        dxPx: Float,
        dyPx: Float,
        cellWidthPx: Float,
        cellHeightPx: Float,
        apps: Collection<HomeAppEntity>,
        grid: GridSize,
        blocked: (Int) -> Collection<GridRect> = NO_WIDGETS,
    ): GridRect = WidgetGrid.drop(
        rectOf(app), dxPx, dyPx, cellWidthPx, cellHeightPx, occupied(apps, app.page, app.id, blocked), grid,
    )

    /** [app] moved by whole cells on its page, or null if that area is taken or outside (TalkBack actions). */
    fun moveBy(
        app: HomeAppEntity,
        dx: Int,
        dy: Int,
        apps: Collection<HomeAppEntity>,
        grid: GridSize,
        blocked: (Int) -> Collection<GridRect> = NO_WIDGETS,
    ): GridRect? = WidgetGrid.moveBy(rectOf(app), dx, dy, occupied(apps, app.page, app.id, blocked), grid)

    /**
     * Size of [app] while the corner of its icon is dragged by ([dxPx], [dyPx]) (Q-22): a
     * square snapped to cells, at least 1 × 1, inside the grid. Not checked against the others:
     * see [canPlace] / [GridResize.drop].
     */
    fun resize(app: HomeAppEntity, dxPx: Float, dyPx: Float, cellWidthPx: Float, cellHeightPx: Float, grid: GridSize): GridRect =
        GridResize.resize(rectOf(app), dxPx, dyPx, cellWidthPx, cellHeightPx, SpanLimits.APP, grid)

    /** "Agrandir" (TalkBack): one cell larger if it fits, else null. */
    fun grow(app: HomeAppEntity, apps: Collection<HomeAppEntity>, grid: GridSize, blocked: (Int) -> Collection<GridRect> = NO_WIDGETS): GridRect? =
        GridResize.grow(rectOf(app), SpanLimits.APP, occupied(apps, app.page, app.id, blocked), grid)

    /** "Réduire" (TalkBack): one cell smaller, else null at 1 × 1. */
    fun shrink(app: HomeAppEntity): GridRect? = GridResize.shrink(rectOf(app), SpanLimits.APP)

    /** True when [app] can be stored with area [cell] (a square) on [page] (inside the grid, area free). */
    fun canPlace(
        app: HomeAppEntity,
        page: Int,
        cell: GridRect,
        apps: Collection<HomeAppEntity>,
        grid: GridSize,
        blocked: (Int) -> Collection<GridRect> = NO_WIDGETS,
    ): Boolean =
        cell.width >= 1 && cell.width == cell.height &&
            WidgetGrid.canPlace(cell, occupied(apps, page, app.id, blocked), grid)

    /**
     * Change of the number of home pages to [newCount] (clamped to [MIN_PAGES]..[MAX_PAGES]).
     * Apps on the removed pages (any page ≥ new count) move to the free areas of the remaining
     * pages (around their widgets, [blocked]), from the last remaining page backwards, keeping
     * their size if possible, otherwise as 1 × 1 (all of them as 1 × 1 if keeping sizes leaves an app without room), so that no app is lost; refused when they do
     * not all fit, or when a removed page (among [pagesWithWidgets]) still holds widgets.
     */
    fun planPageCount(
        apps: Collection<HomeAppEntity>,
        newCount: Int,
        pagesWithWidgets: Set<Int>,
        grid: GridSize,
        blocked: (Int) -> Collection<GridRect> = NO_WIDGETS,
    ): PageCountPlan {
        val count = clampPageCount(newCount)
        val widgetPages = pagesWithWidgets.filter { it >= count }.sorted()
        if (widgetPages.isNotEmpty()) return PageCountPlan.RefusedWidgets(widgetPages)
        val toMove = apps.filter { it.page >= count }.sortedWith(compareBy({ it.page }, { it.cellY }, { it.cellX }))
        val remaining = apps.filter { it.page < count }
        // First keeping each app's size where possible; if some app is then left without room,
        // once more with every moved app as 1 × 1 (large squares must not cost another app its place).
        val moved = relocate(toMove, remaining, count, grid, blocked, keepSize = true)
            ?: relocate(toMove, remaining, count, grid, blocked, keepSize = false)
        if (moved == null) {
            val free = (0 until count).sumOf { page -> freeCellCount(occupied(remaining, page, blocked = blocked), grid) }
            return PageCountPlan.RefusedNoRoom(toMove.size, free)
        }
        return PageCountPlan.Apply(count, moved)
    }

    /** Cells of [grid] covered by none of [taken]: a cell covered by several areas counts once. */
    private fun freeCellCount(taken: Collection<GridRect>, grid: GridSize): Int {
        val covered = HashSet<Int>()
        for (r in taken) {
            for (y in r.y.coerceAtLeast(0) until (r.y + r.height).coerceAtMost(grid.rows)) {
                for (x in r.x.coerceAtLeast(0) until (r.x + r.width).coerceAtMost(grid.columns)) covered += y * grid.columns + x
            }
        }
        return grid.columns * grid.rows - covered.size
    }

    /** [toMove] placed on pages 0 until [count], from the last one backwards; null if one has no room. */
    private fun relocate(
        toMove: List<HomeAppEntity>,
        remaining: List<HomeAppEntity>,
        count: Int,
        grid: GridSize,
        blocked: (Int) -> Collection<GridRect>,
        keepSize: Boolean,
    ): List<HomeAppEntity>? {
        val kept = remaining.toMutableList()
        val moved = mutableListOf<HomeAppEntity>()
        for (app in toMove) {
            val sizes = if (keepSize) listOf(app.spanX, 1).distinct() else listOf(1)
            val relocated = sizes.firstNotNullOfOrNull { size ->
                (count - 1 downTo 0).firstNotNullOfOrNull { page ->
                    firstFreeCell(kept, page, grid, blocked, size)?.let {
                        app.copy(page = page, cellX = it.x, cellY = it.y, spanX = size, spanY = size)
                    }
                }
            } ?: return null
            kept += relocated
            moved += relocated
        }
        return moved
    }

    /** Decision for one pointer event of a press on a home app (see [PressStep]). */
    fun pressStep(pressed: Boolean, consumed: Boolean, movedBeyondSlop: Boolean): PressStep = when {
        // A consumed release is how Compose cancels a gesture: it must not launch the app.
        consumed -> PressStep.Cancel
        // Checked before the release: the first position beyond the slop may come with it.
        movedBeyondSlop -> PressStep.Cancel
        !pressed -> PressStep.Tap
        else -> PressStep.Continue
    }

    /**
     * Decision for one pointer event while a pinned app is dragged ([DragStep]). [present] is
     * false when the event no longer carries the dragging pointer.
     */
    fun dragStep(present: Boolean, pressed: Boolean, consumed: Boolean): DragStep = when {
        !present -> DragStep.Cancel
        // A consumed release is how Compose cancels a gesture (ACTION_CANCEL): no move is saved.
        !pressed && consumed -> DragStep.Cancel
        !pressed -> DragStep.Drop
        else -> DragStep.Move
    }

    /**
     * Pinned apps to remove: their launcher activity is not among [launchable] and
     * [componentExists] confirms it is gone (app uninstalled or activity removed). An activity
     * only disabled for now is not launchable but still exists: it keeps its cell (hidden).
     * A folder (T-79) is never uninstalled: its apps are pruned by [HomeFolders.prune].
     */
    fun uninstalled(
        apps: Collection<HomeAppEntity>,
        launchable: Set<ComponentKey>,
        componentExists: (ComponentKey) -> Boolean,
    ): List<HomeAppEntity> =
        apps.filter { !HomeFolders.isFolder(it) && keyOf(it) !in launchable && !componentExists(keyOf(it)) }
}
