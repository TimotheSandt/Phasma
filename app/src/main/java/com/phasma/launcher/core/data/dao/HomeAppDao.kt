package com.phasma.launcher.core.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.phasma.launcher.core.data.entity.HomeAppEntity
import kotlinx.coroutines.flow.Flow

/** Apps pinned on the home pages (T-69). */
@Dao
interface HomeAppDao {

    @Query("SELECT * FROM home_apps ORDER BY page, cellY, cellX")
    fun observeAll(): Flow<List<HomeAppEntity>>

    @Query("SELECT * FROM home_apps ORDER BY page, cellY, cellX")
    suspend fun getAll(): List<HomeAppEntity>

    /** Fails (SQLiteConstraintException) if the cell is already taken. Returns the new id. */
    @Insert
    suspend fun insert(app: HomeAppEntity): Long

    @Update
    suspend fun update(app: HomeAppEntity)

    /** Moves several apps together: all or none (page count reduction). */
    @Transaction
    suspend fun updateAll(apps: List<HomeAppEntity>) {
        apps.forEach { update(it) }
    }

    @Query("DELETE FROM home_apps WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM home_apps WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>)
}
