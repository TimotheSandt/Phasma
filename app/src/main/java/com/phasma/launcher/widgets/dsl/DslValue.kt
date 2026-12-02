package com.phasma.launcher.widgets.dsl

import java.math.BigDecimal
import java.math.MathContext
import kotlin.math.abs

/**
 * Runtime values of the DSL (T-76). Data from the widget's fields arrive as text and are read
 * as numbers when an operation needs one; arrays and objects come from field values that are JSON.
 * Operations on missing or mismatched data give [Null] rather than an error: live data can be
 * incomplete, the card must still be drawn.
 */
sealed interface DslValue {
    data object Null : DslValue
    data class Bool(val value: Boolean) : DslValue
    data class Num(val value: Double) : DslValue
    data class Str(val value: String) : DslValue
    data class Arr(val items: List<DslValue>) : DslValue
    data class Obj(val entries: Map<String, DslValue>) : DslValue

    /** Colour as 0xAARRGGBB. */
    data class ColorV(val argb: Long) : DslValue

    /** Result of `system(size, weight: …)`. */
    data class Font(val size: Double?, val bold: Boolean) : DslValue

    /** Bare word that is not a variable (`bold`, `center`, `normalized`, `red`…). */
    data class Sym(val name: String) : DslValue

    /** `data` (alias `state`): the widget's field values, read by field id. */
    data object DataNamespace : DslValue

    /** `Color`: named colours (`Color.white`) and the `Color("#RRGGBB")` constructor. */
    data object ColorNamespace : DslValue
}

object DslValues {

    /** Named colours, usable as `Color.name` or as a bare word (`color: red`). */
    val NAMED_COLORS: Map<String, Long> = mapOf(
        "white" to 0xFFFFFFFFL,
        "black" to 0xFF000000L,
        "gray" to 0xFF9E9E9EL,
        "grey" to 0xFF9E9E9EL,
        "red" to 0xFFF44336L,
        "green" to 0xFF4CAF50L,
        "blue" to 0xFF2196F3L,
        "yellow" to 0xFFFFEB3BL,
        "orange" to 0xFFFF9800L,
        "purple" to 0xFF9C27B0L,
        "pink" to 0xFFE91E63L,
        "cyan" to 0xFF00BCD4L,
        "teal" to 0xFF009688L,
        "clear" to 0x00000000L,
    )

    fun number(value: DslValue): Double? = when (value) {
        is DslValue.Num -> value.value.takeIf { it.isFinite() }
        is DslValue.Str -> value.value.trim().toDoubleOrNull()?.takeIf { it.isFinite() }
        is DslValue.Bool -> if (value.value) 1.0 else 0.0
        else -> null
    }

    fun truthy(value: DslValue): Boolean = when (value) {
        DslValue.Null -> false
        is DslValue.Bool -> value.value
        is DslValue.Num -> value.value != 0.0 && !value.value.isNaN()
        is DslValue.Str -> value.value.isNotEmpty() && value.value != "false"
        is DslValue.Arr -> value.items.isNotEmpty()
        is DslValue.Obj -> value.entries.isNotEmpty()
        else -> true
    }

    /** Text of a value as shown on the card; [missing] for null. */
    fun text(value: DslValue, missing: String = "—"): String = when (value) {
        DslValue.Null -> missing
        is DslValue.Bool -> value.value.toString()
        is DslValue.Num -> formatNumber(value.value)
        is DslValue.Str -> value.value
        is DslValue.Arr -> value.items.joinToString(", ") { text(it, missing) }
        is DslValue.Obj -> value.entries.entries.joinToString(", ", "{", "}") { "${it.key}: ${text(it.value, missing)}" }
        is DslValue.ColorV -> "#%08X".format(value.argb)
        is DslValue.Font -> "system(${value.size?.let(::formatNumber) ?: ""})"
        is DslValue.Sym -> value.name
        DslValue.DataNamespace -> "data"
        DslValue.ColorNamespace -> "Color"
    }

    /** Whole numbers without decimals, others with at most 10 significant digits (no `0.30000000000000004`). */
    fun formatNumber(value: Double): String = when {
        value.isNaN() || value.isInfinite() -> "—"
        value == Math.rint(value) && abs(value) < 1e15 -> value.toLong().toString()
        else -> BigDecimal(value).round(MathContext(10)).stripTrailingZeros().toPlainString()
    }

    /** Colour of a value: a colour, a named colour, or `#RRGGBB` / `#AARRGGBB` text. */
    fun color(value: DslValue): Long? = when (value) {
        is DslValue.ColorV -> value.argb
        is DslValue.Sym -> NAMED_COLORS[value.name]
        is DslValue.Str -> NAMED_COLORS[value.value.trim()] ?: parseHex(value.value)
        else -> null
    }

    fun parseHex(hex: String): Long? {
        val digits = hex.trim().removePrefix("#")
        if (digits.length != 6 && digits.length != 8) return null
        if (!digits.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return null
        val value = digits.toLong(16)
        return if (digits.length == 6) 0xFF000000L or value else value
    }

    /** [argb] with its alpha multiplied by [factor] (0 to 1). */
    fun withOpacity(argb: Long, factor: Double): Long {
        val alpha = ((argb ushr 24) and 0xFF) * factor.coerceIn(0.0, 1.0)
        return (Math.round(alpha) shl 24) or (argb and 0xFFFFFF)
    }

    fun equal(a: DslValue, b: DslValue): Boolean {
        if (a == b) return true
        if (a is DslValue.Null || b is DslValue.Null) return false
        if (a is DslValue.Bool || b is DslValue.Bool) return text(a) == text(b) // true == "true"
        val na = number(a)
        val nb = number(b)
        if (na != null && nb != null) return na == nb
        return text(a) == text(b)
    }
}
