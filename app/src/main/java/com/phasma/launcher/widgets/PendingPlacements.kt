package com.phasma.launcher.widgets

/** One placement request: the area asked for and the request's unique [token]. */
data class PendingPlacement(val rect: GridRect, val token: Long)

/**
 * Positions chosen by the user (T-33), shown until the database confirms them or the save
 * fails. Each request gets its own token, so the failure of an older request cannot drop a
 * newer one for the same widget. [entries] is a snapshot-state map in the UI, a plain map in tests.
 */
class PendingPlacements(private val entries: MutableMap<String, PendingPlacement>) {

    private var nextToken = 0L

    /** Pending areas by widget id. */
    fun areas(): Map<String, GridRect> = entries.mapValues { it.value.rect }

    /** Records a request for [widgetId] and returns its token. */
    fun put(widgetId: String, rect: GridRect): Long {
        val token = ++nextToken
        entries[widgetId] = PendingPlacement(rect, token)
        return token
    }

    /** The request [token] failed: the widget goes back to its stored area. */
    fun failed(widgetId: String, token: Long) {
        if (entries[widgetId]?.token == token) entries.remove(widgetId)
    }

    /** Drops the requests the database now matches, and those of widgets that are gone. */
    fun confirm(stored: Map<String, GridRect>) {
        entries.keys.toList().forEach { id ->
            val area = stored[id]
            if (area == null || area == entries[id]?.rect) entries.remove(id)
        }
    }
}
