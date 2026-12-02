package com.phasma.launcher.core.data.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * App pinned on a home page (T-69): its launcher activity ([packageName] / [className], i.e. the
 * ComponentName) with its top-left cell ([cellX], [cellY]) on the grid of page [page] (index of
 * the home page, 0 = first) of the Default State [defaultStateId] (schema v6, T-50, QUESTIONS.md
 * Q-20), shared with the widgets (QUESTIONS.md Q-10). [spanX] × [spanY] is the area it takes
 * (1 × 1 by default; a larger square shows a larger icon, Q-22). The unique index keeps two apps
 * of one Default State from starting in the same cell; overlaps with spans and widgets are
 * refused by the placement code.
 */
@Entity(
    tableName = "home_apps",
    indices = [Index(value = ["defaultStateId", "page", "cellX", "cellY"], unique = true)],
)
data class HomeAppEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val page: Int,
    val packageName: String,
    val className: String,
    val cellX: Int,
    val cellY: Int,
    /** `default_states.id` whose home pages hold this app (schema v6). */
    val defaultStateId: String = "",
    @ColumnInfo(defaultValue = "1") val spanX: Int = 1,
    @ColumnInfo(defaultValue = "1") val spanY: Int = 1,
)
