package com.phasma.launcher.wallpaper

/**
 * Glide of the depth layers when the pages scroll (T-117, Timothe's choice of 2026-12-03, Q-52):
 * swiping to the next page moves every layer the same way as the page, by a little, the front
 * layer most and the deepest one least, so the wallpaper shows its depth while the pages move.
 * Pure, tested on the JVM; drawn by [WallpaperRenderer] and [WallpaperDepthScene].
 *
 * T-121 (Timothe's test of 2026-12-05): a light movement, centred on the home page. What is behind
 * the subject is only filled in, not regenerated, so the layers barely move apart; on the home
 * page the wallpaper is exactly as it is.
 */
object PageParallax {

    /** Largest page-driven shift of the front layer on each side, in dp, reached [PAGES_TO_FULL] pages from home. */
    const val TRAVEL_DP = 12f

    /** Share of [TRAVEL_DP] for the deepest layer; the front one takes all of it. */
    const val DEEPEST_SHARE = 0.5f

    /** Pages away from the home page at which the whole travel is reached. */
    const val PAGES_TO_FULL = 2f

    /**
     * Where the pager is, from -1 to 1, from its [position] (current page + offset fraction): 0 on
     * the home page ([homeIndex] in the pager), the whole travel [PAGES_TO_FULL] pages away.
     */
    fun progress(position: Float, homeIndex: Int): Float {
        if (position.isNaN()) return 0f
        return ((position - homeIndex) / PAGES_TO_FULL).coerceIn(-1f, 1f)
    }

    /**
     * Share of the travel for layer [layerIndex] of [totalLayers] (front 0 to back): 1 for the
     * front, [DEEPEST_SHARE] for the deepest, evenly between. Different speeds per layer.
     */
    fun layerFactor(layerIndex: Int, totalLayers: Int): Float {
        if (totalLayers <= 1) return 1f
        val depth = layerIndex.coerceIn(0, totalLayers - 1).toFloat() / (totalLayers - 1)
        return 1f - depth * (1f - DEEPEST_SHARE)
    }

    /**
     * Horizontal shift of a layer, in dp: towards the start of the axis as the pager moves to
     * the later pages (the way the pages slide), mirrored for a right-to-left layout.
     */
    fun shiftDp(progress: Float, layerIndex: Int, totalLayers: Int, rtl: Boolean): Float {
        val shift = -progress * TRAVEL_DP * layerFactor(layerIndex, totalLayers)
        return if (rtl) -shift else shift
    }
}
