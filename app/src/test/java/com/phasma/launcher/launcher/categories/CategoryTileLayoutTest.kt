package com.phasma.launcher.launcher.categories

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** T-85: three large apps, then the rest in the fourth cell of a category tile. */
class CategoryTileLayoutTest {

    @Test
    fun `up to four apps are all large icons, no rest cell`() {
        assertEquals(CategoryTileLayout.Tile(0, 0, 0), CategoryTileLayout.of(0))
        assertEquals(CategoryTileLayout.Tile(2, 0, 0), CategoryTileLayout.of(2))
        assertEquals(CategoryTileLayout.Tile(4, 0, 0), CategoryTileLayout.of(4))
        assertFalse(CategoryTileLayout.of(4).hasRest)
    }

    @Test
    fun `from five apps, three large ones and the rest as small icons, plus N when they do not fit`() {
        assertEquals(CategoryTileLayout.Tile(3, 2, 0), CategoryTileLayout.of(5))
        assertEquals(CategoryTileLayout.Tile(3, 4, 0), CategoryTileLayout.of(7))
        assertEquals(CategoryTileLayout.Tile(3, 3, 2), CategoryTileLayout.of(8))
        assertTrue(CategoryTileLayout.of(8).hasRest)
    }

    @Test
    fun `every app is counted once`() {
        (0..40).forEach { n ->
            val tile = CategoryTileLayout.of(n)
            assertEquals(n, tile.large + tile.restIcons + tile.restMore)
        }
    }
}
