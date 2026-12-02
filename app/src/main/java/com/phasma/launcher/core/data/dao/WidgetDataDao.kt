package com.phasma.launcher.core.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.phasma.launcher.core.data.entity.WidgetDataEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface WidgetDataDao {

    @Query("SELECT * FROM widget_data WHERE widgetId = :widgetId")
    fun observe(widgetId: String): Flow<WidgetDataEntity?>

    @Query("SELECT * FROM widget_data")
    fun observeAll(): Flow<List<WidgetDataEntity>>

    @Query("SELECT * FROM widget_data WHERE widgetId = :widgetId")
    suspend fun get(widgetId: String): WidgetDataEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(data: WidgetDataEntity)

    @Query("DELETE FROM widget_data WHERE widgetId = :widgetId")
    suspend fun delete(widgetId: String)
}
