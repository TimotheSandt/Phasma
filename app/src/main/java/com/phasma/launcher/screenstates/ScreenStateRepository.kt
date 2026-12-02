package com.phasma.launcher.screenstates

import com.phasma.launcher.core.data.dao.ScreenStateDao
import com.phasma.launcher.core.data.entity.SuspendedStateEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Room persistence of Screen State definitions and of the left stack of suspended states
 * (T-51, T-52). The stack is written only by [ScreenStateManager].
 */
@Singleton
class ScreenStateRepository @Inject constructor(
    private val dao: ScreenStateDao,
    private val pageLock: StatePageLock = StatePageLock(),
) {

    /** Every configured state, highest priority first. */
    fun observeAll(): Flow<List<ScreenState>> = dao.getAllScreenStates().map { rows -> rows.map(ScreenState::fromEntity) }

    suspend fun get(id: String): ScreenState? = dao.getScreenStateById(id)?.let(ScreenState::fromEntity)

    /**
     * Inserts or replaces. An [StateTrigger.Invalid] trigger cannot be saved. The page a state
     * already has (T-81) is kept when [state] was read before it got one ([StatePages.keepPage]);
     * under [StatePageLock], so that a page given meanwhile by [StatePageStore] is never lost.
     */
    suspend fun save(state: ScreenState): Unit = pageLock.withLock {
        val stored = dao.getScreenStateById(state.id)?.pagesJson
        dao.insertScreenState(state.copy(pagesJson = StatePages.keepPage(stored, state.pagesJson)).toEntity())
    }

    /** Deletes the state and its left page; the engine notices it on its next evaluation. */
    suspend fun delete(id: String) = dao.deleteScreenStateAndSuspension(id)

    /** Persisted left stack, oldest first. */
    suspend fun loadSuspendedStack(): List<SuspendedScreenState> = dao.getAllSuspendedOnce().map {
        SuspendedScreenState(it.screenStateId, it.suspendedAt, it.eventStillActive)
    }

    fun observeSuspendedStack(): Flow<List<SuspendedScreenState>> = dao.getAllSuspended().map { rows ->
        rows.map { SuspendedScreenState(it.screenStateId, it.suspendedAt, it.eventStillActive) }
    }

    /** Suspended states whose badge has not been seen yet (`suspended_states.badgePending`, T-48). */
    suspend fun loadPendingBadges(): Set<String> =
        dao.getAllSuspendedOnce().filter { it.badgePending }.mapTo(LinkedHashSet()) { it.screenStateId }

    /** Saves the badge flag of a suspended state (no effect if it left the stack). */
    suspend fun setBadgePending(stateId: String, pending: Boolean) = dao.setBadgePending(stateId, pending)

    /** Replaces the persisted stack with [stack] (oldest first), in one transaction. */
    suspend fun saveSuspendedStack(stack: List<SuspendedScreenState>) = dao.replaceSuspended(
        stack.mapIndexed { index, s ->
            SuspendedStateEntity(
                screenStateId = s.stateId,
                suspendedAt = s.suspendedAt,
                eventStillActive = s.eventStillActive,
                position = index,
            )
        },
    )
}
