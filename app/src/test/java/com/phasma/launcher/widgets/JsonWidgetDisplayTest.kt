package com.phasma.launcher.widgets

import com.phasma.launcher.core.data.entity.WidgetDataEntity
import com.phasma.launcher.widgets.dsl.DslAlign
import com.phasma.launcher.widgets.dsl.DslBox
import com.phasma.launcher.widgets.dsl.DslNode
import com.phasma.launcher.widgets.dsl.DslView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.ZoneId
import java.time.ZonedDateTime

class JsonWidgetDisplayTest {

    private val utc = ZoneId.of("UTC")
    private val parser = JsonWidgetParser()

    private fun millis(day: Int, hour: Int, minute: Int) =
        ZonedDateTime.of(2026, 11, day, hour, minute, 0, 0, utc).toInstant().toEpochMilli()

    private fun config(json: String) = parser.parse(json)

    private val twoFields = """
        { "id": "w", "label": "Widget", "api": { "url": "https://x" },
          "fields": [
            { "id": "a", "jsonPath": "$.a", "label": "A", "style": { "fontSize": 28, "color": "#FF0000", "bold": true } },
            { "id": "b", "jsonPath": "$.b", "label": "B" }
          ]%s }
    """.trimIndent()

    @Test
    fun `example file shows the full layout with safe defaults for partial styles`() {
        val example = File("../docs/exemples/widget-exemple.json").readText()
        val rows = JsonWidgetDisplay.rows(config(example), mapOf("temperature" to "7.5", "vent" to null))

        assertEquals(listOf("temperature", "vent", "heure"), rows.map { it.fieldId })
        // style { fontSize, bold } without color: Gson leaves color null, the default applies.
        assertEquals(JsonFieldRow("temperature", "Température (°C)", "7.5", 28, 0xFFFFFFFFL, true), rows[0])
        // No style at all.
        assertEquals(JsonFieldRow("vent", "Vent (km/h)", "—", 14, 0xFFFFFFFFL, false), rows[1])
        assertEquals("—", rows[2].value)
    }

    @Test
    fun `without layouts every field is shown in file order`() {
        val rows = JsonWidgetDisplay.rows(config(twoFields.format("")), mapOf("a" to "1", "b" to "2"))
        assertEquals(listOf("1", "2"), rows.map { it.value })
        assertEquals(0xFFFF0000L, rows[0].colorArgb)
    }

    @Test
    fun `full layout sets order and skips unknown ids, falling back to all fields if none match`() {
        val ordered = config(twoFields.format(""", "layouts": { "full": ["b", "zz", "a"] }"""))
        assertEquals(listOf("b", "a"), JsonWidgetDisplay.rows(ordered, emptyMap()).map { it.fieldId })

        val noneKnown = config(twoFields.format(""", "layouts": { "full": ["zz"] }"""))
        assertEquals(listOf("a", "b"), JsonWidgetDisplay.rows(noneKnown, emptyMap()).map { it.fieldId })

        val compactOnly = config(twoFields.format(""", "layouts": { "compact": ["b"] }"""))
        assertEquals(listOf("a", "b"), JsonWidgetDisplay.rows(compactOnly, emptyMap()).map { it.fieldId })
    }

    @Test
    fun `font size is clamped and zero means default`() {
        val json = """
            { "id": "w", "label": "W", "api": { "url": "https://x" },
              "fields": [
                { "id": "a", "jsonPath": "$.a", "label": "A", "style": { "fontSize": 500 } },
                { "id": "b", "jsonPath": "$.b", "label": "B", "style": { "fontSize": 2 } },
                { "id": "c", "jsonPath": "$.c", "label": "C", "style": { "color": "#00FF00" } }
              ] }
        """.trimIndent()
        assertEquals(listOf(64, 8, 14), JsonWidgetDisplay.rows(config(json), emptyMap()).map { it.fontSizeSp })
    }

    @Test
    fun `colors parse rgb and argb, reject the rest`() {
        assertEquals(0xFF112233L, JsonWidgetDisplay.parseColor("#112233"))
        assertEquals(0x80AABBCCL, JsonWidgetDisplay.parseColor("#80aabbcc"))
        assertEquals(0xFF112233L, JsonWidgetDisplay.parseColor(" 112233 "))
        listOf(null, "", "#", "#FFF", "#12345", "#GG0000", "red", "#+12345", "#1122334455").forEach {
            assertNull("$it", JsonWidgetDisplay.parseColor(it))
        }
    }

    @Test
    fun `time shows the day only when it is not today`() {
        val now = millis(30, 18, 0)
        assertEquals("09:05", JsonWidgetDisplay.formatTime(millis(30, 9, 5), now, utc))
        assertEquals("29/11 23:59", JsonWidgetDisplay.formatTime(millis(29, 23, 59), now, utc))
    }

    @Test
    fun `next day starts at local midnight`() {
        assertEquals(6 * 3_600_000L, JsonWidgetDisplay.millisUntilNextDay(millis(30, 18, 0), utc))
        assertEquals(24 * 3_600_000L, JsonWidgetDisplay.millisUntilNextDay(millis(30, 0, 0), utc))
        val paris = ZoneId.of("Europe/Paris") // 23:00 UTC on 30/11 is already 00:00 on 01/12 in Paris
        assertEquals(24 * 3_600_000L, JsonWidgetDisplay.millisUntilNextDay(millis(30, 23, 0), paris))
    }

    @Test
    fun `status is waiting, updated or failed with the time of stale values`() {
        val load = JsonWidgetConfigLoad.Loaded(config(twoFields.format("")))
        val now = millis(30, 18, 0)

        assertEquals(JsonWidgetStatus.Waiting, JsonWidgetDisplay.present(load, null, now, utc).status)
        assertEquals(
            JsonWidgetStatus.Waiting,
            JsonWidgetDisplay.present(load, WidgetDataEntity("w"), now, utc).status,
        )

        val ok = WidgetDataEntity("w", valuesJson = """{"a":"1"}""", fetchedAt = millis(30, 17, 45))
        val okUi = JsonWidgetDisplay.present(load, ok, now, utc)
        assertEquals(JsonWidgetStatus.Updated("17:45"), okUi.status)
        assertEquals("Widget", okUi.title)
        assertEquals(listOf("1", "—"), okUi.rows.map { it.value })

        val failed = ok.copy(lastError = "HTTP 500")
        assertEquals(
            JsonWidgetStatus.Failed("HTTP 500", "17:45"),
            JsonWidgetDisplay.present(load, failed, now, utc).status,
        )
        assertEquals(
            JsonWidgetStatus.Failed("timeout", null),
            JsonWidgetDisplay.present(load, WidgetDataEntity("w", lastError = "timeout"), now, utc).status,
        )
    }

    @Test
    fun `unreadable config gives a titled error without rows`() {
        val ui = JsonWidgetDisplay.present(JsonWidgetConfigLoad.Failed("absent"), null, 0L, utc)
        assertEquals(JsonWidgetUi("Widget JSON", emptyList(), JsonWidgetStatus.Failed("Configuration illisible : absent", null)), ui)
    }

    @Test
    fun `compact layout (T-44) keeps its order, else the first fields of the full layout`() {
        val compact = config(twoFields.format(""", "layouts": { "compact": ["b", "zz"], "full": ["a"] }"""))
        assertEquals(listOf("b"), JsonWidgetDisplay.compactFields(compact).map { it.id })
        val data = WidgetDataEntity("w", """{"a":"1","b":"2"}""", fetchedAt = millis(1, 10, 0))
        val ui = JsonWidgetDisplay.present(JsonWidgetConfigLoad.Loaded(compact), data, millis(1, 11, 0), utc, compact = true)
        assertEquals(listOf("2"), ui.rows.map { it.value })
        assertEquals(listOf("a"), JsonWidgetDisplay.present(JsonWidgetConfigLoad.Loaded(compact), data, millis(1, 11, 0), utc).rows.map { it.fieldId })

        val noCompact = config(twoFields.format(""", "layouts": { "full": ["b", "a"] }"""))
        assertEquals(listOf("b", "a"), JsonWidgetDisplay.compactFields(noCompact).map { it.id })
        val three = config(twoFields.format("").replace("""{ "id": "b", "jsonPath": "$.b", "label": "B" }""",
            """{ "id": "b", "jsonPath": "$.b", "label": "B" }, { "id": "c", "jsonPath": "$.c", "label": "C" }"""))
        assertEquals(listOf("a", "b"), JsonWidgetDisplay.compactFields(three).map { it.id })
    }

    @Test
    fun `a widget with a dsl gets its evaluated tree, the others none (T-76)`() {
        val plain = config(twoFields.format(""))
        val loaded = JsonWidgetConfigLoad.Loaded(plain)
        val data = WidgetDataEntity("w", valuesJson = WidgetValuesCodec.encode(mapOf("a" to "1")), fetchedAt = millis(1, 10, 0))
        assertNull(JsonWidgetDisplay.present(loaded, data, millis(1, 11, 0), utc).dsl)

        val withDsl = JsonWidgetConfigLoad.Loaded(plain.copy(dsl = "Text(\"A = \\(data.a)\")"))
        val ui = JsonWidgetDisplay.present(withDsl, data, millis(1, 11, 0), utc)
        assertEquals(DslView.Rendered(DslNode.Text("A = 1", 0xFFFFFFFFL, 14f, false, DslAlign.START, 20, DslBox())), ui.dsl)
        assertEquals(2, ui.rows.size) // rows still filled (AOD)

        val broken = JsonWidgetConfigLoad.Loaded(plain.copy(dsl = "Text(data.zz)"))
        val error = JsonWidgetDisplay.present(broken, data, millis(1, 11, 0), utc).dsl as DslView.Error
        assertTrue(error.message, error.message.startsWith("ligne 1, colonne 10 : champ inconnu « zz »"))
    }

    @Test
    fun `surfaces without dsl drawing (AOD, lock screen) do not evaluate it`() {
        var checks = 0
        val withDsl = JsonWidgetConfigLoad.Loaded(config(twoFields.format("")).copy(dsl = "Text(\"a\")"))
        val ui = JsonWidgetDisplay.present(withDsl, null, millis(1, 11, 0), utc, withDsl = false) { checks++ }
        assertNull(ui.dsl)
        assertEquals(0, checks)
        JsonWidgetDisplay.present(withDsl, null, millis(1, 11, 0), utc) { checks++ }
        assertTrue(checks > 0) // the evaluation does call back the caller's cancellation check
    }
}
