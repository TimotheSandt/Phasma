package com.phasma.launcher.widgets

import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParseException
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import java.io.IOException
import java.io.StringReader

/**
 * Reads widget field values out of an API response (T-38).
 *
 * Supported JSONPath subset:
 *  - `$` root, `.name` object key, `['name']` or `["name"]` quoted key (for keys with dots, spaces
 *    or brackets; the key itself cannot contain its own quote character),
 *  - `[N]` array index (0-based),
 *  - `[*]` every element of an array (or every value of an object).
 *
 * Values are returned as text: strings as-is, numbers in their original notation (`1.50` stays
 * `1.50`), booleans as `true` / `false`, objects and arrays as compact JSON. JSON `null` and a
 * missing key give `null`. A path with `[*]` returns the matched values joined by `", "`
 * (null matches are skipped), or `null` when nothing matches.
 */
object JsonPathExtractor {

    /** Result of [extract]: one value per field id, plus the fields whose path is not valid. */
    data class Extraction(
        val values: Map<String, String?>,
        val invalidPaths: Map<String, String>,
    )

    sealed interface Segment {
        data class Key(val name: String) : Segment
        data class Index(val index: Int) : Segment
        data object Wildcard : Segment
    }

    /** Parse [json] once and read every field. @throws IllegalArgumentException if [json] is not JSON. */
    fun extract(json: String, fields: List<FieldConfig>): Extraction {
        val root = parseJson(json)
        val values = linkedMapOf<String, String?>()
        val invalid = linkedMapOf<String, String>()
        for (field in fields) {
            val segments = try {
                parsePath(field.jsonPath)
            } catch (e: IllegalArgumentException) {
                invalid[field.id] = e.message ?: "Invalid path"
                values[field.id] = null
                continue
            }
            values[field.id] = read(root, segments)
        }
        return Extraction(values, invalid)
    }

    /** Read one [path] from [json]. @throws IllegalArgumentException if the JSON or the path is invalid. */
    fun read(json: String, path: String): String? = read(parseJson(json), parsePath(path))

    /** Read one [path] from an already parsed [root] (editor preview, T-75). @throws IllegalArgumentException if the path is invalid. */
    fun read(root: JsonElement, path: String): String? = read(root, parsePath(path))

    private val elementAdapter = Gson().getAdapter(JsonElement::class.java)

    /** Strict parsing: Gson's JsonParser is lenient and would read `<html>` as a string. */
    fun parseJson(json: String): JsonElement = try {
        JsonReader(StringReader(json)).use { reader ->
            elementAdapter.read(reader).also {
                require(reader.peek() == JsonToken.END_DOCUMENT) { "Trailing content after JSON" }
            }
        }
    } catch (e: IOException) {
        throw IllegalArgumentException("Response is not valid JSON", e)
    } catch (e: JsonParseException) {
        throw IllegalArgumentException("Response is not valid JSON", e)
    } catch (e: IllegalStateException) {
        throw IllegalArgumentException("Response is not valid JSON", e)
    }

    /** @throws IllegalArgumentException on a syntax error, with the position in the message. */
    fun parsePath(path: String): List<Segment> {
        val p = path.trim()
        require(p.startsWith("$")) { "Path must start with '$': $path" }
        val segments = mutableListOf<Segment>()
        var i = 1
        while (i < p.length) {
            when (p[i]) {
                '.' -> {
                    val start = i + 1
                    var end = start
                    while (end < p.length && p[end] != '.' && p[end] != '[') end++
                    require(end > start) { "Empty key at position $start: $path" }
                    val name = p.substring(start, end)
                    segments += if (name == "*") Segment.Wildcard else Segment.Key(name)
                    i = end
                }
                '[' -> {
                    var j = i + 1
                    while (j < p.length && p[j] == ' ') j++
                    val quote = p.getOrNull(j)?.takeIf { it == '\'' || it == '"' }
                    if (quote != null) {
                        // Quoted key: the closing bracket is the first ']' after the closing quote.
                        val endQuote = p.indexOf(quote, j + 1)
                        require(endQuote > j) { "Missing closing $quote after position $j: $path" }
                        var close = endQuote + 1
                        while (close < p.length && p[close] == ' ') close++
                        require(close < p.length && p[close] == ']') { "Missing ']' after position $endQuote: $path" }
                        segments += Segment.Key(p.substring(j + 1, endQuote))
                        i = close + 1
                    } else {
                        val close = p.indexOf(']', i)
                        require(close > i) { "Missing ']' after position $i: $path" }
                        val inner = p.substring(i + 1, close).trim()
                        segments += if (inner == "*") {
                            Segment.Wildcard
                        } else {
                            val index = requireNotNull(inner.toIntOrNull()) {
                                "Unsupported selector [$inner] at position $i: $path"
                            }
                            require(index >= 0) { "Negative index [$inner] is not supported: $path" }
                            Segment.Index(index)
                        }
                        i = close + 1
                    }
                }
                else -> throw IllegalArgumentException("Unexpected '${p[i]}' at position $i: $path")
            }
        }
        return segments
    }

    private fun read(root: JsonElement, segments: List<Segment>): String? {
        val matches = select(listOf(root), segments).filterNot { it.isJsonNull }
        val wildcard = segments.any { it is Segment.Wildcard }
        return when {
            matches.isEmpty() -> null
            wildcard -> matches.joinToString(", ") { it.toText() }
            else -> matches.single().toText()
        }
    }

    private fun select(start: List<JsonElement>, segments: List<Segment>): List<JsonElement> =
        segments.fold(start) { current, segment ->
            current.flatMap { element ->
                when (segment) {
                    is Segment.Key -> (element as? JsonObject)?.get(segment.name)?.let(::listOf).orEmpty()
                    is Segment.Index -> (element as? JsonArray)
                        ?.takeIf { segment.index < it.size() }
                        ?.let { listOf(it[segment.index]) }
                        .orEmpty()
                    Segment.Wildcard -> when (element) {
                        is JsonArray -> element.toList()
                        is JsonObject -> element.entrySet().map { it.value }
                        else -> emptyList()
                    }
                }
            }
        }

    private fun JsonElement.toText(): String =
        if (isJsonPrimitive) asJsonPrimitive.asString else toString()
}
