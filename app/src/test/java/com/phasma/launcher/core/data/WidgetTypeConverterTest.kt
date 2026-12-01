package com.phasma.launcher.core.data

import com.phasma.launcher.core.data.entity.WidgetType
import org.junit.Assert.assertEquals
import org.junit.Test

class WidgetTypeConverterTest {

    private val converter = WidgetTypeConverter()

    @Test
    fun `known types round trip by name`() {
        WidgetType.entries.filter { it != WidgetType.UNKNOWN }.forEach { type ->
            assertEquals(type, converter.toType(converter.fromType(type)))
        }
        assertEquals("OFFICIAL", converter.fromType(WidgetType.OFFICIAL))
    }

    @Test
    fun `a type written by a newer version is read as UNKNOWN instead of failing the page`() {
        assertEquals(WidgetType.UNKNOWN, converter.toType("HOLOGRAM"))
        assertEquals(WidgetType.UNKNOWN, converter.toType(""))
    }
}
