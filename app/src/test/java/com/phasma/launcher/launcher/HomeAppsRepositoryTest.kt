package com.phasma.launcher.launcher

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import com.phasma.launcher.core.data.dao.WidgetDao
import com.phasma.launcher.core.data.entity.HomeAppEntity
import com.phasma.launcher.core.data.entity.WidgetEntity
import com.phasma.launcher.core.data.entity.WidgetType
import com.phasma.launcher.screenstates.DefaultStateRepository
import com.phasma.launcher.screenstates.FakeDefaultStateDao
import com.phasma.launcher.widgets.GridRect
import com.phasma.launcher.widgets.GridSize
import com.phasma.launcher.widgets.HomeGridSize
import com.phasma.launcher.widgets.SystemWidgetRepository
import com.phasma.launcher.widgets.WidgetGrid
import com.phasma.launcher.widgets.WidgetPlacementLock
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException

class HomeAppsRepositoryTest {

    private val stateDao = com.phasma.launcher.screenstates.FakeScreenStateDao()

    @get:Rule
    val tmp = TemporaryFolder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val settings by lazy {
        HomePageSettings(PreferenceDataStoreFactory.create(scope = scope) { tmp.newFile("prefs.preferences_pb") }, stateDao)
    }
    private val widgets = FakeWidgetDao()
    private val dao = FakeHomeAppDao(widgets.rows)
    private val placementLock = WidgetPlacementLock()
    private val defaultStates = DefaultStateRepository(FakeDefaultStateDao(dao))
    private val grid = GridSize(4, 5)
    private val gridSize = HomeGridSize { grid }
    private val repository by lazy { HomeAppsRepository(dao, settings, widgets, placementLock, gridSize, defaultStates) }

    @After
    fun tearDown() = scope.cancel()

    private suspend fun activeId() = defaultStates.ensureActive().id

    private val maps = ComponentKey("maps", "maps.Main")
    private val mail = ComponentKey("mail", "mail.Main")

    @Test
    fun `three pages by default, count is saved and clamped`() = runBlocking {
        assertEquals(3, repository.pageCount.first())
        repository.setPageCount(12)
        assertEquals(9, repository.pageCount.first())
    }

    @Test
    fun `add pins in the first free cell of the current page`() = runBlocking {
        val first = repository.add(maps, currentPage = 1)!!
        val second = repository.add(mail, currentPage = 1)!!
        assertEquals(listOf(1, 0, 0), listOf(first.page, first.cellX, first.cellY))
        assertEquals(listOf(1, 1, 0), listOf(second.page, second.cellX, second.cellY))
        assertEquals(2, dao.rows.size)
        assertTrue(first.id != second.id)
    }

    @Test
    fun `add returns null when every page is full`() = runBlocking {
        repository.setPageCount(1)
        repeat(grid.columns * grid.rows) { assertTrue(repository.add(ComponentKey("p$it", "c"), 0) != null) }
        assertNull(repository.add(maps, 0))
    }

    @Test
    fun `concurrent adds never take the same cell`() = runBlocking {
        (0 until 10).map { i -> async(Dispatchers.Default) { repository.add(ComponentKey("p$i", "c"), 0) } }.awaitAll()
        assertEquals(10, dao.rows.map { Triple(it.page, it.cellX, it.cellY) }.toSet().size)
    }

    @Test
    fun `an app dropped on a free cell is pinned there, on a taken cell in the first free one`() = runBlocking {
        val dropped = repository.addAt(maps, 1, GridRect(2, 3, 1, 1))!!
        assertEquals(listOf(1, 2, 3), listOf(dropped.page, dropped.cellX, dropped.cellY))
        assertEquals(activeId(), dropped.defaultStateId)
        val onTaken = repository.addAt(mail, 1, GridRect(2, 3, 1, 1))!!
        assertEquals(listOf(1, 0, 0), listOf(onTaken.page, onTaken.cellX, onTaken.cellY))
        assertEquals(2, dao.rows.size)
    }

    @Test
    fun `an app dropped on a full or missing page is refused, nothing is saved`() = runBlocking {
        repository.setPageCount(1)
        repeat(grid.columns * grid.rows) { assertTrue(repository.add(ComponentKey("p$it", "c"), 0) != null) }
        assertNull(repository.addAt(maps, 0, GridRect(0, 0, 1, 1)))
        assertNull(repository.addAt(maps, 5, GridRect(0, 0, 1, 1)))
        assertEquals(grid.columns * grid.rows, dao.rows.size)
    }

    @Test
    fun `move refuses a taken cell or a missing page and saves a free one`() = runBlocking {
        val a = repository.add(maps, 0)!!
        repository.add(mail, 0)!!
        assertFalse(repository.move(a.id, 0, GridRect(1, 0, 1, 1)))
        assertFalse(repository.move(a.id, 3, GridRect(0, 0, 1, 1)))
        assertFalse(repository.move(a.id, 0, GridRect(4, 0, 1, 1)))
        assertTrue(repository.move(a.id, 2, GridRect(3, 4, 1, 1)))
        assertEquals(listOf(2, 3, 4), dao.rows.first { it.id == a.id }.let { listOf(it.page, it.cellX, it.cellY) })
        assertTrue(repository.moveToPage(a.id, 0))
        assertEquals(listOf(0, 0, 0), dao.rows.first { it.id == a.id }.let { listOf(it.page, it.cellX, it.cellY) })
    }

    @Test
    fun `reducing pages moves the apps, then saves the count`() = runBlocking {
        val a = repository.add(maps, 2)!!
        val plan = repository.setPageCount(2)
        assertTrue(plan is PageCountPlan.Apply)
        assertEquals(2, repository.pageCount.first())
        assertEquals(1, dao.rows.single { it.id == a.id }.page)
    }

    @Test
    fun `a page count that cannot be saved is reported, the apps stay visible, a retry finishes`() = runBlocking {
        val real = PreferenceDataStoreFactory.create(scope = scope) { tmp.newFile("failing.preferences_pb") }
        var failWrites = true
        val failing = object : DataStore<Preferences> by real {
            override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
                if (failWrites) throw IOException("disk full")
                return real.updateData(transform)
            }
        }
        val repo = HomeAppsRepository(dao, HomePageSettings(failing, stateDao), widgets, placementLock, gridSize, defaultStates)
        val a = repo.add(maps, 2)!!

        val result = runCatching { repo.setPageCount(2) }

        assertTrue("must not crash the ViewModel: $result", result.isSuccess)
        val failed = result.getOrThrow() as PageCountPlan.SaveFailed
        assertEquals(listOf(a.id), failed.moved.map { it.id })
        assertEquals(3, repo.pageCount.first()) // not saved
        assertTrue(dao.rows.single { it.id == a.id }.page < 2) // moved, visible either way
        failWrites = false
        assertEquals(PageCountPlan.Apply(2, emptyList()), repo.setPageCount(2))
        assertEquals(2, repo.pageCount.first())
    }

    @Test
    fun `reducing pages with widgets on a removed page changes nothing`() = runBlocking {
        val a = repository.add(maps, 2)!!
        widgets.rows += WidgetEntity("w", pageId = "home:2")
        assertEquals(PageCountPlan.RefusedWidgets(listOf(2)), repository.setPageCount(1))
        assertEquals(3, repository.pageCount.first())
        assertEquals(2, dao.rows.single { it.id == a.id }.page)
    }

    @Test
    fun `a widget added on a removed page during the reduction is never left hidden`() = runBlocking {
        val checking = CompletableDeferred<Unit>()
        widgets.onRead = { checking.complete(Unit); delay(100) } // reduction is reading the widgets
        // The real producer (SystemWidgetRepository.add), with its own final checks.
        val producer = SystemWidgetRepository(widgets, placementLock, settings, repository)
        val add = async(Dispatchers.Default) {
            checking.await()
            widgets.onRead = {}
            runCatching { producer.add(appWidgetId = 7, pageIndex = 1, minWidthDp = 40f, minHeightDp = 40f, grid = GridSize(4, 4)) }
        }
        repository.setPageCount(1)
        val added = add.await()
        // Either the widget was refused with nothing inserted, or it is on a page that is shown.
        val count = repository.pageCount.first()
        val stored = widgets.rows.filter { it.widgetId == "system:7" }
        if (added.isFailure) {
            assertTrue(stored.isEmpty())
        } else {
            assertTrue("widget on ${stored.single().pageId} with $count page(s)", stored.single().pageId in (0 until count).map { "home:$it" })
        }
    }

    @Test
    fun `uninstalled apps are removed, an empty app list is ignored`() = runBlocking {
        repository.add(maps, 0)
        repository.add(mail, 0)
        assertEquals(0, repository.removeUninstalled(emptySet()) { false })
        assertEquals(2, dao.rows.size)
        assertEquals(1, repository.removeUninstalled(setOf(maps)) { false })
        assertEquals(listOf("maps"), dao.rows.map { it.packageName })
    }

    @Test
    fun `a temporarily disabled activity keeps its shortcut`() = runBlocking {
        repository.add(maps, 0)
        repository.add(mail, 0)
        // mail is disabled: no longer launchable, but PackageManager still knows it.
        assertEquals(0, repository.removeUninstalled(setOf(maps)) { it == mail })
        assertEquals(setOf("maps", "mail"), dao.rows.map { it.packageName }.toSet())
    }

    @Test
    fun `an app dropped on another makes a folder in its cell, the dragged row goes`() = runBlocking {
        val target = repository.add(maps, 0)!!
        val dragged = repository.add(mail, 0)!!
        val folder = repository.dropOnItem(target.id, mail, removeId = dragged.id)!!
        assertEquals(1, dao.rows.size)
        assertEquals(listOf(target.id, 0, target.cellX, target.cellY), listOf(folder.id, folder.page, folder.cellX, folder.cellY))
        assertEquals(listOf(maps, mail), HomeFolders.of(dao.rows.single())!!.apps)
        // Already in it, onto itself, or the target gone: nothing changes.
        assertNull(repository.dropOnItem(target.id, mail))
        assertNull(repository.dropOnItem(target.id, maps, removeId = target.id))
        assertNull(repository.dropOnItem(999, maps))
    }

    @Test
    fun `taking apps out of a folder turns it back into an app, then nothing is left`() = runBlocking {
        val target = repository.add(maps, 0)!!
        repository.dropOnItem(target.id, mail)
        assertTrue(repository.renameFolder(target.id, "  Trajets "))
        assertEquals("Trajets", HomeFolders.of(dao.rows.single())!!.name)
        assertTrue(repository.removeFromFolder(target.id, maps))
        assertEquals(mail, HomeAppGrid.keyOf(dao.rows.single()))
        assertFalse(repository.removeFromFolder(target.id, mail)) // no longer a folder
        assertFalse(repository.renameFolder(target.id, "x"))
    }

    @Test
    fun `uninstalled apps leave folders, a folder is never removed as an app`() = runBlocking {
        val chat = ComponentKey("chat", "chat.Main")
        val target = repository.add(maps, 0)!!
        repository.dropOnItem(target.id, mail)
        repository.dropOnItem(target.id, chat)
        assertEquals(0, repository.removeUninstalled(setOf(maps, chat)) { false })
        assertEquals(listOf(maps, chat), HomeFolders.of(dao.rows.single())!!.apps)
        repository.removeUninstalled(setOf(chat)) { false }
        assertEquals(chat, HomeAppGrid.keyOf(dao.rows.single()))
    }

    @Test
    fun `an app on a Screen State page stays there when home pages are reduced or deleted`() = runBlocking {
        val statePage = com.phasma.launcher.screenstates.StatePages.FIRST_PAGE
        // Only a page given to an existing state takes apps.
        assertNull(repository.addAt(maps, statePage, GridRect(1, 1, 1, 1)))
        stateDao.insertScreenState(
            com.phasma.launcher.screenstates.ScreenState(
                "s", "S",
                pagesJson = com.phasma.launcher.screenstates.StatePages.encode(com.phasma.launcher.screenstates.StatePageLayout(page = statePage)),
            ).toEntity(),
        )
        assertNull(repository.addAt(maps, statePage + 1, GridRect(1, 1, 1, 1)))
        val onState = repository.addAt(maps, statePage, GridRect(1, 1, 1, 1))!!
        assertEquals(listOf(statePage, 1, 1), listOf(onState.page, onState.cellX, onState.cellY))
        assertTrue(repository.move(onState.id, statePage, GridRect(2, 2, 1, 1)))
        assertTrue(repository.setPageCount(2) is PageCountPlan.Apply)
        val check = repository.pageDeleteCheck(1)
        assertTrue(check is PageDeleteCheck.Empty)
        assertTrue(repository.deletePage(1, keepApps = true, (check as PageDeleteCheck.Empty).snapshot) is PageDeletePlan.Apply)
        val state = dao.rows.single()
        assertEquals(listOf(statePage, 2, 2), listOf(state.page, state.cellX, state.cellY))
        assertEquals(1, repository.pageCount.first())
    }

    @Test
    fun `apps go around the widgets of their page and never onto them`() = runBlocking {
        widgets.rows += WidgetEntity("w", type = WidgetType.SYSTEM, pageId = "home:0", x = 0f, y = 0f, width = 4, height = 2)
        val first = repository.add(maps, 0)!!
        assertEquals(listOf(0, 0, 2), listOf(first.page, first.cellX, first.cellY))
        assertFalse(repository.move(first.id, 0, GridRect(1, 1, 1, 1)))
        assertTrue(repository.move(first.id, 1, GridRect(1, 1, 1, 1))) // no widget on page 1
        // A widget never drawn (SDK) does not block.
        widgets.rows += WidgetEntity("sdk", type = WidgetType.SDK, pageId = "home:1", x = 0f, y = 0f, width = 4, height = 5)
        assertTrue(repository.move(first.id, 1, GridRect(0, 0, 1, 1)))
    }

    @Test
    fun `resizing an app stores a free square, refuses one over another item`() = runBlocking {
        val a = repository.add(maps, 0)!!
        val b = repository.add(mail, 0)!!
        // b is at (1, 0): a 2 × 2 square from (0, 0) would cover it.
        assertFalse(repository.move(a.id, 0, GridRect(0, 0, 2, 2)))
        assertTrue(repository.move(b.id, 0, GridRect(2, 0, 2, 2)))
        assertEquals(listOf(2, 0, 2, 2), dao.rows.single { it.id == b.id }.let { listOf(it.cellX, it.cellY, it.spanX, it.spanY) })
        assertFalse(repository.move(a.id, 0, GridRect(0, 0, 2, 1))) // not a square
        assertTrue(repository.move(a.id, 0, GridRect(0, 0, 2, 2)))
        // The next app goes to the first cell neither square takes.
        val c = repository.add(ComponentKey("c", "c.Main"), 0)!!
        assertEquals(listOf(0, 2), listOf(c.cellX, c.cellY))
    }

    @Test
    fun `an app drawn elsewhere keeps its stored cell from new apps`() = runBlocking {
        // Stored under a widget (e.g. after an older layout): drawn in the first free cell instead.
        widgets.rows += WidgetEntity("w", type = WidgetType.JSON, pageId = "home:0", x = 0f, y = 0f, width = 1, height = 1)
        dao.insert(HomeAppEntity(defaultStateId = activeId(), page = 0, packageName = "old", className = "old.Main", cellX = 0, cellY = 0))
        val added = repository.add(maps, 0)!!
        // (1, 0) is where the old app is drawn; (0, 0) is its stored cell: neither is taken.
        assertEquals(listOf(2, 0), listOf(added.cellX, added.cellY))
    }

    @Test
    fun `a move is refused when, once stored, the page would be drawn differently`() = runBlocking {
        // CodeRabbit #47: grid 4 × 6, B stored (0,0,3,3); A stored (1,0,2,2) over B, drawn at (0,3,2,2).
        val tall = HomeAppsRepository(dao, settings, widgets, placementLock, HomeGridSize { GridSize(4, 6) }, defaultStates)
        widgets.rows += WidgetEntity("w", type = WidgetType.SYSTEM, pageId = "home:0", x = 3f, y = 5f, width = 1, height = 1)
        val bId = dao.insert(HomeAppEntity(defaultStateId = activeId(), page = 0, packageName = "b", className = "b.Main", cellX = 0, cellY = 0, spanX = 3, spanY = 3))
        dao.insert(HomeAppEntity(defaultStateId = activeId(), page = 0, packageName = "a", className = "a.Main", cellX = 1, cellY = 0, spanX = 2, spanY = 2))
        // Free as drawn, but once B leaves (0,0) A becomes valid at (1,0) and B would be drawn elsewhere.
        assertFalse(tall.move(bId, 0, GridRect(0, 1, 2, 2)))
        assertEquals(listOf(0, 0, 3), dao.rows.single { it.id == bId }.let { listOf(it.cellX, it.cellY, it.spanX) })
        // A move after which B is drawn where asked is still accepted (A then goes back to its own cell).
        assertTrue(tall.move(bId, 0, GridRect(0, 0, 1, 1)))
    }

    @Test
    fun `deleting a page keeps the size of the apps, around the widgets of the remaining pages`() = runBlocking {
        // Page 0: a widget on the top two rows. Page 1 (deleted): a 2 × 2 app. Page 2: a 2 × 2 app.
        widgets.rows += WidgetEntity("w0", type = WidgetType.SYSTEM, pageId = "home:0", x = 0f, y = 0f, width = 4, height = 2)
        widgets.rows += WidgetEntity("w2", type = WidgetType.SYSTEM, pageId = "home:2", x = 0f, y = 3f, width = 4, height = 2)
        val big = dao.insert(HomeAppEntity(defaultStateId = activeId(), page = 1, packageName = "b", className = "b.Main", cellX = 0, cellY = 0, spanX = 2, spanY = 2))
        val later = dao.insert(HomeAppEntity(defaultStateId = activeId(), page = 2, packageName = "l", className = "l.Main", cellX = 2, cellY = 0, spanX = 2, spanY = 2))
        val check = repository.pageDeleteCheck(1) as PageDeleteCheck.HasApps
        assertTrue(check.canMove)

        assertTrue(repository.deletePage(1, keepApps = true, check.snapshot) is PageDeletePlan.Apply)

        // Page 2 became page 1 with its app (same cell and size) and its widget.
        assertEquals(listOf(1, 2, 0, 2, 2), dao.rows.single { it.id == later }.let { listOf(it.page, it.cellX, it.cellY, it.spanX, it.spanY) })
        assertEquals("home:1", widgets.rows.single { it.widgetId == "w2" }.pageId)
        // The 2 × 2 app went to the last remaining page, around its app and its widget, still 2 × 2.
        val moved = dao.rows.single { it.id == big }
        assertEquals(listOf(1, 0, 0, 2, 2), listOf(moved.page, moved.cellX, moved.cellY, moved.spanX, moved.spanY))
        val widgetArea = GridRect(0, 3, 4, 2)
        assertFalse(HomeAppGrid.rectOf(moved).overlaps(widgetArea))
    }

    // ── Page "+" and "Supprimer la page" (R-26) ────────────────────────────

    @Test
    fun `adding a page stops at the maximum`() = runBlocking {
        assertEquals(AddPageResult.Added(3), repository.addPage())
        assertEquals(4, repository.pageCount.first())
        assertEquals(AddPageResult.Added(4), repository.addPage())
        repository.setPageCount(HomeAppGrid.MAX_PAGES)
        assertEquals(AddPageResult.LimitReached, repository.addPage())
        assertEquals(HomeAppGrid.MAX_PAGES, repository.pageCount.first())
    }

    @Test
    fun `a page that cannot be saved is a storage failure, not the page limit`() = runBlocking {
        val real = PreferenceDataStoreFactory.create(scope = scope) { tmp.newFile("failing.preferences_pb") }
        val failing = object : DataStore<Preferences> by real {
            override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
                throw IOException("disk full")
        }
        val repo = HomeAppsRepository(dao, HomePageSettings(failing, stateDao), widgets, placementLock, gridSize, defaultStates)
        assertEquals(AddPageResult.SaveFailed, repo.addPage())
        assertEquals(HomeAppGrid.DEFAULT_PAGES, repo.pageCount.first())
    }

    @Test
    fun `a page count that cannot be read is a storage failure`() = runBlocking {
        val unreadable = object : DataStore<Preferences> {
            override val data: Flow<Preferences> = flow { throw IOException("disque illisible") }
            override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
                throw IOException("disque illisible")
        }
        val repo = HomeAppsRepository(dao, HomePageSettings(unreadable, stateDao), widgets, placementLock, gridSize, defaultStates)
        assertEquals(AddPageResult.SaveFailed, runCatching { repo.addPage() }.getOrNull())
    }

    @Test
    fun `concurrent page additions each add a page`() = runBlocking {
        (1..6).map { async(Dispatchers.IO) { repository.addPage() } }.awaitAll()
        assertEquals(HomeAppGrid.MAX_PAGES, repository.pageCount.first())
    }

    @Test
    fun `deleting a middle page moves its apps and renumbers the next pages and their widgets`() = runBlocking {
        val onDeleted = repository.add(maps, 1)!!
        val after = repository.add(mail, 2)!!
        widgets.rows += WidgetEntity("w", pageId = "home:2")
        val check = repository.pageDeleteCheck(1) as PageDeleteCheck.HasApps
        assertEquals(1, check.apps)
        assertTrue(check.canMove)

        val plan = repository.deletePage(1, keepApps = true, check.snapshot)

        assertTrue(plan is PageDeletePlan.Apply)
        assertEquals(2, repository.pageCount.first())
        assertEquals(2, dao.rows.size) // nothing lost
        assertEquals(1, dao.rows.single { it.id == after.id }.page) // page 3 became page 2
        assertTrue(dao.rows.single { it.id == onDeleted.id }.page in 0..1)
        assertEquals("home:1", widgets.rows.single().pageId)
    }

    @Test
    fun `deleting a page keeps the stored cell of an app drawn elsewhere on a later page`() = runBlocking {
        // Page 2: an app stored under a widget, drawn at (1, 0) instead.
        widgets.rows += WidgetEntity("w", type = WidgetType.JSON, pageId = "home:2", x = 0f, y = 0f, width = 1, height = 1)
        val old = dao.insert(HomeAppEntity(defaultStateId = activeId(), page = 2, packageName = "old", className = "old.Main", cellX = 0, cellY = 0))
        val check = repository.pageDeleteCheck(1) as PageDeleteCheck.Empty

        assertTrue(repository.deletePage(1, keepApps = true, check.snapshot) is PageDeletePlan.Apply)

        // Only its page changes: it is still stored at (0, 0), and still drawn next to the widget.
        assertEquals(listOf(1, 0, 0, 1), dao.rows.single { it.id == old }.let { listOf(it.page, it.cellX, it.cellY, it.spanX) })
        assertEquals("home:1", widgets.rows.single().pageId)
    }

    @Test
    fun `a failure on the widgets leaves the apps where they were`() = runBlocking {
        val app = repository.add(maps, 1)!!
        widgets.rows += WidgetEntity("w", pageId = "home:1")
        dao.failWidgetWrites = true

        val empty = repository.pageDeleteCheck(0) as PageDeleteCheck.Empty
        assertTrue(runCatching { repository.deletePage(0, keepApps = true, empty.snapshot) }.isFailure)

        assertEquals(1, dao.rows.single { it.id == app.id }.page) // app still with its widget
        assertEquals("home:1", widgets.rows.single().pageId)
        assertEquals(3, repository.pageCount.first())
    }

    @Test
    fun `a confirmation never applies to another page that took the same index`() = runBlocking {
        repository.addPage() // 4 pages
        val confirmed = repository.add(maps, 2)!!
        val other = repository.add(mail, 3)!!
        val check = repository.pageDeleteCheck(2) as PageDeleteCheck.HasApps // dialog open for page 3 (maps)
        // Meanwhile an empty page before it is deleted: mail's page now has index 2.
        val empty = repository.pageDeleteCheck(0) as PageDeleteCheck.Empty
        assertTrue(repository.deletePage(0, keepApps = true, empty.snapshot) is PageDeletePlan.Apply)

        val result = repository.deletePage(2, keepApps = false, check.snapshot)

        assertEquals(PageDeletePlan.Stale, result)
        assertEquals(setOf(confirmed.id, other.id), dao.rows.map { it.id }.toSet()) // nothing removed
        assertEquals(3, repository.pageCount.first())
    }

    @Test
    fun `deleting a page can remove its apps from home instead`() = runBlocking {
        val onDeleted = repository.add(maps, 0)!!
        val other = repository.add(mail, 1)!!
        val check = repository.pageDeleteCheck(0) as PageDeleteCheck.HasApps
        val plan = repository.deletePage(0, keepApps = false, check.snapshot) as PageDeletePlan.Apply
        assertEquals(listOf(onDeleted.id), plan.removedIds)
        assertEquals(listOf(other.id), dao.rows.map { it.id })
        assertEquals(0, dao.rows.single().page)
        assertEquals(2, repository.pageCount.first())
    }

    @Test
    fun `an empty page needs no confirmation, a page with widgets or the only page is refused`() = runBlocking {
        val empty = repository.pageDeleteCheck(2) as PageDeleteCheck.Empty
        widgets.rows += WidgetEntity("w", pageId = "home:2")
        assertEquals(PageDeleteCheck.RefusedWidgets, repository.pageDeleteCheck(2))
        assertEquals(PageDeletePlan.RefusedWidgets, repository.deletePage(2, keepApps = true, empty.snapshot))
        assertEquals(3, repository.pageCount.first())
        widgets.rows.clear()
        repository.setPageCount(1)
        assertEquals(PageDeleteCheck.RefusedLastPage, repository.pageDeleteCheck(0))
    }

    @Test
    fun `deleting a page renumbers the apps of every Default State and counts them all`() = runBlocking {
        val mine = repository.add(maps, 2)!!
        val otherState = defaultStates.create("Travail")
        val theirs = dao.insert(HomeAppEntity(defaultStateId = otherState, page = 1, packageName = "o", className = "o.Main", cellX = 0, cellY = 0))
        val later = dao.insert(HomeAppEntity(defaultStateId = otherState, page = 2, packageName = "l", className = "l.Main", cellX = 1, cellY = 0))
        val check = repository.pageDeleteCheck(1) as PageDeleteCheck.HasApps
        assertEquals(1, check.apps) // the other Default State's app on page 1

        assertTrue(repository.deletePage(1, keepApps = true, check.snapshot) is PageDeletePlan.Apply)

        assertEquals(2, repository.pageCount.first())
        assertEquals(1, dao.rows.single { it.id == mine.id }.page)
        assertEquals(1, dao.rows.single { it.id == later }.page)
        assertTrue(dao.rows.single { it.id == theirs }.page in 0..1)
        assertEquals(setOf(otherState), dao.rows.filter { it.id != mine.id }.map { it.defaultStateId }.toSet())
    }

    @Test
    fun `reducing pages moves the apps of every Default State`() = runBlocking {
        val mine = repository.add(maps, 2)!!
        val otherState = defaultStates.create("Travail")
        val theirs = dao.insert(HomeAppEntity(defaultStateId = otherState, page = 2, packageName = "o", className = "o.Main", cellX = 0, cellY = 0))

        assertTrue(repository.setPageCount(2) is PageCountPlan.Apply)

        assertTrue(dao.rows.single { it.id == mine.id }.page < 2)
        assertTrue(dao.rows.single { it.id == theirs }.page < 2)
    }

    @Test
    fun `hide app labels is off by default and saved`() = runBlocking {
        assertFalse(repository.hideAppLabels.first())
        repository.setHideAppLabels(true)
        assertTrue(repository.hideAppLabels.first())
    }

    private class FakeWidgetDao : WidgetDao {
        val rows = java.util.Collections.synchronizedList(mutableListOf<WidgetEntity>())
        var onRead: suspend () -> Unit = {}
        override fun getWidgetsForPage(pageId: String): Flow<List<WidgetEntity>> = flow {
            val snapshot = rows.filter { it.pageId == pageId }
            onRead()
            emit(snapshot)
        }
        override suspend fun getJsonWidgets() = error("unused")
        override fun observeJsonWidgets(): Flow<List<WidgetEntity>> = error("unused")

        override suspend fun getOfficialWidgets() = error("unused")
        override suspend fun getById(id: String) = error("unused")
        override fun observeById(id: String): Flow<WidgetEntity?> = error("unused")
        override suspend fun insert(widget: WidgetEntity) { rows += widget }
        override suspend fun update(widget: WidgetEntity) {
            synchronized(rows) { rows.replaceAll { if (it.widgetId == widget.widgetId) widget else it } }
        }
        override suspend fun delete(widget: WidgetEntity) = error("unused")
        override suspend fun deleteDataOf(widgetId: String) = error("unused")
        override suspend fun upsertData(data: com.phasma.launcher.core.data.entity.WidgetDataEntity) = error("unused")
        override suspend fun deleteAllForPage(pageId: String) = error("unused")
    }

    @Test
    fun `an app grown over its neighbour pushes it to the nearest free cell, in one write`() = runBlocking {
        val a = repository.add(maps, 0)!!
        val b = repository.add(mail, 0)!!
        // b at (1, 0): a 2 x 2 square from (0, 0) covers it; it goes to (2, 0), the nearest free cell.
        assertTrue(repository.arrange(0, WidgetGrid.appKey(a.id), GridRect(0, 0, 2, 2)))
        assertEquals(listOf(0, 0, 2, 2), dao.rows.single { it.id == a.id }.let { listOf(it.cellX, it.cellY, it.spanX, it.spanY) })
        assertEquals(listOf(2, 0, 1, 1), dao.rows.single { it.id == b.id }.let { listOf(it.cellX, it.cellY, it.spanX, it.spanY) })
        // An app stays square.
        assertFalse(repository.arrange(0, WidgetGrid.appKey(a.id), GridRect(0, 0, 3, 2)))
    }

    @Test
    fun `a widget moved over apps pushes them, refused when they find no room`() = runBlocking {
        widgets.rows += WidgetEntity("w", type = WidgetType.SYSTEM, pageId = "home:0", x = 0f, y = 3f, width = 2, height = 2)
        val a = repository.add(maps, 0)!!
        assertEquals(listOf(0, 0), listOf(a.cellX, a.cellY))
        assertTrue(repository.arrange(0, "w", GridRect(0, 0, 2, 2)))
        assertEquals(listOf(0f, 0f), widgets.rows.single().let { listOf(it.x, it.y) })
        val moved = dao.rows.single { it.id == a.id }
        assertFalse(GridRect(0, 0, 2, 2).overlaps(GridRect(moved.cellX, moved.cellY, 1, 1)))
        // A widget as large as the grid leaves no room for the app: refused, nothing written.
        assertFalse(repository.arrange(0, "w", GridRect(0, 0, 4, 5)))
        assertEquals(listOf(0f, 0f, 2, 2), widgets.rows.single().let { listOf(it.x, it.y, it.width, it.height) })
    }

    @Test
    fun `a failed widget write leaves the apps as they were`() = runBlocking {
        widgets.rows += WidgetEntity("w", type = WidgetType.SYSTEM, pageId = "home:0", x = 0f, y = 3f, width = 2, height = 2)
        val a = repository.add(maps, 0)!!
        dao.failWidgetWrites = true
        assertFalse(repository.arrange(0, "w", GridRect(0, 0, 2, 2)))
        assertEquals(listOf(0, 0), dao.rows.single { it.id == a.id }.let { listOf(it.cellX, it.cellY) })
    }

    @Test
    fun `T-86 an empty page of a Screen State is deleted, the next pages move back with their apps and widgets`() = runBlocking {
        val pages = listOf(1000, 100_001, 100_002)
        dao.insert(HomeAppEntity(defaultStateId = activeId(), page = 100_002, packageName = "maps", className = "maps.Main", cellX = 1, cellY = 1))
        widgets.rows += WidgetEntity("w", type = WidgetType.JSON, pageId = "home:100002", x = 0f, y = 3f, width = 2, height = 1)
        // A page with an app, or the only page, is never deleted.
        assertFalse(repository.deleteEmptyStatePage(pages, 2))
        assertFalse(repository.deleteEmptyStatePage(listOf(1000), 0))
        assertTrue(repository.deleteEmptyStatePage(pages, 1))
        assertEquals(100_001, dao.rows.single().page)
        assertEquals("home:100001", widgets.rows.single().pageId)
        // Home pages are never touched by this.
        assertFalse(repository.deleteEmptyStatePage(listOf(0, 1), 1))
    }
}
