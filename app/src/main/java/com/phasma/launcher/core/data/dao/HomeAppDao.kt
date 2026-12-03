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

    /** Area of widget [widgetId] (`widgets` table, used by [arrange]). */
    @Query("UPDATE widgets SET x = :x, y = :y, width = :width, height = :height WHERE widgetId = :widgetId")
    suspend fun setWidgetArea(widgetId: String, x: Float, y: Float, width: Int, height: Int)

    /**
     * One item moved or resized over others, which make room (T-84): the apps of the page are
     * written again ([rewrite]: no pass through a taken cell) and the widgets moved
     * ([widgetAreas]: id to x, y, width, height), all in one transaction.
     */
    @Transaction
    suspend fun arrange(rewritten: List<HomeAppEntity>, widgetAreas: Map<String, List<Int>>) {
        if (rewritten.isNotEmpty()) rewrite(emptyList(), rewritten)
        widgetAreas.forEach { (widgetId, area) -> setWidgetArea(widgetId, area[0].toFloat(), area[1].toFloat(), area[2], area[3]) }
    }

    /** Every app of page [from] (all Default States) goes to page [to] (T-86). */
    @Query("UPDATE home_apps SET page = :to WHERE page = :from")
    suspend fun movePage(from: Int, to: Int)

    /** Every widget of page [from] goes to page [to] (T-86). */
    @Query("UPDATE widgets SET pageId = :to WHERE pageId = :from")
    suspend fun moveWidgetPage(from: String, to: String)

    /**
     * An empty page of a Screen State deleted (T-86): the pages after it move back by one, in
     * order ([pageMoves]: from to to, apps; [widgetPageMoves]: the same for the widgets), in
     * one transaction.
     */
    @Transaction
    suspend fun shiftPages(pageMoves: List<List<Int>>, widgetPageMoves: List<List<String>>) {
        pageMoves.forEach { (from, to) -> movePage(from, to) }
        widgetPageMoves.forEach { (from, to) -> moveWidgetPage(from, to) }
    }

    @Query("DELETE FROM home_apps WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM home_apps WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>)
}
