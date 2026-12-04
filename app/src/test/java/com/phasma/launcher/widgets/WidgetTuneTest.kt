package com.phasma.launcher.widgets

import androidx.compose.ui.unit.dp
import com.phasma.launcher.core.theme.WidgetCardStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** T-115: the in-place widget sheet (SW2) and the picker previews (SW1). */
class WidgetTuneTest {

    private val grid = GridSize(4, 6)

    @Test
    fun `sizes are the widget's own, else the generic ones, within its limits and the grid, smallest first`() {
        assertEquals(listOf(2 to 1, 2 to 2, 4 to 2), WidgetTune.sizes(listOf(4 to 2, 2 to 2, 2 to 1, 2 to 2), SpanLimits(), grid))
        assertEquals(listOf(2 to 2, 3 to 2, 4 to 2, 4 to 3), WidgetTune.sizes(null, SpanLimits(minWidth = 2, minHeight = 2), grid))
        assertEquals(listOf(1 to 1, 2 to 1, 4 to 1), WidgetTune.sizes(null, SpanLimits(), GridSize(4, 1)))
        assertEquals(listOf(1 to 1, 2 to 2), WidgetTune.sizes(null, SpanLimits(square = true), grid))
    }

    @Test
    fun `a larger size keeps the top-left cell, moving back only as far as the grid needs`() {
        assertEquals(GridRect(0, 1, 4, 2), WidgetTune.target(GridRect(2, 1, 2, 2), 4 to 2, grid))
        assertEquals(GridRect(1, 3, 2, 3), WidgetTune.target(GridRect(1, 4, 2, 2), 2 to 3, grid))
        assertEquals(GridRect(1, 4, 1, 1), WidgetTune.target(GridRect(1, 4, 2, 2), 1 to 1, grid))
    }

    @Test
    fun `a size is free when it fits the grid and covers nothing`() {
        val others = listOf(GridRect(0, 3, 2, 1))
        assertTrue(WidgetTune.isFree(GridRect(0, 0, 4, 3), others, grid))
        assertFalse(WidgetTune.isFree(GridRect(0, 2, 4, 2), others, grid))
        assertFalse(WidgetTune.isFree(GridRect(3, 0, 2, 1), emptyList(), grid))
    }

    @Test
    fun `an official widget may keep a look of its own`() {
        assertEquals(WidgetCardStyle.GLASS, WidgetTune.lookOf(mapOf("look" to "GLASS")))
        assertNull(WidgetTune.lookOf(mapOf("look" to "NEON")))
        assertNull(WidgetTune.lookOf(null))
    }

    @Test
    fun `previews take the widget's cells, never taller than the limit`() {
        assertEquals(168.dp to 84.dp, WidgetPreviewSize.of(336.dp, 2, 1))
        assertEquals(336.dp to 168.dp, WidgetPreviewSize.of(336.dp, 4, 2))
        val (w, h) = WidgetPreviewSize.of(336.dp, 4, 3, maxHeight = 126.dp)
        assertEquals(126f, h.value, 0.01f)
        assertEquals(168f, w.value, 0.01f)
        assertEquals("preview-weather", WidgetPreviewSize.previewId(OfficialWidgetKind.WEATHER))
    }
}
