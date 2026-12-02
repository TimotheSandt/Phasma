package com.phasma.launcher.screenstates

import com.phasma.launcher.screenstates.di.ScreenStatesClock
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Clock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Singleton managing the currently active Screen State and the left stack of suspended states (T-41).
 *
 * Every change goes through [ScreenStateMachine] (pure, tested); the stack is persisted in Room before
 * the new state is published (T-52), so it survives reboots. The active state itself is not persisted:
 * after a reboot the evaluator re-activates a state whose trigger is still met (docs/GAPS.md).
 *
 * All surfaces (home, lock, AOD) observe [activeState]; the navigation lot observes [engineState]
 * for the left pages. Calls are serialised; a call never throws for a refused transition, it returns
 * [TransitionResult.Rejected].
 */
@Singleton
class ScreenStateManager @Inject constructor(
    private val repository: ScreenStateRepository,
    @ScreenStatesClock private val clock: Clock,
) {

    private val mutex = Mutex()
    private var loaded = false

    private val _engineState = MutableStateFlow(EngineState())
    val engineState: StateFlow<EngineState> = _engineState.asStateFlow()

    private val _activeState = MutableStateFlow<ScreenState?>(null)

    /** Configuration of the active Screen State, null when the Default State is shown. */
    val activeState: StateFlow<ScreenState?> = _activeState.asStateFlow()

    val allStates: Flow<List<ScreenState>> = repository.observeAll()

    /** Loads the persisted left stack. Idempotent; every other call does it first if needed. */
    suspend fun initialize() = mutex.withLock { ensureLoaded() }

    /** User activation (menu): sticky, the evaluator never replaces nor ends it. */
    suspend fun activate(stateId: String): TransitionResult =
        command(EngineCommand.Activate(stateId, ActivationSource.USER), requireState = stateId)

    /** Deactivates the active state. [DeactivationReason.SUSPENDED] is the same as [suspendActive]. */
    suspend fun deactivate(reason: DeactivationReason): TransitionResult = command(EngineCommand.Deactivate(reason))

    /** "Deactivate temporarily": the active state goes to the left stack, next to Home. */
    suspend fun suspendActive(): TransitionResult = command(EngineCommand.SuspendActive)

    /**
     * "Reactivate" from a left page. A state with an automatic trigger then ends with its event; the
     * currently active state, if any, is suspended in its place.
     */
    suspend fun resume(stateId: String): TransitionResult {
        val state = repository.get(stateId) ?: return TransitionResult.Rejected(RejectionReason.UNKNOWN_STATE)
        return apply(EngineCommand.Resume(stateId, endsWithEvent = state.trigger.isAutomatic), knownConfig = state)
    }

    /** "Deactivate permanently" from a left page. */
    suspend fun dismissSuspended(stateId: String): TransitionResult = command(EngineCommand.DismissSuspended(stateId))

    /** Used by [ScreenStateTriggerEvaluator]; also usable by any caller with a command. */
    suspend fun command(command: EngineCommand, requireState: String? = null): TransitionResult =
        apply(command, requireState = requireState)

    private suspend fun apply(
        command: EngineCommand,
        requireState: String? = null,
        knownConfig: ScreenState? = null,
    ): TransitionResult = mutex.withLock {
        ensureLoaded()
        val config = knownConfig
            ?: requireState?.let { repository.get(it) ?: return@withLock TransitionResult.Rejected(RejectionReason.UNKNOWN_STATE) }
        val before = _engineState.value
        val result = ScreenStateMachine.reduce(before, command, clock.millis())
        if (result is TransitionResult.Applied) publish(before, result.state, config)
        result
    }

    /**
     * Refreshes [activeState] from the latest configurations (edited name, wallpaper…). Called by the
     * evaluator on each configuration change; a deleted state is handled by the evaluator itself.
     */
    suspend fun refreshConfigurations(states: List<ScreenState>) = mutex.withLock {
        val id = _engineState.value.active?.stateId ?: return@withLock
        states.firstOrNull { it.id == id }?.let { _activeState.value = it }
    }

    private suspend fun ensureLoaded() {
        if (loaded) return
        _engineState.value = _engineState.value.copy(suspended = repository.loadSuspendedStack())
        loaded = true
    }

    /**
     * Reads everything first, then saves the stack, then publishes: once the stack is in Room nothing
     * can fail before the flows match it.
     */
    private suspend fun publish(before: EngineState, after: EngineState, config: ScreenState?) {
        val activeId = after.active?.stateId
        val activeConfig = if (activeId == before.active?.stateId) {
            _activeState.value
        } else {
            activeId?.let { config?.takeIf { c -> c.id == it } ?: repository.get(it) }
        }
        if (after.suspended != before.suspended) repository.saveSuspendedStack(after.suspended)
        _activeState.value = activeConfig
        _engineState.value = after
        // Navigation lot: StateTransitionEngine animates and notifies lock screen / AOD (docs/GAPS.md).
    }

    companion object {
        /** Spec 02 §9.2: above this, the UI should warn the user (not enforced here). */
        const val MAX_RECOMMENDED_SUSPENDED = 3
    }
}
