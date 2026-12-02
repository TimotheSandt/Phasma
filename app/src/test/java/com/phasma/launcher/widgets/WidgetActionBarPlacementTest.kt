package com.phasma.launcher.widgets

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** T-84: the icons of a selected widget go right under it, or above it near the bottom of the page. */
class WidgetActionBarPlacementTest {

    private val grid = GridSize(4, 6)

    @Test
    fun `under the widget, above it when it ends on one of the last two rows`() {
        assertFalse(WidgetActionBarPlacement.above(GridRect(0, 0, 2, 2), grid))
        assertFalse(WidgetActionBarPlacement.above(GridRect(0, 2, 2, 2), grid))
        assertTrue(WidgetActionBarPlacement.above(GridRect(0, 3, 2, 2), grid))
        assertTrue(WidgetActionBarPlacement.above(GridRect(0, 4, 4, 2), grid))
    }

    @Test
    fun `a widget as tall as the page keeps the icons under its top`() {
        assertFalse(WidgetActionBarPlacement.above(GridRect(0, 0, 4, 6), grid))
    }
}
