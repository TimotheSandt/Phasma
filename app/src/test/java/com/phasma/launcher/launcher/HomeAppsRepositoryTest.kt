package com.phasma.launcher.launcher

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import com.phasma.launcher.core.data.dao.HomeAppDao
import com.phasma.launcher.core.data.dao.WidgetDao
import com.phasma.launcher.core.data.entity.HomeAppEntity
import com.phasma.launcher.core.data.entity.WidgetEntity
import com.phasma.launcher.widgets.GridRect
import com.phasma.launcher.widgets.GridSize
import com.phasma.launcher.widgets.SystemWidgetRepository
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

    @get:Rule
    val tmp = TemporaryFolder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val settings by lazy {
        HomePageSettings(PreferenceDataStoreFactory.create(scope = scope) { tmp.newFile("prefs.preferences_pb") })
    }
    private val widgets = FakeWidgetDao()
    private val dao = FakeHomeAppDao(widgets)
    private val placementLock = WidgetPlacementLock()
    private val repository by lazy { HomeAppsRepository(dao, settings, widgets, placementLock) }

    @After
    fun tearDown() = scope.cancel()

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
        repeat(HomeAppGrid.COLUMNS * HomeAppGrid.ROWS) { assertTrue(repository.add(ComponentKey("p$it", "c"), 0) != null) }
        assertNull(repository.add(maps, 0))
    }

    @Test
    fun `concurrent adds never take the same cell`() = runBlocking {
        (0 until 10).map { i -> async(Dispatchers.Default) { repository.add(ComponentKey("p$i", "c"), 0) } }.awaitAll()
        assertEquals(10, dao.rows.map { Triple(it.page, it.cellX, it.cellY) }.toSet().size)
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
        val repo = HomeAppsRepository(dao, HomePageSettings(failing), widgets, placementLock)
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
        val producer = SystemWidgetRepository(widgets, placementLock, settings)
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

    // ── Page "+" and "Supprimer la page" (R-26) ────────────────────────────

    @Test
    fun `adding a page stops at the maximum`() = runBlocking {
        assertTrue(repository.addPage())
        assertEquals(4, repository.pageCount.first())
        repository.setPageCount(HomeAppGrid.MAX_PAGES)
        assertFalse(repository.addPage())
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
    fun `hide app labels is off by default and saved`() = runBlocking {
        assertFalse(repository.hideAppLabels.first())
        repository.setHideAppLabels(true)
        assertTrue(repository.hideAppLabels.first())
    }

    /** In-memory DAO with the table's unique cell index. Suspends between read and write like Room. */
    private class FakeHomeAppDao(private val widgets: FakeWidgetDao) : HomeAppDao {
        val rows = mutableListOf<HomeAppEntity>()
        private val flow = MutableStateFlow<List<HomeAppEntity>>(emptyList())
        private var nextId = 1L

        override fun observeAll(): Flow<List<HomeAppEntity>> = flow
        override suspend fun getAll(): List<HomeAppEntity> = synchronized(rows) { rows.toList() }.also { yield() }
        override suspend fun insert(app: HomeAppEntity): Long = synchronized(rows) {
            check(rows.none { it.page == app.page && it.cellX == app.cellX && it.cellY == app.cellY }) { "UNIQUE constraint failed" }
            val id = if (app.id != 0L) app.id else nextId++ // Room keeps a given id
            check(rows.none { it.id == id }) { "PRIMARY KEY constraint failed" }
            nextId = maxOf(nextId, id + 1)
            rows += app.copy(id = id)
            publish()
            id
        }
        override suspend fun update(app: HomeAppEntity) = synchronized(rows) {
            check(rows.none { it.id != app.id && it.page == app.page && it.cellX == app.cellX && it.cellY == app.cellY }) { "UNIQUE constraint failed" }
            rows.replaceAll { if (it.id == app.id) app else it }
            publish()
        }
        var failWidgetWrites = false
        override suspend fun setWidgetPage(widgetId: String, pageId: String) {
            if (failWidgetWrites) throw IllegalStateException("disk I/O error")
            synchronized(widgets.rows) { widgets.rows.replaceAll { if (it.widgetId == widgetId) it.copy(pageId = pageId) else it } }
        }

        /** Like Room's @Transaction: on failure, both tables go back to their state before the call. */
        override suspend fun deletePage(removedIds: List<Long>, rewritten: List<HomeAppEntity>, widgetPages: Map<String, String>) {
            val appsBefore = synchronized(rows) { rows.toList() }
            val widgetsBefore = synchronized(widgets.rows) { widgets.rows.toList() }
            try {
                super.deletePage(removedIds, rewritten, widgetPages)
            } catch (e: Exception) {
                synchronized(rows) { rows.clear(); rows += appsBefore; publish() }
                synchronized(widgets.rows) { widgets.rows.clear(); widgets.rows += widgetsBefore }
                throw e
            }
        }
        override suspend fun deleteById(id: Long) = synchronized(rows) { rows.removeAll { it.id == id }; publish() }
        override suspend fun deleteByIds(ids: List<Long>) = synchronized(rows) { rows.removeAll { it.id in ids }; publish() }
        private fun publish() { flow.value = rows.toList() }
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
        override suspend fun getById(id: String) = error("unused")
        override suspend fun insert(widget: WidgetEntity) { rows += widget }
        override suspend fun update(widget: WidgetEntity) {
            synchronized(rows) { rows.replaceAll { if (it.widgetId == widget.widgetId) widget else it } }
        }
        override suspend fun delete(widget: WidgetEntity) = error("unused")
        override suspend fun deleteDataOf(widgetId: String) = error("unused")
        override suspend fun upsertData(data: com.phasma.launcher.core.data.entity.WidgetDataEntity) = error("unused")
        override suspend fun deleteAllForPage(pageId: String) = error("unused")
    }
}
