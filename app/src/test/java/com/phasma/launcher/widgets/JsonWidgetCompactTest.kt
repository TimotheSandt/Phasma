package com.phasma.launcher.widgets

import org.junit.Assert.assertEquals
import org.junit.Test

class JsonWidgetCompactTest {

    private fun config(layouts: LayoutConfig?) = ApiWidgetConfig(
        id = "w",
        label = "W",
        api = ApiConfig(url = "https://example.org"),
        fields = listOf("a", "b", "c").map { FieldConfig(it, "$.${it}", it.uppercase()) },
        layouts = layouts,
    )

    @Test
    fun `compact fields come from layouts compact, unknown ids skipped`() {
        assertEquals(listOf("c", "a"), JsonWidgetCompact.fieldIds(config(LayoutConfig(compact = listOf("c", "zz", "a", "c")))))
    }

    @Test
    fun `without a usable compact layout the first two shown fields are used`() {
        assertEquals(listOf("a", "b"), JsonWidgetCompact.fieldIds(config(null)))
        assertEquals(listOf("c", "b"), JsonWidgetCompact.fieldIds(config(LayoutConfig(compact = listOf("zz"), full = listOf("c", "b", "a")))))
    }

    @Test
    fun `the compact config draws only the compact fields`() {
        val rows = JsonWidgetDisplay.rows(
            JsonWidgetCompact.compactConfig(config(LayoutConfig(compact = listOf("b")))),
            mapOf("a" to "1", "b" to "2"),
        )
        assertEquals(listOf("B" to "2"), rows.map { it.label to it.value })
    }
}
