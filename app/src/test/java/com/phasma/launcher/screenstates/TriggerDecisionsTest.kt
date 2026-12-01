package com.phasma.launcher.screenstates

import com.phasma.launcher.screenstates.ActivationSource.TRIGGER
import com.phasma.launcher.screenstates.ActivationSource.USER
import com.phasma.launcher.screenstates.EngineCommand.Activate
import com.phasma.launcher.screenstates.EngineCommand.ClearDismissed
import com.phasma.launcher.screenstates.EngineCommand.Deactivate
import com.phasma.launcher.screenstates.EngineCommand.EndSuspended
import com.phasma.launcher.screenstates.EngineCommand.IfActive
import com.phasma.launcher.screenstates.EngineCommand.SetEventStillActive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.DayOfWeek

class TriggerDecisionsTest {

    private val anyTrigger = StateTrigger.Api(ApiCondition("w", "x", "eq", "1"))

    // --- Debouncer ---

    @Test
    fun `a value counts only after holding for the debounce delay`() {
        val d = TriggerDebouncer(debounceMillis = 100)
        assertEquals(TriggerSignal(null, 0, null), d.update("a", anyTrigger, RawSignal(true, null), now = 0))
        assertEquals(TriggerSignal(null, 0, null), d.update("a", anyTrigger, RawSignal(true, null), now = 99))
        assertEquals(TriggerSignal(true, 0, null), d.update("a", anyTrigger, RawSignal(true, null), now = 100))
        // A short drop is ignored…
        assertEquals(TriggerSignal(true, 0, null), d.update("a", anyTrigger, RawSignal(false, null), now = 150))
        assertEquals(TriggerSignal(true, 0, null), d.update("a", anyTrigger, RawSignal(true, null), now = 200))
        // …a long one counts, dated from when it began.
        d.update("a", anyTrigger, RawSignal(false, null), now = 300)
        assertEquals(TriggerSignal(false, 300, null), d.update("a", anyTrigger, RawSignal(false, null), now = 400))
    }

    @Test
    fun `manual trigger and removed states are forgotten`() {
        val d = TriggerDebouncer(debounceMillis = 0)
        assertEquals(true, d.update("a", anyTrigger, RawSignal(true, null), 0)?.met)
        assertNull(d.update("a", anyTrigger, null, 1))
        d.update("b", anyTrigger, RawSignal(true, null), 0)
        d.retain(emptySet())
        // Starts over: with no delay the first value counts at once.
        assertEquals(TriggerSignal(false, 5, true), d.update("b", anyTrigger, RawSignal(false, true), 5))
    }

    @Test
    fun `a new trigger starts a new debounce, a rename keeps it`() {
        val d = TriggerDebouncer(debounceMillis = 100)
        val old = StateTrigger.Api(ApiCondition("w", "status", "eq", "on"))
        val new = StateTrigger.Api(ApiCondition("w", "lap", "gt", "3"))
        d.update("a", old, RawSignal(true, null), now = 0)
        assertEquals(true, d.update("a", old, RawSignal(true, null), now = 100)?.met)
        // Same trigger object content (e.g. only the name changed): still stable.
        assertEquals(true, d.update("a", old.copy(), RawSignal(true, null), now = 150)?.met)
        // Edited condition, also true: it must hold 100 ms on its own.
        assertEquals(TriggerSignal(null, 200, null), d.update("a", new, RawSignal(true, null), now = 200))
        assertEquals(TriggerSignal(true, 200, null), d.update("a", new, RawSignal(true, null), now = 300))
    }

    // --- Decider ---

    private val api = StateTrigger.Api(ApiCondition("w", "status", "eq", "on"))
    private val schedule = StateTrigger.Scheduled(Schedule(listOf(TimeSlot(setOf(DayOfWeek.MONDAY), 0, 60))))
    private fun state(id: String, priority: Int = 0, trigger: StateTrigger = api) = ScreenState(id, id, trigger, priority)
    private fun signal(met: Boolean?, since: Long = 0, window: Boolean? = null) = TriggerSignal(met, since, window)

    private fun decide(states: List<ScreenState>, signals: Map<String, TriggerSignal>, engine: EngineState = EngineState(), now: Long = 0) =
        TriggerDecider.decide(states, signals, engine, now, suspendedEndGraceMillis = 1_000)

    private fun activeBy(id: String, source: ActivationSource, endsWithEvent: Boolean = source == TRIGGER) =
        EngineState(active = ActiveScreenState(id, source, endsWithEvent, 0))

    @Test
    fun `the highest priority met trigger is activated, ties by id`() {
        val states = listOf(state("low", 1), state("b", 5), state("a", 5), state("manual", 9, StateTrigger.Manual))
        val signals = mapOf("low" to signal(true), "a" to signal(true), "b" to signal(true), "manual" to signal(true))
        assertEquals(listOf(IfActive(null, Activate("a", TRIGGER))), decide(states, signals))
    }

    @Test
    fun `nothing happens before a signal is stable`() {
        assertEquals(emptyList<EngineCommand>(), decide(listOf(state("a")), mapOf("a" to signal(null))))
        assertEquals(emptyList<EngineCommand>(), decide(listOf(state("a")), mapOf("a" to signal(null)), activeBy("a", TRIGGER)))
    }

    @Test
    fun `higher priority preempts a trigger activation, equal or lower does not`() {
        val states = listOf(state("cur", 5), state("eq", 5), state("hi", 6))
        assertEquals(
            emptyList<EngineCommand>(),
            decide(states, mapOf("cur" to signal(true), "eq" to signal(true)), activeBy("cur", TRIGGER)),
        )
        assertEquals(
            listOf(IfActive("cur", Activate("hi", TRIGGER))),
            decide(states, mapOf("cur" to signal(true), "hi" to signal(true)), activeBy("cur", TRIGGER)),
        )
    }

    @Test
    fun `a user activation is never touched by triggers`() {
        val states = listOf(state("cur", 0), state("hi", 9))
        assertEquals(
            emptyList<EngineCommand>(),
            decide(states, mapOf("cur" to signal(false), "hi" to signal(true)), activeBy("cur", USER)),
        )
    }

    @Test
    fun `lost condition deactivates, then the next met trigger takes over`() {
        val states = listOf(state("cur", 5), state("next", 1))
        assertEquals(
            listOf(IfActive("cur", Deactivate(DeactivationReason.CONDITION_LOST)), IfActive(null, Activate("next", TRIGGER))),
            decide(states, mapOf("cur" to signal(false), "next" to signal(true)), activeBy("cur", TRIGGER)),
        )
        // A resumed state (user, follows its event) also ends with it, but is not preempted.
        assertEquals(
            listOf(IfActive("cur", Deactivate(DeactivationReason.CONDITION_LOST))),
            decide(states, mapOf("cur" to signal(false)), activeBy("cur", USER, endsWithEvent = true)),
        )
    }

    @Test
    fun `a deleted active or suspended state is removed`() {
        val engine = activeBy("gone", USER).copy(suspended = listOf(SuspendedScreenState("gone2", 0, true)))
        assertEquals(
            listOf(IfActive("gone", Deactivate(DeactivationReason.STATE_REMOVED)), EndSuspended("gone2")),
            decide(emptyList(), emptyMap(), engine),
        )
    }

    @Test
    fun `dismissed state is skipped until its trigger turns false`() {
        val engine = EngineState(dismissed = setOf("a"))
        assertEquals(emptyList<EngineCommand>(), decide(listOf(state("a")), mapOf("a" to signal(true)), engine))
        assertEquals(listOf(ClearDismissed("a")), decide(listOf(state("a")), mapOf("a" to signal(false)), engine))
        assertEquals(listOf(ClearDismissed("a")), decide(emptyList(), emptyMap(), engine))
        assertEquals(listOf(ClearDismissed("a")), decide(listOf(state("a", trigger = StateTrigger.Manual)), emptyMap(), engine))
    }

    @Test
    fun `suspended API state follows its event and ends after the grace delay`() {
        fun engine(still: Boolean) = EngineState(suspended = listOf(SuspendedScreenState("a", 0, still)))
        val states = listOf(state("a"))
        // Never re-activated, only flagged.
        assertEquals(listOf(SetEventStillActive("a", true)), decide(states, mapOf("a" to signal(true)), engine(false)))
        assertEquals(emptyList<EngineCommand>(), decide(states, mapOf("a" to signal(true)), engine(true)))
        assertEquals(listOf(SetEventStillActive("a", false)), decide(states, mapOf("a" to signal(false, since = 0)), engine(true), now = 999))
        assertEquals(listOf(EndSuspended("a")), decide(states, mapOf("a" to signal(false, since = 0)), engine(false), now = 1_000))
    }

    @Test
    fun `suspended scheduled state ends when its window closes, manual one stays`() {
        val engine = EngineState(suspended = listOf(SuspendedScreenState("s", 0, true), SuspendedScreenState("m", 0, true)))
        val states = listOf(state("s", trigger = schedule), state("m", trigger = StateTrigger.Manual))
        assertEquals(listOf(EndSuspended("s")), decide(states, mapOf("s" to signal(true, window = false)), engine, now = 5))
        // Combined inside its window but API false: interruption, not the end.
        val combined = state("s", trigger = StateTrigger.Combined(Schedule(emptyList()), ApiCondition("w", "f", "eq", "x")))
        assertEquals(
            listOf(SetEventStillActive("s", false)),
            decide(listOf(combined, states[1]), mapOf("s" to signal(false, since = 0, window = true)), engine, now = 10_000),
        )
    }

    @Test
    fun `commands computed on an old snapshot do not undo a user resume`() {
        val states = listOf(state("a", 1), state("b", 1))
        // Snapshot: a active by trigger, b suspended; a's condition is now false.
        val snapshot = EngineState(
            active = ActiveScreenState("a", TRIGGER, endsWithEvent = true, activatedAt = 0),
            suspended = listOf(SuspendedScreenState("b", 0, true)),
        )
        val commands = decide(states, mapOf("a" to signal(false), "b" to signal(true)), snapshot)
        // Meanwhile the user resumed b: b active (follows its event), a suspended.
        var engine = (ScreenStateMachine.reduce(snapshot, EngineCommand.Resume("b", endsWithEvent = true), 5) as TransitionResult.Applied).state
        for (command in commands) {
            (ScreenStateMachine.reduce(engine, command, 6) as? TransitionResult.Applied)?.let { engine = it.state }
        }
        assertEquals(ActiveScreenState("b", USER, endsWithEvent = true, activatedAt = 5), engine.active)
    }
}
