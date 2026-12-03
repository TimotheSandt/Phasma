package com.phasma.launcher.core.data.entity

import androidx.room.ColumnInfo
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
 * How an active Screen State is shown (extension v1.4, `05_Extensions_ScreenStates_WidgetDSL`).
 * Only the data model exists for now: [OVERLAY_LEFT] behaves like [FULL_REPLACE] until the
 * navigation lot implements the overlay page (docs/GAPS.md).
 */
enum class DisplayMode {
    /** The Screen State replaces the Default State (current behaviour). */
    FULL_REPLACE,

    /** A minimised page is added on the left, the Default State stays visible. */
    OVERLAY_LEFT,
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
    /** Added in schema v4 (T-51). */
    @ColumnInfo(defaultValue = "FULL_REPLACE") val displayMode: DisplayMode = DisplayMode.FULL_REPLACE,
    /** Higher wins when several automatic triggers are met at once (schema v4, T-45). */
    @ColumnInfo(defaultValue = "0") val priority: Int = 0,
    /** Look of the launcher while the state is shown (`LauncherStyle` name), null: the global one (schema v9, T-110). */
    val launcherStyle: String? = null,
)
