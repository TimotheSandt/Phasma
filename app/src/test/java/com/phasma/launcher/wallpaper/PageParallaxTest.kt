package com.phasma.launcher.wallpaper

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** T-117: the depth layers glide with the pages, each at its own speed, inside the zoomed margin. */
class PageParallaxTest {

    @Test
    fun `progress runs from -1 on the first page to 1 on the last`() {
        assertEquals(-1f, PageParallax.progress(0f, 5), 0f)
        assertEquals(0f, PageParallax.progress(2f, 5), 0f)
        assertEquals(1f, PageParallax.progress(4f, 5), 0f)
        assertEquals(-0.25f, PageParallax.progress(1.5f, 5), 1e-6f)
        // Overscroll and odd values stay in range; one page never moves.
        assertEquals(1f, PageParallax.progress(6f, 5), 0f)
        assertEquals(0f, PageParallax.progress(0f, 1), 0f)
        assertEquals(0f, PageParallax.progress(Float.NaN, 3), 0f)
    }

    @Test
    fun `front layer glides fastest, the deepest at its share`() {
        assertEquals(1f, PageParallax.layerFactor(0, 3), 0f)
        assertEquals(0.65f, PageParallax.layerFactor(1, 3), 1e-6f)
        assertEquals(PageParallax.DEEPEST_SHARE, PageParallax.layerFactor(2, 3), 1e-6f)
        assertEquals(1f, PageParallax.layerFactor(0, 1), 0f)
        assertEquals(PageParallax.DEEPEST_SHARE, PageParallax.layerFactor(9, 3), 1e-6f)
        val speeds = (0 until 4).map { PageParallax.layerFactor(it, 4) }
        assertEquals(speeds.sortedDescending(), speeds)
        assertEquals(speeds.size, speeds.toSet().size)
    }

    @Test
    fun `layers move the way the pages slide, mirrored right to left`() {
        // Towards the last page the pages slide to the left: so do the layers.
        assertEquals(-PageParallax.TRAVEL_DP, PageParallax.shiftDp(1f, 0, 3, rtl = false), 1e-6f)
        assertEquals(PageParallax.TRAVEL_DP, PageParallax.shiftDp(-1f, 0, 3, rtl = false), 1e-6f)
        assertEquals(PageParallax.TRAVEL_DP, PageParallax.shiftDp(1f, 0, 3, rtl = true), 1e-6f)
        assertEquals(0f, PageParallax.shiftDp(0f, 1, 3, rtl = false), 0f)
    }

    @Test
    fun `the zoom leaves room for the tilt and the glide`() {
        val width = 360f
        val height = 780f
        val marginX = 2 * (ParallaxController.MAX_OFFSET_DP + PageParallax.TRAVEL_DP)
        val marginY = 2 * ParallaxController.MAX_OFFSET_DP
        val zoom = WallpaperLayerGeometry.overscanZoom(width, height, marginX, marginY)
        // A little zoomed in, more than for the tilt alone.
        assertTrue(zoom > WallpaperLayerGeometry.overscanZoom(width, height, marginY))
        assertTrue(zoom < 1.3f)
        // The largest shift (tilt + glide) of the front layer never uncovers an edge.
        val shift = ParallaxController.MAX_OFFSET_DP + PageParallax.TRAVEL_DP
        val rect = WallpaperLayerGeometry.layerRect(width.toInt(), height.toInt(), width, height, zoom, shift, ParallaxController.MAX_OFFSET_DP)
        assertTrue(rect.left <= 0f && rect.top <= 0f && rect.right >= width && rect.bottom >= height)
        val other = WallpaperLayerGeometry.layerRect(width.toInt(), height.toInt(), width, height, zoom, -shift, -ParallaxController.MAX_OFFSET_DP)
        assertTrue(other.left <= 0f && other.top <= 0f && other.right >= width && other.bottom >= height)
        assertEquals(1f, WallpaperLayerGeometry.overscanZoom(0f, 10f, 5f, 5f), 0f)
    }
}
