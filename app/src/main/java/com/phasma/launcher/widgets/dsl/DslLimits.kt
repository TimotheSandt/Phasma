package com.phasma.launcher.widgets.dsl

/**
 * Bounds of the widget DSL interpreter (T-76): a widget file can never make the launcher hang or
 * run out of memory. Source and syntax limits are checked by [DslLexer] / [DslParser], the others
 * by [DslEvaluator]. Loops and paths longer than their limit are cut (first items kept); every
 * other limit stops the widget with a [DslException] shown on its card.
 */
data class DslLimits(
    /** Characters of DSL source. */
    val maxSourceChars: Int = 32_000,
    /** Tokens of the whole source, string interpolations included. */
    val maxTokens: Int = 8_000,
    /** Nesting of blocks `{ }` and of expressions; each operator of a chain and each `.a`, `[i]`, `(…)` link counts. */
    val maxNesting: Int = 64,
    /** Elements produced by one evaluation (views and drawing commands each count). */
    val maxNodes: Int = 600,
    /** Drawing commands of one evaluation, all canvases together. */
    val maxDrawOps: Int = 2_000,
    /** Items one `for` loop goes through (the rest is ignored). */
    val maxLoopItems: Int = 200,
    /** Loop turns of one evaluation, all loops together. */
    val maxIterations: Int = 4_000,
    /** Points of one `path` (the rest is ignored). */
    val maxPathPoints: Int = 1_000,
    /** Characters of a field value read as JSON (array or object). */
    val maxValueChars: Int = 64 * 1024,
    /** Nesting of a field value read as JSON. */
    val maxValueDepth: Int = 16,
    /** Characters of one displayed text (longer texts end with `…`). */
    val maxTextChars: Int = 500,
    /** Characters of all the texts built by one evaluation. */
    val maxTotalChars: Int = 100_000,
    /** Points of all the paths of one evaluation. */
    val maxTotalPathPoints: Int = 5_000,
    /** Evaluation steps (expressions, calls, and each array item a function goes through). */
    val maxSteps: Int = 200_000,
    /** Wall-clock time of one evaluation, in milliseconds. */
    val maxMillis: Long = 500,
)

/** Error of the DSL, with its position in the source (1-based). Its message is shown on the card, in French. */
class DslException(
    val reason: String,
    val line: Int,
    val column: Int,
) : IllegalArgumentException("ligne $line, colonne $column : $reason")
