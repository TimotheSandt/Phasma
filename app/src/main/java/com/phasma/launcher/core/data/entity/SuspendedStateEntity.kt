package com.phasma.launcher.core.data.entity

import androidx.room.ColumnInfo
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
    /**
     * Place in the left stack (schema v4, T-52): 0 is the oldest suspension, the highest value is the
     * most recent one, shown right next to Home (index -1).
     */
    @ColumnInfo(defaultValue = "0") val position: Int = 0,
    /**
     * The event came back while suspended and the user has not seen the badge yet (schema v5,
     * T-48, Q-19). Kept by [com.phasma.launcher.core.data.dao.ScreenStateDao.replaceSuspended];
     * changed with `setBadgePending`. Not shown by any UI yet.
     */
    @ColumnInfo(defaultValue = "0") val badgePending: Boolean = false,
)
