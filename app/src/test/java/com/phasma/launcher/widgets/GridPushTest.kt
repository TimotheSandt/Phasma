package com.phasma.launcher.widgets

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** T-84: an item moved or resized over others pushes them to the nearest free area. */
class GridPushTest {

    private val grid = GridSize(4, 6)

    @Test
    fun `nothing covered moves nothing`() {
        assertEquals(emptyMap<String, GridRect>(), GridPush.makeRoom(GridRect(0, 0, 1, 1), mapOf("a" to GridRect(2, 2, 1, 1)), grid))
    }

    @Test
    fun `an app covered by a widget grown over it goes to the nearest free cell`() {
        // Widget grows from 2x1 to 2x2 over the app at (0, 1): the app goes just below, to (0, 2).
        val moves = GridPush.makeRoom(GridRect(0, 0, 2, 2), mapOf("app:1" to GridRect(0, 1, 1, 1)), grid)
        assertEquals(mapOf("app:1" to GridRect(0, 2, 1, 1)), moves)
    }

    @Test
    fun `the pushed item keeps its size and never lands on another item`() {
        val others = mapOf(
            "w" to GridRect(0, 2, 2, 2),
            "app:1" to GridRect(2, 2, 1, 1),
            "app:2" to GridRect(0, 4, 1, 1),
        )
        val moves = GridPush.makeRoom(GridRect(0, 1, 2, 2), others, grid)!!
        val widget = moves.getValue("w")
        assertEquals(2, widget.width)
        assertEquals(2, widget.height)
        val after = others + moves + ("moved" to GridRect(0, 1, 2, 2))
        val areas = after.values.toList()
        areas.forEachIndexed { i, a -> areas.drop(i + 1).forEach { b -> assertTrue("$a overlaps $b", !a.overlaps(b)) } }
        assertTrue(areas.all(grid::contains))
    }

    @Test
    fun `refused when the covered items find no room`() {
        // A 4x6 grid full of apps: a 2x2 widget has nowhere to push them.
        val full = (0 until 6).flatMap { y -> (0 until 4).map { x -> "app:${y * 4 + x}" to GridRect(x, y, 1, 1) } }
            .filterNot { (_, r) -> r.x < 2 && r.y < 1 }.toMap()
        assertNull(GridPush.makeRoom(GridRect(0, 0, 2, 2), full, grid))
    }

    @Test
    fun `refused outside the grid`() {
        assertNull(GridPush.makeRoom(GridRect(3, 0, 2, 1), emptyMap(), grid))
    }

    @Test
    fun `the nearest spot wins, the higher one on a tie`() {
        // From (1, 2): (1, 1) and (1, 3) are both one row away; the higher one wins.
        val spot = GridPush.nearestFreeSpot(GridRect(1, 2, 1, 1), listOf(GridRect(0, 2, 4, 1)), grid)
        assertEquals(GridRect(1, 1, 1, 1), spot)
    }
}
