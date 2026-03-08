package com.phasma.launcher.core.data.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.phasma.launcher.core.data.entity.ScreenStateEntity
import com.phasma.launcher.core.data.entity.SuspendedStateEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ScreenStateDao {

    // --- Screen States ---

    @Query("SELECT * FROM screen_states")
    fun getAllScreenStates(): Flow<List<ScreenStateEntity>>

    @Query("SELECT * FROM screen_states WHERE id = :id")
    suspend fun getScreenStateById(id: String): ScreenStateEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertScreenState(state: ScreenStateEntity)

    @Update
    suspend fun updateScreenState(state: ScreenStateEntity)

    @Delete
    suspend fun deleteScreenState(state: ScreenStateEntity)

    // --- Suspended States (left pages) ---

    @Query("SELECT * FROM suspended_states ORDER BY suspendedAt ASC")
    fun getAllSuspended(): Flow<List<SuspendedStateEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSuspended(suspended: SuspendedStateEntity)

    @Query("DELETE FROM suspended_states WHERE screenStateId = :stateId")
    suspend fun removeSuspended(stateId: String)

    @Query("DELETE FROM suspended_states")
    suspend fun clearAllSuspended()
}
