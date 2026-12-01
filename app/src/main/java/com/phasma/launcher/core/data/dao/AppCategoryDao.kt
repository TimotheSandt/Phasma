package com.phasma.launcher.core.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.phasma.launcher.core.data.entity.AppCategoryEntity
import com.phasma.launcher.core.data.entity.AppCategoryOverrideEntity
import kotlinx.coroutines.flow.Flow

/** Categories of the app drawer and the user's corrections (T-70, schema v8). */
@Dao
interface AppCategoryDao {

    @Query("SELECT * FROM app_categories ORDER BY position, id")
    fun observeCategories(): Flow<List<AppCategoryEntity>>

    @Query("SELECT * FROM app_categories ORDER BY position, id")
    suspend fun getCategories(): List<AppCategoryEntity>

    @Insert
    suspend fun insertCategory(category: AppCategoryEntity): Long

    @Insert
    suspend fun insertCategories(categories: List<AppCategoryEntity>)

    @Query("UPDATE app_categories SET name = :name WHERE id = :id")
    suspend fun renameCategory(id: Long, name: String)

    @Query("DELETE FROM app_categories WHERE id = :id")
    suspend fun deleteCategoryRow(id: Long)

    @Query("DELETE FROM app_category_overrides WHERE categoryId = :categoryId")
    suspend fun deleteOverridesOf(categoryId: Long)

    /** Deletes the category and the corrections that pointed to it (those apps are classified again). */
    @Transaction
    suspend fun deleteCategory(id: Long) {
        deleteOverridesOf(id)
        deleteCategoryRow(id)
    }

    @Query("SELECT * FROM app_category_overrides ORDER BY packageName")
    fun observeOverrides(): Flow<List<AppCategoryOverrideEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertOverride(override: AppCategoryOverrideEntity)

    @Query("DELETE FROM app_category_overrides WHERE packageName = :packageName")
    suspend fun deleteOverride(packageName: String)
}
