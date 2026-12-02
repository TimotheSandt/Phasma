package com.phasma.launcher.aod

import com.phasma.launcher.core.data.entity.WidgetEntity
import com.phasma.launcher.core.data.entity.WidgetType
import org.junit.Assert.assertEquals
import org.junit.Test

class AodWidgetChoiceTest {

    private val homeIndex: (String) -> Int? = { it.removePrefix("home:").takeIf { s -> s != it }?.toIntOrNull() }

    private fun json(id: String, page: String = "home:0", x: Float = 0f, y: Float = 0f) =
        WidgetEntity(id, type = WidgetType.JSON, pageId = page, x = x, y = y)

    private fun choose(stateName: String? = null, stateIds: List<String> = emptyList(), widgets: List<WidgetEntity>) =
        AodWidgetChoice.choose(stateName, stateIds, widgets, homeIndex)

    @Test
    fun `the Screen State's widgets come first, in its order, two at most`() {
        val widgets = listOf(json("a"), json("b"), json("c"), json("home1", y = 0f))
        val pick = choose("F1", listOf("c", "a", "b"), widgets)
        assertEquals(AodWidgetPick("F1", listOf("c", "a"), AodWidgetOrigin.SCREEN_STATE), pick)
    }

    @Test
    fun `missing, duplicate or non-JSON state widgets are skipped`() {
        val widgets = listOf(
            json("a"),
            WidgetEntity("sys", type = WidgetType.SYSTEM, pageId = "home:0"),
            WidgetEntity("sdk", type = WidgetType.SDK, pageId = "home:0"),
            json("b"),
        )
        val pick = choose("S", listOf("gone", "sys", "a", "a", "sdk", "b"), widgets)
        assertEquals(listOf("a", "b"), pick.widgetIds)
    }

    @Test
    fun `without state widgets, the first two home JSON widgets in reading order`() {
        val widgets = listOf(
            json("p1", page = "home:1"),
            json("p0-bottom", y = 3f),
            json("p0-top-right", x = 2f),
            json("p0-top-left", x = 0f),
            json("state-only", page = "state:x"),
            WidgetEntity("sys", type = WidgetType.SYSTEM, pageId = "home:0"),
        )
        assertEquals(AodWidgetPick(null, listOf("p0-top-left", "p0-top-right"), AodWidgetOrigin.HOME), choose(widgets = widgets))
        // A state without JSON widgets keeps its name, the home widgets are shown.
        val pick = choose("Bourse", listOf("sys"), widgets)
        assertEquals(AodWidgetPick("Bourse", listOf("p0-top-left", "p0-top-right"), AodWidgetOrigin.HOME), pick)
    }

    @Test
    fun `pages are ordered as numbers and ties broken by id`() {
        val widgets = listOf(json("ten", page = "home:10"), json("two", page = "home:2"), json("b", page = "home:2"))
        assertEquals(listOf("b", "two"), choose(widgets = widgets).widgetIds)
        assertEquals(listOf("ten"), choose(widgets = listOf(json("ten", page = "home:10"))).widgetIds)
    }

    @Test
    fun `nothing to show`() {
        assertEquals(AodWidgetPick(null, emptyList(), AodWidgetOrigin.NONE), choose(widgets = emptyList()))
        assertEquals(
            AodWidgetOrigin.NONE,
            choose(widgets = listOf(WidgetEntity("sys", type = WidgetType.SYSTEM, pageId = "home:0"))).origin,
        )
    }
}
