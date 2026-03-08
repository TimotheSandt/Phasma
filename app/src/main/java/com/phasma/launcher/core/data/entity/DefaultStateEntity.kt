package com.phasma.launcher.core.data.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * A Default State is a complete, independent interface configuration
 * that serves as the permanent base outside of any active Screen State.
 */
@Entity(tableName = "default_states")
data class DefaultStateEntity(
    @PrimaryKey val id: String,
    val name: String,
    val wallpaperId: Int = 0,
    val isActive: Boolean = false,
    val pageLayoutJson: String = "[]",
    val dockAppsJson: String = "[]",
    val globalPageIds: String = "[]",
    val orderIndex: Int = 0,
)
