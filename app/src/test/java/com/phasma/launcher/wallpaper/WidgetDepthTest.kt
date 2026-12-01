package com.phasma.launcher.wallpaper

import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Test

class WidgetDepthTest {

    @Test
    fun `wallpaper draws its layers deepest first`() {
        assertEquals(listOf(2, 1, 0), WidgetDepth.layersBackToFront(3))
        assertEquals(emptyList<Int>(), WidgetDepth.layersBackToFront(0))
    }

    @Test
    fun `a widget at depth k has layers k-1 to 0 drawn over it, back to front`() {
        assertEquals(emptyList<Int>(), WidgetDepth.layersInFront(0, 3))
        assertEquals(listOf(0), WidgetDepth.layersInFront(1, 3))
        assertEquals(listOf(1, 0), WidgetDepth.layersInFront(2, 3))
    }

    @Test
    fun `full drawing order puts the widget just in front of its layer`() {
        // Wallpaper (deepest first), then the widget, then the layers in front of it.
        val layers = 4
        val depth = 2
        val order = WidgetDepth.layersBackToFront(layers).map { "L$it" } + "W" +
            WidgetDepth.layersInFront(depth, layers).map { "L$it" }
        assertEquals(listOf("L3", "L2", "L1", "L0", "W", "L1", "L0"), order)
        // What stays visible over the widget's area: L2 behind it, L1 and L0 in front.
        assertEquals("L2", order[order.indexOf("W") - 3])
    }

    @Test
    fun `without depth layers every widget stays in front of everything`() {
        listOf(0, 1).forEach { layers ->
            listOf(0, 1, 3).forEach { stored ->
                assertEquals(0, WidgetDepth.effectiveDepth(stored, layers))
                assertEquals(emptyList<Int>(), WidgetDepth.layersInFront(stored, layers))
                assertEquals(0f, WidgetDepth.parallaxFactor(stored, layers))
            }
        }
    }

    @Test
    fun `stored depth is clamped to the layers the wallpaper has`() {
        assertEquals(2, WidgetDepth.effectiveDepth(4, 3)) // chosen on a 5-layer wallpaper
        assertEquals(listOf(1, 0), WidgetDepth.layersInFront(4, 3))
        assertEquals(0, WidgetDepth.effectiveDepth(-1, 3))
    }

    @Test
    fun `widget behind layer k moves with layer k, in front of everything it stays still`() {
        assertEquals(0f, WidgetDepth.parallaxFactor(0, 3))
        assertEquals(ParallaxController.layerFactor(1, 3), WidgetDepth.parallaxFactor(1, 3), 0f)
        assertEquals(ParallaxController.layerFactor(2, 3), WidgetDepth.parallaxFactor(2, 3), 0f)
        assertEquals(ParallaxController.layerFactor(2, 3), WidgetDepth.parallaxFactor(9, 3), 0f)
        // Deeper moves less.
        assert(WidgetDepth.parallaxFactor(2, 3) < WidgetDepth.parallaxFactor(1, 3))
    }

    @Test
    fun `depth choices go from in front of everything to just in front of the deepest layer`() {
        assertEquals(listOf(0), WidgetDepth.choices(0))
        assertEquals(listOf(0), WidgetDepth.choices(1))
        assertEquals(listOf(0, 1), WidgetDepth.choices(2))
        assertEquals(listOf(0, 1, 2, 3, 4), WidgetDepth.choices(5))
        assertEquals(WidgetDepth.MAX_DEPTH, WidgetDepth.choices(5).last())
        assertEquals("Devant tout", WidgetDepth.label(0))
        assertEquals("Derrière le premier plan", WidgetDepth.label(1))
        assertEquals("Derrière les 3 premiers plans", WidgetDepth.label(3))
    }

    @Test
    fun `overscan zoom covers the largest shift on the shorter side`() {
        assertEquals(1f, WallpaperLayerGeometry.overscanZoom(0f, 100f, 40f), 0f)
        assertEquals(1.4f, WallpaperLayerGeometry.overscanZoom(100f, 200f, 40f), 1e-6f)
    }

    @Test
    fun `layer rect is a centred crop, zoomed about the centre, then translated`() {
        // 200 × 100 bitmap in a 100 × 100 box: crop scale 1 (height fits), 200 × 100 centred.
        assertEquals(
            Rect(-50f, 0f, 150f, 100f),
            WallpaperLayerGeometry.layerRect(200, 100, 100f, 100f, 1f, 0f, 0f),
        )
        // Zoom 2 about (50, 50), then shift by (10, -5).
        assertEquals(
            Rect(-140f, -55f, 260f, 145f),
            WallpaperLayerGeometry.layerRect(200, 100, 100f, 100f, 2f, 10f, -5f),
        )
        assertEquals(Rect.Zero, WallpaperLayerGeometry.layerRect(0, 100, 100f, 100f, 1f, 0f, 0f))
    }
}
