package com.phasma.launcher.core.data.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.phasma.launcher.core.data.entity.ScreenStateEntity
import com.phasma.launcher.core.data.entity.SuspendedStateEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ScreenStateDao {

    // --- Screen States ---

    @Query("SELECT * FROM screen_states ORDER BY priority DESC, id ASC")
    fun getAllScreenStates(): Flow<List<ScreenStateEntity>>

    @Query("SELECT * FROM screen_states WHERE id = :id")
    suspend fun getScreenStateById(id: String): ScreenStateEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertScreenState(state: ScreenStateEntity)

    @Update
    suspend fun updateScreenState(state: ScreenStateEntity)

    @Delete
    suspend fun deleteScreenState(state: ScreenStateEntity)

    @Query("DELETE FROM screen_states WHERE id = :id")
    suspend fun deleteScreenStateById(id: String)

    /** Deletes a Screen State and its left page, together. */
    @Transaction
    suspend fun deleteScreenStateAndSuspension(id: String) {
        removeSuspended(id)
        deleteScreenStateById(id)
    }

    // --- Suspended States (left pages) ---

    /** Left stack, oldest first: the last one is right next to Home (index -1). */
    @Query("SELECT * FROM suspended_states ORDER BY position ASC, suspendedAt ASC, screenStateId ASC")
    fun getAllSuspended(): Flow<List<SuspendedStateEntity>>

    @Query("SELECT * FROM suspended_states ORDER BY position ASC, suspendedAt ASC, screenStateId ASC")
    suspend fun getAllSuspendedOnce(): List<SuspendedStateEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSuspended(suspended: SuspendedStateEntity)

    @Query("DELETE FROM suspended_states WHERE screenStateId = :stateId")
    suspend fun removeSuspended(stateId: String)

    @Query("DELETE FROM suspended_states")
    suspend fun clearAllSuspended()

    /** Sets the « badge not seen yet » flag of a suspended state (schema v5, T-48 / Q-19). */
    @Query("UPDATE suspended_states SET badgePending = :pending WHERE screenStateId = :stateId")
    suspend fun setBadgePending(stateId: String, pending: Boolean)

    /**
     * Replaces the whole left stack: all or nothing (T-52). A state that stays in the stack keeps its
     * `badgePending` flag (the engine does not know it): only [setBadgePending] clears it.
     */
    @Transaction
    suspend fun replaceSuspended(stack: List<SuspendedStateEntity>) {
        val pending = getAllSuspendedOnce().filter { it.badgePending }.mapTo(HashSet()) { it.screenStateId }
        clearAllSuspended()
        stack.forEach { insertSuspended(if (it.screenStateId in pending) it.copy(badgePending = true) else it) }
    }
}
