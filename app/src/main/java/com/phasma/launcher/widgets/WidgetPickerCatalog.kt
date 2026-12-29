package com.phasma.launcher.widgets

import java.text.Collator
import java.util.Locale

/**
 * What the widget picker needs to know about one provider (from `AppWidgetProviderInfo`,
 * read by [WidgetPickerRepository]). Pure data so that grouping and sorting are unit tested.
 */
data class WidgetProviderSummary(
    /** `ComponentName.flattenToString()` of the provider: its identity in the picker. */
    val provider: String,
    val packageName: String,
    val label: String,
    val minWidthDp: Float,
    val minHeightDp: Float,
    /** Android 12+ `targetCellWidth` / `targetCellHeight`; 0 when the provider gives none. */
    val targetCellWidth: Int = 0,
    val targetCellHeight: Int = 0,
    /** Provider meant for the home screen (`WIDGET_CATEGORY_HOME_SCREEN`). */
    val homeScreen: Boolean = true,
)

/** One app of the picker's first screen and its widgets. */
data class WidgetAppGroup(
    val packageName: String,
    val appLabel: String,
    val widgets: List<WidgetProviderSummary>,
)

/**
 * Tabs of the widget picker (Q-23, T-72), in the order shown and swiped: [PHASMA] (official and
 * JSON widgets), [SYSTEM] (Android widgets of the installed apps) and [FAVORITES] (T-73).
 * [EXTRA] (widgets of installed extensions) is planned and listed in docs/GAPS.md: it is not in
 * [visible], so nothing unfinished is shown.
 */
enum class WidgetPickerTab(val title: String) {
    PHASMA("PHASMA"),
    SYSTEM("Apps"),
    FAVORITES("Favoris"),
    EXTRA("Widgets supplémentaires"),
    ;

    companion object {
        val visible: List<WidgetPickerTab> = listOf(PHASMA, SYSTEM, FAVORITES)
    }
}

/** How a widget is previewed in the picker. */
enum class PreviewSource { IMAGE, LAYOUT, ICON }

/** Pure rules of the built-in widget picker (T-31, Q-23). */
object WidgetPickerCatalog {

    /**
     * Home-screen providers grouped by app. Apps are sorted by label (locale-aware, accents and
     * case ignored), then package; the widgets of an app by label, then provider. [appLabel]
     * gives the app's name, or null / blank to fall back on the package name.
     */
    fun group(
        providers: List<WidgetProviderSummary>,
        appLabel: (String) -> String?,
        locale: Locale = Locale.getDefault(),
    ): List<WidgetAppGroup> {
        val collator = Collator.getInstance(locale).apply { strength = Collator.SECONDARY }
        val byLabel = Comparator<String> { a, b -> collator.compare(a, b) }
        return providers
            .filter { it.homeScreen }
            .groupBy { it.packageName }
            .map { (pkg, widgets) ->
                WidgetAppGroup(
                    packageName = pkg,
                    appLabel = appLabel(pkg)?.takeIf { it.isNotBlank() } ?: pkg,
                    widgets = widgets.sortedWith(compareBy(byLabel) { w: WidgetProviderSummary -> w.label }.thenBy { it.provider }),
                )
            }
            .sortedWith(compareBy(byLabel) { g: WidgetAppGroup -> g.appLabel }.thenBy { it.packageName })
    }

    /**
     * Size shown under a widget, in home grid cells (columns × rows): the provider's Android 12
     * target size when it gives one, else the cells its minimum size needs
     * ([SystemWidgetPlacement.cellsFor], the rule used when it is placed).
     */
    fun cells(widget: WidgetProviderSummary): Pair<Int, Int> {
        val w = widget.targetCellWidth.takeIf { it > 0 } ?: SystemWidgetPlacement.cellsFor(widget.minWidthDp, Int.MAX_VALUE)!!
        val h = widget.targetCellHeight.takeIf { it > 0 } ?: SystemWidgetPlacement.cellsFor(widget.minHeightDp, Int.MAX_VALUE)!!
        return w to h
    }

    fun sizeLabel(widget: WidgetProviderSummary): String = cells(widget).let { (w, h) -> "$w × $h" }

    /**
     * Preview to draw: the static image when the provider has one (drawn off the main thread
     * and cached), else its Android 12 preview layout, else the app icon. While the image is
     * still loading ([imagePending]) the icon is shown, never the layout: it would be inflated
     * on the main thread only to be replaced.
     */
    fun previewSource(hasImage: Boolean, hasLayout: Boolean, imagePending: Boolean = false): PreviewSource = when {
        hasImage -> PreviewSource.IMAGE
        imagePending -> PreviewSource.ICON
        hasLayout -> PreviewSource.LAYOUT
        else -> PreviewSource.ICON
    }
}

/** A tile of the « PHASMA » tab (T-98): a category of official widgets, or the JSON widgets. */
data class PhasmaPickerSection(
    val key: String,
    val label: String,
    val symbol: String,
    /** Number of widgets; null while the JSON list is read. */
    val count: Int?,
    /** The category shown, or null for the JSON widgets. */
    val category: OfficialCategory?,
)

/** Tiles of the « PHASMA » tab (T-98), pure: one per category that has widgets, then « Widgets JSON ». */
object PhasmaPickerSections {
    const val JSON_KEY = "json"

    fun symbol(category: OfficialCategory): String = when (category) {
        OfficialCategory.CLOCKS -> "🕒"
        OfficialCategory.WEATHER -> "⛅"
        OfficialCategory.HEALTH -> "❤️"
        OfficialCategory.AGENDA -> "📅"
        OfficialCategory.PROJECTS -> "🛠️"
        OfficialCategory.TOOLS -> "🔋"
        OfficialCategory.F1 -> "🏎️"
        OfficialCategory.DEVICE -> "📱"
        OfficialCategory.USAGE -> "⏳"
        OfficialCategory.MEDIA -> "🎵"
        OfficialCategory.PRODUCTIVITY -> "✅"
        OfficialCategory.ONLINE -> "🌐"
        OfficialCategory.FUN -> "🎲"
    }

    /** Official widgets whose name, description or category match [query] (T-105; case and accents ignored). */
    fun search(query: String): List<OfficialWidgetKind> {
        fun fold(t: String) = java.text.Normalizer.normalize(t.lowercase(), java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
        val words = fold(query).split(' ').filter { it.isNotBlank() }
        if (words.isEmpty()) return emptyList()
        return OfficialWidgetKind.entries.filter { kind ->
            val text = fold(kind.label + " " + kind.description + " " + kind.category.label)
            words.all { text.contains(it) }
        }
    }

    fun sections(officialAvailable: Boolean, jsonCount: Int?): List<PhasmaPickerSection> {
        val official = if (!officialAvailable) emptyList() else OfficialCategory.entries.mapNotNull { category ->
            val count = OfficialWidgetKind.entries.count { it.category == category }
            if (count == 0) null else PhasmaPickerSection(category.name, category.label, symbol(category), count, category)
        }
        return official + PhasmaPickerSection(JSON_KEY, "Widgets JSON", "{ }", jsonCount, null)
    }
}
