package com.phasma.launcher.widgets.editor

import com.phasma.launcher.widgets.JsonWidgetDisplay
import com.phasma.launcher.widgets.JsonWidgetParser
import com.phasma.launcher.widgets.requiredTokenKeys
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class WidgetDraftsTest {

    private val parser = JsonWidgetParser()

    private fun key(name: String) = PathStep.Key(name)

    private val meteo = WidgetDraft(
        name = "Météo Paris",
        url = "https://api.open-meteo.com/v1/forecast?latitude=48.8566&longitude=2.3522&current=temperature_2m",
    ).let { WidgetDrafts.addField(it, listOf(key("current"), key("temperature_2m"))) }
        .let { WidgetDrafts.addField(it, listOf(key("current"), key("wind speed"))) }

    private fun valid(draft: WidgetDraft): DraftBuild.Valid {
        val build = WidgetDrafts.build(draft, parser)
        assertTrue(build.toString(), build is DraftBuild.Valid)
        return build as DraftBuild.Valid
    }

    @Test
    fun `picked values become fields with generated paths and unique ids`() {
        assertEquals(listOf("$.current.temperature_2m", "$.current['wind speed']"), meteo.fields.map { it.jsonPath })
        assertEquals(listOf("temperature_2m", "wind_speed"), meteo.fields.map { it.id })
        assertEquals(listOf("temperature_2m", "wind speed"), meteo.fields.map { it.label })
        // First field goes to the compact view, both to the full one.
        assertEquals(listOf(true, false), meteo.fields.map { it.inCompact })
        assertEquals(listOf(true, true), meteo.fields.map { it.inFull })

        val again = WidgetDrafts.addField(meteo, listOf(key("current"), key("temperature_2m")))
        assertEquals(meteo, again)
        val other = WidgetDrafts.addField(meteo, listOf(key("daily"), key("temperature_2m"), PathStep.Index(0)))
        assertEquals("temperature_2m_2", other.fields.last().id)
        assertEquals("temperature_2m [0]", other.fields.last().label)
        assertEquals("$.daily.temperature_2m[0]", other.fields.last().jsonPath)
    }

    @Test
    fun `built config is accepted by the parser and keeps order, style and layouts`() {
        val styled = WidgetDrafts.moveField(meteo, 1, 0)
            .let { WidgetDrafts.updateField(it, "temperature_2m") { f -> f.copy(fontSize = 32, color = "#FFD54F", bold = true, label = "Température") } }
            .let { WidgetDrafts.updateField(it, "wind_speed") { f -> f.copy(inFull = false, inCompact = true) } }
            .copy(pollingIntervalSec = 300)
        val build = valid(styled)
        val config = build.config
        assertEquals("meteo_paris", config.id)
        assertEquals("Météo Paris", config.label)
        assertEquals(listOf("wind_speed", "temperature_2m"), config.fields.map { it.id })
        assertEquals(listOf("temperature_2m"), config.layouts!!.full)
        assertEquals(listOf("wind_speed", "temperature_2m"), config.layouts!!.compact)
        val style = config.fields[1].style!!
        assertEquals(32, style.fontSize)
        assertEquals("#FFD54F", style.color)
        assertTrue(style.bold)
        assertEquals(300, config.api.pollingIntervalSec)
        assertEquals("GET", config.api.method)
        // The display reads it as the editor shows it.
        assertEquals(listOf("temperature_2m"), JsonWidgetDisplay.shownFields(config).map { it.id })
        // Same file as the one parsed.
        assertEquals(config, parser.parse(WidgetDrafts.toJson(styled)))
    }

    @Test
    fun `a new widget declares no event interval, an opened one keeps its own (Q-26)`() {
        assertFalse(WidgetDrafts.toJson(meteo).contains("eventIntervalSec"))
        assertNull(parser.parse(WidgetDrafts.toJson(meteo)).api.eventIntervalSec)
        assertEquals(10, parser.parse(WidgetDrafts.toJson(meteo.copy(eventIntervalSec = 10))).api.eventIntervalSec)
    }

    @Test
    fun `the generated file reads the example API response`() {
        val build = valid(meteo)
        val values = com.phasma.launcher.widgets.JsonPathExtractor.extract(
            """{ "current": { "temperature_2m": 12.3, "wind speed": 8 } }""",
            build.config.fields,
        ).values
        assertEquals(mapOf("temperature_2m" to "12.3", "wind_speed" to "8"), values)
    }

    @Test
    fun `incomplete drafts list every problem`() {
        val empty = WidgetDrafts.build(WidgetDraft(), parser) as DraftBuild.Invalid
        assertEquals(3, empty.errors.size)
        val badUrl = WidgetDrafts.build(meteo.copy(url = "ftp://x"), parser) as DraftBuild.Invalid
        assertEquals(1, badUrl.errors.size)
        val tokenHost = WidgetDrafts.build(meteo.copy(url = "https://{{HOST}}/x"), parser)
        assertTrue(tokenHost is DraftBuild.Invalid)
        val noFull = meteo.copy(fields = meteo.fields.map { it.copy(inFull = false) })
        assertTrue(WidgetDrafts.build(noFull, parser) is DraftBuild.Invalid)
        val badHeader = meteo.copy(headers = listOf(HeaderDraft("Bad Header", "x")))
        assertTrue(WidgetDrafts.build(badHeader, parser) is DraftBuild.Invalid)
        val twice = meteo.copy(headers = listOf(HeaderDraft("Accept", "a"), HeaderDraft("accept", "b")))
        assertTrue(WidgetDrafts.build(twice, parser) is DraftBuild.Invalid)
    }

    @Test
    fun `secret headers hold a placeholder and the export never holds the token value`() {
        val key = WidgetDrafts.tokenKeyFor("X-Api-Key", emptySet())
        assertEquals("X_API_KEY", key)
        assertEquals("X_API_KEY_2", WidgetDrafts.tokenKeyFor("x api key", setOf("X_API_KEY")))
        val draft = meteo.copy(
            headers = listOf(
                HeaderDraft("Authorization", "Bearer ", "API_TOKEN"),
                HeaderDraft("X-Api-Key", "", key),
                HeaderDraft("Accept", "application/json"),
            ),
        )
        val build = valid(draft)
        assertEquals(
            mapOf("Authorization" to "Bearer {{API_TOKEN}}", "X-Api-Key" to "{{X_API_KEY}}", "Accept" to "application/json"),
            build.config.api.headers,
        )
        assertEquals(setOf("API_TOKEN", "X_API_KEY"), build.config.requiredTokenKeys())
        // The secrets typed in the editor live outside the draft: the exported text cannot carry them.
        val typedSecrets = mapOf("API_TOKEN" to "s3cr3t-value", "X_API_KEY" to "other-secret")
        val exported = WidgetDrafts.toJson(draft)
        typedSecrets.values.forEach { assertFalse(exported.contains(it)) }
        assertTrue(exported.contains("Bearer {{API_TOKEN}}"))
        assertEquals("meteo_paris.json", WidgetDrafts.exportFileName(draft))
        // No field of the draft can hold a value: it is a data class without one.
        assertFalse(WidgetDraft::class.java.declaredFields.any { it.name.contains("secret", ignoreCase = true) || it.name.contains("tokenValue", ignoreCase = true) })
    }

    @Test
    fun `an existing config opens as a draft and saves back to the same file`() {
        val example = File("../docs/exemples/widget-exemple-etat.json").takeIf { it.exists() }
            ?: File("docs/exemples/widget-exemple-etat.json")
        val config = parser.parse(example.readText())
        val draft = WidgetDrafts.fromConfig(config)
        assertEquals("meteo-paris-etat", draft.configId)
        assertEquals(listOf("temperature", "vent", "heure"), draft.fields.map { it.id })
        assertEquals(listOf(true, false, false), draft.fields.map { it.inCompact })
        assertEquals(28, draft.fields[0].fontSize)
        assertTrue(draft.fields[0].bold)
        assertEquals(TriggerDraft("meteo_douce", "temperature", "gt", "-50"), draft.trigger)

        val reparsed = valid(draft).config
        assertEquals(config.id, reparsed.id)
        assertEquals(config.api.url, reparsed.api.url)
        assertEquals(config.api.pollingIntervalSec, reparsed.api.pollingIntervalSec)
        assertEquals(config.api.eventIntervalSec, reparsed.api.eventIntervalSec)
        assertEquals(config.fields.map { it.id to it.jsonPath }, reparsed.fields.map { it.id to it.jsonPath })
        assertEquals(config.layouts, reparsed.layouts)
        assertEquals(config.screenStateTrigger, reparsed.screenStateTrigger)

        // Modify: rename, drop a field, change the trigger value; the id stays.
        val modified = WidgetDrafts.removeField(draft.copy(name = "Météo modifiée"), "vent")
            .copy(trigger = draft.trigger!!.copy(value = "10"))
        val saved = valid(modified).config
        assertEquals("meteo-paris-etat", saved.id)
        assertEquals("Météo modifiée", saved.label)
        assertEquals(listOf("temperature", "heure"), saved.fields.map { it.id })
        assertEquals("10", saved.screenStateTrigger!!.condition.value)
    }

    @Test
    fun `secret headers of an opened file come back as secret headers`() {
        val config = parser.parse(
            """
            { "id": "w", "label": "W",
              "api": { "url": "https://a/x", "headers": { "Authorization": "Bearer {{API_KEY}}", "Accept": "json", "X": "{{A}}{{B}}" } },
              "fields": [ { "id": "t", "jsonPath": "$.t", "label": "T", "style": null } ] }
            """.trimIndent(),
        )
        val draft = WidgetDrafts.fromConfig(config)
        assertEquals(
            listOf(HeaderDraft("Authorization", "Bearer ", "API_KEY"), HeaderDraft("Accept", "json"), HeaderDraft("X", "{{A}}{{B}}")),
            draft.headers,
        )
        assertEquals(JsonWidgetDisplay.DEFAULT_FONT_SIZE_SP, draft.fields.single().fontSize)
        assertEquals(config.api.headers, valid(draft).config.api.headers)
    }

    @Test
    fun `removing the trigger field removes the trigger`() {
        val withTrigger = meteo.copy(trigger = TriggerDraft("chaud", "temperature_2m", "gt", "25"))
        assertTrue(WidgetDrafts.build(withTrigger, parser) is DraftBuild.Valid)
        assertNull(WidgetDrafts.removeField(withTrigger, "temperature_2m").trigger)
        val notNumber = withTrigger.copy(trigger = withTrigger.trigger!!.copy(value = "chaud"))
        assertTrue(WidgetDrafts.build(notNumber, parser) is DraftBuild.Invalid)
    }

    @Test
    fun `slugs are ascii`() {
        assertEquals("meteo_paris", WidgetDrafts.slug("  Météo  Paris ! "))
        assertEquals("", WidgetDrafts.slug("???"))
        assertEquals("widget.json", WidgetDrafts.exportFileName(WidgetDraft()))
    }

    @Test
    fun `a header name with a token, read from a file, can be saved again`() {
        val config = parser.parse(
            """
            { "id": "w", "label": "W",
              "api": { "url": "https://a/x", "headers": { "X-{{HNAME}}": "v" } },
              "fields": [ { "id": "t", "jsonPath": "$.t", "label": "T" } ] }
            """.trimIndent(),
        )
        val build = valid(WidgetDrafts.fromConfig(config))
        assertEquals(mapOf("X-{{HNAME}}" to "v"), build.config.api.headers)
        val broken = meteo.copy(headers = listOf(HeaderDraft("X-{{bad key}}", "v")))
        assertTrue(WidgetDrafts.build(broken, parser) is DraftBuild.Invalid)
    }

    @Test
    fun `turning a header secret never keeps the typed value in the file`() {
        val typed = HeaderDraft("Authorization", "Bearer abc123")
        val secret = WidgetDrafts.withSecret(typed, true, emptySet())
        assertEquals("Bearer ", secret.value)
        assertFalse(WidgetDrafts.headerValue(secret).contains("abc123"))
        val raw = WidgetDrafts.withSecret(HeaderDraft("X-Api-Key", "abc123"), true, emptySet())
        assertEquals("", raw.value)
        assertEquals("{{X_API_KEY}}", WidgetDrafts.headerValue(raw))
        // A secret typed later in the prefix field is refused at save.
        val prefixed = meteo.copy(headers = listOf(secret.copy(value = "Bearer abc123 ")))
        assertTrue(WidgetDrafts.build(prefixed, parser) is DraftBuild.Invalid)
        assertTrue(WidgetDrafts.build(meteo.copy(headers = listOf(secret)), parser) is DraftBuild.Valid)
        assertEquals("", WidgetDrafts.withSecret(secret, false, emptySet()).value)
    }

    @Test
    fun `each export gets its own file with the readable name`() {
        val dir = File("exports")
        val first = WidgetDrafts.exportFile(dir, meteo, "id1")
        val second = WidgetDrafts.exportFile(dir, meteo, "id2")
        assertTrue(first != second)
        assertEquals("meteo_paris.json", first.name)
        assertEquals("meteo_paris.json", second.name)
    }

    @Test
    fun `a one-word secret followed by a space is refused as prefix`() {
        val secret = HeaderDraft("Authorization", "s3cretword ", "API_KEY")
        assertTrue(WidgetDrafts.build(meteo.copy(headers = listOf(secret)), parser) is DraftBuild.Invalid)
        for (scheme in listOf("", "Bearer ", "Token ", "Basic ", "Bot ", "ApiKey ")) {
            assertTrue(scheme, WidgetDrafts.build(meteo.copy(headers = listOf(secret.copy(value = scheme))), parser) is DraftBuild.Valid)
        }
    }

    @Test
    fun `the dsl of an opened file is kept when it is saved again (T-76)`() {
        val example = File("../docs/exemples/widget-exemple-dsl-trace.json").takeIf { it.exists() }
            ?: File("docs/exemples/widget-exemple-dsl-trace.json")
        val config = parser.parse(example.readText())
        val saved = valid(WidgetDrafts.fromConfig(config))
        assertEquals(config.dsl, saved.config.dsl)
        assertNull(valid(meteo).config.dsl)
        assertFalse(WidgetDrafts.toJson(meteo).contains("\"dsl\""))
    }
}
