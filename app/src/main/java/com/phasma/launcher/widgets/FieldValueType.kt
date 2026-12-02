package com.phasma.launcher.widgets

/**
 * Kind of value of a widget field (T-101), so that the Screen State editor offers the right input
 * instead of a free text to guess: a switch for yes / no, a number with its unit, a list of
 * known values. Pure, tested on the JVM.
 */
sealed interface FieldValueType {
    /** Two values only: [yes] when true, [no] when false (stored as is in the condition). */
    data class Bool(val yes: String, val no: String) : FieldValueType

    /** A number (compared with « plus de » / « moins de »); [unit] shown after the input. */
    data class Number(val unit: String = "") : FieldValueType

    /** One of known [options]. */
    data class Choice(val options: List<String>) : FieldValueType

    /** Free text; [sample] = the current value, shown as an example. */
    data class Text(val sample: String? = null) : FieldValueType

    companion object {
        private val PAIRS = listOf("true" to "false", "oui" to "non", "yes" to "no", "on" to "off", "vrai" to "faux")

        /**
         * Guess from the current value of a JSON widget field: `true` / `oui` / `yes`… (any case)
         * give a switch with that pair, a number gives a number, anything else a text with it as
         * example. `1` / `0` stay numbers (a count can be 1).
         */
        fun infer(sample: String?): FieldValueType {
            val v = sample?.trim().orEmpty()
            if (v.isEmpty()) return Text(null)
            PAIRS.firstOrNull { (yes, no) -> v.equals(yes, ignoreCase = true) || v.equals(no, ignoreCase = true) }?.let { (yes, no) ->
                val upper = v == v.uppercase() && v != v.lowercase()
                val capital = !upper && v.first().isUpperCase()
                fun style(s: String) = when {
                    upper -> s.uppercase()
                    capital -> s.replaceFirstChar { it.uppercase() }
                    else -> s
                }
                return Bool(style(yes), style(no))
            }
            if (v.replace(',', '.').toDoubleOrNull()?.isFinite() == true) return Number()
            return Text(v)
        }
    }
}
