package com.phasma.launcher.core.data.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Last data fetched for a JSON widget (T-40, schema v2).
 *
 * One row per widget, replaced on every polling round. On failure the previous values and
 * [fetchedAt] are kept so the widget can still show stale data, and [lastError] says why.
 * Values never contain tokens: only the fields extracted from the API response.
 */
@Entity(tableName = "widget_data")
data class WidgetDataEntity(
    @PrimaryKey val widgetId: String,
    /** Field id → text value, as a JSON object (see `WidgetValuesCodec`). */
    val valuesJson: String = "{}",
    /** Epoch millis of the last successful fetch, null if never fetched. */
    val fetchedAt: Long? = null,
    /** Epoch millis of the last attempt, successful or not. */
    val lastAttemptAt: Long = 0L,
    /** Error of the last attempt, null if it succeeded. */
    val lastError: String? = null,
)
