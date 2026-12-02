package com.phasma.launcher.core.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.phasma.launcher.core.data.entity.FavoriteGroupEntity
import com.phasma.launcher.core.data.entity.FavoriteWidgetEntity
import kotlinx.coroutines.flow.Flow

/** Favorite widget groups (T-73, schema v7). */
@Dao
interface FavoriteDao {

    @Query("SELECT * FROM favorite_groups ORDER BY position, id")
    fun observeGroups(): Flow<List<FavoriteGroupEntity>>

    @Query("SELECT * FROM favorite_widgets ORDER BY groupId, position, id")
    fun observeWidgets(): Flow<List<FavoriteWidgetEntity>>

    @Query("SELECT * FROM favorite_groups ORDER BY position, id")
    suspend fun getGroups(): List<FavoriteGroupEntity>

    @Query("SELECT * FROM favorite_groups WHERE id = :id")
    suspend fun getGroup(id: Long): FavoriteGroupEntity?

    @Query("SELECT * FROM favorite_widgets WHERE groupId = :groupId ORDER BY position, id")
    suspend fun getWidgets(groupId: Long): List<FavoriteWidgetEntity>

    @Query("SELECT * FROM favorite_widgets WHERE id = :id")
    suspend fun getWidget(id: Long): FavoriteWidgetEntity?

    @Insert
    suspend fun insertGroup(group: FavoriteGroupEntity): Long

    @Update
    suspend fun updateGroup(group: FavoriteGroupEntity)

    @Insert
    suspend fun insertWidget(widget: FavoriteWidgetEntity): Long

    @Update
    suspend fun updateWidgets(widgets: List<FavoriteWidgetEntity>)

    @Query("DELETE FROM favorite_widgets WHERE id = :id")
    suspend fun deleteWidget(id: Long)

    @Query("DELETE FROM favorite_widgets WHERE groupId = :groupId")
    suspend fun deleteWidgetsOf(groupId: Long)

    @Query("DELETE FROM favorite_groups WHERE id = :id")
    suspend fun deleteGroupRow(id: Long)

    /** Removes the group and its widgets together. */
    @Transaction
    suspend fun deleteGroup(id: Long) {
        deleteWidgetsOf(id)
        deleteGroupRow(id)
    }

    /** Removes widget [id] and stores the new order of the rest of its group ([renumbered]). */
    @Transaction
    suspend fun deleteWidgetAndRenumber(id: Long, renumbered: List<FavoriteWidgetEntity>) {
        deleteWidget(id)
        updateWidgets(renumbered)
    }
}
