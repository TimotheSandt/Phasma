package com.phasma.launcher.widgets.favorites

import com.phasma.launcher.core.data.entity.FavoriteWidgetEntity
import com.phasma.launcher.widgets.GridRect
import com.phasma.launcher.widgets.GridSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FavoritePagePlannerTest {

    private val grid = GridSize(4, 6)

    private fun entry(id: Long, w: Int, h: Int, position: Int = id.toInt(), kind: String = "SYSTEM", ref: String = "p/.W$id") =
        FavoriteWidgetEntity(id = id, groupId = 1, position = position, kind = kind, ref = ref, label = "w$id", width = w, height = h)

    @Test
    fun `widgets are placed in the group order, reading order, without overlap`() {
        val plan = FavoritePagePlanner.plan(listOf(entry(1, 2, 2), entry(2, 2, 2), entry(3, 4, 1)), grid)
        assertEquals(
            mapOf(1L to GridRect(0, 0, 2, 2), 2L to GridRect(2, 0, 2, 2), 3L to GridRect(0, 2, 4, 1)),
            plan.placed,
        )
        assertTrue(plan.skipped.isEmpty())
        assertEquals(listOf(1L, 2L, 3L), plan.placed.keys.toList())
    }

    @Test
    fun `position decides the order, not the id`() {
        val plan = FavoritePagePlanner.plan(listOf(entry(1, 4, 2, position = 1), entry(2, 4, 2, position = 0)), grid)
        assertEquals(GridRect(0, 0, 4, 2), plan.placed[2L])
        assertEquals(GridRect(0, 2, 4, 2), plan.placed[1L])
    }

    @Test
    fun `a widget with no room left is skipped and the next ones still fit`() {
        val plan = FavoritePagePlanner.plan(listOf(entry(1, 4, 5), entry(2, 4, 2), entry(3, 1, 1)), grid)
        assertEquals(listOf(2L), plan.skipped)
        assertEquals(GridRect(0, 5, 1, 1), plan.placed[3L])
    }

    @Test
    fun `sizes bigger than the grid are clamped to it`() {
        val plan = FavoritePagePlanner.plan(listOf(entry(1, 9, 9)), grid)
        assertEquals(GridRect(0, 0, 4, 6), plan.placed[1L])
    }

    @Test
    fun `an official widget falls back on its smaller sizes`() {
        // F1: 4 × 3, then 4 × 2, 3 × 2, 2 × 2. Only 4 rows minus 2 taken are left.
        val f1 = entry(2, 4, 3, kind = "OFFICIAL", ref = "f1")
        val plan = FavoritePagePlanner.plan(listOf(entry(1, 4, 4), f1), grid)
        assertEquals(GridRect(0, 4, 4, 2), plan.placed[2L])
        assertEquals(listOf(4 to 3, 4 to 2, 3 to 2, 2 to 2), FavoritePagePlanner.sizes(f1, grid))
    }

    @Test
    fun `areas already taken on the page are avoided`() {
        val plan = FavoritePagePlanner.plan(listOf(entry(1, 2, 2)), grid, occupied = listOf(GridRect(0, 0, 3, 1)))
        assertEquals(GridRect(0, 1, 2, 2), plan.placed[1L])
    }

    @Test
    fun `an empty group gives an empty plan`() {
        val plan = FavoritePagePlanner.plan(emptyList(), grid)
        assertTrue(plan.placed.isEmpty() && plan.skipped.isEmpty())
    }
}
