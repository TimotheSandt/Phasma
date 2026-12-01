package com.phasma.launcher.screenstates

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

/** T-41 manager and T-52 persistence of the left stack, on an in-memory DAO. */
class ScreenStateManagerTest {

    private val dao = FakeScreenStateDao()
    private val clock = MutableClock(Instant.ofEpochMilli(1_000))
    private val repository = ScreenStateRepository(dao)
    private fun newManager() = ScreenStateManager(repository, clock)

    private val f1 = ScreenState("f1", "F1", StateTrigger.Api(ApiCondition("w", "status", "eq", "on")), priority = 2)
    private val bourse = ScreenState("bourse", "Bourse")

    private fun seed() = runBlocking {
        repository.save(f1)
        repository.save(bourse)
    }

    @Test
    fun `activate publishes the configuration, deactivate clears it`() = runBlocking {
        seed()
        val manager = newManager()
        assertTrue(manager.activate("f1") is TransitionResult.Applied)
        assertEquals(f1, manager.activeState.value)
        assertEquals(ActivationSource.USER, manager.engineState.value.active?.source)
        manager.deactivate(DeactivationReason.MANUAL)
        assertNull(manager.activeState.value)
    }

    @Test
    fun `unknown state and refused transitions return a rejection`() = runBlocking {
        seed()
        val manager = newManager()
        assertEquals(TransitionResult.Rejected(RejectionReason.UNKNOWN_STATE), manager.activate("nope"))
        assertEquals(TransitionResult.Rejected(RejectionReason.UNKNOWN_STATE), manager.resume("nope"))
        assertEquals(TransitionResult.Rejected(RejectionReason.NO_ACTIVE_STATE), manager.suspendActive())
    }

    @Test
    fun `suspended stack is persisted in order and survives a restart`() = runBlocking {
        seed()
        val manager = newManager()
        manager.activate("f1")
        manager.suspendActive()
        clock.advance(10)
        manager.activate("bourse")
        manager.suspendActive()
        manager.command(EngineCommand.SetEventStillActive("f1", false))

        val expected = listOf(SuspendedScreenState("f1", 1_000, false), SuspendedScreenState("bourse", 1_010, true))
        assertEquals(expected, manager.engineState.value.suspended)
        assertEquals(listOf(0, 1), dao.getAllSuspendedOnce().map { it.position })

        // "Reboot": a new manager on the same database.
        val restarted = newManager()
        restarted.initialize()
        assertEquals(expected, restarted.engineState.value.suspended)
        assertNull(restarted.activeState.value)
    }

    @Test
    fun `resume of a triggered state follows its event and suspends the current one`() = runBlocking {
        seed()
        val manager = newManager()
        manager.activate("f1")
        manager.suspendActive()
        manager.activate("bourse")
        manager.resume("f1")

        assertEquals(ActiveScreenState("f1", ActivationSource.USER, endsWithEvent = true, activatedAt = 1_000), manager.engineState.value.active)
        assertEquals(f1, manager.activeState.value)
        assertEquals(listOf("bourse"), repository.loadSuspendedStack().map { it.stateId })
    }

    @Test
    fun `stack is written only when it changes`() = runBlocking {
        seed()
        val manager = newManager()
        manager.activate("f1")
        manager.activate("bourse")
        assertEquals(0, dao.replaceCalls)
        manager.suspendActive()
        assertEquals(1, dao.replaceCalls)
        manager.command(EngineCommand.SetEventStillActive("bourse", true))
        assertEquals(1, dao.replaceCalls)
    }

    @Test
    fun `a failed write publishes nothing`() = runBlocking {
        seed()
        val manager = newManager()
        manager.activate("f1")
        dao.failWrites = true
        val failure = runCatching { manager.suspendActive() }
        assertTrue(failure.isFailure)
        assertEquals("f1", manager.engineState.value.active?.stateId)
        assertEquals(f1, manager.activeState.value)
    }

    @Test
    fun `a failed read leaves the persisted stack equal to the published one`() = runBlocking {
        seed()
        val manager = newManager()
        manager.activate("f1")
        manager.suspendActive()
        manager.activate("bourse")
        // Resume f1 while bourse is active: the new active configuration must be read before the stack is saved.
        dao.failReadNumber = 1
        val failure = runCatching { manager.command(EngineCommand.Resume("f1", endsWithEvent = true)) }
        assertTrue(failure.isFailure)
        assertEquals(manager.engineState.value.suspended, repository.loadSuspendedStack())
        assertEquals("bourse", manager.activeState.value?.id)
    }

    @Test
    fun `deleting a state removes its left page in the database`() = runBlocking {
        seed()
        val manager = newManager()
        manager.activate("f1")
        manager.suspendActive()
        repository.delete("f1")
        assertEquals(emptyList<SuspendedScreenState>(), repository.loadSuspendedStack())
        assertNull(repository.get("f1"))
    }

    @Test
    fun `refreshConfigurations updates the published active state`() = runBlocking {
        seed()
        val manager = newManager()
        manager.activate("bourse")
        val renamed = bourse.copy(name = "Marchés")
        manager.refreshConfigurations(listOf(f1, renamed))
        assertEquals(renamed, manager.activeState.value)
    }
}
