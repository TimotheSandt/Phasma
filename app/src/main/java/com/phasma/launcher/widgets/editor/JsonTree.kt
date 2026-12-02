package com.phasma.launcher.widgets.editor

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonPrimitive

/** One step from the root of a JSON response to a value: an object key or an array index. */
sealed interface PathStep {
    data class Key(val name: String) : PathStep
    data class Index(val index: Int) : PathStep
}

/** JSONPath of a value picked in the response tree (T-75), in the subset read by `JsonPathExtractor`. */
object JsonPaths {

    /** Keys written with a dot: anything else is quoted. */
    private val PLAIN_KEY = Regex("[A-Za-z_][A-Za-z0-9_]*")

    /**
     * `$.a.b[0].c` for [steps]; a key that is not a plain identifier (space, dot, bracket, dash,
     * accent, `*`, empty…) is written `['a b']`, or `["it's"]` when it holds a single quote.
     * Null when a key holds both quote characters: `JsonPathExtractor` cannot read it.
     */
    fun of(steps: List<PathStep>): String? {
        val out = StringBuilder("$")
        for (step in steps) {
            when (step) {
                is PathStep.Index -> out.append('[').append(step.index).append(']')
                is PathStep.Key -> when {
                    PLAIN_KEY.matches(step.name) -> out.append('.').append(step.name)
                    '\'' !in step.name -> out.append("['").append(step.name).append("']")
                    '"' !in step.name -> out.append("[\"").append(step.name).append("\"]")
                    else -> return null
                }
            }
        }
        return out.toString()
    }
}

/** Kind of a node of the response tree. */
enum class NodeKind { OBJECT, ARRAY, STRING, NUMBER, BOOLEAN, NULL }

/** One line of the response tree as shown by the editor. */
sealed interface TreeLine {
    val depth: Int

    /**
     * A value at [steps]: [name] is its key (or `[i]`), [preview] a short text of the value
     * (`{3}` / `[12]` for containers). [path] is null when no JSONPath can address it.
     */
    data class Node(
        val steps: List<PathStep>,
        val path: String?,
        override val depth: Int,
        val name: String,
        val kind: NodeKind,
        val preview: String,
        val expanded: Boolean,
    ) : TreeLine {
        val isContainer: Boolean get() = kind == NodeKind.OBJECT || kind == NodeKind.ARRAY
    }

    /** [count] children of an array or object not listed (only the first ones are). */
    data class More(override val depth: Int, val count: Int) : TreeLine
}

/** Flattens a JSON response into the lines of an expandable tree (T-75). Pure logic. */
object JsonTree {

    const val MAX_CHILDREN = 50
    const val MAX_LINES = 2000
    const val PREVIEW_CHARS = 60

    /**
     * Lines of the tree of [root]: its children at depth 0, then the children of every node whose
     * steps are in [expanded], depth first. At most [maxChildren] children per node (then a
     * [TreeLine.More]) and [maxLines] lines in all. A primitive root gives one line named `$`.
     */
    fun lines(
        root: JsonElement,
        expanded: Set<List<PathStep>>,
        maxChildren: Int = MAX_CHILDREN,
        maxLines: Int = MAX_LINES,
    ): List<TreeLine> {
        val out = mutableListOf<TreeLine>()
        if (root !is JsonObject && root !is JsonArray) {
            out += node(emptyList(), "$", root, 0, expanded)
            return out
        }
        fun walk(element: JsonElement, steps: List<PathStep>, depth: Int) {
            // Only the children shown are visited: a huge array costs maxChildren steps, not its size.
            val total = sizeOf(element)
            for ((index, child) in firstChildren(element, maxChildren).withIndex()) {
                if (out.size >= maxLines) return
                val (step, value) = child
                val childSteps = steps + step
                val line = node(childSteps, nameOf(step), value, depth, expanded)
                out += line
                if (line.isContainer && line.expanded) walk(value, childSteps, depth + 1)
                if (index == maxChildren - 1 && total > maxChildren && out.size < maxLines) {
                    out += TreeLine.More(depth, total - maxChildren)
                }
            }
        }
        walk(root, emptyList(), 0)
        return out
    }

    /** Value at [steps] in [root], or null if there is none. */
    fun valueAt(root: JsonElement, steps: List<PathStep>): JsonElement? =
        steps.fold(root as JsonElement?) { current, step ->
            when (step) {
                is PathStep.Key -> (current as? JsonObject)?.get(step.name)
                is PathStep.Index -> (current as? JsonArray)?.takeIf { step.index < it.size() }?.get(step.index)
            }
        }

    /** Text of a primitive value as `JsonPathExtractor` returns it; compact JSON for containers. */
    fun text(value: JsonElement): String = when {
        value.isJsonNull -> "null"
        value.isJsonPrimitive -> value.asJsonPrimitive.asString
        else -> value.toString()
    }

    private fun sizeOf(element: JsonElement): Int = when (element) {
        is JsonObject -> element.size()
        is JsonArray -> element.size()
        else -> 0
    }

    /** The first [limit] children of [element], built lazily. */
    private fun firstChildren(element: JsonElement, limit: Int): Sequence<Pair<PathStep, JsonElement>> = when (element) {
        is JsonObject -> element.entrySet().asSequence().map { (key, value) -> PathStep.Key(key) to value }
        is JsonArray -> (0 until element.size()).asSequence().map { PathStep.Index(it) to element[it] }
        else -> emptySequence()
    }.take(limit)

    private fun nameOf(step: PathStep): String = when (step) {
        is PathStep.Key -> step.name
        is PathStep.Index -> "[${step.index}]"
    }

    private fun node(
        steps: List<PathStep>,
        name: String,
        value: JsonElement,
        depth: Int,
        expanded: Set<List<PathStep>>,
    ): TreeLine.Node {
        val kind = kindOf(value)
        val preview = when (kind) {
            NodeKind.OBJECT -> "{${(value as JsonObject).size()}}"
            NodeKind.ARRAY -> "[${(value as JsonArray).size()}]"
            NodeKind.STRING -> "\"${shorten(value.asString)}\""
            else -> shorten(text(value))
        }
        return TreeLine.Node(steps, JsonPaths.of(steps), depth, name, kind, preview, steps in expanded)
    }

    private fun kindOf(value: JsonElement): NodeKind = when {
        value is JsonObject -> NodeKind.OBJECT
        value is JsonArray -> NodeKind.ARRAY
        value.isJsonNull -> NodeKind.NULL
        value is JsonPrimitive && value.isBoolean -> NodeKind.BOOLEAN
        value is JsonPrimitive && value.isNumber -> NodeKind.NUMBER
        else -> NodeKind.STRING
    }

    private fun shorten(text: String): String =
        if (text.length <= PREVIEW_CHARS) text else text.take(PREVIEW_CHARS - 1) + "…"
}
