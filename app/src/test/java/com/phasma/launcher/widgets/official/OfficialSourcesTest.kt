package com.phasma.launcher.widgets.official

import com.phasma.launcher.widgets.OfficialWidgetKind
import com.phasma.launcher.widgets.OfficialWidgets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** T-124: conditions on the fields of an official widget that is placed on no page. */
class OfficialSourcesTest {

    @Test
    fun `each source has fields and an id read back as its kind`() {
        for ((kind, label) in OfficialSources.all) {
            assertTrue(label, OfficialFields.fieldsFor(kind).isNotEmpty())
            val id = OfficialSources.idFor(kind)
            assertEquals(kind, OfficialWidgets.kindOfId(id))
            assertTrue(id, OfficialSources.isSource(id))
        }
        assertEquals("official-battery-source", OfficialSources.idFor(OfficialWidgetKind.BATTERY))
    }

    @Test
    fun `a placed widget or a kind without a source is not a source`() {
        assertFalse(OfficialSources.isSource(OfficialWidgets.widgetIdFor(OfficialWidgetKind.BATTERY, "ab12cd34")))
        assertFalse(OfficialSources.isSource(OfficialWidgets.widgetIdFor(OfficialWidgetKind.COUNTDOWN, "source")))
        assertFalse(OfficialSources.isSource("json-widget-source"))
    }

    @Test
    fun `every family of fields that needs no setting has a source`() {
        val needSetting = setOf(
            OfficialWidgetKind.COUNTDOWN, OfficialWidgetKind.GITHUB_REPO,
            // Widgets courants: a setting first (date, feed, pair, coins, text) or one widget's own state.
            OfficialWidgetKind.DAYS_SINCE, OfficialWidgetKind.RSS, OfficialWidgetKind.EXCHANGE, OfficialWidgetKind.CRYPTO,
            OfficialWidgetKind.LED_BOARD, OfficialWidgetKind.FOCUS, OfficialWidgetKind.TODO, OfficialWidgetKind.HABITS,
            OfficialWidgetKind.COUNTER, OfficialWidgetKind.DICE, OfficialWidgetKind.SNAKE,
        )
        val covered = OfficialSources.all.map { OfficialFields.fieldsFor(it.first) }
        for (kind in OfficialWidgetKind.entries) {
            val fields = OfficialFields.fieldsFor(kind)
            if (fields.isEmpty() || kind in needSetting) continue
            assertTrue(kind.name, fields in covered)
        }
    }

    @Test
    fun `the sources used are found in the stored conditions, nested ones too`() {
        val single = """{"type":"api","condition":{"widgetId":"official-battery-source","field":"level","operator":"lt","value":"20"}}"""
        val nested = """{"type":"all","of":[{"type":"api","condition":{"widgetId":"official-f1-next-source","field":"session_live","operator":"eq","value":"oui"}},""" +
            """{"type":"api","condition":{"widgetId":"official-weather-1a2b3c4d","field":"rain_soon","operator":"eq","value":"oui"}}]}"""
        val used = OfficialSources.usedBy(listOf(single, nested, "{}"))
        assertEquals(setOf("official-battery-source", OfficialSources.idFor(OfficialWidgetKind.F1_NEXT)), used)
    }

    @Test
    fun `a round reads the placed widgets and the sources in use, and drops what is no longer read`() {
        val placed = listOf("official-battery-ab12cd34" to OfficialWidgetKind.BATTERY)
        val condition = """{"type":"api","condition":{"widgetId":"official-weather-source","field":"rain_soon","operator":"eq","value":"oui"}}"""
        val read = OfficialSources.toRead(placed, listOf(condition))
        assertEquals(placed + ("official-weather-source" to OfficialWidgetKind.WEATHER), read)
        // The battery source is no longer in a condition: its row goes; the placed battery and JSON rows stay.
        val rows = listOf("official-battery-ab12cd34", "official-battery-source", "official-weather-source", "json-1")
        assertEquals(listOf("official-battery-source"), OfficialSources.staleRows(rows, read))
        // Without any condition, only the placed widget is read.
        assertEquals(placed, OfficialSources.toRead(placed, emptyList()))
    }

    @Test
    fun `the weather, sun and air sources read the current position, the others need nothing`() {
        assertEquals(WeatherPlaceSetting.Choice.Here, WeatherPlaceSetting.read(OfficialSources.settingsFor(OfficialWidgetKind.WEATHER)))
        assertEquals(WeatherPlaceSetting.Choice.Here, WeatherPlaceSetting.read(OfficialSources.settingsFor(OfficialWidgetKind.SUN)))
        assertEquals(WeatherPlaceSetting.Choice.Here, WeatherPlaceSetting.read(OfficialSources.settingsFor(OfficialWidgetKind.AIR)))
        assertEquals(emptyMap<String, String>(), OfficialSources.settingsFor(OfficialWidgetKind.BATTERY))
    }
}
