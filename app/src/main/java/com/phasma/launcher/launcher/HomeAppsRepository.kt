package com.phasma.launcher.launcher

import com.phasma.launcher.core.data.dao.HomeAppDao
import com.phasma.launcher.core.data.dao.WidgetDao
import com.phasma.launcher.core.data.entity.HomeAppEntity
import com.phasma.launcher.screenstates.DefaultStateRepository
import com.phasma.launcher.widgets.GridRect
import com.phasma.launcher.widgets.SystemWidgetPlacement
import com.phasma.launcher.widgets.WidgetPlacementLock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Apps pinned on the home pages and number of pages (T-69).
 *
 * Apps belong to a Default State (schema v5, T-50): every read and write here is about the
 * active one ([DefaultStateRepository.ensureActive]), so switching Default State changes the
 * apps of the home pages and keeps those of the others. The number of pages is shared (Q-20).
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
    private val defaultStates: DefaultStateRepository,
) {
    private val mutex = Mutex()

    /** Apps of the active Default State; follows a switch at once. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val pinnedApps: Flow<List<HomeAppEntity>> = defaultStates.observeActive()
        .map { it?.id }
        .distinctUntilChanged()
        .flatMapLatest { id -> if (id == null) flowOf(emptyList()) else dao.observeFor(id) }
    val pageCount: Flow<Int> = settings.pageCount

    private suspend fun activeId(): String = defaultStates.ensureActive().id

    /** Pins [app] in the first free cell from [currentPage] on ([HomeAppGrid.placeNew]); null when every page is full. */
    suspend fun add(app: ComponentKey, currentPage: Int): HomeAppEntity? = mutex.withLock {
        // The active Default State may be deleted between its read and the insert: the insert
        // checks it in its transaction, and the placement is redone for the new active one.
        repeat(MAX_ADD_ATTEMPTS) {
            val stateId = activeId()
            val apps = dao.getFor(stateId)
            val spot = HomeAppGrid.placeNew(apps, currentPage, settings.pageCount.first()) ?: return@withLock null
            val entity = HomeAppEntity(
                page = spot.page,
                packageName = app.packageName,
                className = app.className,
                cellX = spot.x,
                cellY = spot.y,
                defaultStateId = stateId,
            )
            dao.insertIfDefaultStateExists(entity)?.let { return@withLock entity.copy(id = it) }
        }
        null
    }

    /** Moves pinned app [id] to [cell] of [page]; false (nothing saved) if the app is gone, the page does not exist or the cell is taken. */
    suspend fun move(id: Long, page: Int, cell: GridRect): Boolean = mutex.withLock {
        val apps = dao.getFor(activeId())
        val app = apps.firstOrNull { it.id == id } ?: return@withLock false
        if (page !in 0 until settings.pageCount.first()) return@withLock false
        if (!HomeAppGrid.canPlace(app, page, cell, apps)) return@withLock false
        dao.update(app.copy(page = page, cellX = cell.x, cellY = cell.y))
        true
    }

    /** Moves pinned app [id] to the first free cell of [page]; false if there is none. */
    suspend fun moveToPage(id: Long, page: Int): Boolean = mutex.withLock {
        val apps = dao.getFor(activeId())
        val app = apps.firstOrNull { it.id == id } ?: return@withLock false
        if (page !in 0 until settings.pageCount.first()) return@withLock false
        val cell = HomeAppGrid.firstFreeCell(apps, page) ?: return@withLock false
        dao.update(app.copy(page = page, cellX = cell.x, cellY = cell.y))
        true
    }

    suspend fun remove(id: Long) = mutex.withLock { dao.deleteById(id) }

    /**
     * Removes the pinned apps (of every Default State) that are no longer launchable and whose activity no longer exists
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
     * The count is shared by every Default State: each one's apps are planned on its own grid,
     * and the first refusal wins (nothing moves anywhere).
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
        val plan = HomeAppGrid.planPageCountForAll(dao.getAll().groupBy { it.defaultStateId }.values, newCount, widgetPages)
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

    private companion object {
        /** Attempts of [add] when the active Default State keeps being deleted under it. */
        const val MAX_ADD_ATTEMPTS = 3
    }
}
