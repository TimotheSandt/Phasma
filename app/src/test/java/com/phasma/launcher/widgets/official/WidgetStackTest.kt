package com.phasma.launcher.widgets.official

import com.phasma.launcher.widgets.OfficialCategory
import com.phasma.launcher.widgets.OfficialWidgetKind
import com.phasma.launcher.widgets.OfficialWidgets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** T-113, AC2: the widget stack. */
class WidgetStackTest {

    @Test
    fun `a new stack shows the weather, the next race and the agenda`() {
        assertEquals(
            listOf(OfficialWidgetKind.WEATHER, OfficialWidgetKind.F1_NEXT, OfficialWidgetKind.AGENDA),
            WidgetStack.children(emptyMap()),
        )
    }

    @Test
    fun `switches add and remove widgets, in the fixed order`() {
        val values = mapOf("stack.weather" to "false", "stack.battery" to "true", "stack.steps" to "true")
        assertEquals(
            listOf(OfficialWidgetKind.F1_NEXT, OfficialWidgetKind.AGENDA, OfficialWidgetKind.STEPS, OfficialWidgetKind.BATTERY),
            WidgetStack.children(values),
        )
        assertFalse(WidgetStack.CANDIDATES.any { it.first == OfficialWidgetKind.STACK })
    }

    @Test
    fun `the active state's categories come first, the rest keeps its order`() {
        val children = WidgetStack.children(emptyMap())
        assertEquals(children, WidgetStack.order(children, emptySet()))
        assertEquals(
            listOf(OfficialWidgetKind.F1_NEXT, OfficialWidgetKind.WEATHER, OfficialWidgetKind.AGENDA),
            WidgetStack.order(children, setOf(OfficialCategory.F1)),
        )
        assertEquals(
            listOf(OfficialWidgetKind.F1_NEXT, OfficialWidgetKind.AGENDA, OfficialWidgetKind.WEATHER),
            WidgetStack.order(children, setOf(OfficialCategory.AGENDA, OfficialCategory.F1)),
        )
    }

    @Test
    fun `rotation is 8 s by default, 15 s or by hand on choice, never an odd value`() {
        assertEquals(8_000L, WidgetStack.rotationMillis(emptyMap()))
        assertEquals(15_000L, WidgetStack.rotationMillis(mapOf(OfficialSettingsSpec.ROTATE to "15")))
        assertEquals(0L, WidgetStack.rotationMillis(mapOf(OfficialSettingsSpec.ROTATE to "0")))
        assertEquals(8_000L, WidgetStack.rotationMillis(mapOf(OfficialSettingsSpec.ROTATE to "1")))
    }

    @Test
    fun `each child keeps its own settings id`() {
        val id = OfficialWidgets.widgetIdFor(OfficialWidgetKind.STACK, "ab12cd34")
        assertEquals("official-stack-ab12cd34~weather", WidgetStack.childId(id, OfficialWidgetKind.WEATHER))
        assertEquals(OfficialWidgetKind.STACK, OfficialWidgets.kindOfId(id))
        assertNull(OfficialWidgets.kindOfId("json-weather-1"))
    }

    @Test
    fun `the settings list a switch per widget, on by default for the first three, and refuse an empty stack`() {
        val fields = OfficialSettingsSpec.fieldsFor(OfficialWidgetKind.STACK)
        val switches = fields.filterIsInstance<SettingField.Toggle>()
        assertEquals(WidgetStack.CANDIDATES.size, switches.size)
        assertEquals(listOf(true, true, true, false, false, false, false), switches.map { it.isOn(emptyMap()) })
        val off = WidgetStack.CANDIDATES.associate { WidgetStack.keyOf(it.first) to "false" }
        assertEquals("Gardez au moins un widget dans la pile", OfficialSettingsSpec.validate(OfficialWidgetKind.STACK, off))
        assertNull(OfficialSettingsSpec.validate(OfficialWidgetKind.STACK, emptyMap()))
        assertTrue(OfficialWidgetKind.STACK.configurable)
    }

    @Test
    fun `a switch on by default stores only false, one off by default only true`() {
        val onByDefault = SettingField.Toggle("a", "A", default = true)
        assertEquals(mapOf("a" to "false"), onByDefault.set(emptyMap(), false))
        assertEquals(emptyMap<String, String>(), onByDefault.set(mapOf("a" to "false"), true))
        val offByDefault = SettingField.Toggle("b", "B")
        assertEquals(mapOf("b" to "true"), offByDefault.set(emptyMap(), true))
        assertEquals(emptyMap<String, String>(), offByDefault.set(mapOf("b" to "true"), false))
        assertFalse(offByDefault.isOn(emptyMap()))
    }
}
