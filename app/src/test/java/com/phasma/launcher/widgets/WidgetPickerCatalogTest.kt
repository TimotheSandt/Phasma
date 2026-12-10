package com.phasma.launcher.widgets

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.Locale

class WidgetPickerCatalogTest {

    private fun widget(pkg: String, cls: String, label: String, homeScreen: Boolean = true, minW: Float = 40f, minH: Float = 40f) =
        WidgetProviderSummary(
            provider = "$pkg/$cls",
            packageName = pkg,
            label = label,
            minWidthDp = minW,
            minHeightDp = minH,
            homeScreen = homeScreen,
        )

    private val labels = mapOf("com.météo" to "Météo", "com.agenda" to "agenda", "com.zen" to "Zen", "com.horloge" to "Horloge")

    @Test
    fun `providers are grouped by app, one group per package`() {
        val groups = WidgetPickerCatalog.group(
            listOf(
                widget("com.agenda", "A", "Mois"),
                widget("com.zen", "Z", "Respire"),
                widget("com.agenda", "B", "Jour"),
            ),
            labels::get,
            Locale.FRENCH,
        )
        assertEquals(listOf("com.agenda", "com.zen"), groups.map { it.packageName })
        assertEquals(listOf("Jour", "Mois"), groups[0].widgets.map { it.label })
        assertEquals(1, groups[1].widgets.size)
    }

    @Test
    fun `apps are sorted by label ignoring case and accents`() {
        val groups = WidgetPickerCatalog.group(
            listOf(
                widget("com.zen", "Z", "w"),
                widget("com.météo", "M", "w"),
                widget("com.horloge", "H", "w"),
                widget("com.agenda", "A", "w"),
            ),
            labels::get,
            Locale.FRENCH,
        )
        // "agenda" (lower case) first, "Météo" between H and Z, not after Z.
        assertEquals(listOf("agenda", "Horloge", "Météo", "Zen"), groups.map { it.appLabel })
    }

    @Test
    fun `missing or blank app label falls back on the package name`() {
        val groups = WidgetPickerCatalog.group(
            listOf(widget("org.inconnu", "X", "w"), widget("org.vide", "Y", "w")),
            { pkg -> if (pkg == "org.vide") " " else null },
            Locale.FRENCH,
        )
        assertEquals(listOf("org.inconnu", "org.vide"), groups.map { it.appLabel })
    }

    @Test
    fun `widgets with the same label keep a stable order by provider`() {
        val groups = WidgetPickerCatalog.group(
            listOf(widget("com.agenda", "B", "Agenda"), widget("com.agenda", "A", "Agenda")),
            labels::get,
            Locale.FRENCH,
        )
        assertEquals(listOf("com.agenda/A", "com.agenda/B"), groups.single().widgets.map { it.provider })
    }

    @Test
    fun `lock-screen-only providers are left out, and an app without home widget disappears`() {
        val groups = WidgetPickerCatalog.group(
            listOf(
                widget("com.agenda", "A", "Accueil"),
                widget("com.agenda", "K", "Verrouillage", homeScreen = false),
                widget("com.zen", "Z", "Verrouillage", homeScreen = false),
            ),
            labels::get,
            Locale.FRENCH,
        )
        assertEquals(listOf("com.agenda"), groups.map { it.packageName })
        assertEquals(listOf("Accueil"), groups.single().widgets.map { it.label })
    }

    @Test
    fun `size uses the Android 12 target cells, else the minimum size rule`() {
        assertEquals("1 × 1", WidgetPickerCatalog.sizeLabel(widget("p", "c", "w", minW = 40f, minH = 40f)))
        assertEquals("4 × 2", WidgetPickerCatalog.sizeLabel(widget("p", "c", "w", minW = 250f, minH = 110f)))
        assertEquals(
            "3 × 3",
            WidgetPickerCatalog.sizeLabel(widget("p", "c", "w", minW = 40f, minH = 40f).copy(targetCellWidth = 3, targetCellHeight = 3)),
        )
    }

    @Test
    fun `preview prefers the image, then the layout, then the icon`() {
        assertEquals(PreviewSource.IMAGE, WidgetPickerCatalog.previewSource(hasImage = true, hasLayout = true))
        assertEquals(PreviewSource.LAYOUT, WidgetPickerCatalog.previewSource(hasImage = false, hasLayout = true))
        assertEquals(PreviewSource.ICON, WidgetPickerCatalog.previewSource(hasImage = false, hasLayout = false))
    }

    @Test
    fun `layout is not shown while the image is still loading`() {
        assertEquals(PreviewSource.ICON, WidgetPickerCatalog.previewSource(hasImage = false, hasLayout = true, imagePending = true))
        assertEquals(PreviewSource.IMAGE, WidgetPickerCatalog.previewSource(hasImage = true, hasLayout = true, imagePending = false))
    }

    @Test
    fun `picker shows PHASMA, Apps then Favoris, without the unfinished extensions tab`() {
        assertEquals(listOf(WidgetPickerTab.PHASMA, WidgetPickerTab.SYSTEM, WidgetPickerTab.FAVORITES), WidgetPickerTab.visible)
        assertEquals(listOf("PHASMA", "Apps", "Favoris"), WidgetPickerTab.visible.map { it.title })
    }

    @Test
    fun `chosen widget is bound silently when allowed, else the user is asked`() {
        val never: () -> Boolean = { fail("should not be queried"); false }
        assertEquals(AddWidgetNext.COMMIT, AddWidgetFlow.afterChoose({ true }, { false }))
        assertEquals(AddWidgetNext.CONFIGURE, AddWidgetFlow.afterChoose({ true }, { true }))
        assertEquals(AddWidgetNext.BIND, AddWidgetFlow.afterChoose({ false }, never))
    }

    @Test
    fun `PHASMA tab has one tile per category with widgets, then the JSON widgets (T-98)`() {
        val sections = PhasmaPickerSections.sections(officialAvailable = true, jsonCount = 2)
        assertEquals(OfficialCategory.entries.map { it.name } + PhasmaPickerSections.JSON_KEY, sections.map { it.key })
        assertEquals(OfficialWidgetKind.entries.size, sections.mapNotNull { s -> s.category?.let { s.count } }.sum())
        assertEquals(2, sections.last().count)
        // Without the official widgets (a picker that cannot add them), only the JSON tile; count unknown while read.
        assertEquals(listOf(PhasmaPickerSections.JSON_KEY), PhasmaPickerSections.sections(officialAvailable = false, jsonCount = null).map { it.key })
        assertEquals(null, PhasmaPickerSections.sections(false, null).single().count)
    }

    @Test
    fun `PHASMA tab search finds widgets by name, description or category (T-105)`() {
        // The widget stack (T-113) holds the weather: its description names it.
        assertEquals(listOf(OfficialWidgetKind.WEATHER, OfficialWidgetKind.WEATHER_WEEK, OfficialWidgetKind.SUN, OfficialWidgetKind.AIR, OfficialWidgetKind.STACK), PhasmaPickerSections.search("METEO"))
        assertTrue(PhasmaPickerSections.search("pas").contains(OfficialWidgetKind.STEPS))
        assertTrue(PhasmaPickerSections.search("f1 direct").all { it.category == OfficialCategory.F1 })
        assertEquals(emptyList<OfficialWidgetKind>(), PhasmaPickerSections.search("  "))
        assertEquals(emptyList<OfficialWidgetKind>(), PhasmaPickerSections.search("zzz"))
    }
}
