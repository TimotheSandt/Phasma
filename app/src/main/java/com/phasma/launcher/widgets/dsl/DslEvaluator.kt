package com.phasma.launcher.widgets.dsl

import com.google.gson.JsonElement
import com.google.gson.JsonParseException
import com.google.gson.JsonParser
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.roundToLong

/**
 * Evaluates a parsed widget against its field values and builds the [DslNode] tree (T-76).
 *
 * Data only come from [values] (field id → text, as stored by the existing polling): the DSL has
 * no access to the network nor to files. `data.<id>` (alias `state.<id>`) reads a field; a value
 * that is a JSON array or object (field path such as `$.points`) can be iterated and indexed.
 * Every count is bounded by [limits]: structure (nodes, loops), work (steps, time), memory (texts
 * cut while they are built, a global character budget). One evaluator serves one evaluation.
 */
class DslEvaluator(
    private val values: Map<String, String?>,
    private val fieldIds: Set<String>,
    private val limits: DslLimits = DslLimits(),
    private val compact: Boolean = false,
    /** Called regularly; throws (e.g. `CancellationException`) to stop an evaluation that is no longer needed. */
    private val checkCancelled: () -> Unit = {},
) {
    private var nodes = 0
    private var drawOps = 0
    private var iterations = 0
    private var steps = 0L
    private var nextCheck = 0L
    private var totalChars = 0L
    private var pathPoints = 0
    private var at = DslPos(1, 1)
    private val deadline = System.nanoTime() + limits.maxMillis * 1_000_000L
    private val fieldCache = HashMap<String, DslValue>()

    /** @throws DslException on an unknown component, property, function or field, or a limit reached. */
    fun render(program: DslProgram): DslNode {
        val children = mutableListOf<DslNode>()
        viewItems(program.view, emptyMap(), children)
        return children.singleOrNull()
            ?: DslNode.Stack(DslNode.Axis.VERTICAL, DEFAULT_SPACING, DslAlign.CENTER, children, DslBox())
    }

    // ----- views -----

    private fun viewItems(items: List<Item>, scope: Scope, out: MutableList<DslNode>) {
        for (item in items) {
            when (item) {
                is Item.Prop -> throw error(item.at, "propriété « ${item.name} » hors d'un composant")
                is Item.Element -> out += viewElement(item, scope)
                is Item.If -> viewItems(if (truthy(item.condition, scope)) item.then else item.otherwise, scope, out)
                is Item.For -> loop(item, scope) { viewItems(item.body, it, out) }
            }
        }
    }

    private fun viewElement(element: Item.Element, scope: Scope): DslNode {
        count(element.at)
        val spec = COMPONENTS[element.name] ?: throw error(
            element.at,
            if (element.name in DRAW_COMMANDS) "commande de dessin « ${element.name} » hors d'un Canvas"
            else "composant inconnu « ${element.name} » (possibles : ${COMPONENTS.keys.joinToString(", ")})",
        )
        val props = props(element, scope, spec)
        val children = element.body.filterNot { it is Item.Prop }
        if (children.isNotEmpty() && spec.container == Container.NONE) {
            throw error(children.first().at, "« ${element.name} » ne contient pas d'éléments")
        }
        val box = box(props)
        return when (element.name) {
            "VStack", "HStack", "ZStack" -> {
                val nodes = mutableListOf<DslNode>()
                viewItems(children, scope, nodes)
                DslNode.Stack(
                    axis = when (element.name) {
                        "VStack" -> DslNode.Axis.VERTICAL
                        "HStack" -> DslNode.Axis.HORIZONTAL
                        else -> DslNode.Axis.LAYERED
                    },
                    spacing = props.number("spacing")?.clamp(0f, MAX_SPACING) ?: DEFAULT_SPACING,
                    alignment = props.align("alignment") ?: DslAlign.CENTER,
                    children = nodes,
                    box = box,
                )
            }
            "Text" -> {
                val font = props["font"]?.value as? DslValue.Font
                DslNode.Text(
                    text = props["text"]?.let { show(it.value) } ?: "",
                    color = props.color("color") ?: DEFAULT_COLOR,
                    fontSize = (props.number("fontSize") ?: font?.size?.toFloat() ?: DEFAULT_FONT_SIZE)
                        .clamp(MIN_FONT_SIZE, MAX_FONT_SIZE),
                    bold = props["bold"]?.let { DslValues.truthy(it.value) }
                        ?: props["weight"]?.let { isBold(it.value) }
                        ?: font?.bold ?: false,
                    alignment = props.align("alignment") ?: DslAlign.START,
                    maxLines = props.number("maxLines")?.toInt()?.coerceIn(1, MAX_LINES) ?: MAX_LINES,
                    box = box,
                )
            }
            "Image" -> {
                val name = props["name"]?.let { show(it.value, "") }.orEmpty()
                val size = (props.number("size") ?: listOfNotNull(box.width, box.height).minOrNull() ?: DEFAULT_ICON_SIZE)
                    .clamp(1f, MAX_SIZE)
                // One dimension given: the other one is the icon size (a Canvas has no size of its own).
                val sized = if (box.width == null && box.height == null) box
                else box.copy(width = box.width ?: size, height = box.height ?: size)
                DslNode.Image(name, props.color("color") ?: DEFAULT_COLOR, size, sized)
            }
            "Spacer" -> DslNode.Spacer(props.number("size")?.clamp(0f, MAX_SIZE), box)
            "Circle", "Rectangle" -> DslNode.Shape(
                if (element.name == "Circle") DslNode.ShapeKind.CIRCLE else DslNode.ShapeKind.RECTANGLE,
                props.color("fill") ?: DEFAULT_COLOR,
                box.copy(width = box.width ?: DEFAULT_SHAPE_SIZE, height = box.height ?: DEFAULT_SHAPE_SIZE),
            )
            "Canvas" -> {
                val space = when (val name = props["space"]?.let { show(it.value) }) {
                    null, "normalized" -> CanvasSpace.NORMALIZED
                    "widget" -> CanvasSpace.WIDGET
                    else -> throw error(props.getValue("space").at, "espace « $name » inconnu (normalized ou widget)")
                }
                val ops = mutableListOf<DrawOp>()
                canvasItems(children, scope, ops)
                DslNode.Canvas(space, ops, box)
            }
            else -> throw error(element.at, "composant inconnu « ${element.name} »")
        }
    }

    // ----- canvas -----

    private fun canvasItems(items: List<Item>, scope: Scope, out: MutableList<DrawOp>) {
        for (item in items) {
            when (item) {
                is Item.Prop -> throw error(item.at, "propriété « ${item.name} » hors d'un composant")
                is Item.Element -> drawOp(item, scope)?.let { out += it }
                is Item.If -> canvasItems(if (truthy(item.condition, scope)) item.then else item.otherwise, scope, out)
                is Item.For -> loop(item, scope) { canvasItems(item.body, it, out) }
            }
        }
    }

    /** Null when a coordinate is not a number (missing live data): the command is skipped. */
    private fun drawOp(element: Item.Element, scope: Scope): DrawOp? {
        step(element.at)
        if (++drawOps > limits.maxDrawOps) {
            throw error(element.at, "trop de commandes de dessin (maximum ${limits.maxDrawOps})")
        }
        val spec = DRAW_COMMANDS[element.name] ?: throw error(
            element.at,
            if (element.name in COMPONENTS) "« ${element.name} » ne peut pas être dans un Canvas : utilisez line, rect, circle, path ou text"
            else "commande de dessin inconnue « ${element.name} » (possibles : ${DRAW_COMMANDS.keys.joinToString(", ")})",
        )
        if (element.body.isNotEmpty() && element.body.any { it !is Item.Prop }) {
            throw error(element.at, "« ${element.name} » ne contient pas d'éléments")
        }
        val props = props(element, scope, spec)
        spec.required.forEach { name ->
            if (name !in props) throw error(element.at, "« ${element.name} » : argument « $name » manquant")
        }
        val color = props.color("color") ?: DEFAULT_COLOR
        fun coord(name: String): Float? = props.number(name)?.clamp(-MAX_COORD, MAX_COORD)
        val strokeWidth = props.number("width")?.clamp(0f, MAX_STROKE) ?: DEFAULT_STROKE
        return when (element.name) {
            "line" -> DrawOp.Line(
                coord("x1") ?: return null, coord("y1") ?: return null,
                coord("x2") ?: return null, coord("y2") ?: return null,
                color, strokeWidth,
            )
            "rect" -> DrawOp.Rect(
                coord("x") ?: return null, coord("y") ?: return null,
                coord("w") ?: return null, coord("h") ?: return null,
                color,
                fill = props["fill"]?.let { DslValues.truthy(it.value) } ?: true,
                strokeWidth = strokeWidth,
                cornerRadius = props.number("cornerRadius")?.clamp(0f, MAX_SIZE) ?: 0f,
            )
            "circle" -> DrawOp.Circle(
                coord("x") ?: return null, coord("y") ?: return null,
                props.number("r")?.clamp(0f, MAX_SIZE) ?: return null,
                color,
                fill = props["fill"]?.let { DslValues.truthy(it.value) } ?: true,
                strokeWidth = strokeWidth,
            )
            "path" -> path(element, props, color, strokeWidth)
            "text" -> DrawOp.Text(
                props["text"]?.let { show(it.value) } ?: "",
                coord("x") ?: return null, coord("y") ?: return null,
                color,
                (props.number("size") ?: DEFAULT_FONT_SIZE).clamp(MIN_FONT_SIZE, MAX_FONT_SIZE),
                props.align("anchor") ?: DslAlign.TOP_START,
            )
            else -> throw error(element.at, "commande de dessin inconnue « ${element.name} »")
        }
    }

    private fun path(element: Item.Element, props: Props, color: Long, strokeWidth: Float): DrawOp.Path {
        val points = props["points"]
        val series = props["values"]
        if ((points == null) == (series == null)) {
            throw error(element.at, "« path » : donnez soit « points », soit « values »")
        }
        val closed = props["closed"]?.let { DslValues.truthy(it.value) } ?: false
        val fill = props["fill"]?.let { DslValues.truthy(it.value) } ?: false
        if (points != null) {
            val list = items(points.value).take(limits.maxPathPoints).mapNotNull { point ->
                val (x, y) = when (point) {
                    is DslValue.Obj -> point.entries["x"] to point.entries["y"]
                    is DslValue.Arr -> point.items.getOrNull(0) to point.items.getOrNull(1)
                    else -> null to null
                }
                val px = x?.let(DslValues::number) ?: return@mapNotNull null
                val py = y?.let(DslValues::number) ?: return@mapNotNull null
                DslPoint(px.toFloat().clamp(-MAX_COORD, MAX_COORD), py.toFloat().clamp(-MAX_COORD, MAX_COORD))
            }
            addPathPoints(list.size, element.at)
            return DrawOp.Path(list, color, strokeWidth, closed, fill, normalized = false)
        }
        val numbers = items(series!!.value).take(limits.maxPathPoints).map(DslValues::number)
        val known = numbers.filterNotNull()
        val low = props.number("min")?.toDouble() ?: known.minOrNull() ?: 0.0
        val high = props.number("max")?.toDouble() ?: known.maxOrNull() ?: 1.0
        val span = (high - low).takeIf { it > 0 }
        val step = if (numbers.size > 1) 1f / (numbers.size - 1) else 0f
        val list = numbers.mapIndexedNotNull { i, v ->
            v ?: return@mapIndexedNotNull null
            val ratio = if (span == null) 0.5 else ((v - low) / span).coerceIn(0.0, 1.0)
            DslPoint(i * step, (1.0 - ratio).toFloat()) // higher values drawn higher
        }
        addPathPoints(list.size, element.at)
        return DrawOp.Path(list, color, strokeWidth, closed, fill, normalized = true)
    }

    // ----- properties -----

    private data class Located(val value: DslValue, val at: DslPos)

    private inner class Props(private val map: Map<String, Located>) {
        operator fun get(name: String): Located? = map[name]
        operator fun contains(name: String): Boolean = name in map
        fun getValue(name: String): Located = map.getValue(name)
        fun number(name: String): Float? = map[name]?.let { DslValues.number(it.value) }?.toFloat()
        fun color(name: String): Long? = map[name]?.let { DslValues.color(it.value) }
        fun align(name: String): DslAlign? = map[name]?.let { DslAlign.of(show(it.value)) }
    }

    private enum class Container { NONE, VIEWS, DRAWING }

    private class Spec(
        val positional: List<String>,
        properties: Set<String>,
        val container: Container = Container.NONE,
        val required: List<String> = emptyList(),
        withBox: Boolean = true,
    ) {
        val allowed: Set<String> = properties + (if (withBox) BOX_PROPS else emptySet())
    }

    /** Arguments, body properties and modifiers of [element], under their canonical names. */
    private fun props(element: Item.Element, scope: Scope, spec: Spec): Props {
        val map = LinkedHashMap<String, Located>()
        fun put(rawName: String, value: DslValue, at: DslPos) {
            val name = ALIASES[rawName] ?: rawName
            if (name !in spec.allowed) {
                throw error(at, "propriété inconnue « $rawName » pour ${element.name} (possibles : ${spec.allowed.sorted().joinToString(", ")})")
            }
            map[name] = Located(value, at)
        }
        element.args.forEachIndexed { i, arg ->
            val name = arg.name ?: spec.positional.getOrNull(i)
                ?: throw error(arg.value.at, "argument sans nom en trop pour ${element.name} : écrivez « nom: valeur »")
            put(name, eval(arg.value, scope), arg.value.at)
        }
        element.body.filterIsInstance<Item.Prop>().forEach { put(it.name, eval(it.value, scope), it.at) }
        element.modifiers.forEach { modifier ->
            when {
                // .frame(width: 40, height: 20) and the like set each named property.
                modifier.name == "frame" -> modifier.args.forEach { arg ->
                    put(arg.name ?: throw error(arg.value.at, "« frame » attend des arguments nommés (width:, height:)"), eval(arg.value, scope), arg.value.at)
                }
                modifier.args.isEmpty() -> put(modifier.name, DslValue.Bool(true), modifier.at) // .bold()
                modifier.args.size == 1 && modifier.args[0].name == null -> put(modifier.name, eval(modifier.args[0].value, scope), modifier.at)
                modifier.args.all { it.name != null } -> put(
                    modifier.name,
                    DslValue.Obj(modifier.args.associate { it.name!! to eval(it.value, scope) }),
                    modifier.at,
                )
                else -> throw error(modifier.at, "« .${modifier.name} » : un seul argument sans nom, ou des arguments nommés")
            }
        }
        return Props(map)
    }

    private fun box(props: Props): DslBox = DslBox(
        padding = props["padding"]?.let { edges(it) } ?: DslEdges.NONE,
        background = props.color("background"),
        cornerRadius = props.number("cornerRadius")?.clamp(0f, MAX_SIZE) ?: 0f,
        width = props.number("width")?.clamp(0f, MAX_SIZE),
        height = props.number("height")?.clamp(0f, MAX_SIZE),
        opacity = props.number("opacity")?.clamp(0f, 1f) ?: 1f,
    )

    private fun edges(located: Located): DslEdges {
        val value = located.value
        DslValues.number(value)?.let { return DslEdges.all(it.toFloat().clamp(0f, MAX_PADDING)) }
        val obj = value as? DslValue.Obj ?: throw error(located.at, "padding : un nombre, ou top/bottom/start/end/horizontal/vertical")
        fun side(vararg names: String): Float? = names.firstNotNullOfOrNull { name ->
            obj.entries[name]?.let(DslValues::number)?.toFloat()?.clamp(0f, MAX_PADDING)
        }
        obj.entries.keys.firstOrNull { it !in PADDING_KEYS }?.let {
            throw error(located.at, "padding : côté inconnu « $it »")
        }
        val all = side("all") ?: 0f
        val horizontal = side("horizontal") ?: all
        val vertical = side("vertical") ?: all
        return DslEdges(
            top = side("top") ?: vertical,
            end = side("end", "trailing") ?: horizontal,
            bottom = side("bottom") ?: vertical,
            start = side("start", "leading") ?: horizontal,
        )
    }

    // ----- loops and budget -----

    private fun loop(item: Item.For, scope: Scope, body: (Scope) -> Unit) {
        items(eval(item.iterable, scope)).take(limits.maxLoopItems).forEachIndexed { index, value ->
            step(item.at)
            if (++iterations > limits.maxIterations) {
                throw error(item.at, "trop de tours de boucle (maximum ${limits.maxIterations})")
            }
            var inner = scope + (item.itemName to value)
            if (item.indexName != null) inner = inner + (item.indexName to DslValue.Num(index.toDouble()))
            body(inner)
        }
    }

    /** Items of an array, entries (`{key, value}`) of an object, nothing for anything else. */
    private fun items(value: DslValue): List<DslValue> = when (value) {
        is DslValue.Arr -> value.items.also { step(it.size) }
        is DslValue.Obj -> value.entries.map { (k, v) -> DslValue.Obj(mapOf("key" to DslValue.Str(k), "value" to v)) }
            .also { step(it.size) }
        else -> emptyList()
    }

    private fun count(at: DslPos) {
        if (++nodes > limits.maxNodes) throw error(at, "trop d'éléments (maximum ${limits.maxNodes})")
    }

    private fun cut(text: String): String =
        if (text.length <= limits.maxTextChars) text else text.take(limits.maxTextChars - 1) + "…"

    private fun addPathPoints(count: Int, at: DslPos) {
        pathPoints += count
        if (pathPoints > limits.maxTotalPathPoints) {
            throw error(at, "trop de points de tracé (maximum ${limits.maxTotalPathPoints} pour le widget)")
        }
    }

    /** Counts [n] steps of work; checks the budget, the deadline and the caller's cancellation regularly. */
    private fun step(n: Int = 1) {
        steps += n
        if (steps > limits.maxSteps) throw error(at, "trop de calcul (maximum ${limits.maxSteps} étapes)")
        if (steps >= nextCheck) {
            nextCheck = steps + CHECK_INTERVAL
            checkCancelled()
            if (System.nanoTime() >= deadline) throw error(at, "calcul trop long (plus de ${limits.maxMillis} ms)")
        }
    }

    private fun step(position: DslPos) {
        at = position
        step()
    }

    /**
     * Text of [value], built at most up to [DslLimits.maxTextChars] (longer ones end with `…`):
     * a huge array or string is never copied whole. Counted in the global character budget.
     */
    private fun show(value: DslValue, missing: String = "—"): String =
        finish(StringBuilder().also { append(it, value, missing) })

    private fun append(sb: StringBuilder, value: DslValue, missing: String) {
        val room = limits.maxTextChars + 1 - sb.length
        if (room <= 0) return
        when (value) {
            is DslValue.Str -> sb.append(value.value, 0, minOf(value.value.length, room))
            is DslValue.Arr -> for ((i, item) in value.items.withIndex()) {
                if (sb.length > limits.maxTextChars) return
                step()
                if (i > 0) sb.append(", ")
                append(sb, item, missing)
            }
            is DslValue.Obj -> {
                sb.append('{')
                for ((i, entry) in value.entries.entries.withIndex()) {
                    if (sb.length > limits.maxTextChars) return
                    step()
                    if (i > 0) sb.append(", ")
                    sb.append(entry.key.take(room)).append(": ")
                    append(sb, entry.value, missing)
                }
                sb.append('}')
            }
            else -> DslValues.text(value, missing).let { sb.append(it, 0, minOf(it.length, room)) }
        }
    }

    private fun finish(sb: StringBuilder): String {
        val text = if (sb.length <= limits.maxTextChars) sb.toString() else sb.substring(0, limits.maxTextChars - 1) + "…"
        totalChars += text.length
        if (totalChars > limits.maxTotalChars) throw error(at, "trop de texte (maximum ${limits.maxTotalChars} caractères pour le widget)")
        return text
    }

    /** Text of a string, cut and counted like [show]. */
    private fun str(text: String): DslValue.Str = DslValue.Str(show(DslValue.Str(text)))

    // ----- expressions -----

    private fun truthy(expr: Expr, scope: Scope) = DslValues.truthy(eval(expr, scope))

    /** Value of [expr]. @throws DslException on an unknown function, colour or field. */
    fun eval(expr: Expr, scope: Scope = emptyMap()): DslValue {
        step(expr.at)
        return evalNode(expr, scope)
    }

    private fun evalNode(expr: Expr, scope: Scope): DslValue = when (expr) {
        is Expr.NumberLit -> DslValue.Num(expr.value)
        is Expr.BoolLit -> DslValue.Bool(expr.value)
        is Expr.NullLit -> DslValue.Null
        is Expr.StringLit -> {
            val sb = StringBuilder()
            for (part in expr.parts) {
                if (sb.length > limits.maxTextChars) break // the rest would be cut anyway
                when (part) {
                    is Expr.StringLit.Part.Text -> append(sb, DslValue.Str(part.text), "—")
                    is Expr.StringLit.Part.Value -> append(sb, eval(part.expr, scope), "—")
                }
            }
            at = expr.at
            DslValue.Str(finish(sb))
        }
        is Expr.ArrayLit -> DslValue.Arr(expr.items.map { eval(it, scope) })
        is Expr.Name -> scope[expr.name] ?: when (expr.name) {
            "data", "state" -> DslValue.DataNamespace
            "Color" -> DslValue.ColorNamespace
            "compact" -> DslValue.Bool(compact)
            else -> DslValue.Sym(expr.name)
        }
        is Expr.Member -> member(eval(expr.target, scope), expr.name, expr.at)
        is Expr.Index -> index(eval(expr.target, scope), eval(expr.index, scope), expr.at)
        is Expr.Call -> when (val callee = expr.callee) {
            is Expr.Name -> call(callee.name, expr.args.map { Evaluated(it.name, eval(it.value, scope)) }, expr.at)
            // Uniform call: x.f(a) is f(x, a); Color.opacity(…) and the like included.
            is Expr.Member -> call(
                callee.name,
                listOf(Evaluated(null, eval(callee.target, scope))) + expr.args.map { Evaluated(it.name, eval(it.value, scope)) },
                expr.at,
            )
            else -> throw error(expr.at, "seuls f(…) et x.f(…) peuvent être appelés")
        }
        is Expr.Unary -> {
            val operand = eval(expr.operand, scope)
            if (expr.op == TokenType.BANG) DslValue.Bool(!DslValues.truthy(operand))
            else DslValues.number(operand)?.let { DslValue.Num(-it) } ?: DslValue.Null
        }
        is Expr.Binary -> binary(expr, scope)
        is Expr.Ternary -> if (truthy(expr.condition, scope)) eval(expr.ifTrue, scope) else eval(expr.ifFalse, scope)
    }

    private fun binary(expr: Expr.Binary, scope: Scope): DslValue {
        if (expr.op == TokenType.AND_AND) return DslValue.Bool(truthy(expr.left, scope) && truthy(expr.right, scope))
        if (expr.op == TokenType.OR_OR) return DslValue.Bool(truthy(expr.left, scope) || truthy(expr.right, scope))
        val left = eval(expr.left, scope)
        val right = eval(expr.right, scope)
        val a = DslValues.number(left)
        val b = DslValues.number(right)
        fun numeric(op: (Double, Double) -> Double?): DslValue =
            if (a == null || b == null) DslValue.Null else op(a, b)?.takeIf { it.isFinite() }?.let(DslValue::Num) ?: DslValue.Null
        fun compare(test: (Int) -> Boolean): DslValue {
            if (left == DslValue.Null || right == DslValue.Null) return DslValue.Bool(false)
            val order = if (a != null && b != null) a.compareTo(b) else show(left).compareTo(show(right))
            return DslValue.Bool(test(order))
        }
        return when (expr.op) {
            TokenType.PLUS -> when {
                a != null && b != null && left !is DslValue.Bool && right !is DslValue.Bool -> DslValue.Num(a + b)
                left is DslValue.Str || right is DslValue.Str -> DslValue.Str(
                    finish(StringBuilder().also { append(it, left, "—"); append(it, right, "—") }),
                )
                else -> DslValue.Null
            }
            TokenType.MINUS -> numeric { x, y -> x - y }
            TokenType.STAR -> numeric { x, y -> x * y }
            TokenType.SLASH -> numeric { x, y -> if (y == 0.0) null else x / y }
            TokenType.PERCENT -> numeric { x, y -> if (y == 0.0) null else x % y }
            TokenType.EQ_EQ -> DslValue.Bool(equal(left, right))
            TokenType.BANG_EQ -> DslValue.Bool(!equal(left, right))
            TokenType.LT -> compare { it < 0 }
            TokenType.LT_EQ -> compare { it <= 0 }
            TokenType.GT -> compare { it > 0 }
            TokenType.GT_EQ -> compare { it >= 0 }
            else -> throw error(expr.at, "opérateur inattendu")
        }
    }

    private fun member(target: DslValue, name: String, at: DslPos): DslValue = when (target) {
        DslValue.DataNamespace -> field(name, at)
        DslValue.ColorNamespace -> DslValues.NAMED_COLORS[name]?.let(DslValue::ColorV)
            ?: throw error(at, "couleur inconnue « Color.$name » (possibles : ${DslValues.NAMED_COLORS.keys.joinToString(", ")})")
        is DslValue.Obj -> target.entries[name] ?: DslValue.Null
        is DslValue.Arr -> when (name) {
            "count", "length" -> DslValue.Num(target.items.size.toDouble())
            "first" -> target.items.firstOrNull() ?: DslValue.Null
            "last" -> target.items.lastOrNull() ?: DslValue.Null
            else -> DslValue.Null
        }
        is DslValue.Str -> when (name) {
            "count", "length" -> DslValue.Num(target.value.length.toDouble())
            else -> DslValue.Null
        }
        else -> DslValue.Null
    }

    private fun index(target: DslValue, key: DslValue, at: DslPos): DslValue = when (target) {
        is DslValue.Arr -> DslValues.number(key)?.toInt()?.let { target.items.getOrNull(it) } ?: DslValue.Null
        is DslValue.Obj -> target.entries[show(key)] ?: DslValue.Null
        DslValue.DataNamespace -> field(show(key), at)
        else -> DslValue.Null
    }

    /** Value of field [id]: text, or array / object when it is JSON. */
    private fun field(id: String, at: DslPos): DslValue {
        if (id !in fieldIds) {
            throw error(at, "champ inconnu « $id » (champs du widget : ${fieldIds.sorted().joinToString(", ").ifEmpty { "aucun" }})")
        }
        return fieldCache.getOrPut(id) {
            val raw = values[id] ?: return@getOrPut DslValue.Null
            val trimmed = raw.trim()
            // Plain text (up to 1 MiB from the fetcher): only its first characters are kept.
            if (!trimmed.startsWith("[") && !trimmed.startsWith("{")) return@getOrPut DslValue.Str(cut(raw))
            if (trimmed.length > limits.maxValueChars) {
                throw error(at, "valeur du champ « $id » trop grande (${trimmed.length} caractères, maximum ${limits.maxValueChars})")
            }
            step(trimmed.length / JSON_CHARS_PER_STEP)
            val json = try {
                JsonParser.parseString(trimmed)
            } catch (e: JsonParseException) {
                return@getOrPut DslValue.Str(cut(raw))
            }
            fromJson(json, 0, id, at)
        }
    }

    private fun fromJson(element: JsonElement, depth: Int, id: String, at: DslPos): DslValue {
        if (depth > limits.maxValueDepth) throw error(at, "valeur du champ « $id » trop imbriquée (maximum ${limits.maxValueDepth})")
        return when {
            element.isJsonNull -> DslValue.Null
            element.isJsonArray -> DslValue.Arr(element.asJsonArray.map { fromJson(it, depth + 1, id, at) })
            element.isJsonObject -> DslValue.Obj(element.asJsonObject.entrySet().associate { (k, v) -> k to fromJson(v, depth + 1, id, at) })
            element.asJsonPrimitive.isBoolean -> DslValue.Bool(element.asBoolean)
            element.asJsonPrimitive.isNumber -> DslValue.Num(element.asDouble)
            else -> DslValue.Str(cut(element.asString))
        }
    }

    // ----- functions -----

    private data class Evaluated(val name: String?, val value: DslValue)

    private fun call(name: String, args: List<Evaluated>, at: DslPos): DslValue {
        val positional = args.filter { it.name == null }.map { it.value }
        val named = args.filter { it.name != null }.associate { it.name!! to it.value }
        fun arg(i: Int): DslValue = positional.getOrNull(i) ?: DslValue.Null
        fun num(i: Int): Double? = DslValues.number(arg(i))
        fun numbers(): List<Double> = positional.flatMap { if (it is DslValue.Arr) items(it) else listOf(it) }.mapNotNull(DslValues::number)
        fun result(value: Double?): DslValue = value?.takeIf { it.isFinite() }?.let(DslValue::Num) ?: DslValue.Null
        return when (name) {
            "Color" -> DslValues.color(arg(0))?.let(DslValue::ColorV)
                ?: throw error(at, "Color(…) attend « #RRGGBB » ou « #AARRGGBB »")
            "rgb" -> {
                val (r, g, b) = (0..2).map { (num(it) ?: 0.0).coerceIn(0.0, 255.0).roundToLong() }
                val alpha = ((named["alpha"]?.let(DslValues::number) ?: num(3) ?: 1.0).coerceIn(0.0, 1.0) * 255).roundToLong()
                DslValue.ColorV((alpha shl 24) or (r shl 16) or (g shl 8) or b)
            }
            "opacity" -> DslValues.color(arg(0))?.let { DslValue.ColorV(DslValues.withOpacity(it, num(1) ?: 1.0)) } ?: DslValue.Null
            "system" -> DslValue.Font(num(0), named["weight"]?.let(::isBold) ?: false)
            "min" -> result(numbers().minOrNull())
            "max" -> result(numbers().maxOrNull())
            "abs" -> result(num(0)?.let(::abs))
            "floor" -> result(num(0)?.let(::floor))
            "ceil" -> result(num(0)?.let(::ceil))
            "round" -> {
                val digits = (num(1) ?: 0.0).toInt().coerceIn(0, 6)
                val factor = 10.0.pow(digits)
                result(num(0)?.let { Math.round(it * factor) / factor })
            }
            "format" -> {
                val digits = (num(1) ?: 0.0).toInt().coerceIn(0, 6)
                num(0)?.let { DslValue.Str(String.format(Locale.ROOT, "%.${digits}f", it)) } ?: DslValue.Null
            }
            "number" -> result(num(0))
            "text" -> DslValue.Str(show(arg(0), ""))
            "count", "len" -> when (val v = arg(0)) {
                is DslValue.Arr -> DslValue.Num(v.items.size.toDouble())
                is DslValue.Obj -> DslValue.Num(v.entries.size.toDouble())
                is DslValue.Str -> DslValue.Num(v.value.length.toDouble())
                else -> DslValue.Num(0.0)
            }
            "scale" -> {
                val v = num(0)
                val low = num(1)
                val high = num(2)
                result(if (v == null || low == null || high == null || high == low) null else (v - low) / (high - low))
            }
            "clamp" -> {
                val v = num(0)
                val low = num(1)
                val high = num(2)
                result(if (v == null || low == null || high == null || low > high) null else v.coerceIn(low, high))
            }
            "upper" -> str(show(arg(0), "").uppercase(Locale.ROOT))
            "lower" -> str(show(arg(0), "").lowercase(Locale.ROOT))
            "join" -> {
                val separator = positional.getOrNull(1)?.let { show(it) } ?: ", "
                val sb = StringBuilder()
                for ((i, item) in items(arg(0)).withIndex()) {
                    if (sb.length > limits.maxTextChars) break
                    if (i > 0) append(sb, DslValue.Str(separator), "—")
                    append(sb, item, "—")
                }
                DslValue.Str(finish(sb))
            }
            "pluck" -> {
                val key = show(arg(1))
                DslValue.Arr(items(arg(0)).map { (it as? DslValue.Obj)?.entries?.get(key) ?: DslValue.Null })
            }
            "range" -> DslValue.Arr((0 until (num(0) ?: 0.0).toInt().coerceIn(0, limits.maxLoopItems)).map { DslValue.Num(it.toDouble()) })
            else -> throw error(at, "fonction inconnue « $name » (possibles : ${FUNCTIONS.joinToString(", ")})")
        }
    }

    /** [DslValues.equal], with the size of compared arrays and objects counted as work. */
    private fun equal(a: DslValue, b: DslValue): Boolean {
        step(weight(a) + weight(b))
        return DslValues.equal(a, b)
    }

    /** Items of [value], nested ones included (`equal` may compare or print them all). Depth is bounded by maxValueDepth. */
    private fun weight(value: DslValue): Int = when (value) {
        is DslValue.Arr -> value.items.sumOf { 1 + weight(it) }
        is DslValue.Obj -> value.entries.values.sumOf { 1 + weight(it) }
        else -> 0
    }

    private fun isBold(value: DslValue): Boolean = when (value) {
        is DslValue.Bool -> value.value
        else -> show(value) in BOLD_WEIGHTS
    }

    private fun error(at: DslPos, reason: String) = DslException(reason, at.line, at.column)

    private fun Float.clamp(min: Float, max: Float) = coerceIn(min, max)

    private companion object {
        /** Steps between two checks of the deadline and of the caller's cancellation. */
        const val CHECK_INTERVAL = 256L
        /** Characters of field JSON counted as one step when it is parsed. */
        const val JSON_CHARS_PER_STEP = 64
        const val DEFAULT_SPACING = 4f
        const val MAX_SPACING = 64f
        const val MAX_PADDING = 64f
        const val MAX_SIZE = 2_000f
        const val MAX_COORD = 10_000f
        const val MAX_STROKE = 32f
        const val DEFAULT_STROKE = 2f
        const val DEFAULT_FONT_SIZE = 14f
        const val MIN_FONT_SIZE = 6f
        const val MAX_FONT_SIZE = 96f
        const val DEFAULT_ICON_SIZE = 24f
        const val DEFAULT_SHAPE_SIZE = 12f
        const val MAX_LINES = 20
        const val DEFAULT_COLOR = 0xFFFFFFFFL

        val BOLD_WEIGHTS = setOf("bold", "semibold", "heavy", "black")
        val BOX_PROPS = setOf("padding", "background", "cornerRadius", "width", "height", "opacity")
        val PADDING_KEYS = setOf("all", "horizontal", "vertical", "top", "bottom", "start", "end", "leading", "trailing")

        /** Other spellings accepted for a property (SwiftUI names of the reference). */
        val ALIASES = mapOf(
            "foregroundColor" to "color",
            "tint" to "color",
            "minLength" to "size",
            "radius" to "r",
            "lineWidth" to "width",
        )

        val COMPONENTS: Map<String, Spec> = mapOf(
            "VStack" to Spec(emptyList(), setOf("spacing", "alignment"), Container.VIEWS),
            "HStack" to Spec(emptyList(), setOf("spacing", "alignment"), Container.VIEWS),
            "ZStack" to Spec(emptyList(), setOf("alignment"), Container.VIEWS),
            "Text" to Spec(listOf("text"), setOf("text", "color", "font", "fontSize", "bold", "weight", "alignment", "maxLines")),
            "Image" to Spec(listOf("name"), setOf("name", "color", "size")),
            "Spacer" to Spec(listOf("size"), setOf("size"), withBox = false),
            "Circle" to Spec(emptyList(), setOf("fill")),
            "Rectangle" to Spec(emptyList(), setOf("fill")),
            "Canvas" to Spec(emptyList(), setOf("space"), Container.DRAWING),
        )

        val DRAW_COMMANDS: Map<String, Spec> = mapOf(
            "line" to Spec(listOf("x1", "y1", "x2", "y2"), setOf("x1", "y1", "x2", "y2", "color", "width"), required = listOf("x1", "y1", "x2", "y2"), withBox = false),
            "rect" to Spec(listOf("x", "y", "w", "h"), setOf("x", "y", "w", "h", "color", "fill", "width", "cornerRadius"), required = listOf("x", "y", "w", "h"), withBox = false),
            "circle" to Spec(listOf("x", "y", "r"), setOf("x", "y", "r", "color", "fill", "width"), required = listOf("x", "y", "r"), withBox = false),
            "path" to Spec(emptyList(), setOf("points", "values", "min", "max", "color", "width", "closed", "fill"), withBox = false),
            "text" to Spec(listOf("text", "x", "y"), setOf("text", "x", "y", "color", "size", "anchor"), required = listOf("text", "x", "y"), withBox = false),
        )

        val FUNCTIONS = listOf(
            "Color", "rgb", "opacity", "system", "min", "max", "abs", "floor", "ceil", "round", "format",
            "number", "text", "count", "len", "scale", "clamp", "upper", "lower", "join", "pluck", "range",
        )
    }
}

/** Variables visible to an expression (loop variables). */
typealias Scope = Map<String, DslValue>
