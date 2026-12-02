package com.phasma.launcher.launcher.categories

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** T-77: preview of a category tile, three large icons then smaller ones, the rest as "+N". */
class CategoryPreviewLayoutTest {

    private fun preview(count: Int, width: Float = 150f, height: Float = 130f) =
        CategoryPreviewLayout.layout(count, width, height)

    @Test
    fun `no app and no room give an empty preview`() {
        assertEquals(CategoryPreviewLayout.Preview(emptyList(), 0), preview(0))
        assertEquals(0, preview(5, width = 0f).rows.size)
    }

    @Test
    fun `up to three apps fill the first row, large, with no plus`() {
        val p = preview(2)
        assertEquals(1, p.rows.size)
        assertEquals(2, p.rows[0].count)
        assertEquals(0, p.overflow)
        // Three icons and two gaps take the whole width.
        assertEquals((150f - 2 * CategoryPreviewLayout.GAP_DP) / 3, p.rows[0].iconDp, 0.01f)
    }

    @Test
    fun `each next row is smaller and holds more icons, never below the minimum`() {
        val rows = preview(60).rows
        assertTrue(rows.size >= 3)
        assertEquals(3, rows[0].count)
        rows.zipWithNext().forEach { (a, b) ->
            assertTrue("${b.iconDp} < ${a.iconDp} or at the minimum", b.iconDp < a.iconDp || b.iconDp == CategoryPreviewLayout.MIN_ICON_DP)
            assertTrue(b.count >= a.count)
        }
        rows.forEach { assertTrue(it.iconDp >= CategoryPreviewLayout.MIN_ICON_DP) }
    }

    @Test
    fun `the rows never get taller than the area`() {
        listOf(1, 4, 12, 40, 300).forEach { count ->
            val rows = preview(count).rows
            val height = rows.sumOf { it.iconDp.toDouble() } + CategoryPreviewLayout.GAP_DP * (rows.size - 1)
            assertTrue("$count apps: $height", height <= 130.01)
        }
    }

    @Test
    fun `what does not fit is summed up in the last slot, and the total is kept`() {
        listOf(1, 3, 7, 20, 60, 300).forEach { count ->
            val p = preview(count)
            assertEquals("$count apps", count, p.shownIcons + p.overflow)
        }
        val many = preview(300)
        assertTrue(many.overflow > 1)
        assertEquals(0, preview(5).overflow)
    }

    @Test
    fun `a short area keeps one row, its last slot being the count`() {
        val p = preview(9, width = 150f, height = 20f)
        assertEquals(1, p.rows.size)
        assertEquals(20f, p.rows[0].iconDp, 0.01f)
        assertEquals(2, p.shownIcons)
        assertEquals(7, p.overflow)
    }
}
