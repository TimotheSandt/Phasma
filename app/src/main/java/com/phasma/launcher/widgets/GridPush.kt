package com.phasma.launcher.widgets

/**
 * Room made for an item moved or resized over others (T-84, Timothe's feedback of 2026-12-02):
 * the items it covers go to the nearest free area of the same grid, keeping their size. Pure,
 * unit tested.
 */
object GridPush {

    /**
     * New areas of the items of [others] (key to area) that [target] covers, so that [target] can
     * take its place: each goes to the free area nearest to where it was (the largest first, then
     * top to bottom, left to right), never over [target], the items left in place or those
     * already moved. Empty when [target] covers nothing; null when it is outside [grid] or when
     * one of them finds no room.
     */
    fun makeRoom(target: GridRect, others: Map<String, GridRect>, grid: GridSize): Map<String, GridRect>? {
        if (!grid.contains(target)) return null
        val covered = others.filterValues { it.overlaps(target) }
        if (covered.isEmpty()) return emptyMap()
        val occupied = others.filterKeys { it !in covered }.values.toMutableList()
        occupied += target
        val moves = LinkedHashMap<String, GridRect>()
        covered.entries
            .sortedWith(compareByDescending<Map.Entry<String, GridRect>> { it.value.width * it.value.height }.thenBy { it.value.y }.thenBy { it.value.x })
            .forEach { (key, area) ->
                val spot = nearestFreeSpot(area, occupied, grid) ?: return null
                moves[key] = spot
                occupied += spot
            }
        return moves
    }

    /** True when [target] fits, directly or by [makeRoom]. */
    fun canArrange(target: GridRect, others: Map<String, GridRect>, grid: GridSize): Boolean = makeRoom(target, others, grid) != null

    /**
     * Free area of [area]'s size nearest to it (squared distance between top-left corners; ties:
     * the higher one, then the one on the left); null when none.
     */
    fun nearestFreeSpot(area: GridRect, occupied: Collection<GridRect>, grid: GridSize): GridRect? {
        var best: GridRect? = null
        var bestDistance = Int.MAX_VALUE
        for (y in 0..grid.rows - area.height) {
            for (x in 0..grid.columns - area.width) {
                val candidate = GridRect(x, y, area.width, area.height)
                if (!WidgetGrid.canPlace(candidate, occupied, grid)) continue
                val dx = x - area.x
                val dy = y - area.y
                val distance = dx * dx + dy * dy
                if (distance < bestDistance) {
                    best = candidate
                    bestDistance = distance
                }
            }
        }
        return best
    }
}
