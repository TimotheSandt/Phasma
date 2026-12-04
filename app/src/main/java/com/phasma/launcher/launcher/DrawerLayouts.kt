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

/** Layout of the home pages (T-113, choices AC1 and AC3 of Q-52; AC2, the widget stack, is to come). */
enum class HomeLayout(val label: String) {
    /** AC1: the grid of apps and widgets, widgets between the layers of the wallpaper. The default. */
    GRID("Paysage et widgets"),

    /** AC3: the apps of the page as big words, a line of information, the search at the bottom. */
    INDEX("Index en grands mots");

    companion object {
        val DEFAULT = GRID

        /** Stored name to value; unknown or missing → [DEFAULT]. */
        fun fromStored(name: String?): HomeLayout = entries.firstOrNull { it.name == name } ?: DEFAULT
    }
}

/** How a folder opens (T-113, choices DO1 and DO2 of Q-52). */
enum class FolderLayout(val label: String) {
    /** DO1: a card in the middle of the screen (T-79, T-108). The default. */
    CARD("Carte au centre"),

    /** DO2: the wallpaper fades out and the folder takes the whole screen. */
    FULL_SCREEN("Plein écran");

    companion object {
        val DEFAULT = CARD

        /** Stored name to value; unknown or missing → [DEFAULT]. */
        fun fromStored(name: String?): FolderLayout = entries.firstOrNull { it.name == name } ?: DEFAULT
    }
}

/** Order of the apps on an index page (AC3): row by row, as on the grid. Pure, unit tested. */
object HomeIndexOrder {
    fun <T> of(items: List<T>, row: (T) -> Int, column: (T) -> Int): List<T> = items.sortedWith(compareBy(row, column))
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
        val seen = HashSet<String>() // linear, whatever the order of the labels (review #118)
        labels.forEachIndexed { i, label ->
            val letter = letterOf(label)
            if (seen.add(letter)) out += Section(letter, i)
        }
        return out
    }

    /** Section under a finger at [fraction] (0 at the top, 1 at the bottom) of an index of [count] letters. */
    fun sectionAt(fraction: Float, count: Int): Int =
        if (count <= 0) -1 else (fraction.coerceIn(0f, 0.9999f) * count).toInt()
}
