package com.phasma.launcher.widgets.official

import com.phasma.launcher.widgets.OfficialWidgetKind
import com.phasma.launcher.widgets.OfficialWidgets

/**
 * Condition sources without a widget (T-124, Timothe's test of 2026-12-05: a Screen State must be
 * able to follow « un widget qui n'est pas que un écran »). Each one publishes the fields of one
 * family of official widgets (battery, weather, agenda…) in `widget_data`, like a placed widget,
 * but is placed on no page: [OfficialDataRefresher] reads it only while a state's condition uses
 * it. Pure, unit-tested.
 */
object OfficialSources {

    /**
     * One source per family of fields, with its name in the condition editor. Left out: the
     * kinds whose fields need a setting first (a countdown's date, a repository's name).
     */
    val all: List<Pair<OfficialWidgetKind, String>> = listOf(
        OfficialWidgetKind.BATTERY to "Batterie",
        OfficialWidgetKind.WEATHER to "Météo ici",
        OfficialWidgetKind.NEXT_EVENT to "Agenda",
        OfficialWidgetKind.STEPS to "Pas",
        OfficialWidgetKind.HEART to "Fréquence cardiaque",
        OfficialWidgetKind.SLEEP to "Sommeil",
        OfficialWidgetKind.F1_NEXT to "Formule 1 : séances",
        OfficialWidgetKind.F1_DRIVERS to "Formule 1 : pilotes",
        OfficialWidgetKind.F1_TEAMS to "Formule 1 : écuries",
        OfficialWidgetKind.GITHUB_INBOX to "GitHub : à traiter",
    )

    private const val SUFFIX = "source"

    /** Id of the source of [kind]'s fields: `official-<kind>-source`, read back by [OfficialWidgets.kindOfId]. */
    fun idFor(kind: OfficialWidgetKind): String = OfficialWidgets.widgetIdFor(kind, random = SUFFIX)

    /** True when [widgetId] is a source of [all], not a placed widget. */
    fun isSource(widgetId: String): Boolean {
        val kind = OfficialWidgets.kindOfId(widgetId) ?: return false
        return widgetId == idFor(kind) && all.any { it.first == kind }
    }

    /** Settings a source reads with: the weather of the current position; nothing for the others. */
    fun settingsFor(kind: OfficialWidgetKind): Map<String, String> =
        if (kind == OfficialWidgetKind.WEATHER) WeatherPlaceSetting.write(WeatherPlaceSetting.Choice.Here) else emptyMap()

    private val ID = Regex("official-[a-z0-9_-]+?-$SUFFIX")

    /**
     * What one refresh round reads: the [placed] official widgets (id and kind), then the sources
     * the stored conditions ([triggerJsons]) use (revue #143: the round's choice, tested).
     */
    fun toRead(placed: List<Pair<String, OfficialWidgetKind>>, triggerJsons: List<String>): List<Pair<String, OfficialWidgetKind>> =
        placed + usedBy(triggerJsons).sorted().mapNotNull { id -> OfficialWidgets.kindOfId(id)?.let { id to it } }

    /** Rows of `widget_data` ([rowIds]) to remove: official ones (placed or source) no longer read. */
    fun staleRows(rowIds: List<String>, read: List<Pair<String, OfficialWidgetKind>>): List<String> {
        val kept = read.mapTo(HashSet()) { it.first }
        return rowIds.filter { it.startsWith("official-") && it !in kept }
    }

    /** Sources that the conditions of the states ([triggerJsons], as stored) use. */
    fun usedBy(triggerJsons: List<String>): Set<String> =
        triggerJsons.flatMapTo(HashSet()) { json -> ID.findAll(json).map { it.value }.filter(::isSource).toList() }
}
