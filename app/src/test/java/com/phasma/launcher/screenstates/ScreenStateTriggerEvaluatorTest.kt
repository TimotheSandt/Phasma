package com.phasma.launcher.screenstates

import com.phasma.launcher.core.data.entity.WidgetDataEntity
import com.phasma.launcher.screenstates.di.ElapsedRealtime
import com.phasma.launcher.widgets.WidgetValuesCodec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.DayOfWeek
import java.time.Instant

/** T-45 evaluator end to end: widget_data and schedule → manager, on in-memory DAOs and a fixed clock. */
class ScreenStateTriggerEvaluatorTest {

    private val dao = FakeScreenStateDao()
    private val widgetData = FakeWidgetDataDao()
    // Monday 2026-11-30 20:00 UTC.
    private val clock = MutableClock(Instant.parse("2026-11-30T20:00:00Z"))
    private val repository = ScreenStateRepository(dao)
    private val manager = ScreenStateManager(repository, clock)
    private var elapsedMillis = 0L
    private val evaluator = ScreenStateTriggerEvaluator(repository, widgetData, manager, clock, ElapsedRealtime { elapsedMillis }).apply {
        debouncer = TriggerDebouncer(debounceMillis = 30_000)
        suspendedEndGraceMillis = 60_000
    }

    private val f1 = ScreenState("f1", "F1", StateTrigger.Api(ApiCondition("w1", "status", "eq", "active")), priority = 1)
    private val evening = ScreenState(
        "evening", "Soirée",
        StateTrigger.Scheduled(Schedule(listOf(TimeSlot(setOf(DayOfWeek.MONDAY), 19 * 60, 21 * 60)))),
    )

    private fun values(status: String) = mapOf("w1" to mapOf<String, String?>("status" to status))

    private suspend fun round(states: List<ScreenState>, data: Map<String, Map<String, String?>>, advanceMillis: Long = 0) {
        clock.advance(advanceMillis)
        elapsedMillis += advanceMillis
        evaluator.evaluate(states, data)
    }

    @Test
    fun `API condition activates after the debounce delay and deactivates when lost`() = runBlocking {
        repository.save(f1)
        val states = listOf(f1)
        round(states, values("active"))
        assertNull(manager.activeState.value)
        round(states, values("active"), advanceMillis = 30_000)
        assertEquals(f1, manager.activeState.value)
        assertEquals(ActivationSource.TRIGGER, manager.engineState.value.active?.source)

        round(states, values("finished"), advanceMillis = 1_000)
        assertEquals(f1, manager.activeState.value)
        round(states, values("finished"), advanceMillis = 30_000)
        assertNull(manager.activeState.value)
    }

    @Test
    fun `changing the wall clock does not shorten the debounce delay`() = runBlocking {
        repository.save(f1)
        val states = listOf(f1)
        round(states, values("active"))
        // One real second later the user moves the clock one hour forward.
        elapsedMillis += 1_000
        clock.advance(3_600_000)
        evaluator.evaluate(states, values("active"))
        assertNull(manager.activeState.value)
        round(states, values("active"), advanceMillis = 29_000)
        assertEquals(f1, manager.activeState.value)
    }

    @Test
    fun `schedule activates inside its slot and the higher priority wins`() = runBlocking {
        repository.save(f1)
        repository.save(evening)
        val states = listOf(f1, evening)
        round(states, values("idle"))
        round(states, values("idle"), advanceMillis = 30_000)
        assertEquals("evening", manager.activeState.value?.id)
        round(states, values("active"), advanceMillis = 1)
        round(states, values("active"), advanceMillis = 30_000)
        assertEquals("f1", manager.activeState.value?.id)
    }

    @Test
    fun `suspended state is flagged when its event resumes, then removed when it ends`() = runBlocking {
        repository.save(f1)
        val states = listOf(f1)
        round(states, values("active"))
        round(states, values("active"), advanceMillis = 30_000)
        manager.suspendActive()

        round(states, values("red flag"), advanceMillis = 1)
        round(states, values("red flag"), advanceMillis = 30_000)
        assertEquals(false, repository.loadSuspendedStack().single().eventStillActive)
        assertNull(manager.activeState.value)

        round(states, values("active"), advanceMillis = 1)
        round(states, values("active"), advanceMillis = 30_000)
        // Event back: flagged for the badge, not re-activated.
        assertEquals(true, repository.loadSuspendedStack().single().eventStillActive)
        assertNull(manager.activeState.value)

        round(states, values("finished"), advanceMillis = 1)
        round(states, values("finished"), advanceMillis = 30_000)
        round(states, values("finished"), advanceMillis = 30_000)
        assertEquals(emptyList<SuspendedScreenState>(), repository.loadSuspendedStack())
    }

    @Test
    fun `manual deactivation is not undone while the condition holds`() = runBlocking {
        repository.save(f1)
        val states = listOf(f1)
        round(states, values("active"))
        round(states, values("active"), advanceMillis = 30_000)
        manager.deactivate(DeactivationReason.MANUAL)
        round(states, values("active"), advanceMillis = 60_000)
        assertNull(manager.activeState.value)

        round(states, values("off"), advanceMillis = 1)
        round(states, values("off"), advanceMillis = 30_000)
        round(states, values("active"), advanceMillis = 1)
        round(states, values("active"), advanceMillis = 30_000)
        assertEquals("f1", manager.activeState.value?.id)
    }

    @Test
    fun `loop follows widget_data changes and restores the persisted stack first`() = runBlocking {
        evaluator.debouncer = TriggerDebouncer(debounceMillis = 0)
        repository.save(f1)
        repository.save(evening.copy(trigger = StateTrigger.Manual))
        repository.saveSuspendedStack(listOf(SuspendedScreenState("evening", 5, true)))

        val job = launch(Dispatchers.Default) { evaluator.run() }
        widgetData.upsert(WidgetDataEntity("w1", WidgetValuesCodec.encode(mapOf("status" to "active"))))
        withTimeout(5_000) { manager.activeState.first { it?.id == "f1" } }
        assertEquals(listOf("evening"), manager.engineState.value.suspended.map { it.stateId })

        widgetData.upsert(WidgetDataEntity("w1", WidgetValuesCodec.encode(mapOf("status" to "done"))))
        withTimeout(5_000) { manager.activeState.first { it == null } }
        job.cancel()
    }
}
