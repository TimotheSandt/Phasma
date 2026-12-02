package com.phasma.launcher.core.data.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * A category of the app drawer (T-70, schema v8). [builtInKey] names a default category (its
 * rules follow it when renamed), null for one the user added. The defaults are written by the
 * launcher when the table is empty, not by the migration.
 */
@Entity(tableName = "app_categories")
data class AppCategoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val position: Int,
    val builtInKey: String? = null,
)

/**
 * The user's correction for one package (T-70): it always wins. [label] and [androidCategory]
 * (`ApplicationInfo.category`) are kept for training, even after the app is uninstalled. Rows of
 * a deleted category are deleted with it (`AppCategoryDao.deleteCategory`).
 */
@Entity(tableName = "app_category_overrides", indices = [Index("categoryId")])
data class AppCategoryOverrideEntity(
    @PrimaryKey val packageName: String,
    val categoryId: Long,
    val label: String,
    val androidCategory: Int,
)
