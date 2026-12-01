package com.phasma.launcher.launcher

import com.phasma.launcher.core.data.entity.HomeAppEntity
import com.phasma.launcher.widgets.GridRect
import com.phasma.launcher.widgets.GridSize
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
 * App grid of the home pages (T-69). Pure logic, unit tested on the JVM.
 *
 * Each home page has a fixed grid of [COLUMNS] × [ROWS] app cells, below the widget zone
 * (QUESTIONS.md Q-10, Q-13): widgets and apps never share a cell because they live in two
 * separate grids, and the database refuses two apps in one cell. Apps are 1 × 1 rectangles of
 * [WidgetGrid]: snapping, bounds and free-cell search are the widget grid's own rules.
 * The last page of the pager is not a home page: it lists every app ("Toutes les apps").
 */
object HomeAppGrid {

    const val COLUMNS = WidgetGrid.COLUMNS
    const val ROWS = 5
    val GRID = GridSize(COLUMNS, ROWS)
    const val CELL_HEIGHT_DP = 96f

    const val MIN_PAGES = 1
    const val MAX_PAGES = 9
    const val DEFAULT_PAGES = 3

    fun clampPageCount(count: Int): Int = count.coerceIn(MIN_PAGES, MAX_PAGES)

    fun keyOf(app: HomeAppEntity) = ComponentKey(app.packageName, app.className)

    fun rectOf(app: HomeAppEntity) = GridRect(app.cellX, app.cellY, 1, 1)

    /** Cells taken on [page] by [apps], except the app with id [exceptId]. */
    fun occupied(apps: Collection<HomeAppEntity>, page: Int, exceptId: Long? = null): List<GridRect> =
        apps.filter { it.page == page && it.id != exceptId }.map(::rectOf)

    /** First free cell of [page], row by row then column by column; null if the page is full. */
    fun firstFreeCell(apps: Collection<HomeAppEntity>, page: Int, grid: GridSize = GRID): GridRect? =
        WidgetGrid.findFreeSpot(1, 1, occupied(apps, page), grid)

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
    fun placeNew(apps: Collection<HomeAppEntity>, currentPage: Int, pageCount: Int, grid: GridSize = GRID): HomeCell? =
        pageOrder(currentPage, pageCount).firstNotNullOfOrNull { page ->
            firstFreeCell(apps, page, grid)?.let { HomeCell(page, it.x, it.y) }
        }

    /**
     * End of a drag of [app] by ([dxPx], [dyPx]) pixels: the nearest cell if it is inside the
     * grid and free, otherwise its own cell (it goes back).
     */
    fun drop(
        app: HomeAppEntity,
        dxPx: Float,
        dyPx: Float,
        cellWidthPx: Float,
        cellHeightPx: Float,
        apps: Collection<HomeAppEntity>,
        grid: GridSize = GRID,
    ): GridRect = WidgetGrid.drop(
        rectOf(app), dxPx, dyPx, cellWidthPx, cellHeightPx, occupied(apps, app.page, app.id), grid,
    )

    /** [app] moved by whole cells on its page, or null if that cell is taken or outside (TalkBack actions). */
    fun moveBy(app: HomeAppEntity, dx: Int, dy: Int, apps: Collection<HomeAppEntity>, grid: GridSize = GRID): GridRect? =
        WidgetGrid.moveBy(rectOf(app), dx, dy, occupied(apps, app.page, app.id), grid)

    /** True when [app] can be stored at [cell] of [page] (inside the grid, cell free). */
    fun canPlace(app: HomeAppEntity, page: Int, cell: GridRect, apps: Collection<HomeAppEntity>, grid: GridSize = GRID): Boolean =
        cell.width == 1 && cell.height == 1 && WidgetGrid.canPlace(cell, occupied(apps, page, app.id), grid)

    /**
     * Change of the number of home pages to [newCount] (clamped to [MIN_PAGES]..[MAX_PAGES]).
     * Apps on the removed pages (any page ≥ new count) move to the free cells of the remaining
     * pages, from the last remaining page backwards, so that no app is lost; refused when they
     * do not all fit, or when a removed page (among [pagesWithWidgets]) still holds widgets.
     */
    fun planPageCount(
        apps: Collection<HomeAppEntity>,
        newCount: Int,
        pagesWithWidgets: Set<Int>,
        grid: GridSize = GRID,
    ): PageCountPlan {
        val count = clampPageCount(newCount)
        val widgetPages = pagesWithWidgets.filter { it >= count }.sorted()
        if (widgetPages.isNotEmpty()) return PageCountPlan.RefusedWidgets(widgetPages)
        val toMove = apps.filter { it.page >= count }.sortedWith(compareBy({ it.page }, { it.cellY }, { it.cellX }))
        val kept = apps.filter { it.page < count }.toMutableList()
        val moved = mutableListOf<HomeAppEntity>()
        for (app in toMove) {
            val spot = (count - 1 downTo 0).firstNotNullOfOrNull { page ->
                firstFreeCell(kept, page, grid)?.let { HomeCell(page, it.x, it.y) }
            }
            if (spot == null) {
                val free = (0 until count).sumOf { page -> grid.columns * grid.rows - occupied(apps.filter { it.page < count }, page).size }
                return PageCountPlan.RefusedNoRoom(toMove.size, free)
            }
            val relocated = app.copy(page = spot.page, cellX = spot.x, cellY = spot.y)
            kept += relocated
            moved += relocated
        }
        return PageCountPlan.Apply(count, moved)
    }

    /**
     * [planPageCount] for the apps of several Default States ([groups], one list each, T-50):
     * each group is planned on its own grid; the first refusal is returned, otherwise one
     * [PageCountPlan.Apply] with every move.
     */
    fun planPageCountForAll(
        groups: Collection<Collection<HomeAppEntity>>,
        newCount: Int,
        pagesWithWidgets: Set<Int>,
        grid: GridSize = GRID,
    ): PageCountPlan {
        val moved = mutableListOf<HomeAppEntity>()
        for (apps in groups.ifEmpty { listOf(emptyList()) }) {
            when (val plan = planPageCount(apps, newCount, pagesWithWidgets, grid)) {
                is PageCountPlan.Apply -> moved += plan.moved
                else -> return plan
            }
        }
        return PageCountPlan.Apply(clampPageCount(newCount), moved)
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
     */
    fun uninstalled(
        apps: Collection<HomeAppEntity>,
        launchable: Set<ComponentKey>,
        componentExists: (ComponentKey) -> Boolean,
    ): List<HomeAppEntity> =
        apps.filter { keyOf(it) !in launchable && !componentExists(keyOf(it)) }
}
