package com.phasma.launcher.core.data.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Widget placement on a page.
 * Supports system widgets (AppWidgetHost), JSON-imported API widgets,
 * and SDK custom widgets.
 */
@Entity(tableName = "widgets")
data class WidgetEntity(
    @PrimaryKey val widgetId: String,
    val type: WidgetType = WidgetType.SYSTEM,
    val appWidgetId: Int = -1,       // For system widgets
    val jsonConfigPath: String? = null, // For JSON-imported widgets
    val depthLayerIndex: Int = 0,    // Z-order: 0 = foreground, N = behind layer N
    val pageId: String = "",
    val x: Float = 0f,
    val y: Float = 0f,
    val width: Int = 2,              // Grid units
    val height: Int = 2,             // Grid units
)

enum class WidgetType {
    SYSTEM,   // Standard Android AppWidget
    JSON,     // Imported from .json file
    SDK,      // Custom SDK widget (APK)
    OFFICIAL, // Official PHASMA widget drawn natively in Compose (T-74: F1); kind in the widgetId

    /** Read from a type this version does not know (row written by a newer version): never drawn nor polled. */
    UNKNOWN,
}
