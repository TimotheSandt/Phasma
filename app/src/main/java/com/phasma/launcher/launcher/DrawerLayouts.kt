package com.phasma.launcher.launcher

import java.text.Normalizer

/** Layout of the app drawer (T-113, choices TI1 to TI3 of Q-52). */
enum class DrawerLayout(val label: String) {
    /** TI1: the category tiles (T-85), the full list one tap away. The default. */
    TILES("Catégories en tuiles"),

    /** TI2: every app from A to Z, a letter index on the right, the search at the bottom (one hand). */
    ALPHABET("Liste de A à Z"),

    /** TI3: the keyboard opens with the drawer, the search field first. */
    SEARCH("La recherche d'abord");

    companion object {
        val DEFAULT = TILES

        /** Stored name to value; unknown or missing → [DEFAULT]. */
        fun fromStored(name: String?): DrawerLayout = entries.firstOrNull { it.name == name } ?: DEFAULT
    }
}

/** Letter sections of the A to Z list (T-113, TI2). Pure, unit tested. */
object AlphabetIndex {

    /** Section of anything that does not start with a letter (digits, symbols). */
    const val OTHER = "#"

    /** Section letter of [label]: its first letter without accent, in capitals; [OTHER] otherwise. */
    fun letterOf(label: String): String {
        val first = label.trimStart().firstOrNull() ?: return OTHER
        val plain = Normalizer.normalize(first.toString(), Normalizer.Form.NFD).firstOrNull() ?: return OTHER
        return if (plain.isLetter()) plain.uppercase() else OTHER
    }

    /** Sort key of [label]: anything without a letter first, then by letter, accents and case ignored. */
    fun sortKey(label: String): String {
        val folded = Normalizer.normalize(label.trim(), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").lowercase()
        return (if (letterOf(label) == OTHER) "0" else "1") + folded
    }

    /** [items] in the order of the A to Z list. */
    fun <T> sorted(items: List<T>, label: (T) -> String): List<T> = items.sortedBy { sortKey(label(it)) }

    /** One section: its [letter] and the position of its first app in the sorted list. */
    data class Section(val letter: String, val firstIndex: Int)

    /** Sections of [labels], already in the order of [sorted] ([OTHER] first). */
    fun sections(labels: List<String>): List<Section> {
        val out = mutableListOf<Section>()
        labels.forEachIndexed { i, label ->
            val letter = letterOf(label)
            if (out.none { it.letter == letter }) out += Section(letter, i)
        }
        return out
    }

    /** Section under a finger at [fraction] (0 at the top, 1 at the bottom) of an index of [count] letters. */
    fun sectionAt(fraction: Float, count: Int): Int =
        if (count <= 0) -1 else (fraction.coerceIn(0f, 0.9999f) * count).toInt()
}
