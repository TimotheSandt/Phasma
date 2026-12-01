package com.phasma.launcher.widgets

/**
 * `{{KEY}}` placeholders used in JSON widget files (schema v1) to reference secrets stored in
 * [TokenRepository]. A key is made of letters, digits and `_` (`\w+`), with no spaces inside
 * the braces. Pure logic, shared by token resolution and by the import flow.
 */
object TokenPlaceholders {

    private val PATTERN = Regex("""\{\{(\w+)\}\}""")

    /**
     * Replaces every `{{KEY}}` whose [lookup] returns a value; unknown keys are kept as is.
     * Values are inserted literally (no regex group expansion).
     */
    fun resolve(input: String, lookup: (String) -> String?): String =
        PATTERN.replace(input) { match -> lookup(match.groupValues[1]) ?: match.value }

    /** Distinct keys referenced in [input], in order of first appearance. */
    fun keysIn(input: String): Set<String> =
        PATTERN.findAll(input).mapTo(LinkedHashSet()) { it.groupValues[1] }

    /** True if [name] can be a token key (letters, digits, `_`). */
    fun isKey(name: String): Boolean = KEY.matches(name)

    private val KEY = Regex("""\w+""")
}

/**
 * Token keys a widget needs at runtime: placeholders in the API url, the WebSocket url, and in
 * header names and values. In order of first appearance.
 */
fun ApiWidgetConfig.requiredTokenKeys(): Set<String> {
    val sources = buildList {
        add(api.url)
        api.webSocketUrl?.let(::add)
        api.headers.forEach { (name, value) -> add(name); add(value) }
    }
    return sources.flatMapTo(LinkedHashSet()) { TokenPlaceholders.keysIn(it) }
}
