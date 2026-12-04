package com.phasma.launcher.screenstates

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

/** « Essayer l'état 30 s » (T-114, EE1): the trial ends by itself and puts back what was shown. */
@OptIn(ExperimentalCoroutinesApi::class)
class StateTrialTest {

    private val repository = ScreenStateRepository(FakeScreenStateDao())
    private val manager = ScreenStateManager(repository, MutableClock(Instant.ofEpochMilli(1_000)))

    private val trip = ScreenState("trip", "Voyage")
    private val night = ScreenState("night", "Nuit")
    private val match = ScreenState("match", "Match", StateTrigger.Api(ApiCondition("w", "live", "eq", "1")))

    private suspend fun TestScope.trial(): StateTrial {
        listOf(trip, night, match).forEach { repository.save(it) }
        return StateTrial(manager, backgroundScope)
    }

    @Test
    fun `a trial from the plain home ends on the plain home`() = runTest {
        val trial = trial()
        assertTrue(trial.start("trip") is TransitionResult.Applied)
        assertEquals("trip", manager.activeState.value?.id)
        assertEquals("trip", trial.trying.value)
        advanceTimeBy(StateTrial.TRIAL_MILLIS + 1)
        runCurrent()
        assertNull(manager.activeState.value)
        assertNull(trial.trying.value)
        assertTrue("trip" !in manager.engineState.value.dismissed)
    }

    @Test
    fun `the state the user had chosen comes back, even after two trials`() = runTest {
        val trial = trial()
        manager.activate("night")
        trial.start("trip")
        trial.start("match")
        advanceTimeBy(StateTrial.TRIAL_MILLIS + 1)
        runCurrent()
        assertEquals("night", manager.activeState.value?.id)
        assertEquals(ActivationSource.USER, manager.engineState.value.active?.source)
    }

    @Test
    fun `stopping ends the trial at once, a change made meanwhile wins`() = runTest {
        val trial = trial()
        trial.start("trip")
        trial.stop()
        assertNull(manager.activeState.value)

        trial.start("trip")
        manager.activate("night") // the user chose another state during the trial
        advanceTimeBy(StateTrial.TRIAL_MILLIS + 1)
        runCurrent()
        assertEquals("night", manager.activeState.value?.id)
    }

    @Test
    fun `trying the state already shown does nothing`() = runTest {
        val trial = trial()
        manager.activate("night")
        assertEquals(TransitionResult.Rejected(RejectionReason.ALREADY_ACTIVE), trial.start("night"))
        assertNull(trial.trying.value)
    }

    @Test
    fun `restore command goes back to a user choice only`() {
        val user = ActiveScreenState("night", ActivationSource.USER, endsWithEvent = true, activatedAt = 0)
        val byTrigger = ActiveScreenState("match", ActivationSource.TRIGGER, endsWithEvent = true, activatedAt = 0)
        assertEquals(
            EngineCommand.IfActive("trip", EngineCommand.Activate("night", ActivationSource.USER, endsWithEvent = true)),
            StateTrial.restoreCommand("trip", user),
        )
        val release = EngineCommand.IfActive("trip", EngineCommand.Deactivate(DeactivationReason.STATE_REMOVED))
        assertEquals(release, StateTrial.restoreCommand("trip", byTrigger))
        assertEquals(release, StateTrial.restoreCommand("trip", null))
    }
}
