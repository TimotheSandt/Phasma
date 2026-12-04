package com.phasma.launcher.wallpaper

import androidx.compose.ui.geometry.Rect
import kotlin.math.max

/**
 * Where a widget sits among the wallpaper's depth layers (T-30). Pure logic, JVM-tested.
 *
 * Layers are indexed front to back (0 = nearest, as [LayerSplitter] produces them). A widget
 * with `depthLayerIndex = k` is drawn just in front of layer k: layers k-1 … 0, nearer, pass in
 * front of it. k = 0 means "in front of everything" (the default, and the only depth without
 * layers). The deepest useful depth is `layerCount - 1`: behind every layer the widget would be
 * hidden by the opaque back layer.
 */
object WidgetDepth {

    /** Highest depth ever stored: [LayerSplitter] makes at most 5 layers. */
    const val MAX_DEPTH = 4

    /** Order in which the wallpaper draws its layers: deepest first, so the front stays on top. */
    fun layersBackToFront(layerCount: Int): List<Int> = (layerCount - 1 downTo 0).toList()

    /**
     * Depth actually applied for a stored [depthLayerIndex]: clamped to `0..layerCount-1`, so 0
     * without depth layers (static wallpaper, no model) and the deepest layer when the wallpaper
     * has fewer layers than when the depth was chosen.
     */
    fun effectiveDepth(depthLayerIndex: Int, layerCount: Int): Int =
        depthLayerIndex.coerceIn(0, max(layerCount - 1, 0))

    /** Layers drawn over a widget at [depthLayerIndex], back to front: k-1 … 0 (none at depth 0). */
    fun layersInFront(depthLayerIndex: Int, layerCount: Int): List<Int> =
        (effectiveDepth(depthLayerIndex, layerCount) - 1 downTo 0).toList()

    /**
     * Share of the tilt applied to the widget: the factor of the layer it sits on
     * ([ParallaxController.layerFactor] of layer k), 0 in front of everything (it stays still
     * like the icons and the dock, as before T-30). See QUESTIONS.md Q-17.
     */
    fun parallaxFactor(depthLayerIndex: Int, layerCount: Int): Float {
        val depth = effectiveDepth(depthLayerIndex, layerCount)
        return if (depth == 0) 0f else ParallaxController.layerFactor(depth, layerCount)
    }

    /** Depths offered in the "Profondeur" menu: 0 … layerCount-1 (only 0 with fewer than 2 layers). */
    fun choices(layerCount: Int): List<Int> = (0..max(layerCount - 1, 0)).toList()

    /** Menu label of a depth. */
    fun label(depth: Int): String = when (depth) {
        0 -> "Devant tout"
        1 -> "Derrière le premier plan"
        else -> "Derrière les $depth premiers plans"
    }
}

/** Geometry of a wallpaper layer as [WallpaperRenderer] draws it. Pure logic, JVM-tested. */
object WallpaperLayerGeometry {

    /**
     * Zoom applied to every layer so a layer shifted by the parallax never uncovers the edge of
     * its [width] × [height] box; [marginPx] is twice the largest shift. Same zoom on both axes.
     */
    fun overscanZoom(width: Float, height: Float, marginPx: Float): Float =
        if (width <= 0f || height <= 0f) 1f else 1f + marginPx / minOf(width, height)

    /**
     * T-117: zoom so that a layer shifted by up to half of [marginXPx] sideways and half of
     * [marginYPx] up or down never uncovers the edge of its [width] × [height] box. Same zoom on
     * both axes, the larger need wins.
     */
    fun overscanZoom(width: Float, height: Float, marginXPx: Float, marginYPx: Float): Float =
        if (width <= 0f || height <= 0f) 1f else maxOf(1f + marginXPx / width, 1f + marginYPx / height)

    /**
     * Where a [bitmapWidth] × [bitmapHeight] layer lands in its [boxWidth] × [boxHeight] box:
     * `ContentScale.Crop` centred, then zoomed by [zoom] about the box centre and translated by
     * ([translationX], [translationY]) — the order of `Image` inside `graphicsLayer {}`.
     */
    fun layerRect(
        bitmapWidth: Int,
        bitmapHeight: Int,
        boxWidth: Float,
        boxHeight: Float,
        zoom: Float,
        translationX: Float,
        translationY: Float,
    ): Rect {
        if (bitmapWidth <= 0 || bitmapHeight <= 0) return Rect.Zero
        val crop = maxOf(boxWidth / bitmapWidth, boxHeight / bitmapHeight)
        val width = bitmapWidth * crop * zoom
        val height = bitmapHeight * crop * zoom
        val left = boxWidth / 2f - width / 2f + translationX
        val top = boxHeight / 2f - height / 2f + translationY
        return Rect(left, top, left + width, top + height)
    }
}
