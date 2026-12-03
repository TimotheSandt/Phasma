package com.phasma.launcher.launcher

import com.phasma.launcher.core.data.entity.HomeAppEntity
import com.phasma.launcher.launcher.LargeFolders.Grid
import com.phasma.launcher.launcher.LargeFolders.Tap
import com.phasma.launcher.widgets.GridRect
import com.phasma.launcher.widgets.GridSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** T-108: large folders (grid of apps, rest cell, taps) and the one-tap size toggle. */
class LargeFoldersTest {

    @Test
    fun `a folder is large from two cells a side`() {
        assertFalse(LargeFolders.isLarge(1))
        assertTrue(LargeFolders.isLarge(2))
        assertTrue(LargeFolders.isLarge(5))
    }

    @Test
    fun `apps that fit are all drawn large`() {
        assertEquals(Grid(2, 2, 0, 0), LargeFolders.grid(2, span = 2))
        assertEquals(Grid(2, 4, 0, 0), LargeFolders.grid(4, span = 2))
        assertEquals(Grid(3, 9, 0, 0), LargeFolders.grid(9, span = 3))
    }

    @Test
    fun `the last cell holds the rest, with +N beyond four`() {
        // 2 × 2: three large, then two small.
        assertEquals(Grid(2, 3, 2, 0), LargeFolders.grid(5, span = 2))
        // Exactly four in the rest: no "+N".
        assertEquals(Grid(2, 3, 4, 0), LargeFolders.grid(7, span = 2))
        // Twelve apps: three large, three small, "+6".
        assertEquals(Grid(2, 3, 3, 6), LargeFolders.grid(12, span = 2))
        // Every app is counted.
        for (count in 0..40) for (span in 2..5) {
            val g = LargeFolders.grid(count, span)
            assertEquals(count, g.direct + g.restIcons + g.restMore)
        }
    }

    @Test
    fun `grid sides stay between two and four`() {
        assertEquals(2, LargeFolders.grid(3, span = 1).side)
        assertEquals(4, LargeFolders.grid(3, span = 6).side)
    }

    @Test
    fun `a tap launches the app under the finger, row by row`() {
        val g = LargeFolders.grid(5, span = 2) // 3 direct + rest
        assertEquals(Tap.Launch(0), LargeFolders.tapAt(10f, 10f, 200f, g))
        assertEquals(Tap.Launch(1), LargeFolders.tapAt(150f, 10f, 200f, g))
        assertEquals(Tap.Launch(2), LargeFolders.tapAt(10f, 150f, 200f, g))
        // The rest cell opens the folder.
        assertEquals(Tap.Open, LargeFolders.tapAt(150f, 150f, 200f, g))
    }

    @Test
    fun `columns are mirrored right to left`() {
        val g = LargeFolders.grid(4, span = 2)
        assertEquals(Tap.Launch(1), LargeFolders.tapAt(10f, 10f, 200f, g, rtl = true))
        assertEquals(Tap.Launch(0), LargeFolders.tapAt(150f, 10f, 200f, g, rtl = true))
    }

    @Test
    fun `empty cells, outside taps and a zero size open the folder`() {
        val g = LargeFolders.grid(2, span = 2)
        assertEquals(Tap.Open, LargeFolders.tapAt(10f, 150f, 200f, g))
        assertEquals(Tap.Open, LargeFolders.tapAt(-1f, 10f, 200f, g))
        assertEquals(Tap.Open, LargeFolders.tapAt(10f, 200f, 200f, g))
        assertEquals(Tap.Open, LargeFolders.tapAt(10f, 10f, 0f, g))
    }

    private val grid = GridSize(4, 5)

    private fun item(id: Long, x: Int, y: Int, span: Int = 1) =
        HomeAppEntity(id = id, page = 0, packageName = "p$id", className = "c$id", cellX = x, cellY = y, spanX = span, spanY = span)

    @Test
    fun `toggle grows one cell to two by two, and back to one cell`() {
        val a = item(1, 0, 0)
        assertEquals(GridRect(0, 0, 2, 2), LargeFolders.toggleSize(a, listOf(a), grid))
        val big = item(2, 1, 2, span = 3)
        assertEquals(GridRect(1, 2, 1, 1), LargeFolders.toggleSize(big, listOf(big), grid))
    }

    @Test
    fun `toggle cannot grow over a neighbour`() {
        val a = item(1, 0, 0)
        val neighbour = item(2, 1, 1)
        assertNull(LargeFolders.toggleSize(a, listOf(a, neighbour), grid))
    }
}
