package com.phasma.launcher.core.data.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.phasma.launcher.core.data.entity.DefaultStateEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface DefaultStateDao {

    @Query("SELECT * FROM default_states ORDER BY orderIndex ASC")
    fun getAll(): Flow<List<DefaultStateEntity>>

    @Query("SELECT * FROM default_states WHERE isActive = 1 LIMIT 1")
    fun getActive(): Flow<DefaultStateEntity?>

    @Query("SELECT * FROM default_states WHERE id = :id")
    suspend fun getById(id: String): DefaultStateEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(state: DefaultStateEntity)

    @Update
    suspend fun update(state: DefaultStateEntity)

    @Delete
    suspend fun delete(state: DefaultStateEntity)

    @Query("UPDATE default_states SET isActive = 0")
    suspend fun deactivateAll()

    @Query("UPDATE default_states SET isActive = 1 WHERE id = :id")
    suspend fun activate(id: String)

    @Query("SELECT * FROM default_states ORDER BY orderIndex ASC")
    suspend fun getAllOnceOrdered(): List<DefaultStateEntity>

    @Query("SELECT * FROM default_states WHERE isActive = 1 LIMIT 1")
    suspend fun getActiveOnce(): DefaultStateEntity?

    /** Makes [id] the only active Default State, in one statement. */
    @Query("UPDATE default_states SET isActive = CASE WHEN id = :id THEN 1 ELSE 0 END")
    suspend fun setOnlyActive(id: String)

    /** Index after the last one (0 for an empty table): stays at the end after deletions. */
    @Query("SELECT COALESCE(MAX(orderIndex) + 1, 0) FROM default_states")
    suspend fun nextOrderIndex(): Int

    @Query("SELECT COUNT(*) FROM default_states")
    suspend fun count(): Int

    /** Inserts [state] and makes it the only active one: all or nothing. */
    @Transaction
    suspend fun insertAsOnlyActive(state: DefaultStateEntity) {
        insert(state)
        setOnlyActive(state.id)
    }

    /** Apps pinned on the home pages of Default State [id] (schema v6, T-50). */
    @Query("DELETE FROM home_apps WHERE defaultStateId = :id")
    suspend fun deleteHomeAppsOf(id: String)

    /** Copies the apps of page [page] of [sourceId] to the same page and cells of [targetId]. */
    @Query(
        "INSERT INTO home_apps (defaultStateId, page, packageName, className, cellX, cellY, spanX, spanY) " +
            "SELECT :targetId, page, packageName, className, cellX, cellY, spanX, spanY FROM home_apps " +
            "WHERE defaultStateId = :sourceId AND page = :page",
    )
    suspend fun copyHomeAppsOfPage(sourceId: String, page: Int, targetId: String)

    /**
     * Inserts [state] and, if [copyFrom] is set (source Default State id, page), copies the apps of
     * that page into it: all or nothing.
     */
    @Transaction
    suspend fun insertWithApps(state: DefaultStateEntity, copyFrom: Pair<String, Int>?) {
        insert(state)
        copyFrom?.let { (sourceId, page) -> copyHomeAppsOfPage(sourceId, page, state.id) }
    }

    /**
     * Deletes [state] and its pinned apps; if it was active, the first remaining one (by
     * `orderIndex`) becomes active. All or nothing: an interruption keeps the deleted state, still active.
     */
    @Transaction
    suspend fun deleteAndKeepOneActive(state: DefaultStateEntity) {
        delete(state)
        deleteHomeAppsOf(state.id)
        if (state.isActive) getAllOnceOrdered().firstOrNull()?.let { setOnlyActive(it.id) }
    }
}
