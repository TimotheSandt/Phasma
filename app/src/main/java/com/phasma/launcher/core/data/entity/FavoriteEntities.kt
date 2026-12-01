package com.phasma.launcher.core.data.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** A named group of favorite widgets (T-73), in the user's order ([position]). */
@Entity(tableName = "favorite_groups")
data class FavoriteGroupEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val position: Int,
)

/**
 * One widget of a favorite group (T-73): what is needed to place a new copy of it, not a placed
 * widget. [kind] is `OFFICIAL` ([ref] = official kind id), `SYSTEM` ([ref] = provider
 * `ComponentName.flattenToString()`) or `JSON` ([jsonText] = the widget file, [ref] = its config id).
 * [width] × [height]: preferred size in home grid cells. Rows of a removed group are deleted with it
 * (`FavoriteDao.deleteGroup`, one transaction; no SQL foreign key, like the other tables).
 */
@Entity(tableName = "favorite_widgets", indices = [Index("groupId")])
data class FavoriteWidgetEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val groupId: Long,
    val position: Int,
    val kind: String,
    val ref: String,
    val label: String,
    val width: Int,
    val height: Int,
    val jsonText: String? = null,
)
