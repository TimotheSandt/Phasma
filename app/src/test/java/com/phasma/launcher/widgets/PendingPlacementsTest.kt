package com.phasma.launcher.widgets

import org.junit.Assert.assertEquals
import org.junit.Test

class PendingPlacementsTest {

    private val r1 = GridRect(0, 0, 1, 1)
    private val r2 = GridRect(1, 0, 1, 1)
    private val pending = PendingPlacements(mutableMapOf())

    @Test
    fun `failure of a lone request brings the widget back`() {
        val token = pending.put("a", r1)
        pending.failed("a", token)
        assertEquals(emptyMap<String, GridRect>(), pending.areas())
    }

    @Test
    fun `failure of an older request keeps the newer one`() {
        val first = pending.put("a", r1)
        pending.put("a", r2)
        pending.failed("a", first)
        assertEquals(mapOf("a" to r2), pending.areas())
    }

    @Test
    fun `tokens are unique`() {
        val tokens = listOf(pending.put("a", r1), pending.put("b", r1), pending.put("a", r2))
        assertEquals(3, tokens.toSet().size)
    }

    @Test
    fun `confirmed or removed widgets leave the pending list`() {
        pending.put("a", r1)
        pending.put("b", r2)
        pending.put("c", r2)
        pending.confirm(mapOf("a" to r1, "b" to r1)) // a confirmed, b not yet, c removed
        assertEquals(mapOf("b" to r2), pending.areas())
    }
}
