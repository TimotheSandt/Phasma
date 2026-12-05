package com.phasma.launcher.launcher

import com.phasma.launcher.core.data.dao.HomeAppDao
import com.phasma.launcher.core.data.dao.WidgetDao
import com.phasma.launcher.core.data.entity.HomeAppEntity
import com.phasma.launcher.screenstates.DefaultStateRepository
import com.phasma.launcher.screenstates.StatePages
import com.phasma.launcher.widgets.GridPush
import com.phasma.launcher.widgets.GridRect
import com.phasma.launcher.widgets.GridSize
import com.phasma.launcher.widgets.HomeGridSize
import com.phasma.launcher.widgets.PageApps
import com.phasma.launcher.widgets.SystemWidgetPlacement
import com.phasma.launcher.widgets.WidgetGrid
import com.phasma.launcher.widgets.WidgetPlacementLock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Apps pinned on the home pages and number of pages (T-69).
 *
 * Apps belong to a Default State (schema v6, T-50): every read and write here is about the
 * active one ([DefaultStateRepository.ensureActive]), so switching Default State changes the
 * apps of the home pages and keeps those of the others. The number of pages and the widgets are
 * shared by every Default State (Q-20).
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
    private val defaultStates: DefaultStateRepository,
) : PageApps {

    /** Apps of the active Default State; follows a switch at once. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val pinnedApps: Flow<List<HomeAppEntity>> = defaultStates.observeActive()
        .map { it?.id }
        .distinctUntilChanged()
        .flatMapLatest { id -> if (id == null) flowOf(emptyList()) else dao.observeFor(id) }
    val pageCount: Flow<Int> = settings.pageCount

    private suspend fun activeId(): String = defaultStates.ensureActive().id

    /**
     * Apps of the active Default State on page [pageIndex], the ones the page draws. For the
     * widget placement paths, already under [WidgetPlacementLock]: must not take it.
     */
    override suspend fun appsOn(pageIndex: Int): List<HomeAppEntity> =
        dao.getFor(activeId()).filter { it.page == pageIndex }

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

        /** Every stored app, at its displayed area when it has one (those in overflow keep their stored area). */
        fun asDrawn(): List<HomeAppEntity> {
            val drawn = shown.associateBy { it.id }
            return stored.map { drawn[it.id] ?: it }
        }

        /** [blocked] by page index once page [deleted] is gone: the pages after it move back by one. */
        fun blockedAfterDeleting(deleted: Int): (Int) -> Collection<GridRect> =
            { page -> blocked(if (page < deleted) page else page + 1) }
    }

    /** The pages as drawn with the apps [stored] (the apps of one Default State). */
    private suspend fun readPages(pageCount: Int, grid: GridSize, stored: List<HomeAppEntity>): Pages {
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

    /**
     * [readPages] for every Default State that has apps (at least one, empty, entry), home pages
     * only: the pages of the Screen States (T-81) are never counted, moved nor renumbered with them.
     */
    private suspend fun readAllPages(pageCount: Int, grid: GridSize): List<Pages> =
        dao.getAll().filterNot { StatePages.isStatePage(it.page) }.groupBy { it.defaultStateId }.values
            .map { readPages(pageCount, grid, it) }
            .ifEmpty { listOf(readPages(pageCount, grid, emptyList())) }

    /** Pins [app] in the first free cell from [currentPage] on ([HomeAppGrid.placeNew]); null when every page is full. */
    suspend fun add(app: ComponentKey, currentPage: Int): HomeAppEntity? = placementLock.withLock {
        // The active Default State may be deleted between its read and the insert: the insert
        // checks it in its transaction, and the placement is redone for the new active one.
        repeat(MAX_ADD_ATTEMPTS) {
            val stateId = activeId()
            val grid = gridSize.current()
            val count = settings.pageCount.first()
            val pages = readPages(count, grid, dao.getFor(stateId))
            val spot = HomeAppGrid.placeNew(pages.shown, currentPage, count, grid, pages::blocked) ?: return@withLock null
            val entity = HomeAppEntity(
                page = spot.page,
                packageName = app.packageName,
                className = app.className,
                cellX = spot.x,
                cellY = spot.y,
                defaultStateId = stateId,
            )
            // null: refused by the database (e.g. the unique cell index), nothing is saved.
            val id = writeOrNull { dao.insertIfDefaultStateExists(entity) ?: STATE_GONE } ?: return@withLock null
            if (id != STATE_GONE) return@withLock entity.copy(id = id)
        }
        null
    }

    /**
     * Pins [app] dropped on cell [cell] of [page] (T-78): there when that cell is free, else in
     * the first free cell of that page; null when the page is full or does not exist.
     */
    suspend fun addAt(app: ComponentKey, page: Int, cell: GridRect): HomeAppEntity? = placementLock.withLock {
        repeat(MAX_ADD_ATTEMPTS) {
            val stateId = activeId()
            val grid = gridSize.current()
            val count = settings.pageCount.first()
            if (!pageExists(page, count)) return@withLock null
            val pages = readPages(count, grid, dao.getFor(stateId))
            val probe = HomeAppEntity(
                page = page,
                packageName = app.packageName,
                className = app.className,
                cellX = cell.x,
                cellY = cell.y,
                defaultStateId = stateId,
            )
            val wanted = GridRect(cell.x, cell.y, 1, 1)
            val spot = wanted.takeIf { HomeAppGrid.canPlace(probe, page, it, pages.shown, grid, pages::blocked) }
                ?: HomeAppGrid.firstFreeCell(pages.shown, page, grid, pages::blocked)
                ?: return@withLock null
            val entity = probe.copy(cellX = spot.x, cellY = spot.y)
            val id = writeOrNull { dao.insertIfDefaultStateExists(entity) ?: STATE_GONE } ?: return@withLock null
            if (id != STATE_GONE) return@withLock entity.copy(id = id)
        }
        null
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
        if (!pageExists(page, count)) return@withLock false
        val pages = readPages(count, grid, dao.getFor(activeId()))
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

    /**
     * Item [key] of page [page] (an app, [WidgetGrid.appKey], or a widget id) moved or resized to
     * [target] over other items, which make room ([GridPush.makeRoom], T-84): they go to the
     * nearest free area, keeping their size. Everything is checked on the page as drawn and
     * written in one transaction ([HomeAppDao.arrange]); the apps of the page that were drawn
     * elsewhere than stored are stored where they are drawn. False (nothing written) when
     * [key] is not on the page, when there is no room for the items covered, or when the page
     * would not be drawn as planned.
     */
    suspend fun arrange(page: Int, key: String, target: GridRect): Boolean = placementLock.withLock {
        val grid = gridSize.current()
        if (!pageExists(page, settings.pageCount.first())) return@withLock false
        val apps = dao.getFor(activeId()).filter { it.page == page }
        val widgets = SystemWidgetPlacement.drawable(widgetDao.getWidgetsForPage(SystemWidgetPlacement.pageIdFor(page)).first())
        val shown = WidgetGrid.resolveHome(widgets, apps, grid)
        if (key !in shown.placed || shown.overflow.isNotEmpty()) return@withLock false
        if (WidgetGrid.appIdOf(key) != null && target.width != target.height) return@withLock false
        val moves = GridPush.makeRoom(target, shown.placed - key, grid) ?: return@withLock false
        val planned = shown.placed + moves + (key to target)
        val rewritten = apps.mapNotNull { app ->
            val area = planned[WidgetGrid.appKey(app.id)] ?: return@mapNotNull null
            if (area == HomeAppGrid.rectOf(app)) null else app.at(area)
        }
        val widgetAreas = widgets.mapNotNull { widget ->
            val area = planned[widget.widgetId] ?: return@mapNotNull null
            if (area == WidgetGrid.rectOf(widget)) null else widget.widgetId to listOf(area.x, area.y, area.width, area.height)
        }.toMap()
        // The same resolution as the display, on the rows as they would be stored.
        val rewrittenById = rewritten.associateBy { it.id }
        val afterApps = apps.map { rewrittenById[it.id] ?: it }
        val afterWidgets = widgets.map { w -> widgetAreas[w.widgetId]?.let { a -> w.copy(x = a[0].toFloat(), y = a[1].toFloat(), width = a[2], height = a[3]) } ?: w }
        val after = WidgetGrid.resolveHome(afterWidgets, afterApps, grid)
        if (after.placed != planned || after.overflow.isNotEmpty()) return@withLock false
        writeOrNull { dao.arrange(rewritten, widgetAreas) } != null
    }

    /**
     * Deletes page [position] of a Screen State whose pages are [pages] (T-86): only an empty page
     * (no app of any Default State, no widget), never its only page; the pages after it move back
     * by one with their apps and widgets ([HomeAppDao.shiftPages], one transaction). The caller
     * then lowers the state's page count. False when refused or not written.
     */
    suspend fun deleteEmptyStatePage(pages: List<Int>, position: Int): Boolean = placementLock.withLock {
        if (pages.size <= 1 || position !in pages.indices || !pages.all(StatePages::isStatePage)) return@withLock false
        val page = pages[position]
        if (dao.getAll().any { it.page == page }) return@withLock false
        if (widgetDao.getWidgetsForPage(SystemWidgetPlacement.pageIdFor(page)).first().isNotEmpty()) return@withLock false
        val moves = (position + 1 until pages.size).map { listOf(pages[it], pages[it - 1]) }
        val widgetMoves = moves.map { (from, to) -> listOf(SystemWidgetPlacement.pageIdFor(from), SystemWidgetPlacement.pageIdFor(to)) }
        writeOrNull { dao.shiftPages(moves, widgetMoves) } != null
    }

    /** Moves pinned app [id] to the first free area of [page] (its size, else 1 × 1); false if there is none. */
    suspend fun moveToPage(id: Long, page: Int): Boolean = placementLock.withLock {
        val grid = gridSize.current()
        val count = settings.pageCount.first()
        if (!pageExists(page, count)) return@withLock false
        val pages = readPages(count, grid, dao.getFor(activeId()))
        val app = pages.stored.firstOrNull { it.id == id } ?: return@withLock false
        val others = pages.shown.filter { it.id != id }
        val cell = listOf(app.spanX, 1).distinct().firstNotNullOfOrNull { size ->
            HomeAppGrid.firstFreeCell(others, page, grid, pages::blocked, size)
        } ?: return@withLock false
        writeOrNull { dao.update(app.at(cell).copy(page = page)) } != null
    }

    suspend fun remove(id: Long) = placementLock.withLock { dao.deleteById(id) }

    // ── Folders (T-79) ──────────────────────────────────────────────────────

    /**
     * [app] dropped on pinned item [targetId] of the active Default State ([HomeFolders.dropOn]):
     * an app makes a folder with it, at its place and size; a folder takes it. [removeId] is the
     * pinned row it was dragged from (an app moved from a page into a folder), removed in the same
     * transaction. Returns the folder row, or null when nothing changed (item gone, app already in
     * the folder, an app on itself, a folder on a folder, refused write).
     */
    suspend fun dropOnItem(targetId: Long, app: ComponentKey, removeId: Long? = null): HomeAppEntity? = placementLock.withLock {
        if (removeId == targetId) return@withLock null
        val target = dao.getFor(activeId()).firstOrNull { it.id == targetId } ?: return@withLock null
        val drop = HomeFolders.dropOn(target, app) as? HomeFolders.Drop.Folder ?: return@withLock null
        val folder = HomeFolders.write(target, drop.folder)
        // Delete then insert with its own id, in one transaction (HomeAppDao.rewrite).
        writeOrNull { dao.rewrite(listOfNotNull(removeId), listOf(folder)) } ?: return@withLock null
        folder
    }

    /** Renames folder [folderId] ([HomeFolders.cleanName]); false when it is gone. */
    suspend fun renameFolder(folderId: Long, name: String): Boolean = placementLock.withLock {
        val row = dao.getFor(activeId()).firstOrNull { it.id == folderId } ?: return@withLock false
        val folder = HomeFolders.of(row) ?: return@withLock false
        writeOrNull { dao.update(HomeFolders.write(row, folder.copy(name = name))) } != null
    }

    /**
     * Takes [app] out of folder [folderId]: a folder left with one app gives way to that app, at
     * its place; an empty one is removed ([HomeFolders.afterChange]). False when nothing changed.
     */
    suspend fun removeFromFolder(folderId: Long, app: ComponentKey): Boolean = placementLock.withLock {
        val row = dao.getFor(activeId()).firstOrNull { it.id == folderId } ?: return@withLock false
        val folder = HomeFolders.of(row) ?: return@withLock false
        if (app !in folder.apps) return@withLock false
        writeFolder(row, HomeFolders.remove(folder, app))
    }

    /** Saves folder row [row] now holding [folder], under the lock. */
    private suspend fun writeFolder(row: HomeAppEntity, folder: HomeFolders.Folder): Boolean {
        val next = HomeFolders.applyChange(row, HomeFolders.afterChange(folder))
        return writeOrNull { if (next == null) dao.deleteById(row.id) else dao.update(next) } != null
    }

    /**
     * Removes the pinned apps (of every Default State) that are no longer launchable and whose activity no longer exists
     * ([componentExists], a PackageManager query run on IO): a disabled activity keeps its
     * shortcut, which comes back when it is enabled again. An empty [launchable] list is
     * ignored: it means the query failed, not that every app was uninstalled. The apps of the
     * folders are pruned the same way (T-79).
     * Returns the number of pinned apps removed (not counting the apps taken out of folders).
     */
    suspend fun removeUninstalled(
        launchable: Set<ComponentKey>,
        componentExists: (ComponentKey) -> Boolean,
    ): Int = placementLock.withLock {
        if (launchable.isEmpty()) return@withLock 0
        val apps = dao.getAll()
        val gone = withContext(Dispatchers.IO) { HomeAppGrid.uninstalled(apps, launchable, componentExists) }
        if (gone.isNotEmpty()) dao.deleteByIds(gone.map { it.id })
        // Folders (T-79) lose their uninstalled apps; one left becomes that app, none removes it.
        val prunedFolders = withContext(Dispatchers.IO) {
            apps.mapNotNull { row ->
                val folder = HomeFolders.of(row) ?: return@mapNotNull null
                val pruned = HomeFolders.prune(folder, launchable, componentExists)
                if (pruned.apps.size == folder.apps.size) null else row to pruned
            }
        }
        prunedFolders.forEach { (row, folder) -> writeFolder(row, folder) }
        gone.size
    }

    /**
     * Sets the number of home pages ([HomeAppGrid.planPageCount]): the apps of removed pages are
     * moved first, around the widgets of the remaining pages, in one transaction, then the count
     * is saved. Refusals change nothing. The count is shared by every Default State: each one's
     * apps are planned on its own grid (around the shared widgets), and the first refusal wins
     * (nothing moves anywhere).
     * Room and DataStore cannot share a transaction: if the count cannot be saved after the
     * move, [PageCountPlan.SaveFailed] is returned. That state is safe (every app is on a page
     * that stays, the pages to remove are just left without apps) and a new call finishes the
     * reduction (nothing left to move).
     * Runs under [WidgetPlacementLock], so no widget can be added on a removed page between the
     * check and the save.
     */
    suspend fun setPageCount(count: Int): PageCountPlan = placementLock.withLock { setPageCountLocked(count) }

    /** [setPageCount], for a caller already under [WidgetPlacementLock]. */
    private suspend fun setPageCountLocked(count: Int): PageCountPlan {
        val newCount = HomeAppGrid.clampPageCount(count)
        val oldCount = settings.pageCount.first()
        val widgetPages = (newCount until oldCount).filter { page ->
            widgetDao.getWidgetsForPage(SystemWidgetPlacement.pageIdFor(page)).first().isNotEmpty()
        }
        if (widgetPages.isNotEmpty()) return PageCountPlan.RefusedWidgets(widgetPages)
        val grid = gridSize.current()
        val moves = mutableListOf<HomeAppEntity>()
        for (pages in readAllPages(newCount, grid)) {
            // Kept pages as drawn; every app of a removed page moves, even one that was not drawn.
            val apps = pages.shown.filter { it.page < newCount } + pages.stored.filter { it.page >= newCount }
            when (val one = HomeAppGrid.planPageCount(apps, newCount, emptySet(), grid, pages::blocked)) {
                is PageCountPlan.Apply -> moves += one.moved
                else -> return one
            }
        }
        if (moves.isNotEmpty()) dao.updateAll(moves)
        try {
            settings.setPageCount(newCount)
        } catch (e: IOException) {
            return PageCountPlan.SaveFailed(moves)
        }
        return PageCountPlan.Apply(newCount, moves)
    }

    /** Runs a write; null if the database refused it (e.g. the unique cell index): nothing is saved. */
    private suspend fun <T> writeOrNull(write: suspend () -> T): T? = try {
        write()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    /** A home page, or the page of a Screen State (T-81). */
    private suspend fun pageExists(page: Int, count: Int) = page in 0 until count || settings.isGivenStatePage(page)

    private fun HomeAppEntity.at(area: GridRect) =
        copy(cellX = area.x, cellY = area.y, spanX = area.width, spanY = area.height)

    /** "Masquer le nom des apps" (R-26). */
    val hideAppLabels: Flow<Boolean> = settings.hideAppLabels

    suspend fun setHideAppLabels(hide: Boolean) = settings.setHideAppLabels(hide)

    /** Layout of the app drawer (T-113). */
    val drawerLayout: Flow<DrawerLayout> = settings.drawerLayout

    /** Layout of the home pages and of an open folder (T-113). */
    val homeLayout: Flow<HomeLayout> = settings.homeLayout
    val folderLayout: Flow<FolderLayout> = settings.folderLayout

    /**
     * Page "+" (R-26): one more empty home page at the end, up to [HomeAppGrid.MAX_PAGES]
     * ([AddPageResult.LimitReached] when already at the maximum). The count is read and raised under [WidgetPlacementLock]: two
     * calls at once add two pages.
     */
    suspend fun addPage(): AddPageResult = placementLock.withLock {
        try {
            val count = settings.pageCount.first()
            if (count >= HomeAppGrid.MAX_PAGES) return@withLock AddPageResult.LimitReached
            // A new last page moves no app and holds no widget: anything but Apply is a storage failure.
            if (setPageCountLocked(count + 1) is PageCountPlan.Apply) AddPageResult.Added(count) else AddPageResult.SaveFailed
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // DataStore read (IOException) or Room write refused: nothing was changed.
            AddPageResult.SaveFailed
        }
    }

    /**
     * What "Supprimer la page" must ask for [page] ([HomePages.deleteCheck]). Read only. Pages
     * are shared by every Default State: the apps counted (and moved or removed) are those of
     * every Default State on that page, and "move" is offered only if all of them fit.
     */
    suspend fun pageDeleteCheck(page: Int): PageDeleteCheck = placementLock.withLock {
        val count = settings.pageCount.first()
        val grid = gridSize.current()
        val groups = readAllPages(count, grid)
        val widgets = widgetPages(page..page)
        var apps = 0
        var canMove = true
        for (pages in groups) {
            when (val check = HomePages.deleteCheck(pages.asDrawn(), page, count, widgets, grid, pages.blockedAfterDeleting(page))) {
                is PageDeleteCheck.HasApps -> {
                    apps += check.apps
                    canMove = canMove && check.canMove
                }
                is PageDeleteCheck.Empty -> Unit
                PageDeleteCheck.RefusedLastPage, PageDeleteCheck.RefusedWidgets -> return@withLock check
            }
        }
        val snapshot = HomePages.snapshot(groups.flatMap { it.stored }, page, count)
        if (apps == 0) PageDeleteCheck.Empty(snapshot) else PageDeleteCheck.HasApps(apps, canMove, snapshot)
    }

    /**
     * Deletes home page [page] ([HomePages.planDelete]): its apps are moved to the other pages
     * ([keepApps], around their widgets, keeping their size if possible) or removed from home,
     * the pages after it move back by one with their apps (same stored cells and sizes) and widgets (one
     * Room transaction, [HomeAppDao.deletePage]), then the count is saved. Same lock and same
     * storage rule as [setPageCount]: a refusal changes nothing, and so does a page that no
     * longer matches [expected] (the state the user confirmed, [PageDeletePlan.Stale]); if the
     * count cannot be saved, an empty last page is left ([PageDeletePlan.SaveFailed]).
     */
    suspend fun deletePage(page: Int, keepApps: Boolean, expected: PageSnapshot): PageDeletePlan = placementLock.withLock {
        val count = settings.pageCount.first()
        val grid = gridSize.current()
        val groups = readAllPages(count, grid)
        // The confirmation was given for this page as it was then: refused if anything moved since.
        if (HomePages.snapshot(groups.flatMap { it.stored }, page, count) != expected) return@withLock PageDeletePlan.Stale
        val widgets = widgetPages(page..page)
        // Every Default State's apps: pages are shared, the first refusal changes nothing.
        val plans = groups.map { pages ->
            HomePages.planDelete(pages.asDrawn(), page, count, widgets, keepApps, grid, pages.blockedAfterDeleting(page))
        }
        plans.firstOrNull { it !is PageDeletePlan.Apply }?.let { return@withLock it }
        val applied = plans.filterIsInstance<PageDeletePlan.Apply>()
        val plan = PageDeletePlan.Apply(
            pageCount = applied.first().pageCount,
            removedIds = applied.flatMap { it.removedIds },
            rewritten = applied.flatMap { it.rewritten },
            widgetPageMoves = applied.first().widgetPageMoves,
        )
        val widgetPages = plan.widgetPageMoves.keys.flatMap { old ->
            widgetDao.getWidgetsForPage(SystemWidgetPlacement.pageIdFor(old)).first()
        }.mapNotNull { widget ->
            HomePages.movedWidgetPageId(widget.pageId, plan.widgetPageMoves)?.let { widget.widgetId to it }
        }.toMap()
        // The plan works on the pages as drawn. An app it does not relocate only changes page:
        // its stored cell and size are kept (an app drawn elsewhere keeps its stored place).
        val stored = groups.flatMap { it.stored }.associateBy { it.id }
        val rewritten = plan.rewritten.map { app ->
            val before = stored[app.id] ?: return@map app
            val renumbered = HomePages.renumber(before.page, page, count)
            if (renumbered >= plan.pageCount) app else before.copy(page = renumbered)
        }
        // Apps and widgets together: all or nothing (one Room transaction).
        dao.deletePage(plan.removedIds, rewritten, widgetPages)
        try {
            settings.setPageCount(plan.pageCount)
        } catch (e: IOException) {
            return@withLock PageDeletePlan.SaveFailed(plan.removedIds.size)
        }
        plan
    }

    private suspend fun widgetPages(pages: IntRange): Set<Int> = pages.filter { page ->
        widgetDao.getWidgetsForPage(SystemWidgetPlacement.pageIdFor(page)).first().isNotEmpty()
    }.toSet()

    private companion object {
        /** Attempts of [add] when the active Default State keeps being deleted under it. */
        const val MAX_ADD_ATTEMPTS = 3

        /** Returned by the insert when the Default State is gone (the placement is redone). */
        const val STATE_GONE = -1L
    }
}

/** Outcome of [HomeAppsRepository.addPage]. */
sealed interface AddPageResult {
    /** Page [index] (0-based, the new last one) was added, read under the placement lock. */
    data class Added(val index: Int) : AddPageResult

    /** Already [HomeAppGrid.MAX_PAGES] pages: nothing changed. */
    data object LimitReached : AddPageResult

    /** The count could not be read or saved (storage error): nothing changed, a retry may work. */
    data object SaveFailed : AddPageResult
}
