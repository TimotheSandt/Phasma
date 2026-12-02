package com.phasma.launcher.widgets

import com.phasma.launcher.core.data.dao.WidgetDao
import com.phasma.launcher.core.data.entity.HomeAppEntity
import com.phasma.launcher.core.data.entity.WidgetEntity
import com.phasma.launcher.core.data.entity.WidgetType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.yield
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetGridTest {

    private val grid = GridSize(4, 5)

    @Test
    fun `grid rows come from the whole screen height minus status bar and dock, at least one`() {
        assertEquals(GridSize(4, 8), WidgetGrid.sizeFor(800f)) // (800 - 32 - 120) dp / 80
        assertEquals(GridSize(4, 7), WidgetGrid.sizeFor(791f))
        assertEquals(GridSize(4, 6), WidgetGrid.sizeFor(640f))
        assertEquals(GridSize(4, 1), WidgetGrid.sizeFor(10f))
    }

    @Test
    fun `pixel to cell rounds to the nearest cell and back`() {
        assertEquals(0, WidgetGrid.cellAt(49f, 100f))
        assertEquals(1, WidgetGrid.cellAt(50f, 100f))
        assertEquals(3, WidgetGrid.cellAt(310f, 100f))
        assertEquals(-1, WidgetGrid.cellAt(-60f, 100f))
        assertEquals(0, WidgetGrid.cellAt(500f, 0f))
        assertEquals(300f, WidgetGrid.pixelOf(3, 100f))
    }

    @Test
    fun `snap moves to the nearest cell of the dragged position`() {
        val rect = GridRect(1, 1, 2, 2)
        assertEquals(GridRect(2, 0, 2, 2), WidgetGrid.snap(rect, 140f, -45f, 100f, 80f))
        assertEquals(rect, WidgetGrid.snap(rect, 20f, 30f, 100f, 80f))
    }

    @Test
    fun `overlap is strict, touching edges do not overlap`() {
        val a = GridRect(0, 0, 2, 2)
        assertTrue(a.overlaps(GridRect(1, 1, 2, 2)))
        assertFalse(a.overlaps(GridRect(2, 0, 2, 2)))
        assertFalse(a.overlaps(GridRect(0, 2, 4, 1)))
        assertTrue(a.overlaps(GridRect(0, 0, 1, 1)))
    }

    @Test
    fun `placement must stay inside the grid and avoid other widgets`() {
        val others = listOf(GridRect(0, 0, 2, 2))
        assertTrue(WidgetGrid.canPlace(GridRect(2, 0, 2, 2), others, grid))
        assertFalse(WidgetGrid.canPlace(GridRect(1, 0, 2, 2), others, grid))
        assertFalse(WidgetGrid.canPlace(GridRect(3, 0, 2, 1), others, grid))
        assertFalse(WidgetGrid.canPlace(GridRect(0, 4, 1, 2), others, grid))
        assertFalse(WidgetGrid.canPlace(GridRect(-1, 3, 1, 1), others, grid))
        assertFalse(WidgetGrid.canPlace(GridRect(2, 2, 0, 1), others, grid))
    }

    @Test
    fun `drop keeps a valid snapped position, otherwise the last valid one`() {
        val rect = GridRect(0, 2, 2, 1)
        val others = listOf(GridRect(0, 0, 2, 2))
        assertEquals(GridRect(2, 3, 2, 1), WidgetGrid.drop(rect, 210f, 70f, 100f, 80f, others, grid))
        assertEquals(rect, WidgetGrid.drop(rect, 0f, -80f, 100f, 80f, others, grid)) // overlap
        assertEquals(rect, WidgetGrid.drop(rect, 300f, 0f, 100f, 80f, others, grid)) // out of the grid
    }

    @Test
    fun `move by one cell, refused when invalid`() {
        val rect = GridRect(0, 0, 1, 1)
        assertEquals(GridRect(1, 0, 1, 1), WidgetGrid.moveBy(rect, 1, 0, emptyList(), grid))
        assertNull(WidgetGrid.moveBy(rect, -1, 0, emptyList(), grid))
        assertNull(WidgetGrid.moveBy(rect, 0, 1, listOf(GridRect(0, 1, 4, 1)), grid))
    }

    @Test
    fun `free spot is the first area scanning rows then columns`() {
        val occupied = listOf(GridRect(0, 0, 2, 2), GridRect(2, 0, 1, 1))
        assertEquals(GridRect(0, 0, 4, 1), WidgetGrid.findFreeSpot(4, 1, emptyList(), grid))
        assertEquals(GridRect(3, 0, 1, 1), WidgetGrid.findFreeSpot(1, 1, occupied, grid))
        assertEquals(GridRect(2, 1, 2, 1), WidgetGrid.findFreeSpot(2, 1, occupied, grid))
        assertEquals(GridRect(0, 2, 4, 3), WidgetGrid.findFreeSpot(4, 3, occupied, grid))
        assertNull(WidgetGrid.findFreeSpot(4, 4, occupied, grid))
        assertNull(WidgetGrid.findFreeSpot(5, 1, emptyList(), grid))
    }

    @Test
    fun `json spot prefers full width, then narrower down to two columns`() {
        assertEquals(GridRect(0, 0, 4, 3), WidgetGrid.findJsonSpot(3, emptyList(), grid))
        val left = listOf(GridRect(0, 0, 2, 2))
        val four = GridSize(4, 4)
        assertEquals(GridRect(2, 0, 2, 3), WidgetGrid.findJsonSpot(3, left, four))
        assertNull(WidgetGrid.findJsonSpot(3, listOf(GridRect(0, 0, 3, 2)), four)) // 1 column is too narrow
    }

    @Test
    fun `resolve keeps valid positions and moves misplaced widgets to free areas`() {
        val widgets = listOf(
            WidgetEntity("b", x = 0f, y = 0f, width = 2, height = 2),
            WidgetEntity("legacy", type = WidgetType.JSON, x = 1f, y = 1f, width = 2, height = 2), // overlaps b
            WidgetEntity("out", x = 3f, y = 0f, width = 2, height = 1), // past the right edge
            WidgetEntity("huge", x = 0f, y = 9f, width = 4, height = 5),
        )
        val layout = WidgetGrid.resolve(widgets, grid)
        assertEquals(GridRect(0, 0, 2, 2), layout.placed["b"])
        // Misplaced widgets are relocated in position order: "out" (row 0) before "legacy" (row 1).
        assertEquals(GridRect(2, 0, 2, 1), layout.placed["out"])
        assertEquals(GridRect(2, 1, 2, 2), layout.placed["legacy"])
        assertEquals(listOf("huge"), layout.overflow)
        assertEquals(3, layout.usedRows)
    }

    @Test
    fun `json widget height follows its field count`() {
        assertEquals(1, WidgetGrid.jsonWidgetHeight(0, grid))
        assertEquals(2, WidgetGrid.jsonWidgetHeight(1, grid))
        assertEquals(3, WidgetGrid.jsonWidgetHeight(3, grid))
        assertEquals(5, WidgetGrid.jsonWidgetHeight(40, grid))
    }
    @Test
    fun `one page layout keeps valid widgets and apps, a cell holds one item`() {
        val widgets = listOf(
            WidgetEntity("w", x = 0f, y = 0f, width = 2, height = 2),
            WidgetEntity("out", type = WidgetType.JSON, x = 3f, y = 4f, width = 2, height = 1), // past the right edge
        )
        val apps = listOf(
            HomeAppEntity(id = 1, page = 0, packageName = "a", className = "a.Main", cellX = 2, cellY = 0),
            HomeAppEntity(id = 2, page = 0, packageName = "b", className = "b.Main", cellX = 1, cellY = 1), // under w
            HomeAppEntity(id = 3, page = 0, packageName = "c", className = "c.Main", cellX = 0, cellY = 4, spanX = 2, spanY = 2), // past the bottom
        )
        val layout = WidgetGrid.resolveHome(widgets, apps, grid)
        assertEquals(GridRect(0, 0, 2, 2), layout.placed["w"])
        // A valid app keeps its cell: the misplaced widget, relocated afterwards, goes around it.
        assertEquals(GridRect(2, 0, 1, 1), layout.placed[WidgetGrid.appKey(1)])
        assertEquals(GridRect(2, 1, 2, 1), layout.placed["out"])
        // Misplaced apps go to the first free area of their size, after the widgets.
        assertEquals(GridRect(3, 0, 1, 1), layout.placed[WidgetGrid.appKey(2)])
        assertEquals(GridRect(0, 2, 2, 2), layout.placed[WidgetGrid.appKey(3)])
        assertTrue(layout.overflow.isEmpty())
        val areas = layout.placed.values.toList()
        areas.forEachIndexed { i, r -> areas.drop(i + 1).forEach { assertFalse("$r overlaps $it", r.overlaps(it)) } }
        assertTrue(WidgetGrid.isAppKey(WidgetGrid.appKey(3)))
        assertFalse(WidgetGrid.isAppKey("system:3"))
    }

    @Test
    fun `items that fit nowhere on the shared grid overflow, the widgets layout alone is unchanged`() {
        val tiny = GridSize(2, 1)
        val widgets = listOf(WidgetEntity("w", x = 0f, y = 0f, width = 2, height = 1))
        val apps = listOf(HomeAppEntity(id = 7, page = 0, packageName = "a", className = "a.Main", cellX = 0, cellY = 0))
        val layout = WidgetGrid.resolveHome(widgets, apps, tiny)
        assertEquals(listOf(WidgetGrid.appKey(7)), layout.overflow)
        assertEquals(WidgetGrid.resolve(widgets, tiny), GridLayout(layout.placed, emptyList()))
    }

}

class SystemWidgetRepositoryTest {

    private class FakeWidgetDao(val rows: MutableList<WidgetEntity>) : WidgetDao {
        /** Snapshot first, then suspend: a concurrent caller can read the same state before any write. */
        override fun getWidgetsForPage(pageId: String): Flow<List<WidgetEntity>> = flow {
            val snapshot = rows.filter { it.pageId == pageId }
            yield()
            emit(snapshot)
        }
        override suspend fun getJsonWidgets() = rows.filter { it.type == WidgetType.JSON }
        override fun observeJsonWidgets(): Flow<List<WidgetEntity>> = error("unused")

        override suspend fun getOfficialWidgets() = rows.filter { it.type == WidgetType.OFFICIAL }
        override suspend fun getById(id: String) = rows.firstOrNull { it.widgetId == id }
        override fun observeById(id: String): Flow<WidgetEntity?> = error("unused")
        override suspend fun insert(widget: WidgetEntity) {
            rows.removeAll { it.widgetId == widget.widgetId }
            rows += widget
        }
        override suspend fun update(widget: WidgetEntity) = insert(widget)
        override suspend fun delete(widget: WidgetEntity) {
            rows.removeAll { it.widgetId == widget.widgetId }
        }
        override suspend fun deleteDataOf(widgetId: String) = Unit
        override suspend fun upsertData(data: com.phasma.launcher.core.data.entity.WidgetDataEntity) = Unit
        override suspend fun deleteAllForPage(pageId: String) = Unit
    }

    private val grid = GridSize(4, 5)
    private val a = WidgetEntity("a", pageId = "home:0", x = 0f, y = 0f, width = 2, height = 2)
    private val b = WidgetEntity("b", pageId = "home:0", x = 2f, y = 0f, width = 2, height = 2)
    private val dao = FakeWidgetDao(mutableListOf(a, b))
    private val apps = mutableListOf<HomeAppEntity>()
    private val repository = SystemWidgetRepository(dao, WidgetPlacementLock(), WidgetPageBounds { 9 }, PageApps { page -> apps.filter { it.page == page } })

    @Test
    fun `insertAt stores a widget at its own free area (favorite page, T-73)`() = runBlocking {
        val widget = WidgetEntity("official-f1-x", type = WidgetType.OFFICIAL, pageId = "home:0", x = 0f, y = 2f, width = 4, height = 2)
        assertTrue(repository.insertAt(widget, grid))
        assertEquals(widget, dao.rows.last())
    }

    @Test
    fun `insertAt refuses a taken area, an area out of the grid or a page that is gone`() = runBlocking {
        val before = dao.rows.toList()
        assertFalse(repository.insertAt(WidgetEntity("x", pageId = "home:0", x = 1f, y = 1f, width = 2, height = 2), grid))
        assertFalse(repository.insertAt(WidgetEntity("y", pageId = "home:0", x = 3f, y = 3f, width = 2, height = 2), grid))
        assertFalse(repository.insertAt(WidgetEntity("z", pageId = "home:12", x = 0f, y = 0f, width = 1, height = 1), grid))
        apps += HomeAppEntity(id = 1, page = 0, packageName = "p", className = "p.Main", cellX = 0, cellY = 2, defaultStateId = "d")
        assertFalse(repository.insertAt(WidgetEntity("w", pageId = "home:0", x = 0f, y = 2f, width = 1, height = 1), grid))
        assertEquals(before, dao.rows)
    }

    @Test
    fun `a system widget is stored only once its add went through`() = runBlocking {
        assertFalse(repository.isStored(42))
        repository.add(42, 1, 110f, 40f, grid)
        assertTrue(repository.isStored(42))
    }

    @Test
    fun `valid placement is stored`() = runBlocking {
        assertTrue(repository.updatePlacement(a, GridRect(0, 2, 4, 1), grid))
        assertEquals(WidgetEntity("a", pageId = "home:0", x = 0f, y = 2f, width = 4, height = 1), dao.getById("a"))
    }

    @Test
    fun `a move from a stale copy keeps the columns stored meanwhile`() = runBlocking {
        // The depth was changed (T-30) after the UI read `a`: the move must not write it back.
        dao.update(a.copy(depthLayerIndex = 2))
        assertTrue(repository.updatePlacement(a, GridRect(0, 2, 2, 2), grid))
        assertEquals(a.copy(depthLayerIndex = 2, y = 2f), dao.getById("a"))
    }

    @Test
    fun `depth is stored on the stored row and clamped`() = runBlocking {
        dao.update(a.copy(x = 0f, y = 2f)) // moved meanwhile
        assertTrue(repository.updateDepth("a", 2))
        assertEquals(a.copy(y = 2f, depthLayerIndex = 2), dao.getById("a"))
        assertTrue(repository.updateDepth("a", 99))
        assertEquals(com.phasma.launcher.wallpaper.WidgetDepth.MAX_DEPTH, dao.getById("a")!!.depthLayerIndex)
        assertTrue(repository.updateDepth("a", -3))
        assertEquals(0, dao.getById("a")!!.depthLayerIndex)
    }

    @Test
    fun `depth of a removed widget is refused`() = runBlocking {
        assertFalse(repository.updateDepth("gone", 1))
        assertEquals(listOf(a, b), dao.rows)
    }

    @Test
    fun `overlapping or out-of-grid placement is refused and nothing is written`() = runBlocking {
        assertFalse(repository.updatePlacement(a, GridRect(1, 0, 2, 2), grid))
        assertFalse(repository.updatePlacement(a, GridRect(0, 4, 1, 2), grid))
        assertEquals(a, dao.getById("a"))
    }

    @Test
    fun `move is checked against the displayed layout, which is then stored`() = runBlocking {
        // Legacy overlap: b is stored at (1,1) but displayed at (2,0) by WidgetGrid.resolve.
        val legacy = b.copy(x = 1f, y = 1f)
        dao.rows.clear()
        dao.rows += listOf(a, legacy)
        assertEquals(GridRect(2, 0, 2, 2), WidgetGrid.resolve(dao.rows, grid).placed["b"])

        assertTrue(repository.updatePlacement(a, GridRect(0, 2, 2, 2), grid))

        // Stored = displayed: b keeps its displayed area, a its new one, and resolving again moves nothing.
        assertEquals(GridRect(2, 0, 2, 2), WidgetGrid.rectOf(dao.getById("b")!!))
        assertEquals(GridRect(0, 2, 2, 2), WidgetGrid.rectOf(dao.getById("a")!!))
        val layout = WidgetGrid.resolve(dao.rows, grid)
        assertEquals(dao.rows.associate { it.widgetId to WidgetGrid.rectOf(it) }, layout.placed)
    }

    @Test
    fun `move refused when an overflowing widget would take the area back`() = runBlocking {
        // X overlaps T and has no free 3 × 4 area: it is in overflow. Stored at y = 1, it is
        // resolved before T once T moves to y = 2, and would push T out of the grid.
        val t = WidgetEntity("t", pageId = "home:0", x = 0f, y = 0f, width = 2, height = 2)
        val x = WidgetEntity("x", pageId = "home:0", x = 1f, y = 1f, width = 3, height = 4)
        dao.rows.clear()
        dao.rows += listOf(t, x)
        assertEquals(listOf("x"), WidgetGrid.resolve(dao.rows, grid).overflow)

        assertFalse(repository.updatePlacement(t, GridRect(0, 2, 2, 2), grid))

        assertEquals(t, dao.getById("t"))
        assertEquals(GridRect(0, 0, 2, 2), WidgetGrid.resolve(dao.rows, grid).placed["t"])
    }

    @Test
    fun `concurrent adds cannot both take the last free area`() = runBlocking {
        dao.rows += WidgetEntity("c", pageId = "home:0", y = 2f, width = 4, height = 2) // row 4 left
        val results = listOf(1, 2).map { id ->
            async { runCatching { repository.add(id, 0, 250f, 40f, grid) } }
        }.awaitAll()
        assertEquals(1, results.count { it.isSuccess })
        assertTrue(results.single { it.isFailure }.exceptionOrNull() is NoRoomForWidgetException)
        assertEquals(4, dao.rows.size)
    }

    @Test
    fun `concurrent moves cannot both take the same area`() = runBlocking {
        val target = GridRect(0, 2, 2, 2)
        val results = listOf(a, b).map { widget ->
            async { repository.updatePlacement(widget, target, grid) }
        }.awaitAll()
        assertEquals(listOf(true, false), results)
        assertFalse(WidgetGrid.rectOf(dao.getById("a")!!).overlaps(WidgetGrid.rectOf(dao.getById("b")!!)))
    }

    @Test
    fun `adding on a full page throws NoRoomForWidgetException`() {
        dao.rows += WidgetEntity("c", pageId = "home:0", y = 2f, width = 4, height = 3)
        val error = runCatching { runBlocking { repository.add(9, 0, 40f, 40f, grid) } }.exceptionOrNull()
        assertTrue(error is NoRoomForWidgetException)
        assertEquals(3, dao.rows.size)
    }

    @Test
    fun `adding on a page that no longer exists is refused with nothing inserted`() {
        val before = dao.rows.size
        val error = runCatching { runBlocking { repository.add(9, 9, 40f, 40f, grid) } }.exceptionOrNull()
        assertTrue(error.toString(), error is WidgetPageGoneException)
        assertEquals(before, dao.rows.size)
    }

    @Test
    fun `a widget cannot be moved, resized or added over a pinned app`() = runBlocking {
        apps += HomeAppEntity(id = 1, page = 0, packageName = "p", className = "p.Main", cellX = 0, cellY = 2)
        assertFalse(repository.updatePlacement(a, GridRect(0, 2, 2, 2), grid))
        assertFalse(repository.updatePlacement(a, GridRect(0, 0, 2, 3), grid)) // resize onto the app
        assertTrue(repository.updatePlacement(a, GridRect(0, 0, 1, 2), grid))
        // Rows 2 to 4 have 3 × 3 cells right of the app: a 3 × 3 widget fits there, a 4 × 3 one does not.
        assertTrue(runCatching { repository.add(5, 0, 180f, 180f, grid) }.isSuccess)
        assertEquals(GridRect(1, 2, 3, 3), WidgetGrid.rectOf(dao.getById("system:5")!!))
        // Column 1 of rows 0 and 1 is the only free area left: a widget 2 rows high fits, 3 does not.
        val error = runCatching { repository.add(6, 0, 40f, 180f, grid) }.exceptionOrNull()
        assertTrue(error.toString(), error is NoRoomForWidgetException)
        assertTrue(runCatching { repository.add(7, 0, 40f, 110f, grid) }.isSuccess)
        assertEquals(GridRect(1, 0, 1, 2), WidgetGrid.rectOf(dao.getById("system:7")!!))
    }

    @Test
    fun `a widget move is refused when, once stored, a pinned app would be drawn elsewhere`() = runBlocking {
        // App stored at (0,0) under widget w, drawn at (1,0). If w leaves (0,0), the app goes back there.
        val w = WidgetEntity("w", pageId = "home:0", x = 0f, y = 0f, width = 1, height = 1)
        dao.rows.clear()
        dao.rows += w
        apps += HomeAppEntity(id = 1, page = 0, packageName = "p", className = "p.Main", cellX = 0, cellY = 0)
        assertFalse(repository.updatePlacement(w, GridRect(0, 1, 1, 1), grid))
        assertEquals(w, dao.getById("w"))
        // Moving it where the app keeps being drawn at (1,0) is fine.
        assertTrue(repository.updatePlacement(w, GridRect(0, 0, 1, 2), grid))
    }
}
