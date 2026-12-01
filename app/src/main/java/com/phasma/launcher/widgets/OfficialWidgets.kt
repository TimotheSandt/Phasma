package com.phasma.launcher.widgets

import com.phasma.launcher.core.data.entity.HomeAppEntity
import com.phasma.launcher.core.data.entity.WidgetEntity
import com.phasma.launcher.core.data.entity.WidgetType
import java.util.UUID

/**
 * Official PHASMA widgets (T-74), drawn natively in Compose. The kind is kept in the row's
 * `widgetId` (`official-<id>-<random>`), so no Room column is added (Q-29).
 */
enum class OfficialWidgetKind(
    val id: String,
    val label: String,
    val description: String,
    /** Sizes tried in order when the widget is added (columns × rows), largest first. */
    val sizes: List<Pair<Int, Int>>,
) {
    F1_LIVE(
        id = "f1",
        label = "F1 en direct",
        description = "Tracé du circuit et position des voitures (OpenF1, relecture de la dernière course)",
        sizes = listOf(4 to 3, 4 to 2, 3 to 2, 2 to 2),
    ),
}

/** Pure rules of official widgets (T-74), tested on the JVM. */
object OfficialWidgets {

    private const val PREFIX = "official-"

    fun widgetIdFor(kind: OfficialWidgetKind, random: String = UUID.randomUUID().toString().take(8)): String =
        "$PREFIX${kind.id}-$random"

    /** Kind of an official widget row, or null when [widget] is not one (or of an unknown kind). */
    fun kindOf(widget: WidgetEntity): OfficialWidgetKind? {
        if (widget.type != WidgetType.OFFICIAL) return null
        val id = widget.widgetId.removePrefix(PREFIX).substringBeforeLast('-')
        return OfficialWidgetKind.entries.firstOrNull { it.id == id }
    }

    /**
     * Sizes tried for a widget of [kind], in order: without [preferred], [OfficialWidgetKind.sizes];
     * with it (a favorite's stored size, T-73), that size clamped to [grid], then the official sizes
     * smaller than it that fit the grid.
     */
    fun sizes(kind: OfficialWidgetKind, preferred: Pair<Int, Int>?, grid: GridSize): List<Pair<Int, Int>> {
        if (preferred == null) return kind.sizes
        val own = preferred.first.coerceIn(1, grid.columns) to preferred.second.coerceIn(1, grid.rows)
        val smaller = kind.sizes.filter { (w, h) -> w <= grid.columns && h <= grid.rows && w * h < own.first * own.second }
        return (listOf(own) + smaller).distinct()
    }

    /**
     * New widget of [kind] in the first free area of page [pageIndex] that holds one of its
     * [OfficialWidgetKind.sizes] (largest first), around the page's widgets and pinned [apps]
     * (one grid, Q-10); null when none fits.
     */
    fun newWidget(
        kind: OfficialWidgetKind,
        pageIndex: Int,
        existing: List<WidgetEntity>,
        grid: GridSize,
        apps: List<HomeAppEntity> = emptyList(),
        widgetId: String = widgetIdFor(kind),
        preferred: Pair<Int, Int>? = null,
    ): WidgetEntity? {
        val pageId = SystemWidgetPlacement.pageIdFor(pageIndex)
        val occupied = WidgetGrid.resolveHome(
            SystemWidgetPlacement.drawable(existing.filter { it.pageId == pageId }),
            apps.filter { it.page == pageIndex },
            grid,
        ).placed.values
        val spot = sizes(kind, preferred, grid).firstNotNullOfOrNull { (w, h) ->
            if (w > grid.columns || h > grid.rows) null else WidgetGrid.findFreeSpot(w, h, occupied, grid)
        } ?: return null
        return WidgetEntity(
            widgetId = widgetId,
            type = WidgetType.OFFICIAL,
            pageId = pageId,
            x = spot.x.toFloat(),
            y = spot.y.toFloat(),
            width = spot.width,
            height = spot.height,
        )
    }
}
