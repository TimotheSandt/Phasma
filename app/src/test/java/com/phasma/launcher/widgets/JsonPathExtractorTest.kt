package com.phasma.launcher.widgets

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class JsonPathExtractorTest {

    private val body = """
        {
          "session": { "status": "active", "currentLap": 42, "gap": 1.50, "live": true, "note": null },
          "drivers": [
            { "name": "VER", "points": 25 },
            { "name": "LEC", "points": 18 },
            { "name": "NOR" }
          ],
          "weird.key": { "a b": "ok" },
          "matrix": [[1, 2], [3, 4]]
        }
    """.trimIndent()

    private fun read(path: String) = JsonPathExtractor.read(body, path)

    @Test
    fun `reads nested keys`() {
        assertEquals("active", read("$.session.status"))
    }

    @Test
    fun `non text values become text`() {
        assertEquals("42", read("$.session.currentLap"))
        assertEquals("1.50", read("$.session.gap"))
        assertEquals("true", read("$.session.live"))
        assertEquals("""{"name":"VER","points":25}""", read("$.drivers[0]"))
        assertEquals("[1,2]", read("$.matrix[0]"))
    }

    @Test
    fun `json null and missing keys give null`() {
        assertNull(read("$.session.note"))
        assertNull(read("$.session.unknown"))
        assertNull(read("$.nothing.deeper.still"))
        assertNull(read("$.drivers[2].points"))
    }

    @Test
    fun `array indexes`() {
        assertEquals("LEC", read("$.drivers[1].name"))
        assertEquals("4", read("$.matrix[1][1]"))
        assertNull(read("$.drivers[9].name"))
        // Index on an object, key on an array: no match, no crash.
        assertNull(read("$.session[0]"))
        assertNull(read("$.drivers.name"))
    }

    @Test
    fun `wildcard joins matches and skips missing ones`() {
        assertEquals("VER, LEC, NOR", read("$.drivers[*].name"))
        assertEquals("25, 18", read("$.drivers[*].points"))
        assertEquals("VER, LEC, NOR", read("$.drivers.*.name"))
        assertNull(read("$.drivers[*].unknown"))
    }

    @Test
    fun `quoted keys`() {
        assertEquals("ok", read("$['weird.key']['a b']"))
        assertEquals("ok", JsonPathExtractor.read("""{"a]b":"ok"}""", "$['a]b']"))
        assertEquals("ok", JsonPathExtractor.read("""{"x[0]":{"y":"ok"}}""", "$[\"x[0]\"].y"))
        assertThrows(IllegalArgumentException::class.java) { JsonPathExtractor.parsePath("$['a]") }
    }

    @Test
    fun `root path returns the whole document`() {
        assertEquals("[1,2,3]", JsonPathExtractor.read("[1, 2, 3]", "$"))
        assertEquals("hello", JsonPathExtractor.read("\"hello\"", "$"))
    }

    @Test
    fun `invalid paths are rejected`() {
        listOf("session.status", "$.", "$..a", "$[abc]", "$[-1]", "$.a[0", "\$x").forEach { path ->
            assertThrows("path $path", IllegalArgumentException::class.java) { JsonPathExtractor.parsePath(path) }
        }
    }

    @Test
    fun `invalid json is rejected`() {
        listOf("<html>", "", "{ \"a\": 1 } trailing", "{ a: 1 }", "{ \"a\": 1").forEach { json ->
            assertThrows("json $json", IllegalArgumentException::class.java) { JsonPathExtractor.read(json, "$.a") }
        }
    }

    @Test
    fun `extract reads every field and reports bad paths without failing the others`() {
        val fields = listOf(
            FieldConfig(id = "status", jsonPath = "$.session.status", label = "Status"),
            FieldConfig(id = "lap", jsonPath = "$.session.currentLap", label = "Lap"),
            FieldConfig(id = "bad", jsonPath = "session", label = "Bad"),
            FieldConfig(id = "missing", jsonPath = "$.session.flag", label = "Flag"),
        )
        val result = JsonPathExtractor.extract(body, fields)
        assertEquals(mapOf("status" to "active", "lap" to "42", "bad" to null, "missing" to null), result.values)
        assertEquals(setOf("bad"), result.invalidPaths.keys)
        assertTrue(result.invalidPaths.getValue("bad").contains("$"))
    }
}
