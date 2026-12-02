package com.phasma.launcher.widgets.dsl

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class DslEvaluatorTest {

    private val values = mapOf(
        "temp" to "21.5",
        "label" to "Paris",
        "live" to "true",
        "missing" to null,
        "series" to "[3, 1, 4, 1, 5]",
        "points" to """[{"x": 0.1, "y": 0.2, "color": "#FF0000"}, {"x": 0.5, "y": "0.6", "color": "red"}]""",
        "obj" to """{"a": 1, "b": {"c": "deep"}}""",
        "broken" to "[1, 2",
    )

    private fun evaluator(limits: DslLimits = DslLimits(), compact: Boolean = false) =
        DslEvaluator(values, values.keys, limits, compact)

    private fun eval(source: String, scope: Scope = emptyMap()) = evaluator().eval(DslParser.parseExpression(source), scope)

    private fun text(source: String) = DslValues.text(eval(source))

    @Test
    fun `arithmetic, comparison and logic`() {
        assertEquals(DslValue.Num(7.0), eval("1 + 2 * 3"))
        assertEquals(DslValue.Num(2.5), eval("5 / 2"))
        assertEquals(DslValue.Num(1.0), eval("7 % 3"))
        assertEquals(DslValue.Num(-4.0), eval("-(2 + 2)"))
        assertEquals(DslValue.Null, eval("1 / 0"))
        assertEquals(DslValue.Bool(true), eval("2 < 3 && !(1 == 2) || false"))
        assertEquals(DslValue.Bool(true), eval("\"b\" > \"a\""))
        assertEquals(DslValue.Str("oui"), eval("3 >= 3 ? \"oui\" : \"non\""))
        assertEquals("0.3", text("0.1 + 0.2"))
    }

    @Test
    fun `field values are read as numbers when needed`() {
        assertEquals(DslValue.Str("21.5"), eval("data.temp"))
        assertEquals(DslValue.Num(22.5), eval("data.temp + 1"))
        assertEquals(DslValue.Bool(true), eval("data.temp > 20"))
        assertEquals(DslValue.Bool(true), eval("data.temp == 21.5"))
        assertEquals(DslValue.Bool(true), eval("data.live == true"))
        assertEquals(DslValue.Str("21.5"), eval("state.temp")) // reference spelling
        assertEquals(DslValue.Str("21.5"), eval("data[\"temp\"]"))
    }

    @Test
    fun `strings concatenate and interpolate, missing values show a dash`() {
        assertEquals("Paris : 21.5°", text("data.label + \" : \" + data.temp + \"°\""))
        assertEquals("Tour 4", text("\"Tour \\(1 + 3)\""))
        assertEquals("—", text("data.missing"))
        assertEquals("Valeur —", text("\"Valeur \\(data.missing)\""))
        assertEquals(DslValue.Null, eval("data.missing + 1"))
        assertEquals(DslValue.Bool(false), eval("data.missing > 1"))
    }

    @Test
    fun `json field values become arrays and objects`() {
        assertEquals(DslValue.Num(5.0), eval("data.series.count"))
        assertEquals(DslValue.Num(4.0), eval("data.series[2]"))
        assertEquals(DslValue.Null, eval("data.series[9]"))
        assertEquals(DslValue.Str("deep"), eval("data.obj.b.c"))
        assertEquals(DslValue.Null, eval("data.obj.nothing.at.all"))
        assertEquals(DslValue.Num(0.5), eval("data.points[1].x"))
        assertEquals(DslValue.Str("[1, 2"), eval("data.broken")) // not JSON: kept as text
    }

    @Test
    fun `functions and uniform calls`() {
        assertEquals("21.50", text("format(data.temp, 2)"))
        assertEquals("21.5", text("data.temp.format(1)"))
        assertEquals(DslValue.Num(22.0), eval("round(data.temp)"))
        assertEquals(DslValue.Num(21.57), eval("round(21.567, 2)"))
        assertEquals(DslValue.Num(1.0), eval("min(data.series)"))
        assertEquals(DslValue.Num(5.0), eval("max(data.series, 2)"))
        assertEquals(DslValue.Num(0.25), eval("scale(15, 10, 30)"))
        assertEquals(DslValue.Num(10.0), eval("clamp(42, 0, 10)"))
        assertEquals(DslValue.Str("PARIS"), eval("upper(data.label)"))
        assertEquals("0.2, 0.6", text("join(pluck(data.points, \"y\"), \", \")"))
        assertEquals(DslValue.Num(3.0), eval("count(range(3))"))
        assertEquals(DslValue.Num(0.0), eval("count(data.missing)"))
    }

    @Test
    fun `colors and fonts`() {
        assertEquals(DslValue.ColorV(0xFFFFFFFFL), eval("Color.white"))
        assertEquals(DslValue.ColorV(0x80FFFFFFL), eval("Color.white.opacity(0.5)"))
        assertEquals(DslValue.ColorV(0xFF112233L), eval("Color(\"#112233\")"))
        assertEquals(DslValue.ColorV(0xFFFF8000L), eval("rgb(255, 128, 0)"))
        assertEquals(DslValue.Font(32.0, true), eval("system(32, weight: bold)"))
        assertEquals(DslValue.Font(14.0, false), eval("system(14)"))
        assertEquals(0xFFF44336L, DslValues.color(eval("red")))
        assertEquals(0xFF0000FFL, DslValues.color(DslValue.Str("#0000FF")))
    }

    @Test
    fun `loop variables shadow bare words, unknown words are symbols`() {
        assertEquals(DslValue.Num(3.0), eval("p", mapOf("p" to DslValue.Num(3.0))))
        assertEquals(DslValue.Sym("leading"), eval("leading"))
        assertEquals(DslValue.Bool(false), eval("compact"))
    }

    @Test
    fun `unknown field, function or colour is an error with its position`() {
        val field = assertThrows(DslException::class.java) { eval("1 + data.nope") }
        assertEquals(1 to 9, field.line to field.column)
        assertTrue(field.reason, field.reason.contains("champ inconnu « nope »") && field.reason.contains("temp"))
        assertTrue(assertThrows(DslException::class.java) { eval("foo(1)") }.reason.contains("fonction inconnue"))
        assertTrue(assertThrows(DslException::class.java) { eval("Color.mauve") }.reason.contains("couleur inconnue"))
        assertTrue(assertThrows(DslException::class.java) { eval("Color(\"nope\")") }.reason.contains("#RRGGBB"))
    }

    @Test
    fun `field values too large or too deep are refused`() {
        val big = DslEvaluator(mapOf("v" to "[" + "1,".repeat(100) + "1]"), setOf("v"), DslLimits(maxValueChars = 50))
        assertTrue(assertThrows(DslException::class.java) { big.eval(DslParser.parseExpression("data.v")) }.reason.contains("trop grande"))
        val deep = DslEvaluator(mapOf("v" to "[".repeat(20) + "]".repeat(20)), setOf("v"), DslLimits(maxValueDepth = 5))
        assertTrue(assertThrows(DslException::class.java) { deep.eval(DslParser.parseExpression("data.v")) }.reason.contains("imbriquée"))
    }
}
