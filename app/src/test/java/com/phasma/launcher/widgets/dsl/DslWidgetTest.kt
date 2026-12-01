package com.phasma.launcher.widgets.dsl

import com.phasma.launcher.widgets.JsonPathExtractor
import com.phasma.launcher.widgets.JsonWidgetParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Evaluation into the intermediate tree, before Compose (T-76). */
class DslWidgetTest {

    private fun render(
        source: String,
        values: Map<String, String?> = emptyMap(),
        limits: DslLimits = DslLimits(),
        compact: Boolean = false,
    ): DslView = DslWidget.render(source, values, values.keys, compact, limits)

    private fun tree(source: String, values: Map<String, String?> = emptyMap(), compact: Boolean = false): DslNode {
        val view = render(source, values, compact = compact)
        assertTrue("expected a tree, got $view", view is DslView.Rendered)
        return (view as DslView.Rendered).root
    }

    private fun error(source: String, values: Map<String, String?> = emptyMap(), limits: DslLimits = DslLimits()): String {
        val view = render(source, values, limits)
        assertTrue("expected an error, got $view", view is DslView.Error)
        return (view as DslView.Error).message
    }

    @Test
    fun `stacks, text and modifiers resolve to clamped values`() {
        val root = tree(
            """
            VStack(spacing: 8, alignment: leading) {
              Text("Titre") { font: system(20, weight: bold) color: Color.yellow }
              Text(data.v) { fontSize: 500 alignment: trailing maxLines: 2 }
              Spacer()
              HStack { Image("sun") { size: 32 } Spacer(10) Circle { fill: green } }
            }
            .padding(horizontal: 12, top: 4)
            .background("#80000000")
            .cornerRadius(16)
            .frame(width: 200)
            """.trimIndent(),
            mapOf("v" to "42"),
        ) as DslNode.Stack
        assertEquals(DslNode.Axis.VERTICAL, root.axis)
        assertEquals(8f, root.spacing)
        assertEquals(DslAlign.START, root.alignment)
        assertEquals(DslBox(DslEdges(4f, 12f, 0f, 12f), 0x80000000L, 16f, width = 200f), root.box)

        val title = root.children[0] as DslNode.Text
        assertEquals(DslNode.Text("Titre", 0xFFFFEB3BL, 20f, true, DslAlign.START, 20, DslBox()), title)
        val value = root.children[1] as DslNode.Text
        assertEquals("42", value.text)
        assertEquals(96f, value.fontSize) // clamped
        assertEquals(DslAlign.END, value.alignment)
        assertEquals(2, value.maxLines)
        assertEquals(DslNode.Spacer(null, DslBox()), root.children[2])

        val row = root.children[3] as DslNode.Stack
        assertEquals(DslNode.Axis.HORIZONTAL, row.axis)
        assertEquals(DslNode.Image("sun", 0xFFFFFFFFL, 32f, DslBox()), row.children[0])
        assertEquals(DslNode.Spacer(10f, DslBox()), row.children[1])
        assertEquals(DslNode.Shape(DslNode.ShapeKind.CIRCLE, 0xFF4CAF50L, DslBox(width = 12f, height = 12f)), row.children[2])
    }

    @Test
    fun `several root items are wrapped in a vertical stack`() {
        val root = tree("Text(\"a\")\nText(\"b\")") as DslNode.Stack
        assertEquals(2, root.children.size)
    }

    @Test
    fun `if and for build the matching nodes`() {
        val values = mapOf("items" to """[{"n": "a", "ok": true}, {"n": "b", "ok": false}, {"n": "c", "ok": true}]""")
        val root = tree(
            """
            VStack {
              for (i, it) in data.items {
                if it.ok { Text("\(i):\(it.n)") } else { Text("non") }
              }
              if count(data.items) > 5 { Text("beaucoup") } else if count(data.items) > 2 { Text("trois") }
            }
            """.trimIndent(),
            values,
        ) as DslNode.Stack
        assertEquals(listOf("0:a", "non", "2:c", "trois"), root.children.map { (it as DslNode.Text).text })
    }

    @Test
    fun `compact is visible to the widget`() {
        val source = "if compact { Text(\"petit\") } else { Text(\"grand\") }"
        assertEquals("petit", (tree(source, compact = true) as DslNode.Text).text)
        assertEquals("grand", (tree(source) as DslNode.Text).text)
    }

    @Test
    fun `canvas commands from data`() {
        val values = mapOf(
            "pts" to """[{"x": 0.1, "y": 0.2, "color": "#FF0000"}, {"x": "bad", "y": 0.5}, {"x": 0.9, "y": 0.8, "color": "blue"}]""",
            "serie" to "[10, 20, 30]",
        )
        val canvas = tree(
            """
            Canvas(space: normalized) {
              line(0, 0.5, 1, 0.5) { color: gray width: 1 }
              rect(x: 0, y: 0, w: 1, h: 1, fill: false, width: 3)
              for p in data.pts { circle(x: p.x, y: p.y, r: 4, color: p.color) }
              path(values: data.serie) { color: orange }
              path(points: [[0, 0], [1, 1]], closed: true)
              text("max", x: 1, y: 0, anchor: topTrailing, size: 10)
            }
            """.trimIndent(),
            values,
        ) as DslNode.Canvas
        assertEquals(CanvasSpace.NORMALIZED, canvas.space)
        val ops = canvas.ops
        assertEquals(DrawOp.Line(0f, 0.5f, 1f, 0.5f, 0xFF9E9E9EL, 1f), ops[0])
        assertEquals(DrawOp.Rect(0f, 0f, 1f, 1f, 0xFFFFFFFFL, fill = false, strokeWidth = 3f, cornerRadius = 0f), ops[1])
        // The point whose x is not a number is skipped, the others keep their colour.
        assertEquals(DrawOp.Circle(0.1f, 0.2f, 4f, 0xFFFF0000L, true, 2f), ops[2])
        assertEquals(DrawOp.Circle(0.9f, 0.8f, 4f, 0xFF2196F3L, true, 2f), ops[3])
        val series = ops[4] as DrawOp.Path
        assertTrue(series.normalized)
        assertEquals(listOf(DslPoint(0f, 1f), DslPoint(0.5f, 0.5f), DslPoint(1f, 0f)), series.points)
        val pairs = ops[5] as DrawOp.Path
        assertFalse(pairs.normalized)
        assertTrue(pairs.closed)
        assertEquals(listOf(DslPoint(0f, 0f), DslPoint(1f, 1f)), pairs.points)
        assertEquals(DrawOp.Text("max", 1f, 0f, 0xFFFFFFFFL, 10f, DslAlign.TOP_END), ops[6])
        assertEquals(7, ops.size)
    }

    @Test
    fun `path values use explicit bounds when given`() {
        val canvas = tree("Canvas { path(values: [0, 50, 100], min: 0, max: 200) }") as DslNode.Canvas
        assertEquals(listOf(DslPoint(0f, 1f), DslPoint(0.5f, 0.75f), DslPoint(1f, 0.5f)), (canvas.ops.single() as DrawOp.Path).points)
    }

    @Test
    fun `canvas mapping in normalized and widget units`() {
        assertEquals(50f, DslCanvasMapping.x(0.25f, CanvasSpace.NORMALIZED, 200f, 2f))
        assertEquals(75f, DslCanvasMapping.y(0.75f, CanvasSpace.NORMALIZED, 100f, 2f))
        assertEquals(20f, DslCanvasMapping.x(10f, CanvasSpace.WIDGET, 200f, 2f))
        assertEquals(30f, DslCanvasMapping.y(15f, CanvasSpace.WIDGET, 100f, 2f))
        assertEquals(CanvasSpace.WIDGET, (tree("Canvas(space: widget) { }") as DslNode.Canvas).space)
    }

    @Test
    fun `semantic errors keep their position`() {
        assertEquals("ligne 2, colonne 3 : composant inconnu « Txt » (possibles : VStack, HStack, ZStack, Text, Image, Spacer, Circle, Rectangle, Canvas)", error("VStack {\n  Txt(\"a\")\n}"))
        assertTrue(error("Text(\"a\") { colour: red }").contains("propriété inconnue « colour » pour Text"))
        assertTrue(error("line(0, 0, 1, 1)").contains("hors d'un Canvas"))
        assertTrue(error("Canvas { Text(\"a\") }").contains("ne peut pas être dans un Canvas"))
        assertTrue(error("Canvas { circle(x: 0, y: 0) }").contains("argument « r » manquant"))
        assertTrue(error("Canvas { path(color: red) }").contains("« points », soit « values »"))
        assertTrue(error("Canvas(space: cm) { }").contains("espace « cm »"))
        assertTrue(error("Text(\"a\") { Text(\"b\") }").contains("ne contient pas d'éléments"))
        assertTrue(error("Text(\"a\", \"b\")").contains("argument sans nom en trop"))
        assertTrue(error("VStack { if true { spacing: 3 } }").contains("hors d'un composant"))
        assertTrue(error("Text(data.x)").contains("champ inconnu « x »"))
    }

    @Test
    fun `node, draw and loop limits stop the widget`() {
        val values = mapOf("n" to "[" + (1..300).joinToString(",") + "]")
        val nodes = error("VStack { for i in data.n { Text(\"x\") } }", values, DslLimits(maxNodes = 50))
        assertTrue(nodes, nodes.contains("trop d'éléments (maximum 50)"))
        val draws = error("Canvas { for i in data.n { circle(i, i, 1) } }", values, DslLimits(maxDrawOps = 20))
        assertTrue(draws, draws.contains("trop de commandes de dessin"))
        val turns = error(
            "VStack { for a in data.n { for b in data.n { } } }",
            values,
            DslLimits(maxIterations = 1_000),
        )
        assertTrue(turns, turns.contains("trop de tours de boucle"))
    }

    @Test
    fun `loops and paths longer than their limit are cut`() {
        val values = mapOf("n" to "[" + (1..300).joinToString(",") + "]")
        val canvas = (render("Canvas { for i in data.n { circle(i, i, 1) } path(values: data.n) }", values, DslLimits(maxLoopItems = 10, maxPathPoints = 25)) as DslView.Rendered).root as DslNode.Canvas
        assertEquals(10, canvas.ops.count { it is DrawOp.Circle })
        assertEquals(25, (canvas.ops.last() as DrawOp.Path).points.size)
    }

    @Test
    fun `long texts are cut`() {
        val text = tree("Text(data.t)", mapOf("t" to "a".repeat(2_000))) as DslNode.Text
        assertEquals(500, text.text.length)
        assertTrue(text.text.endsWith("…"))
    }

    @Test
    fun `syntax errors become an error view, never an exception`() {
        assertTrue(error("VStack {").startsWith("ligne 1, colonne 9 : "))
        assertTrue(error("a".repeat(40_000)).contains("source trop longue"))
    }

    // ----- examples of docs/exemples -----

    private fun example(name: String): File =
        File("../docs/exemples/$name").takeIf { it.exists() } ?: File("docs/exemples/$name")

    /** Field values as the polling stores them: [JsonPathExtractor] on a sample response. */
    private fun valuesFor(file: String, response: String): Pair<String, Map<String, String?>> {
        val config = JsonWidgetParser().parse(example(file).readText())
        return config.dsl!! to JsonPathExtractor.extract(response, config.fields).values
    }

    @Test
    fun `weather example draws its icon, temperature and hourly curve`() {
        val hourly = (0 until 24).map { 5 + it % 12 }
        val (dsl, values) = valuesFor(
            "widget-exemple-dsl-meteo.json",
            """{"current": {"temperature_2m": 6.94, "wind_speed_10m": 10.2, "weather_code": 0, "is_day": 0},
                "hourly": {"temperature_2m": $hourly}}""",
        )
        val root = (DslWidget.render(dsl, values, values.keys) as DslView.Rendered).root as DslNode.Stack
        val header = root.children[0] as DslNode.Stack
        assertEquals("moon", (header.children[0] as DslNode.Image).name) // clear sky at night
        val texts = (header.children[1] as DslNode.Stack).children.map { (it as DslNode.Text).text }
        assertEquals(listOf("6.9°", "Vent 10.2 km/h"), texts)
        val canvas = root.children.last() as DslNode.Canvas
        val curve = canvas.ops.filterIsInstance<DrawOp.Path>().single()
        assertEquals(24, curve.points.size)
        assertEquals(
            listOf("min 5°", "max 16°"),
            canvas.ops.filterIsInstance<DrawOp.Text>().map { it.text },
        )

        // Compact (left page of a suspended Screen State): no curve.
        val compact = (DslWidget.render(dsl, values, values.keys, compact = true) as DslView.Rendered).root as DslNode.Stack
        assertNull(compact.children.firstOrNull { it is DslNode.Canvas })
    }

    @Test
    fun `trace example places one coloured point per item on the trace`() {
        val config = JsonWidgetParser().parse(example("widget-exemple-dsl-trace.json").readText())
        // The example's sample response is the base64 payload of its URL.
        val payload = String(java.util.Base64.getUrlDecoder().decode(config.api.url.substringAfterLast('/')))
        val values = JsonPathExtractor.extract(payload, config.fields).values
        val root = (DslWidget.render(config.dsl!!, values, values.keys) as DslView.Rendered).root as DslNode.Stack
        val canvas = root.children[1] as DslNode.Canvas
        assertEquals(5, canvas.ops.count { it is DrawOp.Line }) // grid
        assertEquals(10, canvas.ops.filterIsInstance<DrawOp.Path>().single().points.size)
        val points = canvas.ops.filterIsInstance<DrawOp.Circle>()
        assertEquals(listOf(0xFFFF5252L, 0xFFFFD740L, 0xFF69F0AEL, 0xFF40C4FFL), points.map { it.color })
        assertEquals(DrawOp.Circle(0.333f, 0.52f, 6f, 0xFFFFD740L, true, 2f), points[1])
        assertEquals(listOf("A", "B", "C", "D"), canvas.ops.filterIsInstance<DrawOp.Text>().map { it.text })
        assertEquals("4 points, 10 sommets", (root.children[2] as DslNode.Text).text)
    }
}
