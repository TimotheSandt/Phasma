package com.phasma.launcher.screenstates

import com.phasma.launcher.screenstates.ActivationSource.TRIGGER
import com.phasma.launcher.screenstates.ActivationSource.USER
import com.phasma.launcher.screenstates.EngineCommand.Activate
import com.phasma.launcher.screenstates.EngineCommand.ClearDismissed
import com.phasma.launcher.screenstates.EngineCommand.Deactivate
import com.phasma.launcher.screenstates.EngineCommand.DismissSuspended
import com.phasma.launcher.screenstates.EngineCommand.EndSuspended
import com.phasma.launcher.screenstates.EngineCommand.Resume
import com.phasma.launcher.screenstates.EngineCommand.SetEventStillActive
import com.phasma.launcher.screenstates.EngineCommand.SuspendActive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ScreenStateMachineTest {

    private fun EngineState.apply(command: EngineCommand, now: Long = 0L): EngineState =
        when (val r = ScreenStateMachine.reduce(this, command, now)) {
            is TransitionResult.Applied -> r.state
            TransitionResult.Unchanged -> this
            is TransitionResult.Rejected -> throw AssertionError("$command rejected: ${r.reason}")
        }

    private fun EngineState.rejects(command: EngineCommand): RejectionReason? =
        (ScreenStateMachine.reduce(this, command, 0L) as? TransitionResult.Rejected)?.reason

    private fun active(id: String, source: ActivationSource, endsWithEvent: Boolean = source == TRIGGER) =
        EngineState(active = ActiveScreenState(id, source, endsWithEvent, 0L))

    @Test
    fun `user activation is sticky, trigger activation ends with its event`() {
        val user = EngineState().apply(Activate("f1", USER), now = 5)
        assertEquals(ActiveScreenState("f1", USER, endsWithEvent = false, activatedAt = 5), user.active)
        val auto = EngineState().apply(Activate("f1", TRIGGER, endsWithEvent = false))
        assertEquals(true, auto.active?.endsWithEvent)
    }

    @Test
    fun `activating the active state is rejected, another state replaces it without suspending it`() {
        val s = active("f1", USER)
        assertEquals(RejectionReason.ALREADY_ACTIVE, s.rejects(Activate("f1", USER)))
        val replaced = s.apply(Activate("bourse", USER))
        assertEquals("bourse", replaced.active?.stateId)
        assertEquals(emptyList<SuspendedScreenState>(), replaced.suspended)
    }

    @Test
    fun `trigger cannot replace a user activation but can replace a trigger activation`() {
        assertEquals(RejectionReason.USER_ACTIVATION_WINS, active("f1", USER).rejects(Activate("bourse", TRIGGER)))
        assertEquals("bourse", active("f1", TRIGGER).apply(Activate("bourse", TRIGGER)).active?.stateId)
    }

    @Test
    fun `suspend pushes the active state next to Home with its event running`() {
        val s = active("a", USER).apply(SuspendActive, now = 10)
            .apply(Activate("b", USER)).apply(Deactivate(DeactivationReason.SUSPENDED), now = 20)
        assertNull(s.active)
        assertEquals(listOf(SuspendedScreenState("a", 10, true), SuspendedScreenState("b", 20, true)), s.suspended)
        assertEquals(RejectionReason.NO_ACTIVE_STATE, s.rejects(SuspendActive))
    }

    @Test
    fun `trigger does not re-activate a suspended state, the user can`() {
        val s = active("a", TRIGGER).apply(SuspendActive)
        assertEquals(RejectionReason.STATE_SUSPENDED, s.rejects(Activate("a", TRIGGER)))
        val again = s.apply(Activate("a", USER))
        assertEquals("a", again.active?.stateId)
        assertEquals(emptyList<SuspendedScreenState>(), again.suspended)
    }

    @Test
    fun `resume takes the state out of the stack and suspends the current one`() {
        val s = active("a", TRIGGER).apply(SuspendActive, now = 1).apply(Activate("b", TRIGGER))
        val resumed = s.apply(Resume("a", endsWithEvent = true), now = 7)
        assertEquals(ActiveScreenState("a", USER, endsWithEvent = true, activatedAt = 7), resumed.active)
        assertEquals(listOf(SuspendedScreenState("b", 7, true)), resumed.suspended)
        assertEquals(RejectionReason.NOT_SUSPENDED, resumed.rejects(Resume("zzz", true)))
    }

    @Test
    fun `condition lost ends only a state that follows its event`() {
        assertNull(active("a", TRIGGER).apply(Deactivate(DeactivationReason.CONDITION_LOST)).active)
        assertNull(active("a", USER, endsWithEvent = true).apply(Deactivate(DeactivationReason.CONDITION_LOST)).active)
        assertEquals(RejectionReason.USER_ACTIVATION_WINS, active("a", USER).rejects(Deactivate(DeactivationReason.CONDITION_LOST)))
        assertEquals(RejectionReason.NO_ACTIVE_STATE, EngineState().rejects(Deactivate(DeactivationReason.MANUAL)))
    }

    @Test
    fun `manual deactivation and dismissal block the trigger until cleared`() {
        val off = active("a", TRIGGER).apply(Deactivate(DeactivationReason.MANUAL))
        assertEquals(setOf("a"), off.dismissed)
        assertEquals(RejectionReason.STATE_DISMISSED, off.rejects(Activate("a", TRIGGER)))
        assertEquals("a", off.apply(ClearDismissed("a")).apply(Activate("a", TRIGGER)).active?.stateId)
        // A user activation lifts the dismissal.
        assertEquals(emptySet<String>(), off.apply(Activate("a", USER)).dismissed)

        val dismissed = active("b", TRIGGER).apply(SuspendActive).apply(DismissSuspended("b"))
        assertEquals(emptyList<SuspendedScreenState>(), dismissed.suspended)
        assertEquals(setOf("b"), dismissed.dismissed)
    }

    @Test
    fun `end of event removes the page silently, without dismissal`() {
        val s = active("a", TRIGGER).apply(SuspendActive).apply(EndSuspended("a"))
        assertEquals(EngineState(), s)
        assertEquals(RejectionReason.NOT_SUSPENDED, s.rejects(EndSuspended("a")))
    }

    @Test
    fun `eventStillActive follows the event, unchanged value is a no-op`() {
        val s = active("a", TRIGGER).apply(SuspendActive, now = 3)
        assertEquals(TransitionResult.Unchanged, ScreenStateMachine.reduce(s, SetEventStillActive("a", true), 0))
        val off = s.apply(SetEventStillActive("a", false))
        assertEquals(listOf(SuspendedScreenState("a", 3, false)), off.suspended)
        assertEquals(listOf(SuspendedScreenState("a", 3, true)), off.apply(SetEventStillActive("a", true)).suspended)
        assertEquals(RejectionReason.NOT_SUSPENDED, s.rejects(SetEventStillActive("x", true)))
        assertEquals(TransitionResult.Unchanged, ScreenStateMachine.reduce(s, ClearDismissed("a"), 0))
    }

    @Test
    fun `IfActive applies only when the active state is the expected one`() {
        val s = active("a", TRIGGER)
        assertNull(s.apply(EngineCommand.IfActive("a", Deactivate(DeactivationReason.CONDITION_LOST))).active)
        assertEquals(RejectionReason.STALE_SNAPSHOT, s.rejects(EngineCommand.IfActive("b", Deactivate(DeactivationReason.CONDITION_LOST))))
        assertEquals(RejectionReason.STALE_SNAPSHOT, s.rejects(EngineCommand.IfActive(null, Activate("b", TRIGGER))))
        assertEquals("b", EngineState().apply(EngineCommand.IfActive(null, Activate("b", TRIGGER))).active?.stateId)
    }
}
