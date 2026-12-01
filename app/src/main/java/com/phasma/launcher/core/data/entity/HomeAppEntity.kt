package com.phasma.launcher.core.data.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * App pinned on a home page (T-69): its launcher activity ([packageName] / [className], i.e. the
 * ComponentName) in cell ([cellX], [cellY]) of the app grid of page [page] (index of the home
 * page, 0 = first). The unique index keeps two apps out of the same cell.
 */
@Entity(
    tableName = "home_apps",
    indices = [Index(value = ["page", "cellX", "cellY"], unique = true)],
)
data class HomeAppEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val page: Int,
    val packageName: String,
    val className: String,
    val cellX: Int,
    val cellY: Int,
)
