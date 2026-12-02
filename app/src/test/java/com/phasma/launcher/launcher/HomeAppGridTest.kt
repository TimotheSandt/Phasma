package com.phasma.launcher.launcher

import com.phasma.launcher.core.data.entity.HomeAppEntity
import com.phasma.launcher.widgets.GridRect
import com.phasma.launcher.widgets.GridSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeAppGridTest {

    private val small = GridSize(2, 2)
    private val grid = GridSize(4, 5)

    private fun app(id: Long, page: Int, x: Int, y: Int, pkg: String = "p$id") =
        HomeAppEntity(id = id, page = page, packageName = pkg, className = "$pkg.Main", cellX = x, cellY = y)

    @Test
    fun `page count is clamped to 1 to 9`() {
        assertEquals(1, HomeAppGrid.clampPageCount(0))
        assertEquals(9, HomeAppGrid.clampPageCount(12))
        assertEquals(4, HomeAppGrid.clampPageCount(4))
    }

    @Test
    fun `first free cell scans rows then columns and ignores other pages`() {
        val apps = listOf(app(1, 0, 0, 0), app(2, 0, 1, 0), app(3, 1, 0, 1))
        assertEquals(GridRect(0, 1, 1, 1), HomeAppGrid.firstFreeCell(apps, 0, small))
        assertEquals(GridRect(0, 0, 1, 1), HomeAppGrid.firstFreeCell(apps, 1, small))
        val full = listOf(app(1, 0, 0, 0), app(2, 0, 1, 0), app(3, 0, 0, 1), app(4, 0, 1, 1))
        assertNull(HomeAppGrid.firstFreeCell(full, 0, small))
    }

    @Test
    fun `page order starts at the current page and wraps, the all apps page starts at 0`() {
        assertEquals(listOf(1, 2, 0), HomeAppGrid.pageOrder(1, 3))
        assertEquals(listOf(0, 1, 2), HomeAppGrid.pageOrder(3, 3)) // "Toutes les apps"
        assertEquals(emptyList<Int>(), HomeAppGrid.pageOrder(0, 0))
    }

    @Test
    fun `new app goes to the current page, else the next one, else nowhere`() {
        assertEquals(HomeCell(1, 0, 0), HomeAppGrid.placeNew(emptyList(), 1, 3, small))
        val page1Full = (0..3).map { app(it + 1L, 1, it % 2, it / 2) }
        assertEquals(HomeCell(2, 0, 0), HomeAppGrid.placeNew(page1Full, 1, 3, small))
        val allFull = (0 until 3).flatMap { page -> (0..3).map { app(page * 10L + it, page, it % 2, it / 2) } }
        assertNull(HomeAppGrid.placeNew(allFull, 1, 3, small))
    }

    @Test
    fun `drop snaps to the nearest free cell, else goes back`() {
        val a = app(1, 0, 0, 0)
        val b = app(2, 0, 2, 0)
        val apps = listOf(a, b)
        // 100 px cells: 140 px right and 60 px down rounds to cell (1, 1).
        assertEquals(GridRect(1, 1, 1, 1), HomeAppGrid.drop(a, 140f, 60f, 100f, 100f, apps, grid))
        // Onto b: taken, stays put.
        assertEquals(GridRect(0, 0, 1, 1), HomeAppGrid.drop(a, 190f, 10f, 100f, 100f, apps, grid))
        // Out of the grid: stays put.
        assertEquals(GridRect(0, 0, 1, 1), HomeAppGrid.drop(a, -80f, 0f, 100f, 100f, apps, grid))
        assertEquals(GridRect(0, 0, 1, 1), HomeAppGrid.drop(a, 0f, 900f, 100f, 100f, apps, grid))
        // b on another page does not block.
        assertEquals(GridRect(2, 0, 1, 1), HomeAppGrid.drop(a, 200f, 0f, 100f, 100f, listOf(a, b.copy(page = 1)), grid))
    }

    @Test
    fun `move by one cell and can place respect bounds and other apps`() {
        val a = app(1, 0, 0, 0)
        val b = app(2, 0, 1, 0)
        assertNull(HomeAppGrid.moveBy(a, 1, 0, listOf(a, b), grid))
        assertNull(HomeAppGrid.moveBy(a, -1, 0, listOf(a, b), grid))
        assertEquals(GridRect(0, 1, 1, 1), HomeAppGrid.moveBy(a, 0, 1, listOf(a, b), grid))
        assertTrue(HomeAppGrid.canPlace(a, 0, GridRect(0, 0, 1, 1), listOf(a, b), grid)) // its own cell
        assertFalse(HomeAppGrid.canPlace(a, 0, GridRect(1, 0, 1, 1), listOf(a, b), grid))
        assertTrue(HomeAppGrid.canPlace(a, 1, GridRect(1, 0, 1, 1), listOf(a, b), grid))
        assertFalse(HomeAppGrid.canPlace(a, 0, GridRect(1, 1, 2, 1), listOf(a), grid))
    }

    @Test
    fun `reducing pages moves apps to the last remaining pages without losing any`() {
        val apps = listOf(app(1, 0, 0, 0), app(2, 2, 1, 1), app(3, 2, 0, 0), app(4, 1, 0, 0))
        val plan = HomeAppGrid.planPageCount(apps, 2, emptySet(), small)
        plan as PageCountPlan.Apply
        assertEquals(2, plan.pageCount)
        // Page 2 apps in reading order (3 then 2), into page 1's free cells.
        assertEquals(listOf(app(3, 1, 1, 0), app(2, 1, 0, 1, pkg = "p2")), plan.moved)
    }

    @Test
    fun `reducing pages also rescues apps left on pages beyond the old count`() {
        val plan = HomeAppGrid.planPageCount(listOf(app(1, 7, 0, 0)), 1, emptySet(), small)
        assertEquals(PageCountPlan.Apply(1, listOf(app(1, 0, 0, 0))), plan)
    }

    @Test
    fun `reducing pages is refused when the apps do not fit`() {
        val page0Full = (0..3).map { app(it + 1L, 0, it % 2, it / 2) }
        val plan = HomeAppGrid.planPageCount(page0Full + app(9, 1, 0, 0), 1, emptySet(), small)
        assertEquals(PageCountPlan.RefusedNoRoom(appsToMove = 1, freeCells = 0), plan)
    }

    @Test
    fun `reducing pages is refused when a removed page holds widgets`() {
        assertEquals(PageCountPlan.RefusedWidgets(listOf(2)), HomeAppGrid.planPageCount(emptyList(), 2, setOf(0, 2), small))
    }

    @Test
    fun `increasing pages moves nothing`() {
        assertEquals(PageCountPlan.Apply(5, emptyList()), HomeAppGrid.planPageCount(listOf(app(1, 2, 0, 0)), 5, emptySet(), grid))
    }

    @Test
    fun `uninstalled apps are those whose launcher activity is gone`() {
        val kept = app(1, 0, 0, 0, pkg = "kept")
        val gone = app(2, 0, 1, 0, pkg = "gone")
        val renamed = app(3, 0, 2, 0, pkg = "renamed")
        val launchable = setOf(ComponentKey("kept", "kept.Main"), ComponentKey("renamed", "renamed.Other"))
        assertEquals(listOf(gone, renamed), HomeAppGrid.uninstalled(listOf(kept, gone, renamed), launchable) { false })
    }

    @Test
    fun `a disabled activity that still exists keeps its shortcut`() {
        val disabled = app(1, 0, 0, 0, pkg = "disabled")
        val gone = app(2, 0, 1, 0, pkg = "gone")
        val launchable = setOf(ComponentKey("other", "other.Main"))
        val existing = setOf(HomeAppGrid.keyOf(disabled))
        assertEquals(listOf(gone), HomeAppGrid.uninstalled(listOf(disabled, gone), launchable) { it in existing })
    }

    @Test
    fun `a normal release launches, a cancelled or moved press does not`() {
        assertEquals(PressStep.Tap, HomeAppGrid.pressStep(pressed = false, consumed = false, movedBeyondSlop = false))
        assertEquals(PressStep.Continue, HomeAppGrid.pressStep(pressed = true, consumed = false, movedBeyondSlop = false))
        assertEquals(PressStep.Cancel, HomeAppGrid.pressStep(pressed = true, consumed = false, movedBeyondSlop = true))
        assertEquals(PressStep.Cancel, HomeAppGrid.pressStep(pressed = true, consumed = true, movedBeyondSlop = false))
    }

    @Test
    fun `a release synthesised to cancel the gesture does not launch the app`() {
        assertEquals(PressStep.Cancel, HomeAppGrid.pressStep(pressed = false, consumed = true, movedBeyondSlop = false))
    }

    @Test
    fun `a release whose first reported position is beyond the slop does not launch the app`() {
        assertEquals(PressStep.Cancel, HomeAppGrid.pressStep(pressed = false, consumed = false, movedBeyondSlop = true))
    }

    @Test
    fun `a drag cancelled by the system saves nothing, a normal release drops`() {
        assertEquals(DragStep.Move, HomeAppGrid.dragStep(present = true, pressed = true, consumed = false))
        assertEquals(DragStep.Move, HomeAppGrid.dragStep(present = true, pressed = true, consumed = true))
        assertEquals(DragStep.Drop, HomeAppGrid.dragStep(present = true, pressed = false, consumed = false))
        assertEquals(DragStep.Cancel, HomeAppGrid.dragStep(present = true, pressed = false, consumed = true))
        assertEquals(DragStep.Cancel, HomeAppGrid.dragStep(present = false, pressed = false, consumed = false))
    }

    // ── Shared grid with the widgets (Q-10) and resize (Q-22) ───────────────

    @Test
    fun `widgets block cells for new apps, drops and moves on their page only`() {
        val widget = GridRect(0, 0, 2, 2)
        val blocked: (Int) -> Collection<GridRect> = { page -> if (page == 0) listOf(widget) else emptyList() }
        assertEquals(GridRect(2, 0, 1, 1), HomeAppGrid.firstFreeCell(emptyList(), 0, grid, blocked))
        assertEquals(GridRect(0, 0, 1, 1), HomeAppGrid.firstFreeCell(emptyList(), 1, grid, blocked))
        val a = app(1, 0, 2, 0)
        // Dropped onto the widget: goes back.
        assertEquals(GridRect(2, 0, 1, 1), HomeAppGrid.drop(a, -150f, 50f, 100f, 100f, listOf(a), grid, blocked))
        assertNull(HomeAppGrid.moveBy(a, -1, 0, listOf(a), grid, blocked))
        assertFalse(HomeAppGrid.canPlace(a, 0, GridRect(1, 1, 1, 1), listOf(a), grid, blocked))
        assertTrue(HomeAppGrid.canPlace(a, 1, GridRect(1, 1, 1, 1), listOf(a), grid, blocked))
        // A widget filling the page leaves no room there: the new app goes to the next page.
        val full: (Int) -> Collection<GridRect> = { page -> if (page == 0) listOf(GridRect(0, 0, 4, 5)) else emptyList() }
        assertEquals(HomeCell(1, 0, 0), HomeAppGrid.placeNew(emptyList(), 0, 2, grid, full))
    }

    @Test
    fun `an app spans a square and blocks every cell of it`() {
        val big = app(1, 0, 0, 0).copy(spanX = 2, spanY = 2)
        assertEquals(GridRect(0, 0, 2, 2), HomeAppGrid.rectOf(big))
        assertEquals(GridRect(2, 0, 1, 1), HomeAppGrid.firstFreeCell(listOf(big), 0, grid))
        val small1 = app(2, 0, 3, 0)
        assertFalse(HomeAppGrid.canPlace(small1, 0, GridRect(1, 1, 1, 1), listOf(big, small1), grid))
        // Not a square: refused.
        assertFalse(HomeAppGrid.canPlace(big, 0, GridRect(0, 0, 2, 1), listOf(big), grid))
        assertTrue(HomeAppGrid.canPlace(big, 0, GridRect(0, 0, 3, 3), listOf(big), grid))
    }

    @Test
    fun `resizing an app by its corner keeps a square snapped to cells inside the grid`() {
        val a = app(1, 0, 1, 1)
        // 100 px cells: 130 px right, 40 px down → 2 columns, 1 row → square of 2.
        assertEquals(GridRect(1, 1, 2, 2), HomeAppGrid.resize(a, 130f, 40f, 100f, 100f, grid))
        // Past the right edge: at most 3 columns from column 1.
        assertEquals(GridRect(1, 1, 3, 3), HomeAppGrid.resize(a, 900f, 900f, 100f, 100f, grid))
        // Shrinking below one cell stays at 1 × 1.
        assertEquals(GridRect(1, 1, 1, 1), HomeAppGrid.resize(a, -300f, -300f, 100f, 100f, grid))
        val big = a.copy(spanX = 3, spanY = 3)
        assertEquals(GridRect(1, 1, 2, 2), HomeAppGrid.resize(big, -100f, -120f, 100f, 100f, grid))
    }

    @Test
    fun `grow and shrink an app by one cell, grow blocked by a neighbour`() {
        val a = app(1, 0, 0, 0)
        assertEquals(GridRect(0, 0, 2, 2), HomeAppGrid.grow(a, listOf(a), grid))
        val neighbour = app(2, 0, 1, 1)
        assertNull(HomeAppGrid.grow(a, listOf(a, neighbour), grid))
        assertNull(HomeAppGrid.shrink(a))
        assertEquals(GridRect(0, 0, 1, 1), HomeAppGrid.shrink(a.copy(spanX = 2, spanY = 2)))
    }

    @Test
    fun `free cells of a refusal count a cell covered twice only once`() {
        // The app at (0, 0) sits under a widget (data left over from an older layout).
        val widgetOnPage0: (Int) -> Collection<GridRect> = { page -> if (page == 0) listOf(GridRect(0, 0, 1, 1)) else emptyList() }
        val page0 = listOf(app(1, 0, 0, 0), app(2, 0, 1, 0))
        val toMove = (3L..5L).map { app(it, 1, (it % 2).toInt(), 0) }
        val plan = HomeAppGrid.planPageCount(page0 + toMove, 1, emptySet(), small, widgetOnPage0)
        assertEquals(PageCountPlan.RefusedNoRoom(appsToMove = 3, freeCells = 2), plan)
    }

    @Test
    fun `reducing pages moves apps around the widgets of the remaining pages, large apps as 1 x 1 if needed`() {
        val widgetOnPage0: (Int) -> Collection<GridRect> = { page -> if (page == 0) listOf(GridRect(0, 0, 2, 1)) else emptyList() }
        val big = app(1, 1, 0, 0).copy(spanX = 2, spanY = 2)
        val plan = HomeAppGrid.planPageCount(listOf(big), 1, emptySet(), small, widgetOnPage0)
        // A 2 × 2 square no longer fits under the widget of the 2 × 2 page: it moves as 1 × 1.
        assertEquals(PageCountPlan.Apply(1, listOf(big.copy(page = 0, cellX = 0, cellY = 1, spanX = 1, spanY = 1))), plan)
        val noRoom = HomeAppGrid.planPageCount(
            listOf(app(1, 0, 0, 1), app(2, 0, 1, 1), app(3, 1, 0, 0)), 1, emptySet(), small, widgetOnPage0,
        )
        assertEquals(PageCountPlan.RefusedNoRoom(appsToMove = 1, freeCells = 0), noRoom)
    }

    @Test
    fun `reducing pages shrinks the moved apps to 1 x 1 when keeping their size leaves no room`() {
        // Page 0 empty; page 1 full with one 2 × 2 app and sixteen 1 × 1; page 2 with one 1 × 1.
        val big = app(1, 1, 0, 0).copy(spanX = 2, spanY = 2)
        val cells = (0 until 5).flatMap { y -> (0 until 4).map { x -> x to y } }.filter { (x, y) -> !(x < 2 && y < 2) }
        val page1 = cells.mapIndexed { i, (x, y) -> app(10L + i, 1, x, y) }
        val last = app(99, 2, 0, 0)
        val plan = HomeAppGrid.planPageCount(listOf(big) + page1 + last, 1, emptySet(), grid)
        plan as PageCountPlan.Apply
        assertEquals(18, plan.moved.size)
        assertTrue(plan.moved.all { it.page == 0 && it.spanX == 1 && it.spanY == 1 })
        assertEquals(18, plan.moved.map { it.cellX to it.cellY }.toSet().size)
        // When every size fits, sizes are kept.
        val kept = HomeAppGrid.planPageCount(listOf(big, last), 1, emptySet(), grid) as PageCountPlan.Apply
        assertEquals(2, kept.moved.single { it.id == 1L }.spanX)
    }
}
