package com.phasma.launcher.launcher

import com.phasma.launcher.core.data.dao.HomeAppDao
import com.phasma.launcher.core.data.dao.WidgetDao
import com.phasma.launcher.core.data.entity.HomeAppEntity
import com.phasma.launcher.widgets.GridRect
import com.phasma.launcher.widgets.SystemWidgetPlacement
import com.phasma.launcher.widgets.WidgetPlacementLock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Apps pinned on the home pages and number of pages (T-69).
 *
 * Every change reads the current cells and writes under one [Mutex], so two adds or moves can
 * never check the same free cell before either writes (same idea as `WidgetPlacementLock`; apps
 * have their own grid, so they do not share the widgets' lock). Room runs off the main thread.
 */
@Singleton
class HomeAppsRepository @Inject constructor(
    private val dao: HomeAppDao,
    private val settings: HomePageSettings,
    private val widgetDao: WidgetDao,
    private val widgetPlacementLock: WidgetPlacementLock,
) {
    private val mutex = Mutex()

    val pinnedApps: Flow<List<HomeAppEntity>> = dao.observeAll()
    val pageCount: Flow<Int> = settings.pageCount

    /** Pins [app] in the first free cell from [currentPage] on ([HomeAppGrid.placeNew]); null when every page is full. */
    suspend fun add(app: ComponentKey, currentPage: Int): HomeAppEntity? = mutex.withLock {
        val apps = dao.getAll()
        val spot = HomeAppGrid.placeNew(apps, currentPage, settings.pageCount.first()) ?: return@withLock null
        val entity = HomeAppEntity(
            page = spot.page,
            packageName = app.packageName,
            className = app.className,
            cellX = spot.x,
            cellY = spot.y,
        )
        entity.copy(id = dao.insert(entity))
    }

    /** Moves pinned app [id] to [cell] of [page]; false (nothing saved) if the app is gone, the page does not exist or the cell is taken. */
    suspend fun move(id: Long, page: Int, cell: GridRect): Boolean = mutex.withLock {
        val apps = dao.getAll()
        val app = apps.firstOrNull { it.id == id } ?: return@withLock false
        if (page !in 0 until settings.pageCount.first()) return@withLock false
        if (!HomeAppGrid.canPlace(app, page, cell, apps)) return@withLock false
        dao.update(app.copy(page = page, cellX = cell.x, cellY = cell.y))
        true
    }

    /** Moves pinned app [id] to the first free cell of [page]; false if there is none. */
    suspend fun moveToPage(id: Long, page: Int): Boolean = mutex.withLock {
        val apps = dao.getAll()
        val app = apps.firstOrNull { it.id == id } ?: return@withLock false
        if (page !in 0 until settings.pageCount.first()) return@withLock false
        val cell = HomeAppGrid.firstFreeCell(apps, page) ?: return@withLock false
        dao.update(app.copy(page = page, cellX = cell.x, cellY = cell.y))
        true
    }

    suspend fun remove(id: Long) = mutex.withLock { dao.deleteById(id) }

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
    ): Int = mutex.withLock {
        if (launchable.isEmpty()) return@withLock 0
        val apps = dao.getAll()
        val gone = withContext(Dispatchers.IO) { HomeAppGrid.uninstalled(apps, launchable, componentExists) }
        if (gone.isNotEmpty()) dao.deleteByIds(gone.map { it.id })
        gone.size
    }

    /**
     * Sets the number of home pages ([HomeAppGrid.planPageCount]): the apps of removed pages are
     * moved first, in one transaction, then the count is saved. Refusals change nothing.
     * Room and DataStore cannot share a transaction: if the count cannot be saved after the
     * move, [PageCountPlan.SaveFailed] is returned. That state is safe (every app is on a page
     * that stays, the pages to remove are just left without apps) and a new call finishes the
     * reduction (nothing left to move).
     * Runs under [WidgetPlacementLock] too, so no widget can be added on a removed page between
     * the check and the save (lock order: widgets, then apps; nothing takes them the other way).
     */
    suspend fun setPageCount(count: Int): PageCountPlan = widgetPlacementLock.withLock { mutex.withLock {
        val newCount = HomeAppGrid.clampPageCount(count)
        val oldCount = settings.pageCount.first()
        val widgetPages = (newCount until oldCount).filter { page ->
            widgetDao.getWidgetsForPage(SystemWidgetPlacement.pageIdFor(page)).first().isNotEmpty()
        }.toSet()
        val plan = HomeAppGrid.planPageCount(dao.getAll(), newCount, widgetPages)
        if (plan is PageCountPlan.Apply) {
            if (plan.moved.isNotEmpty()) dao.updateAll(plan.moved)
            try {
                settings.setPageCount(plan.pageCount)
            } catch (e: IOException) {
                return@withLock PageCountPlan.SaveFailed(plan.moved)
            }
        }
        plan
    } }

    /** "Masquer le nom des apps" (R-26). */
    val hideAppLabels: Flow<Boolean> = settings.hideAppLabels

    suspend fun setHideAppLabels(hide: Boolean) = settings.setHideAppLabels(hide)

    /** Page "+" (R-26): one more empty home page at the end, up to [HomeAppGrid.MAX_PAGES]; false when already at the maximum. */
    suspend fun addPage(): Boolean {
        val count = settings.pageCount.first()
        if (count >= HomeAppGrid.MAX_PAGES) return false
        return setPageCount(count + 1) is PageCountPlan.Apply
    }

    /** What "Supprimer la page" must ask for [page] ([HomePages.deleteCheck]). Read only. */
    suspend fun pageDeleteCheck(page: Int): PageDeleteCheck = widgetPlacementLock.withLock { mutex.withLock {
        val count = settings.pageCount.first()
        HomePages.deleteCheck(dao.getAll(), page, count, widgetPages(page..page))
    } }

    /**
     * Deletes home page [page] ([HomePages.planDelete]): its apps are moved to the other pages
     * ([keepApps]) or removed from home, the pages after it move back by one with their apps and
     * widgets (one Room transaction, [HomeAppDao.deletePage]), then the count is saved. Same locks and same storage rule as [setPageCount]: a
     * refusal changes nothing, and so does a page that no longer matches [expected] (the state
     * the user confirmed, [PageDeletePlan.Stale]); if the count cannot be saved, an empty last page is left
     * ([PageDeletePlan.SaveFailed]).
     */
    suspend fun deletePage(page: Int, keepApps: Boolean, expected: PageSnapshot): PageDeletePlan = widgetPlacementLock.withLock { mutex.withLock {
        val count = settings.pageCount.first()
        val apps = dao.getAll()
        // The confirmation was given for this page as it was then: refused if anything moved since.
        if (HomePages.snapshot(apps, page, count) != expected) return@withLock PageDeletePlan.Stale
        val plan = HomePages.planDelete(apps, page, count, widgetPages(page..page), keepApps)
        if (plan is PageDeletePlan.Apply) {
            val widgetPages = plan.widgetPageMoves.keys.flatMap { old ->
                widgetDao.getWidgetsForPage(SystemWidgetPlacement.pageIdFor(old)).first()
            }.mapNotNull { widget ->
                HomePages.movedWidgetPageId(widget.pageId, plan.widgetPageMoves)?.let { widget.widgetId to it }
            }.toMap()
            // Apps and widgets together: all or nothing (one Room transaction).
            dao.deletePage(plan.removedIds, plan.rewritten, widgetPages)
            try {
                settings.setPageCount(plan.pageCount)
            } catch (e: IOException) {
                return@withLock PageDeletePlan.SaveFailed(plan.removedIds.size)
            }
        }
        plan
    } }

    private suspend fun widgetPages(pages: IntRange): Set<Int> = pages.filter { page ->
        widgetDao.getWidgetsForPage(SystemWidgetPlacement.pageIdFor(page)).first().isNotEmpty()
    }.toSet()
}
