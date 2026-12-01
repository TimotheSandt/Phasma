package com.phasma.launcher.screenstates

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

/** T-43 / T-48: the navigation engine drives [ScreenStateManager] (only writer of the stack) and tracks badges. */
class NavigationEngineTest {

    private val dao = FakeScreenStateDao()
    private val repository = ScreenStateRepository(dao)
    private val manager = ScreenStateManager(repository, MutableClock(Instant.ofEpochMilli(1_000)))
    private val engine = NavigationEngine(manager, repository)

    private fun seeded() = runBlocking {
        repository.save(ScreenState("f1", "F1"))
        repository.save(ScreenState("bourse", "Bourse"))
    }

    @Test
    fun `suspend, reactivate and dismiss go through the manager and its persisted stack`() = runBlocking {
        seeded()
        manager.activate("f1")
        assertTrue(engine.suspendActive() is TransitionResult.Applied)
        assertEquals(listOf("f1"), dao.getAllSuspendedOnce().map { it.screenStateId })

        manager.activate("bourse")
        assertTrue(engine.reactivate("f1") is TransitionResult.Applied)
        assertEquals("f1", manager.activeState.value?.id)
        assertEquals(listOf("bourse"), dao.getAllSuspendedOnce().map { it.screenStateId })

        assertTrue(engine.dismiss("bourse") is TransitionResult.Applied)
        assertTrue(dao.getAllSuspendedOnce().isEmpty())

        assertTrue(engine.quitActive() is TransitionResult.Applied)
        assertNull(manager.activeState.value)
        assertEquals(TransitionResult.Rejected(RejectionReason.NO_ACTIVE_STATE), engine.suspendActive())
    }

    @Test
    fun `an applied suspension asks the pager to go home`() = runBlocking {
        seeded()
        manager.activate("f1")
        val request = launch(start = CoroutineStart.UNDISPATCHED) {
            assertEquals(ScrollRequest(NavigationAxis.HOME, listOf("f1")), withTimeout(1_000) { engine.scrollRequests.first() })
        }
        engine.suspendActive()
        request.join()
    }

    @Test
    fun `a badge not seen yet survives a restart (suspended_states badgePending)`() = runBlocking {
        seeded()
        manager.activate("f1")
        manager.suspendActive()
        manager.command(EngineCommand.SetEventStillActive("f1", false))
        engine.start()
        withTimeout(5_000) { engine.suspendedPages.first { it.singleOrNull()?.eventStillActive == false } }
        manager.command(EngineCommand.SetEventStillActive("f1", true))
        withTimeout(5_000) { engine.badges.first { it == setOf("f1") } }
        withTimeout(5_000) { while (dao.getAllSuspendedOnce().none { it.badgePending }) kotlinx.coroutines.delay(10) }

        // Process restart: new manager and engine on the same database.
        val restartedManager = ScreenStateManager(repository, MutableClock(Instant.ofEpochMilli(2_000)))
        val restarted = NavigationEngine(restartedManager, repository)
        restarted.start()
        assertEquals(setOf("f1"), withTimeout(5_000) { restarted.badges.first { it.isNotEmpty() } })

        // Seen: cleared in the database too.
        restarted.onPageShown(-1, "f1")
        withTimeout(5_000) { while (dao.getAllSuspendedOnce().any { it.badgePending }) kotlinx.coroutines.delay(10) }
    }

    @Test
    fun `badge follows the stack and disappears once its page is shown`() = runBlocking {
        seeded()
        engine.onEngineState(manager.engineState.value)
        manager.activate("f1")
        manager.suspendActive()
        engine.onEngineState(manager.engineState.value)
        assertEquals(listOf("f1"), engine.suspendedPages.value.map { it.stateId })

        manager.command(EngineCommand.SetEventStillActive("f1", false))
        engine.onEngineState(manager.engineState.value)
        val raised = launch(start = CoroutineStart.UNDISPATCHED) {
            assertEquals("f1", withTimeout(1_000) { engine.badgeRaised.first() })
        }
        manager.command(EngineCommand.SetEventStillActive("f1", true))
        engine.onEngineState(manager.engineState.value)
        raised.join()
        assertEquals(setOf("f1"), engine.badges.value)

        engine.onPageShown(-1, "f1")
        assertEquals(emptySet<String>(), engine.badges.value)
        assertEquals(-1, engine.currentPageIndex.value)
    }

    @Test
    fun `the home request after a reactivation comes with the new left stack`() = runBlocking {
        seeded()
        engine.onEngineState(manager.engineState.value)
        manager.activate("f1")
        engine.suspendActive()
        engine.onEngineState(manager.engineState.value)
        assertEquals(listOf("f1"), engine.suspendedPages.value.map { it.stateId })

        val request = launch(start = CoroutineStart.UNDISPATCHED) {
            withTimeout(1_000) { engine.scrollRequests.first() }
            // The pager converts the target with this stack: it must already be the one after the reactivation.
            assertEquals(emptyList<String>(), engine.suspendedPages.value.map { it.stateId })
        }
        engine.reactivate("f1")
        request.join()
    }
}
