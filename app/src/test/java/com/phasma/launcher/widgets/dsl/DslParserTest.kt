package com.phasma.launcher.widgets.dsl

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class DslParserTest {

    private fun expr(source: String) = DslParser.parseExpression(source)

    private fun error(source: String): DslException =
        assertThrows(DslException::class.java) { DslParser.parse(source) }

    @Test
    fun `reference weather widget parses (doc 05, section 5_1, data instead of state block)`() {
        val program = DslParser.parse(
            """
            widget WeatherWidget {
              config { id: "weather_current" name: "Current Weather" size: medium }
              view {
                VStack(spacing: 12) {
                  Image(name: state.icon) { width: 64 height: 64 }
                  Text("\(state.temperature)°") { font: system(32, weight: bold) }
                  Text(state.condition) { font: system(14) color: Color.white.opacity(0.8) }
                }
                .padding(16)
                .background(Color.blue.opacity(0.3))
                .cornerRadius(16)
              }
            }
            """.trimIndent(),
        )
        assertEquals("WeatherWidget", program.name)
        assertEquals(listOf("id", "name", "size"), program.config.map { it.name })
        val root = program.view.single() as Item.Element
        assertEquals("VStack", root.name)
        assertEquals(listOf("padding", "background", "cornerRadius"), root.modifiers.map { it.name })
        assertEquals(listOf("Image", "Text", "Text"), root.body.map { (it as Item.Element).name })
        val image = root.body[0] as Item.Element
        assertEquals(listOf("width", "height"), image.body.map { (it as Item.Prop).name })
    }

    @Test
    fun `view block alone and bare content are accepted`() {
        assertEquals(1, DslParser.parse("view { Text(\"a\") }").view.size)
        val bare = DslParser.parse("Text(\"a\")\nText(\"b\")")
        assertNull(bare.name)
        assertEquals(2, bare.view.size)
    }

    @Test
    fun `if, else if, else and both for forms`() {
        val program = DslParser.parse(
            """
            if data.a > 1 { Text("x") } else if (data.b) { Text("y") } else { Text("z") }
            for p in data.points { Text(p.name) }
            for (i, p) in data.points { Text("\(i)") }
            """.trimIndent(),
        )
        val branch = program.view[0] as Item.If
        assertEquals(1, branch.then.size)
        assertTrue(branch.otherwise.single() is Item.If)
        val simple = program.view[1] as Item.For
        assertNull(simple.indexName)
        assertEquals("p", simple.itemName)
        val indexed = program.view[2] as Item.For
        assertEquals("i", indexed.indexName)
    }

    @Test
    fun `operator precedence`() {
        val sum = expr("1 + 2 * 3") as Expr.Binary
        assertEquals(TokenType.PLUS, sum.op)
        assertEquals(TokenType.STAR, (sum.right as Expr.Binary).op)

        val logic = expr("a || b && c == d") as Expr.Binary
        assertEquals(TokenType.OR_OR, logic.op)
        assertEquals(TokenType.AND_AND, (logic.right as Expr.Binary).op)

        val ternary = expr("a ? 1 : b ? 2 : 3") as Expr.Ternary
        assertTrue(ternary.ifFalse is Expr.Ternary) // right associative

        val unary = expr("-x * 2") as Expr.Binary
        assertTrue(unary.left is Expr.Unary)
    }

    @Test
    fun `members, indexes, calls and arrays`() {
        val call = expr("Color.white.opacity(0.5)") as Expr.Call
        val callee = call.callee as Expr.Member
        assertEquals("opacity", callee.name)
        assertEquals("white", (callee.target as Expr.Member).name)

        val index = expr("data.points[0].x") as Expr.Member
        assertTrue(index.target is Expr.Index)

        val named = expr("system(32, weight: bold)") as Expr.Call
        assertEquals(listOf(null, "weight"), named.args.map { it.name })

        assertEquals(3, (expr("[1, 2, 3,]") as Expr.ArrayLit).items.size)
    }

    @Test
    fun `interpolations are parsed as expressions`() {
        val string = expr("\"Tour \\(data.lap + 1)\"") as Expr.StringLit
        val value = string.parts[1] as Expr.StringLit.Part.Value
        assertEquals(TokenType.PLUS, (value.expr as Expr.Binary).op)
    }

    @Test
    fun `syntax errors point at the offending token`() {
        val missingBrace = error("VStack {\n  Text(\"a\")\n")
        assertEquals(3, missingBrace.line)
        assertTrue(missingBrace.reason, missingBrace.reason.contains("« } »"))

        val badArg = error("Text(\"a\",, )")
        assertEquals(1 to 10, badArg.line to badArg.column)

        val notItem = error("view {\n  42\n}")
        assertEquals(2 to 3, notItem.line to notItem.column)

        val forWithoutIn = error("for p of data.x { }")
        assertTrue(forWithoutIn.reason.contains("« in »"))

        assertTrue(error("").reason.contains("vide"))
        assertTrue(error("widget A { config { a: 1 } }").reason.contains("view"))
        assertTrue(error("widget A { view { Text(\"a\") } view { Text(\"b\") } }").reason.contains("double"))
        assertTrue(error("widget A { config { Text(\"a\") } view { Text(\"b\") } }").reason.contains("config"))
    }

    @Test
    fun `reference blocks not interpreted in v1 are refused with a reason`() {
        val state = error("widget A {\n  state { count: 0 }\n  view { Text(\"a\") }\n}")
        assertEquals(2 to 3, state.line to state.column)
        assertTrue(state.reason.contains("data.<id>"))
        assertTrue(error("widget A { animations { } view { Text(\"a\") } }").reason.contains("animations"))
        assertTrue(error("widget A { foo { } }").reason.contains("bloc inconnu"))
    }

    @Test
    fun `nesting is bounded`() {
        val deepBlocks = "VStack {".repeat(40) + "}".repeat(40)
        assertTrue(error(deepBlocks).reason.contains("imbrication"))
        val deepParens = "Text(" + "(".repeat(40) + "1" + ")".repeat(40) + ")"
        assertTrue(error(deepParens).reason.contains("imbrication"))
        val deepUnary = "Text(" + "-".repeat(40) + "1)"
        assertTrue(error(deepUnary).reason.contains("imbrication"))
    }
}
