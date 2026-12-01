package com.phasma.launcher.widgets.favorites

import com.phasma.launcher.core.data.entity.FavoriteGroupEntity
import com.phasma.launcher.core.data.entity.FavoriteWidgetEntity
import com.phasma.launcher.widgets.GridRect
import com.phasma.launcher.widgets.GridSize
import com.phasma.launcher.widgets.OfficialWidgetKind
import com.phasma.launcher.widgets.OfficialWidgets
import com.phasma.launcher.widgets.WidgetGrid

/** What a favorite widget is a copy of (T-73); stored as its name in `favorite_widgets.kind`. */
enum class FavoriteKind { OFFICIAL, SYSTEM, JSON }

/**
 * A widget to put in a favorite group: enough to place a new copy of it later
 * ([FavoriteWidgetEntity] once stored). See [FavoriteWidgetEntity] for [ref] and [jsonText].
 */
data class FavoriteTemplate(
    val kind: FavoriteKind,
    val ref: String,
    val label: String,
    val width: Int,
    val height: Int,
    val jsonText: String? = null,
)

/** Pure rules of favorite groups (T-73), unit tested on the JVM (`FavoriteGroupsTest`). */
object FavoriteGroups {

    const val MAX_NAME_LENGTH = 40

    /** Kind of a stored row; null for a kind this version does not know (row written by a newer one). */
    fun kindOf(widget: FavoriteWidgetEntity): FavoriteKind? = FavoriteKind.entries.firstOrNull { it.name == widget.kind }

    /** Official widget kind of an `OFFICIAL` row, or null. */
    fun officialKindOf(widget: FavoriteWidgetEntity): OfficialWidgetKind? =
        if (kindOf(widget) != FavoriteKind.OFFICIAL) null else OfficialWidgetKind.entries.firstOrNull { it.id == widget.ref }

    /** [name] trimmed, inner blanks collapsed, cut to [MAX_NAME_LENGTH]; null when nothing is left. */
    fun cleanName(name: String): String? =
        name.trim().replace(Regex("\\s+"), " ").take(MAX_NAME_LENGTH).trimEnd().ifEmpty { null }

    /** "Favoris", then "Favoris 2", "Favoris 3"… : the first one no group in [existing] is named. */
    fun defaultName(existing: Collection<FavoriteGroupEntity>): String {
        val names = existing.mapTo(HashSet()) { it.name }
        return generateSequence(1) { it + 1 }.map { if (it == 1) "Favoris" else "Favoris $it" }.first { it !in names }
    }

    /** Position of a new group or widget after [positions] (0 when empty). */
    fun nextPosition(positions: Collection<Int>): Int = (positions.maxOrNull() ?: -1) + 1

    /** True when [entries] already hold the same widget as [template] (same kind and reference; same file for JSON). */
    fun contains(entries: Collection<FavoriteWidgetEntity>, template: FavoriteTemplate): Boolean =
        entries.any { it.kind == template.kind.name && it.ref == template.ref && (template.kind != FavoriteKind.JSON || it.jsonText == template.jsonText) }

    /** New row for [template] at the end of group [groupId] (whose widgets are [entries]). */
    fun newEntry(groupId: Long, entries: Collection<FavoriteWidgetEntity>, template: FavoriteTemplate) = FavoriteWidgetEntity(
        groupId = groupId,
        position = nextPosition(entries.map { it.position }),
        kind = template.kind.name,
        ref = template.ref,
        label = template.label,
        width = template.width.coerceAtLeast(1),
        height = template.height.coerceAtLeast(1),
        jsonText = template.jsonText,
    )

    /** [entries] in their order, numbered 0, 1, 2… */
    fun renumber(entries: List<FavoriteWidgetEntity>): List<FavoriteWidgetEntity> =
        entries.sortedWith(compareBy({ it.position }, { it.id })).mapIndexed { index, entry -> entry.copy(position = index) }

    /**
     * Order of a group after moving widget [id] by [offset] places (-1: up, +1: down), clamped to
     * the list; null when [id] is not in [entries] or does not move. Every row is renumbered.
     */
    fun move(entries: List<FavoriteWidgetEntity>, id: Long, offset: Int): List<FavoriteWidgetEntity>? {
        val ordered = renumber(entries).toMutableList()
        val from = ordered.indexOfFirst { it.id == id }
        if (from < 0) return null
        val to = (from + offset).coerceIn(0, ordered.lastIndex)
        if (to == from) return null
        ordered.add(to, ordered.removeAt(from))
        return ordered.mapIndexed { index, entry -> entry.copy(position = index) }
    }

    /** Rows of [after] whose position differs from [before] (the only ones to write). */
    fun changed(before: List<FavoriteWidgetEntity>, after: List<FavoriteWidgetEntity>): List<FavoriteWidgetEntity> {
        val old = before.associateBy { it.id }
        return after.filter { old[it.id] != it }
    }
}

/** Result of [FavoritePagePlanner.plan]: [placed] in the group's order, [skipped] (no room) by id. */
data class FavoritePagePlan(val placed: Map<Long, GridRect>, val skipped: List<Long>)

/**
 * Automatic placement of a favorite group on its own home page (T-73, "Créer une page avec ce
 * groupe"). Widgets are taken in the group's order; each goes to the first free area (reading
 * order: top row first, then left to right, [WidgetGrid.findFreeSpot]) that holds one of its
 * [sizes], tried in order. A widget with no room left is skipped, never overlapped.
 */
object FavoritePagePlanner {

    /** Sizes tried for [entry] (columns × rows), clamped to [grid]: its own, then the smaller official sizes. */
    fun sizes(entry: FavoriteWidgetEntity, grid: GridSize): List<Pair<Int, Int>> {
        val preferred = entry.width to entry.height
        val official = FavoriteGroups.officialKindOf(entry)
            ?: return listOf(entry.width.coerceIn(1, grid.columns) to entry.height.coerceIn(1, grid.rows))
        return OfficialWidgets.sizes(official, preferred, grid)
    }

    fun plan(entries: List<FavoriteWidgetEntity>, grid: GridSize, occupied: Collection<GridRect> = emptyList()): FavoritePagePlan {
        val taken = occupied.toMutableList()
        val placed = LinkedHashMap<Long, GridRect>()
        val skipped = mutableListOf<Long>()
        for (entry in entries.sortedWith(compareBy({ it.position }, { it.id }))) {
            val spot = sizes(entry, grid).firstNotNullOfOrNull { (w, h) -> WidgetGrid.findFreeSpot(w, h, taken, grid) }
            if (spot == null) {
                skipped += entry.id
            } else {
                placed[entry.id] = spot
                taken += spot
            }
        }
        return FavoritePagePlan(placed, skipped)
    }
}

/** Templates of the widgets that can go in a favorite group (T-73). */
object FavoriteTemplates {

    /** An official widget, at its largest size. */
    fun official(kind: OfficialWidgetKind): FavoriteTemplate {
        val (w, h) = kind.sizes.first()
        return FavoriteTemplate(FavoriteKind.OFFICIAL, kind.id, kind.label, w, h)
    }

    /** An Android widget of the picker, at the size the picker shows ([com.phasma.launcher.widgets.WidgetPickerCatalog.cells]). */
    fun system(provider: String, appLabel: String, widgetLabel: String, cells: Pair<Int, Int>): FavoriteTemplate =
        FavoriteTemplate(FavoriteKind.SYSTEM, provider, if (widgetLabel == appLabel) appLabel else "$appLabel · $widgetLabel", cells.first, cells.second)

    /** A JSON widget: its file [jsonText] (config [configId], name [label]) at [width] × [height]. */
    fun json(configId: String, label: String, jsonText: String, width: Int, height: Int): FavoriteTemplate =
        FavoriteTemplate(FavoriteKind.JSON, configId, label, width, height, jsonText)
}
