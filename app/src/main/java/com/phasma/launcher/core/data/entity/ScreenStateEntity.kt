package com.phasma.launcher.core.data.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Lock screen behavior when a Screen State is suspended.
 */
enum class LockScreenSuspendBehavior {
    KEEP_SCREEN_STATE,
    REVERT_TO_DEFAULT,
}

/**
 * A Screen State is a complete interface configuration triggered
 * automatically or manually based on context (API data, schedule, etc.).
 */
@Entity(tableName = "screen_states")
data class ScreenStateEntity(
    @PrimaryKey val id: String,
    val name: String,
    val wallpaperId: Int = 0,
    val lockScreenOnSuspend: LockScreenSuspendBehavior = LockScreenSuspendBehavior.REVERT_TO_DEFAULT,
    val accentColor: Long = 0xFFBB86FC,
    val triggerJson: String = "{}",
    val pagesJson: String = "[]",
    val widgetsJson: String = "[]",
)
