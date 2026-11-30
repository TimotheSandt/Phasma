package com.phasma.launcher.widgets

import com.phasma.launcher.core.data.entity.WidgetEntity
import com.phasma.launcher.core.data.entity.WidgetType
import org.junit.Assert.assertEquals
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
    fun `cells follow the 70n - 30 dp rule and are clamped`() {
        assertEquals(1, SystemWidgetPlacement.cellsFor(0f, 4))
        assertEquals(1, SystemWidgetPlacement.cellsFor(40f, 4))
        assertEquals(2, SystemWidgetPlacement.cellsFor(41f, 4))
        assertEquals(4, SystemWidgetPlacement.cellsFor(250f, 4))
        assertEquals(4, SystemWidgetPlacement.cellsFor(1000f, 4))
    }

    @Test
    fun `first widget goes at the top of its page`() {
        val widget = SystemWidgetPlacement.newWidget(42, 1, emptyList(), 250f, 110f)
        assertEquals("system:42", widget.widgetId)
        assertEquals(WidgetType.SYSTEM, widget.type)
        assertEquals(42, widget.appWidgetId)
        assertEquals("home:1", widget.pageId)
        assertEquals(0f, widget.y)
        assertEquals(4, widget.width)
        assertEquals(2, widget.height)
    }

    @Test
    fun `next widget is stacked below the ones of the same page only`() {
        val existing = listOf(
            WidgetEntity(widgetId = "a", pageId = "home:0", y = 0f, height = 2),
            WidgetEntity(widgetId = "b", pageId = "home:0", y = 2f, height = 1),
            WidgetEntity(widgetId = "c", pageId = "home:2", y = 0f, height = 4),
        )
        val widget = SystemWidgetPlacement.newWidget(7, 0, existing, 40f, 40f)
        assertEquals(3f, widget.y)
    }

    @Test
    fun `widget stack never takes more than half of the page`() {
        assertEquals(400f, SystemWidgetPlacement.maxStackHeightDp(800f))
        assertEquals(0f, SystemWidgetPlacement.maxStackHeightDp(-10f))
    }

    @Test
    fun `display order keeps system widgets sorted top to bottom`() {
        val widgets = listOf(
            WidgetEntity(widgetId = "low", y = 3f),
            WidgetEntity(widgetId = "json", type = WidgetType.JSON, y = 0f),
            WidgetEntity(widgetId = "top", y = 0f),
        )
        assertEquals(
            listOf("top", "low"),
            SystemWidgetPlacement.displayOrder(widgets).map { it.widgetId },
        )
    }

    @Test
    fun `home stack mixes system and json widgets top to bottom, without sdk ones`() {
        val widgets = listOf(
            WidgetEntity(widgetId = "low", y = 3f),
            WidgetEntity(widgetId = "json", type = WidgetType.JSON, y = 2f),
            WidgetEntity(widgetId = "sdk", type = WidgetType.SDK, y = 1f),
            WidgetEntity(widgetId = "top", y = 0f),
        )
        assertEquals(
            listOf("top", "json", "low"),
            SystemWidgetPlacement.stackOrder(widgets).map { it.widgetId },
        )
    }
}
