package com.phasma.launcher.wallpaper

/**
 * Glide of the depth layers when the pages scroll (T-117, Timothe's choice of 2026-12-03, Q-52):
 * swiping to the next page moves every layer the same way as the page, by a little, the front
 * layer most and the deepest one least, so the wallpaper shows its depth while the pages move.
 * Pure, tested on the JVM; drawn by [WallpaperRenderer] and [WallpaperDepthScene].
 */
object PageParallax {

    /** Largest page-driven shift of the front layer on each side (first and last page), in dp. */
    const val TRAVEL_DP = 24f

    /** Share of [TRAVEL_DP] for the deepest layer; the front one takes all of it. */
    const val DEEPEST_SHARE = 0.3f

    /**
     * Where the pager is, from -1 (first page) to 1 (last page), from its [position] (current
     * page + offset fraction) among [pageCount] pages; 0 with a single page.
     */
    fun progress(position: Float, pageCount: Int): Float {
        if (pageCount <= 1 || position.isNaN()) return 0f
        val half = (pageCount - 1) / 2f
        return ((position - half) / half).coerceIn(-1f, 1f)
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
