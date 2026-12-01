package com.phasma.launcher.widgets

import com.phasma.launcher.core.data.entity.HomeAppEntity
import com.phasma.launcher.core.data.entity.WidgetEntity
import com.phasma.launcher.core.data.entity.WidgetType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OfficialWidgetsTest {

    private val grid = GridSize(4, 5)

    @Test
    fun `kind is read back from the widget id`() {
        val id = OfficialWidgets.widgetIdFor(OfficialWidgetKind.F1_LIVE, random = "abcd1234")
        assertEquals("official-f1-abcd1234", id)
        assertEquals(OfficialWidgetKind.F1_LIVE, OfficialWidgets.kindOf(WidgetEntity(id, type = WidgetType.OFFICIAL)))
        assertTrue(OfficialWidgets.widgetIdFor(OfficialWidgetKind.F1_LIVE).startsWith("official-f1-"))
        // Unknown kind (newer version) or another type: not an official widget of this version.
        assertNull(OfficialWidgets.kindOf(WidgetEntity("official-meteo-1", type = WidgetType.OFFICIAL)))
        assertNull(OfficialWidgets.kindOf(WidgetEntity(id, type = WidgetType.JSON)))
    }

    @Test
    fun `new F1 widget takes 4 x 3 on an empty page`() {
        val widget = OfficialWidgets.newWidget(OfficialWidgetKind.F1_LIVE, 1, emptyList(), grid, widgetId = "official-f1-x")!!
        assertEquals(WidgetEntity("official-f1-x", WidgetType.OFFICIAL, pageId = SystemWidgetPlacement.pageIdFor(1), width = 4, height = 3), widget)
        assertEquals(-1, widget.appWidgetId)
    }

    @Test
    fun `a favorite is placed at its stored size first, then at the smaller official sizes (revue #66)`() {
        val small = OfficialWidgets.newWidget(OfficialWidgetKind.F1_LIVE, 0, emptyList(), grid, preferred = 2 to 2)!!
        assertEquals(GridRect(0, 0, 2, 2), WidgetGrid.rectOf(small))
        assertEquals(listOf(2 to 2), OfficialWidgets.sizes(OfficialWidgetKind.F1_LIVE, 2 to 2, grid))
        assertEquals(listOf(4 to 3, 4 to 2, 3 to 2, 2 to 2), OfficialWidgets.sizes(OfficialWidgetKind.F1_LIVE, 4 to 3, grid))
        assertEquals(listOf(4 to 5, 4 to 3, 4 to 2, 3 to 2, 2 to 2), OfficialWidgets.sizes(OfficialWidgetKind.F1_LIVE, 9 to 9, grid))
        assertEquals(OfficialWidgetKind.F1_LIVE.sizes, OfficialWidgets.sizes(OfficialWidgetKind.F1_LIVE, null, grid))
        // Stored size taken: the smaller official sizes are tried.
        val page = SystemWidgetPlacement.pageIdFor(0)
        val busy = listOf(WidgetEntity("w", WidgetType.JSON, pageId = page, x = 0f, y = 0f, width = 4, height = 3))
        val fallback = OfficialWidgets.newWidget(OfficialWidgetKind.F1_LIVE, 0, busy, grid, preferred = 4 to 3)!!
        assertEquals(GridRect(0, 3, 4, 2), WidgetGrid.rectOf(fallback))
        val full = listOf(WidgetEntity("w", WidgetType.JSON, pageId = page, x = 0f, y = 0f, width = 4, height = 4))
        assertNull(OfficialWidgets.newWidget(OfficialWidgetKind.F1_LIVE, 0, full, grid, preferred = 3 to 2))
    }

    @Test
    fun `smaller sizes are tried when the page is busy, null when nothing fits`() {
        val page = SystemWidgetPlacement.pageIdFor(0)
        val existing = listOf(WidgetEntity("w1", WidgetType.JSON, pageId = page, x = 0f, y = 0f, width = 4, height = 3))
        val widget = OfficialWidgets.newWidget(OfficialWidgetKind.F1_LIVE, 0, existing, grid)!!
        assertEquals(GridRect(0, 3, 4, 2), WidgetGrid.rectOf(widget))

        val app = HomeAppEntity(page = 0, packageName = "p", className = "c", cellX = 0, cellY = 3)
        val squeezed = OfficialWidgets.newWidget(OfficialWidgetKind.F1_LIVE, 0, existing, grid, listOf(app))!!
        assertEquals(GridRect(1, 3, 3, 2), WidgetGrid.rectOf(squeezed))

        val full = listOf(WidgetEntity("w2", WidgetType.SYSTEM, pageId = page, width = 4, height = 5))
        assertNull(OfficialWidgets.newWidget(OfficialWidgetKind.F1_LIVE, 0, full, grid))
    }

    @Test
    fun `official widgets are drawn on the home grid, SDK ones still not`() {
        val widgets = listOf(
            WidgetEntity("a", WidgetType.OFFICIAL),
            WidgetEntity("b", WidgetType.SDK),
            WidgetEntity("c", WidgetType.JSON),
            WidgetEntity("d", WidgetType.UNKNOWN), // written by a newer version: ignored
        )
        assertEquals(listOf("a", "c"), SystemWidgetPlacement.drawable(widgets).map { it.widgetId })
    }
}
