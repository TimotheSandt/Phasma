package com.phasma.launcher.launcher

import com.phasma.launcher.core.data.entity.HomeAppEntity
import com.phasma.launcher.widgets.GridSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomePagesTest {

    private val grid = GridSize(4, 5)

    private var nextId = 1L
    private fun app(page: Int, x: Int = 0, y: Int = 0) =
        HomeAppEntity(id = nextId++, page = page, packageName = "p$nextId", className = "c", cellX = x, cellY = y)

    /** Fills [page] completely (20 apps). */
    private fun fullPage(page: Int) =
        (0 until grid.rows).flatMap { y -> (0 until grid.columns).map { x -> app(page, x, y) } }

    // ── "+" page ────────────────────────────────────────────────────────────

    @Test
    fun `the plus page comes right after the last page, in edit mode only`() {
        assertEquals(3, HomePages.pagerPageCount(3, editing = false))
        assertEquals(4, HomePages.pagerPageCount(3, editing = true))
        assertTrue(HomePages.isAddPage(3, 3, editing = true))
        assertFalse(HomePages.isAddPage(2, 3, editing = true))
        assertFalse(HomePages.isAddPage(3, 3, editing = false))
    }

    @Test
    fun `no plus page once the maximum is reached`() {
        assertEquals(HomeAppGrid.MAX_PAGES, HomePages.pagerPageCount(HomeAppGrid.MAX_PAGES, editing = true))
        assertFalse(HomePages.isAddPage(HomeAppGrid.MAX_PAGES, HomeAppGrid.MAX_PAGES, editing = true))
    }

    @Test
    fun `actions from the plus page target the last home page`() {
        assertEquals(2, HomePages.targetPage(3, 3))
        assertEquals(1, HomePages.targetPage(1, 3))
        assertEquals(0, HomePages.targetPage(-1, 3))
    }

    // ── Confirmation ────────────────────────────────────────────────────────

    @Test
    fun `an empty page is deleted without confirmation`() {
        val apps = listOf(app(0), app(2))
        assertEquals(PageDeleteCheck.Empty(PageSnapshot(1, 3, emptySet())), HomePages.deleteCheck(apps, 1, 3, emptySet(), grid = grid))
    }

    @Test
    fun `a page with apps asks, and offers moving only when they fit`() {
        val onPage = listOf(app(1), app(1, 1))
        val snapshot = PageSnapshot(1, 3, onPage.map { it.id }.toSet())
        assertEquals(PageDeleteCheck.HasApps(2, canMove = true, snapshot), HomePages.deleteCheck(onPage, 1, 3, emptySet(), grid = grid))
        val crowded = onPage + fullPage(0) + fullPage(2)
        assertEquals(PageDeleteCheck.HasApps(2, canMove = false, snapshot), HomePages.deleteCheck(crowded, 1, 3, emptySet(), grid = grid))
    }

    @Test
    fun `a page with widgets or the only page is refused`() {
        assertEquals(PageDeleteCheck.RefusedWidgets, HomePages.deleteCheck(emptyList(), 1, 3, setOf(1), grid = grid))
        assertEquals(PageDeleteCheck.RefusedLastPage, HomePages.deleteCheck(listOf(app(0)), 0, 1, emptySet(), grid = grid))
        // Widgets on another page do not matter.
        assertEquals(PageDeleteCheck.Empty(PageSnapshot(1, 3, emptySet())), HomePages.deleteCheck(emptyList(), 1, 3, setOf(2), grid = grid))
    }

    // ── Deletion ────────────────────────────────────────────────────────────

    @Test
    fun `next pages move back by one, apps of the deleted page are kept`() {
        val before = app(0, 2, 0)
        val deleted = app(1, 1, 2)
        val after = app(2, 3, 4)
        val plan = HomePages.planDelete(listOf(before, deleted, after), 1, 3, emptySet(), keepApps = true, grid = grid) as PageDeletePlan.Apply

        assertEquals(2, plan.pageCount)
        assertTrue(plan.removedIds.isEmpty())
        val byId = plan.rewritten.associateBy { it.id }
        assertNull(byId[before.id]) // unchanged
        assertEquals(after.copy(page = 1), byId[after.id])
        // From the last remaining page backwards: first free cell of the former page 3.
        assertEquals(deleted.copy(page = 1, cellX = 0, cellY = 0), byId[deleted.id])
        assertEquals(mapOf(2 to 1), plan.widgetPageMoves)
    }

    @Test
    fun `moving is lossless and never puts two apps in one cell`() {
        val apps = fullPage(0) + listOf(app(1, 0, 0), app(1, 1, 0), app(2, 0, 0))
        val plan = HomePages.planDelete(apps, 1, 3, emptySet(), keepApps = true, grid = grid) as PageDeletePlan.Apply
        val final = apps.associateBy { it.id }.toMutableMap().apply { plan.rewritten.forEach { put(it.id, it) } }.values
        assertEquals(apps.size, final.size)
        assertEquals(final.size, final.map { Triple(it.page, it.cellX, it.cellY) }.toSet().size)
        assertTrue(final.all { it.page in 0 until 2 })
    }

    @Test
    fun `moving is refused when the apps do not fit`() {
        val apps = fullPage(0) + listOf(app(1))
        assertEquals(
            PageDeletePlan.RefusedNoRoom(appsToMove = 1, freeCells = 0),
            HomePages.planDelete(apps, 1, 2, emptySet(), keepApps = true, grid = grid),
        )
    }

    @Test
    fun `removing the apps from home drops only the deleted page`() {
        val kept = app(0)
        val gone = listOf(app(1), app(1, 1))
        val shifted = app(2)
        val plan = HomePages.planDelete(listOf(kept) + gone + shifted, 1, 3, emptySet(), keepApps = false, grid = grid) as PageDeletePlan.Apply
        assertEquals(gone.map { it.id }, plan.removedIds)
        assertEquals(listOf(shifted.copy(page = 1)), plan.rewritten)
    }

    @Test
    fun `deleting the first page renumbers every other page`() {
        val plan = HomePages.planDelete(listOf(app(1), app(2)), 0, 3, emptySet(), keepApps = false, grid = grid) as PageDeletePlan.Apply
        assertEquals(listOf(0, 1), plan.rewritten.map { it.page })
        assertEquals(mapOf(1 to 0, 2 to 1), plan.widgetPageMoves)
    }

    @Test
    fun `deletion refused with widgets, on the only page, or out of range`() {
        assertEquals(PageDeletePlan.RefusedWidgets, HomePages.planDelete(emptyList(), 1, 3, setOf(1), keepApps = false, grid = grid))
        assertEquals(PageDeletePlan.RefusedLastPage, HomePages.planDelete(emptyList(), 0, 1, emptySet(), keepApps = false, grid = grid))
        assertEquals(PageDeletePlan.RefusedLastPage, HomePages.planDelete(emptyList(), 5, 3, emptySet(), keepApps = false, grid = grid))
    }

    @Test
    fun `widget page ids follow the renumbering`() {
        val moves = mapOf(2 to 1, 3 to 2)
        assertEquals("home:1", HomePages.movedWidgetPageId("home:2", moves))
        assertNull(HomePages.movedWidgetPageId("home:0", moves))
        assertNull(HomePages.movedWidgetPageId("lock", moves))
    }

    @Test
    fun `renumber puts the deleted page last`() {
        assertEquals(listOf(0, 3, 1, 2), (0..3).map { HomePages.renumber(it, 1, 4) })
    }

    @Test
    fun `the delete button shows only on a page that can be deleted`() {
        assertTrue(HomePages.showDeleteButton(pageCount = 3, pageHasWidgets = false))
        assertFalse(HomePages.showDeleteButton(pageCount = 1, pageHasWidgets = false)) // the only page
        assertFalse(HomePages.showDeleteButton(pageCount = 3, pageHasWidgets = true)) // a widget on it
    }

    @Test
    fun `T-86 a page of a Screen State shows the delete button only when it is empty and not the only one`() {
        assertTrue(HomePages.showStateDeleteButton(pageCount = 2, pageHasApps = false, pageHasWidgets = false))
        assertFalse(HomePages.showStateDeleteButton(pageCount = 1, pageHasApps = false, pageHasWidgets = false))
        assertFalse(HomePages.showStateDeleteButton(pageCount = 2, pageHasApps = true, pageHasWidgets = false))
        assertFalse(HomePages.showStateDeleteButton(pageCount = 2, pageHasApps = false, pageHasWidgets = true))
    }
}
