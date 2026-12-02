package com.phasma.launcher.widgets.editor

import com.phasma.launcher.widgets.JsonPathExtractor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class JsonTreeTest {

    private fun key(name: String) = PathStep.Key(name)
    private fun index(i: Int) = PathStep.Index(i)

    @Test
    fun `plain keys and indices give a dotted path`() {
        assertEquals("$.a.b[0].c", JsonPaths.of(listOf(key("a"), key("b"), index(0), key("c"))))
        assertEquals("$", JsonPaths.of(emptyList()))
        assertEquals("$[2]", JsonPaths.of(listOf(index(2))))
        assertEquals("$.current.temperature_2m", JsonPaths.of(listOf(key("current"), key("temperature_2m"))))
    }

    @Test
    fun `special keys are quoted`() {
        assertEquals("$['a b']", JsonPaths.of(listOf(key("a b"))))
        assertEquals("$['x.y'][1]", JsonPaths.of(listOf(key("x.y"), index(1))))
        assertEquals("$['a-b']", JsonPaths.of(listOf(key("a-b"))))
        assertEquals("$['*']", JsonPaths.of(listOf(key("*"))))
        assertEquals("$['']", JsonPaths.of(listOf(key(""))))
        assertEquals("$['température']", JsonPaths.of(listOf(key("température"))))
        assertEquals("$['1st']", JsonPaths.of(listOf(key("1st"))))
        assertEquals("$[\"it's\"]", JsonPaths.of(listOf(key("it's"))))
        assertEquals("$['[0]']", JsonPaths.of(listOf(key("[0]"))))
    }

    @Test
    fun `a key with both quotes cannot be addressed`() {
        assertNull(JsonPaths.of(listOf(key("a'\"b"))))
    }

    @Test
    fun `every generated path reads back its value with the extractor`() {
        val json = """
            {
              "a b": { "x.y": [ 10, { "it's": "quote" } ] },
              "*": "star",
              "": "empty",
              "a-b": true,
              "list": [ [ 1, 2 ], [ 3, "trois" ] ],
              "n": null,
              "température": 21.50
            }
        """.trimIndent()
        val root = JsonPathExtractor.parseJson(json)
        // Expand everything, then check each addressable leaf.
        var expanded = emptySet<List<PathStep>>()
        repeat(5) {
            expanded = JsonTree.lines(root, expanded).filterIsInstance<TreeLine.Node>()
                .filter { it.isContainer }.mapTo(HashSet()) { it.steps }
        }
        val leaves = JsonTree.lines(root, expanded).filterIsInstance<TreeLine.Node>().filter { !it.isContainer }
        assertEquals(11, leaves.size)
        for (leaf in leaves) {
            val path = requireNotNull(leaf.path)
            val expected = JsonTree.valueAt(root, leaf.steps)!!.let { if (it.isJsonNull) null else JsonTree.text(it) }
            assertEquals(path, expected, JsonPathExtractor.read(json, path))
        }
        assertEquals("21.50", JsonPathExtractor.read(json, "$['température']"))
    }

    @Test
    fun `only expanded nodes show their children`() {
        val root = JsonPathExtractor.parseJson("""{ "current": { "t": 1, "w": 2 }, "units": "C" }""")
        val closed = JsonTree.lines(root, emptySet())
        assertEquals(listOf("current", "units"), closed.map { (it as TreeLine.Node).name })
        assertEquals("{2}", (closed[0] as TreeLine.Node).preview)
        assertEquals("\"C\"", (closed[1] as TreeLine.Node).preview)

        val open = JsonTree.lines(root, setOf(listOf(key("current"))))
        assertEquals(listOf("current" to 0, "t" to 1, "w" to 1, "units" to 0), open.map { (it as TreeLine.Node).name to it.depth })
        assertEquals("$.current.w", (open[2] as TreeLine.Node).path)
        assertEquals(NodeKind.NUMBER, (open[2] as TreeLine.Node).kind)
    }

    @Test
    fun `long arrays are cut with a more line`() {
        val root = JsonPathExtractor.parseJson((0 until 120).joinToString(",", "[", "]"))
        val lines = JsonTree.lines(root, emptySet(), maxChildren = 50)
        assertEquals(51, lines.size)
        assertEquals(TreeLine.More(0, 70), lines.last())
        assertEquals("[49]", (lines[49] as TreeLine.Node).name)
        assertTrue(JsonTree.lines(root, emptySet(), maxChildren = 500, maxLines = 30).size <= 30)
    }

    @Test
    fun `a primitive root is one line`() {
        val lines = JsonTree.lines(JsonPathExtractor.parseJson("42"), emptySet())
        assertEquals(1, lines.size)
        assertEquals("$", (lines.single() as TreeLine.Node).path)
    }
}
