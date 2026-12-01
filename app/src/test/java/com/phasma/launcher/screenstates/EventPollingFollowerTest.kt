package com.phasma.launcher.screenstates

import com.phasma.launcher.widgets.CountingWakeLocks
import com.phasma.launcher.widgets.EventPollingLoop
import com.phasma.launcher.widgets.EventPollingTarget
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Event polling follows the active Screen State and stops when it is no longer active (T-53, T-56). */
@OptIn(ExperimentalCoroutinesApi::class)
class EventPollingFollowerTest {

    private val active = MutableStateFlow<ScreenState?>(null)
    private val wakeLocks = CountingWakeLocks()
    private val refreshed = mutableListOf<String>()
    private val resolved = mutableListOf<String>()

    /** Every widget of a state polls every 5 s, except "ws0" (no valid interval: stays on WorkManager). */
    private val follower = EventPollingFollower(
        activeState = active,
        resolveTargets = { state ->
            resolved += state.id
            state.widgetIds.filter { it != "ws0" }.map { EventPollingTarget(it, 5) }
        },
        loop = EventPollingLoop(wakeLocks) { refreshed += it }.apply {
            warn = { _, _ -> }
            debug = {}
        },
    ).apply { warn = { _, _ -> } }

    private val match = ScreenState(id = "match", name = "Match", widgetIds = listOf("score", "ws0"))
    private val meeting = ScreenState(id = "meeting", name = "Réunion", widgetIds = listOf("agenda"))

    private fun TestScope.start() = launch { follower.follow() }.also { runCurrent() }

    @Test
    fun `nothing runs without an active state`() = runTest {
        val job = start()
        advanceTimeBy(60_000)
        assertTrue(refreshed.isEmpty())
        assertTrue(wakeLocks.created.isEmpty())
        job.cancel()
    }

    @Test
    fun `active state polls its widgets until it ends, then releases the wake lock`() = runTest {
        val job = start()
        active.value = match
        runCurrent()
        advanceTimeBy(10_001)
        assertEquals(listOf("score", "score", "score"), refreshed)
        assertTrue(wakeLocks.anyHeld)

        active.value = null // suspended or deactivated: the manager publishes no active state
        runCurrent()
        assertFalse(wakeLocks.anyHeld)
        advanceTimeBy(60_000)
        assertEquals(3, refreshed.size)
        job.cancel()
    }

    @Test
    fun `a replacing state stops the previous loop and starts its own`() = runTest {
        val job = start()
        active.value = match
        runCurrent()
        advanceTimeBy(5_001)
        active.value = meeting
        runCurrent()
        advanceTimeBy(5_001)
        assertEquals(listOf("score", "score", "agenda", "agenda"), refreshed)
        assertEquals(listOf(false, true), wakeLocks.created.map { it.held })
        job.cancel()
        runCurrent()
        assertFalse(wakeLocks.anyHeld)
    }

    @Test
    fun `an edited name does not restart the loop, a new widget list does`() = runTest {
        val job = start()
        active.value = match
        runCurrent()
        active.value = match.copy(name = "Match renommé")
        runCurrent()
        assertEquals(listOf("match"), resolved)
        active.value = match.copy(widgetIds = listOf("score", "table"))
        runCurrent()
        assertEquals(listOf("match", "match"), resolved)
        job.cancel()
    }

    @Test
    fun `a state without widgets starts nothing`() = runTest {
        val job = start()
        active.value = ScreenState(id = "empty", name = "Vide")
        advanceTimeBy(10_000)
        assertTrue(resolved.isEmpty())
        assertTrue(wakeLocks.created.isEmpty())
        job.cancel()
    }

    @Test
    fun `a failing resolution waits for the next state`() = runTest {
        var fail = true
        val failingFollower = EventPollingFollower(
            activeState = active,
            resolveTargets = { state ->
                if (fail) error("db") else state.widgetIds.map { EventPollingTarget(it, 5) }
            },
            loop = EventPollingLoop(wakeLocks) { refreshed += it }.apply { debug = {} },
        ).apply { warn = { _, _ -> } }
        val job = launch { failingFollower.follow() }
        active.value = match
        advanceTimeBy(10_000)
        assertTrue(refreshed.isEmpty())
        fail = false
        active.value = meeting
        runCurrent()
        assertEquals(listOf("agenda"), refreshed)
        job.cancel()
    }
}
