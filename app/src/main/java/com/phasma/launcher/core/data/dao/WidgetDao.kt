package com.phasma.launcher.core.data.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.phasma.launcher.core.data.entity.WidgetDataEntity
import com.phasma.launcher.core.data.entity.WidgetEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface WidgetDao {

    @Query("SELECT * FROM widgets WHERE pageId = :pageId ORDER BY depthLayerIndex ASC")
    fun getWidgetsForPage(pageId: String): Flow<List<WidgetEntity>>

    /** Widgets imported from a .json file, polled by `WidgetPollingWorker`. */
    @Query("SELECT * FROM widgets WHERE type = 'JSON'")
    suspend fun getJsonWidgets(): List<WidgetEntity>

    /** The same widgets, live (the AOD picks its widgets among them, T-60). */
    @Query("SELECT * FROM widgets WHERE type = 'JSON'")
    fun observeJsonWidgets(): Flow<List<WidgetEntity>>

    /** Official PHASMA widgets (T-74), offered to Screen States. */
    @Query("SELECT * FROM widgets WHERE type = 'OFFICIAL'")
    suspend fun getOfficialWidgets(): List<WidgetEntity>

    @Query("SELECT * FROM widgets WHERE widgetId = :id")
    suspend fun getById(id: String): WidgetEntity?

    /** The widget, then null once it is removed (Screen State surfaces follow it). */
    @Query("SELECT * FROM widgets WHERE widgetId = :id")
    fun observeById(id: String): Flow<WidgetEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(widget: WidgetEntity)

    @Update
    suspend fun update(widget: WidgetEntity)

    /** Updates several widgets together: all or none (e.g. a move and the positions it normalises). */
    @Transaction
    suspend fun updateAll(widgets: List<WidgetEntity>) {
        widgets.forEach { update(it) }
    }

    @Delete
    suspend fun delete(widget: WidgetEntity)

    /** Polled data of a JSON widget (`widget_data`), deleted with its widget by [deleteWithData]. */
    @Query("DELETE FROM widget_data WHERE widgetId = :widgetId")
    suspend fun deleteDataOf(widgetId: String)

    /** Removes a widget and its `widget_data` row together: both or neither. */
    @Transaction
    suspend fun deleteWithData(widget: WidgetEntity) {
        delete(widget)
        deleteDataOf(widget.widgetId)
    }

    /** Writes a `widget_data` row as is; use [upsertDataIfPresent] from a refresh. */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertData(data: WidgetDataEntity)

    /**
     * Writes [data] only if its widget still exists, in one transaction: a refresh that started
     * before [deleteWithData] cannot recreate the row after it (no foreign key on `widget_data`).
     * @return false, with nothing written, if the widget is gone.
     */
    @Transaction
    suspend fun upsertDataIfPresent(data: WidgetDataEntity): Boolean {
        if (getById(data.widgetId) == null) return false
        upsertData(data)
        return true
    }

    /**
     * Writes [data] only if its widget still exists and still reads its configuration from
     * [configPath], in one transaction: a WebSocket message received with a configuration that
     * the editor has just replaced is not written (revue #56).
     * @return false, with nothing written, otherwise.
     */
    @Transaction
    suspend fun upsertDataIfConfig(data: WidgetDataEntity, configPath: String?): Boolean {
        val widget = getById(data.widgetId) ?: return false
        if (widget.jsonConfigPath != configPath) return false
        upsertData(data)
        return true
    }

    @Query("DELETE FROM widgets WHERE pageId = :pageId")
    suspend fun deleteAllForPage(pageId: String)
}
