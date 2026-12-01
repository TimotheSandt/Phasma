package com.phasma.launcher.widgets.sdk

import org.junit.Assert.assertEquals
import org.junit.Test

class SdkReplyFieldsTest {

    @Test
    fun `null values become empty, blank keys are dropped`() {
        assertEquals(mapOf("a" to "", "b" to "x"), SdkReplyFields.sanitize(mapOf("a" to null, " " to "y", "b" to "x")))
    }

    @Test
    fun `keys and values are truncated`() {
        val out = SdkReplyFields.sanitize(mapOf("k".repeat(100) to "v".repeat(1_000)))
        val (key, value) = out.entries.single()
        assertEquals(SdkWidgetContract.MAX_KEY_LENGTH, key.length)
        assertEquals(SdkWidgetContract.MAX_VALUE_LENGTH, value.length)
    }

    @Test
    fun `at most MAX_FIELDS fields, first keys in sorted order`() {
        val raw = (0 until 50).associate { "f%02d".format(it) to "$it" }
        val out = SdkReplyFields.sanitize(raw)
        assertEquals(SdkWidgetContract.MAX_FIELDS, out.size)
        assertEquals("f00", out.keys.first())
        assertEquals("f31", out.keys.last())
    }
}
