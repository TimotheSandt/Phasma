package com.phasma.launcher.core.data.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Persisted suspended Screen State — survives reboots.
 * Each suspended state occupies one synthetic page to the left of Home.
 */
@Entity(tableName = "suspended_states")
data class SuspendedStateEntity(
    @PrimaryKey val screenStateId: String,
    val suspendedAt: Long,
    val eventStillActive: Boolean = true,
)
