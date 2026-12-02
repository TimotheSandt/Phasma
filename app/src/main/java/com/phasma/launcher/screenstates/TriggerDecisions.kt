package com.phasma.launcher.screenstates

/**
 * Debounced state of one trigger: [met] once the raw value has held for the debounce delay
 * (null until then), [since] = when that value started (epoch millis), [windowOpen] = raw schedule
 * part (not debounced: a schedule does not bounce).
 */
data class TriggerSignal(val met: Boolean?, val since: Long, val windowOpen: Boolean?)

/**
 * Anti-rebond (T-45): a raw value must hold for [debounceMillis] before it counts. Not thread-safe:
 * used by the evaluator loop only.
 */
class TriggerDebouncer(private val debounceMillis: Long) {

    private class Track(
        val trigger: StateTrigger,
        var raw: Boolean,
        var rawSince: Long,
        var stable: Boolean?,
        var stableSince: Long,
    )

    private val tracks = mutableMapOf<String, Track>()

    /**
     * [raw] null (manual or invalid trigger) forgets the state and gives null. [trigger] is the
     * trigger that produced [raw].
     */
    fun update(stateId: String, trigger: StateTrigger, raw: RawSignal?, now: Long): TriggerSignal? {
        if (raw == null) {
            tracks.remove(stateId)
            return null
        }
        // An edited trigger (data class equality: a rename of the state keeps it) starts over.
        if (tracks[stateId]?.trigger != trigger) tracks.remove(stateId)
        val track = tracks.getOrPut(stateId) { Track(trigger, raw.met, now, stable = null, stableSince = now) }
        if (track.raw != raw.met) {
            track.raw = raw.met
            track.rawSince = now
        }
        if (track.stable != track.raw && now - track.rawSince >= debounceMillis) {
            track.stable = track.raw
            track.stableSince = track.rawSince
        }
        return TriggerSignal(track.stable, track.stableSince, raw.windowOpen)
    }

    /** Drops states that no longer exist. */
    fun retain(stateIds: Set<String>) {
        tracks.keys.retainAll(stateIds)
    }
}

/**
 * Pure decisions of the evaluator (T-45, rules in docs/QUESTIONS.md Q-16). Returns the commands to
 * send to [ScreenStateManager], in order. Each one is checked again by [ScreenStateMachine]; those that
 * change or replace the active state are wrapped in [EngineCommand.IfActive] with the active state
 * they expect (after the previous commands of the round), so a user change made meanwhile wins.
 */
object TriggerDecider {

    fun decide(
        states: List<ScreenState>,
        signals: Map<String, TriggerSignal>,
        engine: EngineState,
        now: Long,
        suspendedEndGraceMillis: Long,
    ): List<EngineCommand> {
        val byId = states.associateBy(ScreenState::id)
        val commands = mutableListOf<EngineCommand>()
        fun met(id: String) = signals[id]?.met

        // 1. The active state: deleted, or its event is over.
        var active = engine.active
        if (active != null) {
            if (active.stateId !in byId) {
                commands += EngineCommand.IfActive(active.stateId, EngineCommand.Deactivate(DeactivationReason.STATE_REMOVED))
                active = null
            } else if (active.endsWithEvent && met(active.stateId) == false) {
                commands += EngineCommand.IfActive(active.stateId, EngineCommand.Deactivate(DeactivationReason.CONDITION_LOST))
                active = null
            }
        }

        // 2. Dismissals are lifted once the trigger is no longer met (or is no longer automatic).
        for (id in engine.dismissed) {
            val state = byId[id]
            if (state == null || !state.trigger.isAutomatic || met(id) == false) commands += EngineCommand.ClearDismissed(id)
        }

        // 3. Left stack: event ended → silent removal; otherwise follow eventStillActive.
        for (entry in engine.suspended) {
            val state = byId[entry.stateId]
            if (state == null) {
                commands += EngineCommand.EndSuspended(entry.stateId)
                continue
            }
            if (!state.trigger.isAutomatic) continue
            val signal = signals[entry.stateId] ?: continue
            val ended = if (state.trigger.scheduleOrNull != null) {
                signal.windowOpen == false
            } else {
                signal.met == false && now - signal.since >= suspendedEndGraceMillis
            }
            when {
                ended -> commands += EngineCommand.EndSuspended(entry.stateId)
                signal.met == true && !entry.eventStillActive -> commands += EngineCommand.SetEventStillActive(entry.stateId, true)
                signal.met == false && entry.eventStillActive -> commands += EngineCommand.SetEventStillActive(entry.stateId, false)
            }
        }

        // 4. Automatic activation: highest priority met trigger, unless the user chose the active state.
        if (active == null || active.source == ActivationSource.TRIGGER) {
            val best = states
                .filter { it.trigger.isAutomatic && met(it.id) == true }
                .filter { it.id !in engine.dismissed && !engine.isSuspended(it.id) }
                .sortedWith(compareByDescending<ScreenState> { it.priority }.thenBy { it.id })
                .firstOrNull()
            if (best != null && best.id != active?.stateId) {
                val activePriority = active?.let { byId[it.stateId]?.priority }
                if (activePriority == null || best.priority > activePriority) {
                    commands += EngineCommand.IfActive(active?.stateId, EngineCommand.Activate(best.id, ActivationSource.TRIGGER))
                }
            }
        }
        return commands
    }
}
