package com.phasma.launcher.widgets

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PollingDecisionTest {

    private val minute = 60_000L

    @Test
    fun `inactive state always uses WorkManager`() {
        assertEquals(PollingMode.WORK_MANAGER, PollingDecision.decide(false, 5, null))
        assertEquals(PollingMode.WORK_MANAGER, PollingDecision.decide(false, 5, "wss://a/live"))
    }

    @Test
    fun `active state with a websocket url uses WebSocket`() {
        assertEquals(PollingMode.WEBSOCKET, PollingDecision.decide(true, 5, "wss://a/live"))
        assertEquals(PollingMode.WEBSOCKET, PollingDecision.decide(true, 0, "wss://a/live"))
    }

    @Test
    fun `active state with an event interval from 1 to 60 s uses the coroutine loop`() {
        assertEquals(PollingMode.COROUTINE, PollingDecision.decide(true, 1, null))
        assertEquals(PollingMode.COROUTINE, PollingDecision.decide(true, 60, null))
        assertEquals(PollingMode.COROUTINE, PollingDecision.decide(true, 5, "  "))
    }

    @Test
    fun `active state without a valid event interval stays on WorkManager`() {
        assertEquals(PollingMode.WORK_MANAGER, PollingDecision.decide(true, 0, null))
        assertEquals(PollingMode.WORK_MANAGER, PollingDecision.decide(true, 61, null))
        assertEquals(PollingMode.WORK_MANAGER, PollingDecision.decide(true, -5, null))
    }

    @Test
    fun `websocket target keeps the coroutine loop as its fallback`() {
        val api = ApiConfig(url = "https://a/x", eventIntervalSec = 10, webSocketUrl = "wss://a/live")
        assertEquals(
            WebSocketTarget("w", fallback = EventPollingTarget("w", 10)),
            PollingDecision.eventTarget("w", stateActive = true, api = api),
        )
    }

    @Test
    fun `websocket target without a valid interval falls back to standby`() {
        val api = ApiConfig(url = "https://a/x", webSocketUrl = "wss://a/live")
        assertEquals(WebSocketTarget("w", fallback = null), PollingDecision.eventTarget("w", true, api))
        assertEquals(WebSocketTarget("w", fallback = null), PollingDecision.eventTarget("w", true, api.copy(eventIntervalSec = 0)))
        assertNull(PollingDecision.eventTarget("w", stateActive = false, api = api))
    }

    @Test
    fun `no event target when inactive or without a valid interval`() {
        val api = ApiConfig(url = "https://a/x", eventIntervalSec = 5)
        assertEquals(EventPollingTarget("w", 5), PollingDecision.eventTarget("w", true, api))
        assertNull(PollingDecision.eventTarget("w", stateActive = false, api = api))
        assertNull(PollingDecision.eventTarget("w", true, api.copy(eventIntervalSec = 0)))
    }

    @Test
    fun `a widget without a declared event interval stays on WorkManager while the state is active`() {
        assertNull(PollingDecision.eventTarget("w", true, ApiConfig(url = "https://a")))
        assertNull(
            PollingDecision.eventTarget("w", true, JsonWidgetParser().parse(
                """{ "id": "w", "label": "L", "api": { "url": "https://a" },
                  "fields": [ { "id": "f", "jsonPath": "${'$'}.f", "label": "F" } ] }""",
            ).api),
        )
    }

    @Test
    fun `fallback target follows the declared event interval only`() {
        val api = ApiConfig(url = "https://a/x", webSocketUrl = "wss://a/live")
        assertEquals(EventPollingTarget("w", 7), PollingDecision.fallbackTarget("w", api.copy(eventIntervalSec = 7)))
        assertNull(PollingDecision.fallbackTarget("w", api))
        assertNull(PollingDecision.fallbackTarget("w", api.copy(eventIntervalSec = 61)))
    }

    @Test
    fun `standby interval is at least 15 min`() {
        assertEquals(15 * minute, PollingDecision.standbyIntervalMillis(30))
        assertEquals(15 * minute, PollingDecision.standbyIntervalMillis(300))
        assertEquals(15 * minute, PollingDecision.standbyIntervalMillis(0))
        assertEquals(60 * minute, PollingDecision.standbyIntervalMillis(3600))
    }

    @Test
    fun `never attempted or attempt in the future is due`() {
        assertTrue(PollingDecision.isStandbyDue(0L, 3600, now = 10 * minute))
        assertTrue(PollingDecision.isStandbyDue(20 * minute, 3600, now = 10 * minute))
    }

    @Test
    fun `a short interval is due only after 15 min, minus the slack`() {
        val last = 100 * minute
        assertFalse(PollingDecision.isStandbyDue(last, 60, now = last + 5 * minute))
        assertFalse(PollingDecision.isStandbyDue(last, 60, now = last + 10 * minute - 1))
        assertTrue(PollingDecision.isStandbyDue(last, 60, now = last + 10 * minute))
        assertTrue(PollingDecision.isStandbyDue(last, 900, now = last + 15 * minute))
    }

    @Test
    fun `a long interval skips the periodic runs in between`() {
        val last = 100 * minute
        assertFalse(PollingDecision.isStandbyDue(last, 3600, now = last + 30 * minute))
        assertFalse(PollingDecision.isStandbyDue(last, 3600, now = last + 45 * minute))
        assertTrue(PollingDecision.isStandbyDue(last, 3600, now = last + 58 * minute))
    }
}
