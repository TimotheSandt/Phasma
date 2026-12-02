package com.phasma.launcher.screenstates

import kotlinx.coroutines.CancellationException

/**
 * Badge rule of the left pages (T-48, spec 02 §6.4), pure.
 *
 * A badge appears on a suspended state when its `eventStillActive` goes back from false to true
 * between two consecutive stacks, unless its page is the one on screen. It disappears when the
 * user shows its page ([seen]) or when the state leaves the stack. Persisted by `NavigationEngine`
 * in `suspended_states.badgePending` (schema v5).
 */
object SuspendedBadges {

    /** [raised]: badges that just appeared (one vibration each). */
    data class Update(val badges: Set<String>, val raised: List<String>)

    /**
     * @param previous last stack seen, null for the first one (nothing raised: no transition known).
     * @param visibleStateId state whose left page is on screen, if any.
     */
    fun update(
        previous: List<SuspendedScreenState>?,
        current: List<SuspendedScreenState>,
        badges: Set<String>,
        visibleStateId: String?,
    ): Update {
        val before = previous.orEmpty().associateBy { it.stateId }
        val raised = current
            .filter { it.eventStillActive && before[it.stateId]?.eventStillActive == false }
            .map { it.stateId }
            .filter { it != visibleStateId && it !in badges }
        val inStack = current.mapTo(HashSet()) { it.stateId }
        return Update(badges.filterTo(LinkedHashSet()) { it in inStack } + raised, raised)
    }

    fun seen(badges: Set<String>, stateId: String): Set<String> = badges - stateId

    /**
     * Writes the change from [saved] (what the database holds) to [now], one badge at a time, and
     * returns what the database holds afterwards. A failed write stops there ([onError]) but keeps
     * the badges written before it, so the next change clears them too.
     */
    suspend fun persist(
        saved: Set<String>,
        now: Set<String>,
        write: suspend (stateId: String, pending: Boolean) -> Unit,
        onError: (Exception) -> Unit,
    ): Set<String> {
        var stored = saved
        try {
            for (id in now - saved) {
                write(id, true)
                stored = stored + id
            }
            for (id in saved - now) {
                write(id, false)
                stored = stored - id
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            onError(e)
        }
        return stored
    }
}
