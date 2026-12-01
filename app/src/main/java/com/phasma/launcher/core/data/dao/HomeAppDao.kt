package com.phasma.launcher.core.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.phasma.launcher.core.data.entity.HomeAppEntity
import kotlinx.coroutines.flow.Flow

/** Apps pinned on the home pages (T-69), per Default State since schema v5 (T-50). */
@Dao
interface HomeAppDao {

    /** Apps of one Default State's home pages. */
    @Query("SELECT * FROM home_apps WHERE defaultStateId = :defaultStateId ORDER BY page, cellY, cellX")
    fun observeFor(defaultStateId: String): Flow<List<HomeAppEntity>>

    @Query("SELECT * FROM home_apps WHERE defaultStateId = :defaultStateId ORDER BY page, cellY, cellX")
    suspend fun getFor(defaultStateId: String): List<HomeAppEntity>

    /** Every pinned app, of every Default State (uninstall clean-up, page count change). */
    @Query("SELECT * FROM home_apps ORDER BY defaultStateId, page, cellY, cellX")
    suspend fun getAll(): List<HomeAppEntity>

    /** Fails (SQLiteConstraintException) if the cell is already taken. Returns the new id. */
    @Insert
    suspend fun insert(app: HomeAppEntity): Long

    @Query("SELECT COUNT(*) FROM default_states WHERE id = :defaultStateId")
    suspend fun countDefaultState(defaultStateId: String): Int

    /**
     * Inserts [app] only if its Default State still exists, in one transaction: a concurrent
     * `DefaultStateDao.deleteAndKeepOneActive` (also a transaction) cannot leave it orphaned.
     * Returns the new id, or null (nothing written) if the Default State is gone.
     */
    @Transaction
    suspend fun insertIfDefaultStateExists(app: HomeAppEntity): Long? =
        if (countDefaultState(app.defaultStateId) == 0) null else insert(app)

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
