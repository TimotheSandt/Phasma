package com.phasma.launcher.launcher.categories

/**
 * What a category tile of the drawer shows (T-85, Timothe's feedback of 2026-12-02): its name on
 * top, then a 2 × 2 grid. The first three cells hold the first apps as large icons (each one
 * launches or is dragged like any app); the fourth holds the fourth app when there are exactly
 * four, else the rest as small icons ([restIcons] of them, the last one replaced by "+[restMore]"
 * when they do not all fit). Pure, unit tested.
 */
object CategoryTileLayout {

    /** Large icons at most before the "rest" cell. */
    const val FEATURED = 3

    /** Small icons in the "rest" cell (2 × 2). */
    const val REST_SLOTS = 4

    /**
     * [large]: apps drawn as large icons (0 to 4); [restIcons]: small icons of the rest cell;
     * [restMore]: the number shown as "+N" in its last slot (0 = none). Large + small + "+N"
     * always count every app.
     */
    data class Tile(val large: Int, val restIcons: Int, val restMore: Int) {
        val hasRest: Boolean get() = restIcons > 0 || restMore > 0
    }

    fun of(appCount: Int): Tile {
        val count = appCount.coerceAtLeast(0)
        if (count <= FEATURED + 1) return Tile(large = count, restIcons = 0, restMore = 0)
        val rest = count - FEATURED
        return if (rest <= REST_SLOTS) Tile(FEATURED, rest, 0) else Tile(FEATURED, REST_SLOTS - 1, rest - (REST_SLOTS - 1))
    }
}
