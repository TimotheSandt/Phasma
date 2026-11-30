package com.phasma.launcher.widgets

import org.junit.Assert.assertEquals
import org.junit.Test

class WidgetValuesCodecTest {

    @Test
    fun `round trip keeps null values and order`() {
        val values = linkedMapOf("status" to "active", "lap" to null, "gap" to "1.50")
        val json = WidgetValuesCodec.encode(values)
        assertEquals("""{"status":"active","lap":null,"gap":"1.50"}""", json)
        assertEquals(values, WidgetValuesCodec.decode(json))
    }

    @Test
    fun `corrupt json decodes to empty map`() {
        assertEquals(emptyMap<String, String?>(), WidgetValuesCodec.decode("{ not json"))
        assertEquals(emptyMap<String, String?>(), WidgetValuesCodec.decode(""))
    }
}
