package com.phasma.launcher.widgets

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class JsonWidgetParserTest {

    private val parser = JsonWidgetParser()

    private val minimal = """
        {
          "id": "f1",
          "label": "Formule 1",
          "api": { "url": "https://api.example.com/live" },
          "fields": [ { "id": "leader", "jsonPath": "$.leader", "label": "Leader" } ]
        }
    """.trimIndent()

    @Test
    fun `minimal widget parses`() {
        val config = parser.parse(minimal)
        assertEquals("f1", config.id)
        assertEquals("https://api.example.com/live", config.api.url)
        assertEquals(1, config.fields.size)
        assertNull(config.screenStateTrigger)
    }

    @Test
    fun `omitted api options take the schema defaults`() {
        val api = parser.parse(minimal).api
        assertEquals("GET", api.method)
        assertEquals(emptyMap<String, String>(), api.headers)
        assertEquals(30, api.pollingIntervalSec)
        assertNull(api.eventIntervalSec) // event mode is explicit (Q-26)
        assertNull(api.webSocketUrl)
    }

    @Test
    fun `omitted layouts and field style take defaults`() {
        val json = minimal.replace(
            "\"label\": \"Leader\" }",
            "\"label\": \"Leader\", \"style\": { \"bold\": true } }",
        ) .replace("\"fields\"", "\"layouts\": { \"compact\": [\"leader\"] },\n  \"fields\"")
        val config = parser.parse(json)
        val style = config.fields.single().style!!
        assertEquals(14, style.fontSize)
        assertEquals("#FFFFFF", style.color)
        assertEquals(true, style.bold)
        assertEquals(emptyList<String>(), config.layouts!!.full)
    }

    @Test
    fun `missing required blocks are rejected with IllegalArgumentException`() {
        val noApi = """{ "id": "x", "label": "X", "fields": [ { "id": "a", "jsonPath": "$.a", "label": "A" } ] }"""
        val noFields = """{ "id": "x", "label": "X", "api": { "url": "https://a" } }"""
        val noId = """{ "label": "X", "api": { "url": "https://a" }, "fields": [ { "id": "a", "jsonPath": "$.a", "label": "A" } ] }"""
        for (json in listOf(noApi, noFields, noId)) {
            assertThrows(IllegalArgumentException::class.java) { parser.parse(json) }
        }
    }

    @Test
    fun `malformed json is rejected with IllegalArgumentException`() {
        assertThrows(IllegalArgumentException::class.java) { parser.parse("{ not json") }
        assertThrows(IllegalArgumentException::class.java) { parser.parse("") }
    }

    @Test
    fun `unsupported trigger operator is rejected`() {
        val json = minimal.replace(
            "\"fields\"",
            "\"screenStateTrigger\": { \"stateId\": \"ss_f1\", \"condition\": { \"field\": \"leader\", \"operator\": \"gte\", \"value\": \"1\" } },\n  \"fields\"",
        )
        val error = assertThrows(IllegalArgumentException::class.java) { parser.parse(json) }
        assertEquals("Unsupported operator: gte", error.message)
    }

    @Test
    fun `dsl is read as one text or as a list of lines (T-76)`() {
        assertNull(parser.parse(minimal).dsl)
        val text = minimal.replace("\"fields\"", "\"dsl\": \"Text(\\\"a\\\")\", \"fields\"")
        assertEquals("Text(\"a\")", parser.parse(text).dsl)
        val lines = minimal.replace("\"fields\"", "\"dsl\": [\"VStack {\", \"  Text(data.leader)\", \"}\"], \"fields\"")
        assertEquals("VStack {\n  Text(data.leader)\n}", parser.parse(lines).dsl)
        assertNull(parser.parse(minimal.replace("\"fields\"", "\"dsl\": null, \"fields\"")).dsl)
        assertThrows(IllegalArgumentException::class.java) {
            parser.parse(minimal.replace("\"fields\"", "\"dsl\": 42, \"fields\""))
        }
        assertThrows(IllegalArgumentException::class.java) {
            parser.parse(minimal.replace("\"fields\"", "\"dsl\": [\"a\", 1], \"fields\""))
        }
    }
}
