package com.phasma.launcher.launcher

import com.phasma.launcher.core.data.dao.HomeAppDao
import com.phasma.launcher.core.data.dao.WidgetDao
import com.phasma.launcher.core.data.entity.HomeAppEntity
import com.phasma.launcher.widgets.GridRect
import com.phasma.launcher.widgets.GridSize
import com.phasma.launcher.widgets.HomeGridSize
import com.phasma.launcher.widgets.PageApps
import com.phasma.launcher.widgets.SystemWidgetPlacement
import com.phasma.launcher.widgets.WidgetGrid
import com.phasma.launcher.widgets.WidgetPlacementLock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Apps pinned on the home pages and number of pages (T-69).
 *
 * Apps share each page's grid with the widgets (Q-10): every change reads the apps and the
 * widgets of the pages and writes under [WidgetPlacementLock], the lock every widget placement
 * also takes, so an app and a widget (or two apps) can never take the same free area. Checks
 * use the pages as drawn ([WidgetGrid.resolveHome]). Room runs off the main thread.
 */
@Singleton
class HomeAppsRepository @Inject constructor(
    private val dao: HomeAppDao,
    private val settings: HomePageSettings,
    private val widgetDao: WidgetDao,
    private val placementLock: WidgetPlacementLock,
    private val gridSize: HomeGridSize,
) : PageApps {

    val pinnedApps: Flow<List<HomeAppEntity>> = dao.observeAll()
    val pageCount: Flow<Int> = settings.pageCount

    /** For the widget placement paths, already under [WidgetPlacementLock]: must not take it. */
    override suspend fun appsOn(pageIndex: Int): List<HomeAppEntity> = dao.getAll().filter { it.page == pageIndex }

    /**
     * The pages as drawn: [stored] apps, [shown] apps at their displayed area (those that fit
     * nowhere left out), and per page the areas of the widgets plus the stored top-left cell of
     * apps drawn elsewhere (a new app there would break the unique cell index).
     */
    private class Pages(
        val stored: List<HomeAppEntity>,
        val shown: List<HomeAppEntity>,
        private val blockedByPage: Map<Int, List<GridRect>>,
    ) {
        fun blocked(page: Int): List<GridRect> = blockedByPage[page].orEmpty()
    }

    private suspend fun readPages(pageCount: Int, grid: GridSize): Pages {
        val stored = dao.getAll()
        val pages = (0 until pageCount).toSet() + stored.map { it.page }
        val shown = mutableListOf<HomeAppEntity>()
        val blocked = mutableMapOf<Int, List<GridRect>>()
        for (page in pages) {
            val widgets = SystemWidgetPlacement.drawable(
                widgetDao.getWidgetsForPage(SystemWidgetPlacement.pageIdFor(page)).first(),
            )
            val apps = stored.filter { it.page == page }
            val layout = WidgetGrid.resolveHome(widgets, apps, grid).placed
            val drawnElsewhere = mutableListOf<GridRect>()
            apps.forEach { app ->
                val area = layout[WidgetGrid.appKey(app.id)]
                if (area != null) shown += app.at(area)
                if (area != HomeAppGrid.rectOf(app)) drawnElsewhere += GridRect(app.cellX, app.cellY, 1, 1)
            }
            blocked[page] = layout.filterKeys { !WidgetGrid.isAppKey(it) }.values.toList() + drawnElsewhere
        }
        return Pages(stored, shown, blocked)
    }

    /** Pins [app] in the first free cell from [currentPage] on ([HomeAppGrid.placeNew]); null when every page is full. */
    suspend fun add(app: ComponentKey, currentPage: Int): HomeAppEntity? = placementLock.withLock {
        val grid = gridSize.current()
        val count = settings.pageCount.first()
        val pages = readPages(count, grid)
        val spot = HomeAppGrid.placeNew(pages.shown, currentPage, count, grid, pages::blocked) ?: return@withLock null
        val entity = HomeAppEntity(
            page = spot.page,
            packageName = app.packageName,
            className = app.className,
            cellX = spot.x,
            cellY = spot.y,
        )
        writeOrNull { entity.copy(id = dao.insert(entity)) }
    }

    /**
     * Moves pinned app [id] to area [cell] of [page], or resizes it when [cell] is a square of
     * another size (Q-22); false (nothing saved) if the app is gone, the page does not exist, the
     * area is not a square inside the grid and free of apps and widgets, or the page would not
     * then draw the app there ([WidgetGrid.resolveHome] on the rows as stored).
     */
    suspend fun move(id: Long, page: Int, cell: GridRect): Boolean = placementLock.withLock {
        val grid = gridSize.current()
        val count = settings.pageCount.first()
        if (page !in 0 until count) return@withLock false
        val pages = readPages(count, grid)
        val app = pages.stored.firstOrNull { it.id == id } ?: return@withLock false
        // Its own stored cell does not block it.
        val ownCell = GridRect(app.cellX, app.cellY, 1, 1)
        val blocked: (Int) -> Collection<GridRect> = { p -> if (p == app.page) pages.blocked(p) - ownCell else pages.blocked(p) }
        if (!HomeAppGrid.canPlace(app, page, cell, pages.shown, grid, blocked)) return@withLock false
        // The same resolution as the display, on the rows as they would be stored: the app must
        // then be drawn where it was asked, and the widgets where they are (an app drawn elsewhere
        // could take its stored cell back and push the moved one away).
        val moved = app.at(cell).copy(page = page)
        val widgets = SystemWidgetPlacement.drawable(widgetDao.getWidgetsForPage(SystemWidgetPlacement.pageIdFor(page)).first())
        val before = WidgetGrid.resolveHome(widgets, pages.stored.filter { it.page == page }, grid).placed
        val after = WidgetGrid.resolveHome(widgets, pages.stored.filter { it.page == page && it.id != id } + moved, grid).placed
        if (after[WidgetGrid.appKey(id)] != cell) return@withLock false
        if (after.filterKeys { !WidgetGrid.isAppKey(it) } != before.filterKeys { !WidgetGrid.isAppKey(it) }) return@withLock false
        writeOrNull { dao.update(moved) } != null
    }

    /** Moves pinned app [id] to the first free area of [page] (its size, else 1 × 1); false if there is none. */
    suspend fun moveToPage(id: Long, page: Int): Boolean = placementLock.withLock {
        val grid = gridSize.current()
        val count = settings.pageCount.first()
        if (page !in 0 until count) return@withLock false
        val pages = readPages(count, grid)
        val app = pages.stored.firstOrNull { it.id == id } ?: return@withLock false
        val others = pages.shown.filter { it.id != id }
        val cell = listOf(app.spanX, 1).distinct().firstNotNullOfOrNull { size ->
            HomeAppGrid.firstFreeCell(others, page, grid, pages::blocked, size)
        } ?: return@withLock false
        writeOrNull { dao.update(app.at(cell).copy(page = page)) } != null
    }

    suspend fun remove(id: Long) = placementLock.withLock { dao.deleteById(id) }

    /**
     * Removes the pinned apps that are no longer launchable and whose activity no longer exists
     * ([componentExists], a PackageManager query run on IO): a disabled activity keeps its
     * shortcut, which comes back when it is enabled again. An empty [launchable] list is
     * ignored: it means the query failed, not that every app was uninstalled.
     * Returns the number of apps removed.
     */
    suspend fun removeUninstalled(
        launchable: Set<ComponentKey>,
        componentExists: (ComponentKey) -> Boolean,
    ): Int = placementLock.withLock {
        if (launchable.isEmpty()) return@withLock 0
        val apps = dao.getAll()
        val gone = withContext(Dispatchers.IO) { HomeAppGrid.uninstalled(apps, launchable, componentExists) }
        if (gone.isNotEmpty()) dao.deleteByIds(gone.map { it.id })
        gone.size
    }

    /**
     * Sets the number of home pages ([HomeAppGrid.planPageCount]): the apps of removed pages are
     * moved first, around the widgets of the remaining pages, in one transaction, then the count
     * is saved. Refusals change nothing.
     * Room and DataStore cannot share a transaction: if the count cannot be saved after the
     * move, [PageCountPlan.SaveFailed] is returned. That state is safe (every app is on a page
     * that stays, the pages to remove are just left without apps) and a new call finishes the
     * reduction (nothing left to move).
     * Runs under [WidgetPlacementLock], so no widget can be added on a removed page between the
     * check and the save.
     */
    suspend fun setPageCount(count: Int): PageCountPlan = placementLock.withLock {
        val newCount = HomeAppGrid.clampPageCount(count)
        val oldCount = settings.pageCount.first()
        val widgetPages = (newCount until oldCount).filter { page ->
            widgetDao.getWidgetsForPage(SystemWidgetPlacement.pageIdFor(page)).first().isNotEmpty()
        }
        if (widgetPages.isNotEmpty()) return@withLock PageCountPlan.RefusedWidgets(widgetPages)
        val grid = gridSize.current()
        val pages = readPages(newCount, grid)
        // Kept pages as drawn; every app of a removed page moves, even one that was not drawn.
        val apps = pages.shown.filter { it.page < newCount } + pages.stored.filter { it.page >= newCount }
        val plan = HomeAppGrid.planPageCount(apps, newCount, emptySet(), grid, pages::blocked)
        if (plan is PageCountPlan.Apply) {
            if (plan.moved.isNotEmpty()) dao.updateAll(plan.moved)
            try {
                settings.setPageCount(plan.pageCount)
            } catch (e: IOException) {
                return@withLock PageCountPlan.SaveFailed(plan.moved)
            }
        }
        plan
    }

    /** Runs a write; null if the database refused it (e.g. the unique cell index): nothing is saved. */
    private suspend fun <T> writeOrNull(write: suspend () -> T): T? = try {
        write()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    private fun HomeAppEntity.at(area: GridRect) =
        copy(cellX = area.x, cellY = area.y, spanX = area.width, spanY = area.height)
}
