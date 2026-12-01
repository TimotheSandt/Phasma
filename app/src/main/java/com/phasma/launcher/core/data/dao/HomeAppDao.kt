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

    /**
     * Page deletion (R-26): removes [removedIds], then writes [rewritten] with their own ids, in
     * one transaction. Delete-then-insert avoids passing through a taken cell while the pages are
     * renumbered (the unique cell index is checked row by row).
     */
    @Transaction
    suspend fun rewrite(removedIds: List<Long>, rewritten: List<HomeAppEntity>) {
        val ids = removedIds + rewritten.map { it.id }
        if (ids.isNotEmpty()) deleteByIds(ids)
        rewritten.forEach { insert(it) }
    }

    /** Moves widget [widgetId] to page [pageId] (`widgets` table, used by [deletePage]). */
    @Query("UPDATE widgets SET pageId = :pageId WHERE widgetId = :widgetId")
    suspend fun setWidgetPage(widgetId: String, pageId: String)

    /**
     * Page deletion (R-26) in one Room transaction: the apps ([rewrite]) and the widgets of the
     * renumbered pages ([widgetPages], widget id to new page id). A failure on the widgets rolls
     * the apps back too. The page count (DataStore) is saved by the caller afterwards.
     */
    @Transaction
    suspend fun deletePage(removedIds: List<Long>, rewritten: List<HomeAppEntity>, widgetPages: Map<String, String>) {
        if (removedIds.isNotEmpty() || rewritten.isNotEmpty()) rewrite(removedIds, rewritten)
        widgetPages.forEach { (widgetId, pageId) -> setWidgetPage(widgetId, pageId) }
    }

    @Query("DELETE FROM home_apps WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM home_apps WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>)
}
