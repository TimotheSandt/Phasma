package com.phasma.launcher.core.data.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * App pinned on a home page (T-69): its launcher activity ([packageName] / [className], i.e. the
 * ComponentName) in cell ([cellX], [cellY]) of the app grid of page [page] (index of the home
 * page, 0 = first) of the Default State [defaultStateId] (schema v5, T-50, QUESTIONS.md Q-20).
 * The unique index keeps two apps out of the same cell of one Default State.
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
    /** `default_states.id` whose home pages hold this app (schema v5). */
    val defaultStateId: String = "",
)
