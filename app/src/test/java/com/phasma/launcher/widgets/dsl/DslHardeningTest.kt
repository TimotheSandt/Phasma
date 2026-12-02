package com.phasma.launcher.widgets.dsl

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CancellationException

/** Cases of the independent review of PR #67 (memory, CPU, nesting, limits), at sizes that stay fast. */
class DslHardeningTest {

    private fun render(source: String, values: Map<String, String?> = emptyMap(), limits: DslLimits = DslLimits()) =
        DslWidget.render(source, values, values.keys, limits = limits)

    private fun errorOf(view: DslView): String {
        assertTrue("expected an error, got ${view.toString().take(200)}", view is DslView.Error)
        return (view as DslView.Error).message
    }

    private fun eval(source: String, values: Map<String, String?>, limits: DslLimits = DslLimits()): DslValue =
        DslEvaluator(values, values.keys, limits).eval(DslParser.parseExpression(source))

    // ----- 1. memory -----

    @Test
    fun `interpolation stops at the text limit instead of building the whole string`() {
        val values = mapOf("s" to "x".repeat(10_000))
        val value = eval("\"" + "\\(data.s)".repeat(50) + "\"", values) as DslValue.Str
        assertEquals(DslLimits().maxTextChars, value.value.length)
    }

    @Test
    fun `plain text field values and string functions are bounded`() {
        val values = mapOf("s" to "y".repeat(100_000))
        val limit = DslLimits().maxTextChars
        assertEquals(limit, (eval("data.s", values) as DslValue.Str).value.length)
        assertEquals(limit, (eval("upper(data.s)", values) as DslValue.Str).value.length)
        assertEquals(limit, (eval("text([data.s, data.s])", values) as DslValue.Str).value.length)
        val json = mapOf("a" to "[\"" + "z".repeat(20_000) + "\"]")
        assertEquals(limit, (eval("data.a[0]", json) as DslValue.Str).value.length)
    }

    @Test
    fun `a global character budget stops a widget that produces too much text`() {
        val values = mapOf("s" to "x".repeat(400))
        val message = errorOf(render("VStack { for i in range(100) { Text(\"\\(data.s)\") } }", values, DslLimits(maxTotalChars = 5_000)))
        assertTrue(message, message.contains("trop de texte"))
    }

    // ----- 2. CPU -----

    @Test
    fun `a work budget stops a costly widget quickly`() {
        val values = mapOf("a" to "[" + (1..2_000).joinToString(",") + "]")
        val heavy = (1..30).joinToString("+") { "count(pluck(data.a, \"x\"))" }
        val source = "VStack { Text(\"t\") for i in range(200) { for j in range(20) { if ($heavy) < 0 { Spacer() } } } }"
        val start = System.nanoTime()
        val message = errorOf(render(source, values))
        val millis = (System.nanoTime() - start) / 1_000_000
        assertTrue(message, message.contains("trop de calcul"))
        assertTrue("took $millis ms", millis < 2_000)
    }

    @Test
    fun `comparing nested arrays counts every nested item as work`() {
        val inner = "[" + (1..1_000).joinToString(",") + "]"
        val values = mapOf("a" to "[$inner, $inner]")
        val message = errorOf(render("Text(\"\\(data.a == data.a)\")", values, DslLimits(maxSteps = 1_000)))
        assertTrue(message, message.contains("trop de calcul"))
    }

    @Test
    fun `a deadline stops the evaluation`() {
        val message = errorOf(render("VStack { for i in range(200) { Text(\"\\(i)\") } }", limits = DslLimits(maxMillis = 0)))
        assertTrue(message, message.contains("trop long"))
    }

    @Test
    fun `cancellation of the caller is checked and propagated, not turned into a card`() {
        var calls = 0
        assertThrows(CancellationException::class.java) {
            DslWidget.render("VStack { for i in range(200) { Text(\"\\(i)\") } }", emptyMap(), emptySet()) {
                if (++calls > 1) throw CancellationException("cancelled")
            }
        }
        assertTrue(calls > 1)
    }

    // ----- 3. nesting -----

    @Test
    fun `long operator and member chains count as nesting`() {
        val sum = errorOf(render("Text(\"\\(" + (1..200).joinToString("+") { "1" } + ")\")"))
        assertTrue(sum, sum.contains("imbrication"))
        val members = errorOf(render("Text(x" + ".a".repeat(200) + ")"))
        assertTrue(members, members.contains("imbrication"))
        val indexes = errorOf(render("Text(x" + "[0]".repeat(200) + ")"))
        assertTrue(indexes, indexes.contains("imbrication"))
        // Ordinary expressions stay accepted.
        assertTrue(render("Text(\"\\(" + (1..20).joinToString("+") { "1" } + ")\")") is DslView.Rendered)
    }

    // ----- 5. icons, 6. points, 8. draw ops, 9. digits -----

    @Test
    fun `an image with one dimension gets the other from its size`() {
        val image = (render("Image(\"sun\").frame(width: 32)") as DslView.Rendered).root as DslNode.Image
        assertEquals(32f, image.box.width)
        assertEquals(32f, image.box.height)
        val tall = (render("Image(\"sun\") { height: 40 }") as DslView.Rendered).root as DslNode.Image
        assertEquals(40f, tall.box.width)
    }

    @Test
    fun `path points are bounded for the whole widget`() {
        val values = mapOf("v" to "[" + (1..500).joinToString(",") + "]")
        val message = errorOf(render("Canvas { for i in range(10) { path(values: data.v) } }", values, DslLimits(maxTotalPathPoints = 2_000)))
        assertTrue(message, message.contains("trop de points"))
    }

    @Test
    fun `draw commands are counted by their own limit`() {
        val canvas = (render("Canvas { for i in range(100) { for j in range(10) { circle(i, j, 1) } } }") as DslView.Rendered).root as DslNode.Canvas
        assertEquals(1_000, canvas.ops.size)
    }

    @Test
    fun `non ascii digits are a located error`() {
        val message = errorOf(render("Text(\"\\(\u0663)\")"))
        assertTrue(message, message.startsWith("ligne 1, colonne 9 : "))
    }
}
