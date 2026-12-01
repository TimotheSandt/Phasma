package com.phasma.launcher.screenstates

/** Who activated the current Screen State. */
enum class ActivationSource {
    /** The user (menu, left page): the evaluator never replaces it. */
    USER,

    /** [ScreenStateTriggerEvaluator]: a higher-priority trigger may replace it. */
    TRIGGER,
}

/**
 * Reason for deactivating a Screen State.
 */
enum class DeactivationReason {
    /** User chose "Deactivate permanently": not re-triggered until its condition turns false. */
    MANUAL,

    /** User chose "Deactivate temporarily": goes to the left stack (same as [ScreenStateMachine] `SuspendActive`). */
    SUSPENDED,

    /** TriggerEvaluator: condition no longer met. Refused if the state does not follow its event. */
    CONDITION_LOST,

    /** The state was deleted from the configuration. */
    STATE_REMOVED,
}

/**
 * The active Screen State. [endsWithEvent]: the evaluator deactivates it when its trigger stops
 * (true for a trigger activation, and for a user resume of a state with an automatic trigger).
 */
data class ActiveScreenState(
    val stateId: String,
    val source: ActivationSource,
    val endsWithEvent: Boolean,
    val activatedAt: Long,
)

/** One page of the left stack (spec `SuspendedStatePage`). */
data class SuspendedScreenState(
    val stateId: String,
    val suspendedAt: Long,
    /** False while the event is interrupted; going back to true is what the badge (T-48) shows. */
    val eventStillActive: Boolean,
)

/**
 * Whole engine state. [suspended] is oldest first: the last one is right next to Home (index -1).
 * [dismissed]: states the user turned off while their trigger was still met; the evaluator does not
 * re-activate them until the trigger turns false (kept in memory only, docs/GAPS.md).
 */
data class EngineState(
    val active: ActiveScreenState? = null,
    val suspended: List<SuspendedScreenState> = emptyList(),
    val dismissed: Set<String> = emptySet(),
) {
    fun isSuspended(stateId: String) = suspended.any { it.stateId == stateId }
}

sealed interface EngineCommand {
    /** [endsWithEvent] is ignored for [ActivationSource.TRIGGER] (always true). */
    data class Activate(val stateId: String, val source: ActivationSource, val endsWithEvent: Boolean = false) : EngineCommand
    data class Deactivate(val reason: DeactivationReason) : EngineCommand
    data object SuspendActive : EngineCommand

    /** From the left page: the state becomes active again; the current active one (if any) is suspended. */
    data class Resume(val stateId: String, val endsWithEvent: Boolean) : EngineCommand

    /** "Deactivate permanently" from the left page. */
    data class DismissSuspended(val stateId: String) : EngineCommand

    /** The event of a suspended state ended: its page disappears silently. */
    data class EndSuspended(val stateId: String) : EngineCommand
    data class SetEventStillActive(val stateId: String, val active: Boolean) : EngineCommand
    data class ClearDismissed(val stateId: String) : EngineCommand

    /**
     * Applies [command] only if the active state is still [expectedActiveId] (null = none). The
     * evaluator computes its commands on a snapshot: a user change made since then wins.
     */
    data class IfActive(val expectedActiveId: String?, val command: EngineCommand) : EngineCommand
}

enum class RejectionReason {
    NO_ACTIVE_STATE,
    ALREADY_ACTIVE,
    NOT_SUSPENDED,
    /** The evaluator cannot replace or end a state the user activated. */
    USER_ACTIVATION_WINS,
    /** The evaluator does not re-activate a suspended state: it only flags `eventStillActive`. */
    STATE_SUSPENDED,
    /** The user turned it off while its trigger was met (see [EngineState.dismissed]). */
    STATE_DISMISSED,
    UNKNOWN_STATE,

    /** [EngineCommand.IfActive]: the active state changed since the command was computed. */
    STALE_SNAPSHOT,
}

sealed interface TransitionResult {
    data class Applied(val state: EngineState) : TransitionResult
    data object Unchanged : TransitionResult
    data class Rejected(val reason: RejectionReason) : TransitionResult
}

/**
 * Pure transitions of the Screen State engine (T-41). No I/O: [ScreenStateManager] persists and
 * publishes the result. [now] is epoch millis, used for `activatedAt` / `suspendedAt`.
 */
object ScreenStateMachine {

    fun reduce(state: EngineState, command: EngineCommand, now: Long): TransitionResult = when (command) {
        is EngineCommand.Activate -> activate(state, command, now)
        is EngineCommand.Deactivate -> deactivate(state, command.reason, now)
        EngineCommand.SuspendActive -> suspendActive(state, now)
        is EngineCommand.Resume -> resume(state, command, now)
        is EngineCommand.DismissSuspended -> removeSuspended(state, command.stateId, dismiss = true)
        is EngineCommand.EndSuspended -> removeSuspended(state, command.stateId, dismiss = false)
        is EngineCommand.SetEventStillActive -> setEventStillActive(state, command)
        is EngineCommand.IfActive ->
            if (state.active?.stateId != command.expectedActiveId) {
                TransitionResult.Rejected(RejectionReason.STALE_SNAPSHOT)
            } else {
                reduce(state, command.command, now)
            }
        is EngineCommand.ClearDismissed ->
            if (command.stateId in state.dismissed) {
                TransitionResult.Applied(state.copy(dismissed = state.dismissed - command.stateId))
            } else {
                TransitionResult.Unchanged
            }
    }

    private fun activate(state: EngineState, command: EngineCommand.Activate, now: Long): TransitionResult {
        val id = command.stateId
        if (state.active?.stateId == id) return TransitionResult.Rejected(RejectionReason.ALREADY_ACTIVE)
        val byTrigger = command.source == ActivationSource.TRIGGER
        if (byTrigger) {
            if (id in state.dismissed) return TransitionResult.Rejected(RejectionReason.STATE_DISMISSED)
            if (state.isSuspended(id)) return TransitionResult.Rejected(RejectionReason.STATE_SUSPENDED)
            if (state.active?.source == ActivationSource.USER) return TransitionResult.Rejected(RejectionReason.USER_ACTIVATION_WINS)
        }
        // The previous active state (if any) is replaced, not suspended. A user activation of a
        // suspended state takes it out of the stack and lifts a dismissal.
        return TransitionResult.Applied(
            state.copy(
                active = ActiveScreenState(id, command.source, endsWithEvent = byTrigger || command.endsWithEvent, activatedAt = now),
                suspended = if (byTrigger) state.suspended else state.suspended.filterNot { it.stateId == id },
                dismissed = if (byTrigger) state.dismissed else state.dismissed - id,
            ),
        )
    }

    private fun deactivate(state: EngineState, reason: DeactivationReason, now: Long): TransitionResult {
        val active = state.active ?: return TransitionResult.Rejected(RejectionReason.NO_ACTIVE_STATE)
        return when (reason) {
            DeactivationReason.SUSPENDED -> suspendActive(state, now)
            DeactivationReason.CONDITION_LOST ->
                if (!active.endsWithEvent) {
                    TransitionResult.Rejected(RejectionReason.USER_ACTIVATION_WINS)
                } else {
                    TransitionResult.Applied(state.copy(active = null))
                }
            DeactivationReason.MANUAL ->
                TransitionResult.Applied(state.copy(active = null, dismissed = state.dismissed + active.stateId))
            DeactivationReason.STATE_REMOVED -> TransitionResult.Applied(state.copy(active = null))
        }
    }

    private fun suspendActive(state: EngineState, now: Long): TransitionResult {
        val active = state.active ?: return TransitionResult.Rejected(RejectionReason.NO_ACTIVE_STATE)
        return TransitionResult.Applied(state.copy(active = null, suspended = state.pushed(active.stateId, now)))
    }

    private fun resume(state: EngineState, command: EngineCommand.Resume, now: Long): TransitionResult {
        if (!state.isSuspended(command.stateId)) return TransitionResult.Rejected(RejectionReason.NOT_SUSPENDED)
        val remaining = state.copy(suspended = state.suspended.filterNot { it.stateId == command.stateId })
        val stack = state.active?.let { remaining.pushed(it.stateId, now) } ?: remaining.suspended
        return TransitionResult.Applied(
            EngineState(
                active = ActiveScreenState(command.stateId, ActivationSource.USER, command.endsWithEvent, activatedAt = now),
                suspended = stack,
                dismissed = state.dismissed - command.stateId,
            ),
        )
    }

    private fun removeSuspended(state: EngineState, id: String, dismiss: Boolean): TransitionResult {
        if (!state.isSuspended(id)) return TransitionResult.Rejected(RejectionReason.NOT_SUSPENDED)
        return TransitionResult.Applied(
            state.copy(
                suspended = state.suspended.filterNot { it.stateId == id },
                dismissed = if (dismiss) state.dismissed + id else state.dismissed,
            ),
        )
    }

    private fun setEventStillActive(state: EngineState, command: EngineCommand.SetEventStillActive): TransitionResult {
        val entry = state.suspended.firstOrNull { it.stateId == command.stateId }
            ?: return TransitionResult.Rejected(RejectionReason.NOT_SUSPENDED)
        if (entry.eventStillActive == command.active) return TransitionResult.Unchanged
        return TransitionResult.Applied(
            state.copy(
                suspended = state.suspended.map {
                    if (it.stateId == command.stateId) it.copy(eventStillActive = command.active) else it
                },
            ),
        )
    }

    /** Most recent suspension goes last (closest to Home), event considered still running. */
    private fun EngineState.pushed(id: String, now: Long): List<SuspendedScreenState> =
        suspended.filterNot { it.stateId == id } + SuspendedScreenState(id, now, eventStillActive = true)
}
