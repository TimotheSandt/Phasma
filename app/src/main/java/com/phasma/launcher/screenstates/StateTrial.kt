package com.phasma.launcher.screenstates

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * « Essayer l'état 30 s » (T-114, choice EE1 of Q-52): shows a state for a while, then puts back
 * what was shown before. Runs in its own scope: the editor closes so the trial can be seen.
 *
 * The trial is a user activation; at the end, if the tried state is still the one shown (nobody
 * changed it meanwhile), the state the user had chosen comes back as it was, and a state shown by
 * its trigger (or none) is simply let go: the evaluator shows again whatever is due, without the
 * tried state being dismissed.
 */
@Singleton
class StateTrial internal constructor(
    private val manager: ScreenStateManager,
    private val scope: CoroutineScope,
) {
    @Inject constructor(manager: ScreenStateManager) : this(manager, CoroutineScope(SupervisorJob() + Dispatchers.Default))

    private val _trying = MutableStateFlow<String?>(null)

    /** Id of the state on trial, null when none. */
    val trying: StateFlow<String?> = _trying.asStateFlow()

    private var job: Job? = null

    /** What was shown before the first of the trials in a row. */
    private var before: ActiveScreenState? = null

    /**
     * Shows [stateId] for [millis]. A trial started during another one keeps the state shown before
     * the first. Returns the activation's result; nothing is planned if it was refused.
     */
    suspend fun start(stateId: String, millis: Long = TRIAL_MILLIS): TransitionResult {
        var runningId: String? = null
        val previous = synchronized(this) {
            val running = job?.takeIf { it.isActive }
            running?.cancel()
            if (running == null) before = manager.engineState.value.active else runningId = _trying.value
            before
        }
        val result = manager.activate(stateId)
        // Trying again the state on trial only starts its time again.
        val again = result == TransitionResult.Rejected(RejectionReason.ALREADY_ACTIVE) && previous?.stateId != stateId
        if (result is TransitionResult.Rejected && !again) {
            val stopped = runningId
            if (stopped != null) end(stopped) else synchronized(this) { before = null }
            return result
        }
        synchronized(this) {
            _trying.value = stateId
            job = scope.launch {
                delay(millis)
                end(stateId)
            }
        }
        return result
    }

    /** Ends the trial now (« Arrêter l'essai »). */
    suspend fun stop() {
        val id = synchronized(this) {
            job?.cancel()
            _trying.value
        } ?: return
        end(id)
    }

    private suspend fun end(stateId: String) {
        val restore = synchronized(this) {
            val b = before
            before = null
            job = null
            _trying.value = null
            b
        }
        val command = restoreCommand(stateId, restore)
        manager.command(command, requireState = (command as? EngineCommand.IfActive)?.let { (it.command as? EngineCommand.Activate)?.stateId })
    }

    companion object {
        const val TRIAL_MILLIS = 30_000L

        /**
         * The command that ends the trial of [stateId], applied only while it is still shown:
         * [before] comes back if the user had chosen it, else the trial just ends.
         */
        fun restoreCommand(stateId: String, before: ActiveScreenState?): EngineCommand {
            val back = before?.takeIf { it.source == ActivationSource.USER && it.stateId != stateId }
            val inner = if (back != null) {
                EngineCommand.Activate(back.stateId, ActivationSource.USER, back.endsWithEvent)
            } else {
                EngineCommand.Deactivate(DeactivationReason.STATE_REMOVED)
            }
            return EngineCommand.IfActive(stateId, inner)
        }
    }
}
