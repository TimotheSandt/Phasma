package com.phasma.launcher.widgets

import com.phasma.launcher.core.data.entity.WidgetEntity
import com.phasma.launcher.core.data.entity.WidgetType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Test

class AddWidgetFlowTest {

    private val never: () -> Boolean = { fail("should not be queried"); false }

    @Test
    fun `cancelled pick cancels without querying anything`() {
        assertEquals(
            AddWidgetNext.CANCEL,
            AddWidgetFlow.afterPick(false, never, never, never, never),
        )
    }

    @Test
    fun `widget bound by the picker goes to configure or commit`() {
        assertEquals(
            AddWidgetNext.CONFIGURE,
            AddWidgetFlow.afterPick(true, { true }, never, never, { true }),
        )
        assertEquals(
            AddWidgetNext.COMMIT,
            AddWidgetFlow.afterPick(true, { true }, never, never, { false }),
        )
    }

    @Test
    fun `unbound widget without provider is cancelled`() {
        assertEquals(
            AddWidgetNext.CANCEL,
            AddWidgetFlow.afterPick(true, { false }, { false }, never, never),
        )
    }

    @Test
    fun `silent bind success skips the permission dialog`() {
        assertEquals(
            AddWidgetNext.COMMIT,
            AddWidgetFlow.afterPick(true, { false }, { true }, { true }, { false }),
        )
    }

    @Test
    fun `refused silent bind asks the user`() {
        assertEquals(
            AddWidgetNext.BIND,
            AddWidgetFlow.afterPick(true, { false }, { true }, { false }, never),
        )
    }

    @Test
    fun `bind dialog result`() {
        assertEquals(AddWidgetNext.CANCEL, AddWidgetFlow.afterBind(false, never))
        assertEquals(AddWidgetNext.CONFIGURE, AddWidgetFlow.afterBind(true) { true })
        assertEquals(AddWidgetNext.COMMIT, AddWidgetFlow.afterBind(true) { false })
    }

    @Test
    fun `configure result`() {
        assertEquals(AddWidgetNext.COMMIT, AddWidgetFlow.afterConfigure(true))
        assertEquals(AddWidgetNext.CANCEL, AddWidgetFlow.afterConfigure(false))
    }

    @Test
    fun `configuration that cannot start keeps the widget only if configuration is optional`() {
        assertEquals(AddWidgetNext.COMMIT, AddWidgetFlow.afterConfigureLaunchFailed(true))
        assertEquals(AddWidgetNext.CANCEL, AddWidgetFlow.afterConfigureLaunchFailed(false))
    }
}

class SystemWidgetPlacementTest {

    @Test
    fun `cells follow the 70n - 30 dp rule, none when more than the grid`() {
        assertEquals(1, SystemWidgetPlacement.cellsFor(0f, 4))
        assertEquals(1, SystemWidgetPlacement.cellsFor(40f, 4))
        assertEquals(2, SystemWidgetPlacement.cellsFor(41f, 4))
        assertEquals(4, SystemWidgetPlacement.cellsFor(250f, 4))
        assertEquals(null, SystemWidgetPlacement.cellsFor(251f, 4))
        assertEquals(null, SystemWidgetPlacement.cellsFor(1000f, 4))
    }

    private val grid = GridSize(4, 5)

    @Test
    fun `first widget goes at the top of its page`() {
        val widget = SystemWidgetPlacement.newWidget(42, 1, emptyList(), 250f, 110f, grid)!!
        assertEquals("system:42", widget.widgetId)
        assertEquals(WidgetType.SYSTEM, widget.type)
        assertEquals(42, widget.appWidgetId)
        assertEquals("home:1", widget.pageId)
        assertEquals(0f, widget.x)
        assertEquals(0f, widget.y)
        assertEquals(4, widget.width)
        assertEquals(2, widget.height)
    }

    @Test
    fun `next widget takes the first free area of the same page only`() {
        val existing = listOf(
            WidgetEntity(widgetId = "a", pageId = "home:0", x = 0f, y = 0f, width = 2, height = 2),
            WidgetEntity(widgetId = "b", pageId = "home:0", x = 2f, y = 0f, width = 2, height = 1),
            WidgetEntity(widgetId = "c", pageId = "home:2", x = 0f, y = 0f, width = 4, height = 5),
        )
        val widget = SystemWidgetPlacement.newWidget(7, 0, existing, 110f, 40f, grid)!!
        assertEquals(2f, widget.x)
        assertEquals(1f, widget.y)
        assertEquals(2, widget.width)
        assertEquals(1, widget.height)
    }

    @Test
    fun `a minimum size larger than the grid is refused, not shrunk`() {
        // 400 dp needs 7 cells by the Android rule, 5 rows of 80 dp: more than a 4-row grid.
        assertEquals(null, SystemWidgetPlacement.newWidget(1, 0, emptyList(), 110f, 400f, GridSize(4, 4)))
        assertEquals(null, SystemWidgetPlacement.newWidget(1, 0, emptyList(), 400f, 110f, GridSize(4, 4)))
        // Fits exactly: still accepted.
        assertEquals(4, SystemWidgetPlacement.newWidget(1, 0, emptyList(), 110f, 250f, GridSize(4, 4))!!.height)
    }

    @Test
    fun `no widget when the page has no free area for it`() {
        val full = listOf(WidgetEntity(widgetId = "a", pageId = "home:0", width = 4, height = 5))
        assertNull(SystemWidgetPlacement.newWidget(7, 0, full, 40f, 40f, grid))
    }

    @Test
    fun `provider bigger than the grid is refused (no longer clamped to it)`() {
        assertEquals(null, SystemWidgetPlacement.newWidget(1, 0, emptyList(), 1000f, 1000f, GridSize(4, 3)))
    }

    @Test
    fun `home grid draws system and json widgets, not sdk ones`() {
        val widgets = listOf(
            WidgetEntity(widgetId = "low", y = 3f),
            WidgetEntity(widgetId = "json", type = WidgetType.JSON, y = 2f),
            WidgetEntity(widgetId = "sdk", type = WidgetType.SDK, y = 1f),
        )
        assertEquals(listOf("low", "json"), SystemWidgetPlacement.drawable(widgets).map { it.widgetId })
    }
}
