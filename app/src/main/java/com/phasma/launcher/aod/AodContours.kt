package com.phasma.launcher.aod

import android.graphics.Bitmap
import androidx.core.graphics.scale

/**
 * Level lines of the AOD « Courbes de niveau » (T-115, VE2): the borders between the depth layers
 * of the wallpaper. Pure, tested on the JVM.
 */
object ContourLines {

    /** Alpha from which a layer's pixel counts as its own (half opaque). */
    const val OPAQUE = 128

    /**
     * For each pixel of [size], the index of the nearest layer opaque there ([alphas] from the
     * nearest, alpha 0 to 255), else the farthest.
     */
    fun layerIndex(alphas: List<IntArray>, size: Int): IntArray {
        val last = (alphas.size - 1).coerceAtLeast(0)
        return IntArray(size) { i -> alphas.indexOfFirst { it[i] >= OPAQUE }.let { if (it < 0) last else it } }
    }

    /** True where a pixel and its right or lower neighbour lie in different layers: one line per border. */
    fun edges(index: IntArray, width: Int, height: Int): BooleanArray = BooleanArray(width * height) { i ->
        val x = i % width
        val y = i / width
        (x + 1 < width && index[i + 1] != index[i]) || (y + 1 < height && index[i + width] != index[i])
    }
}

/** Draws the [ContourLines] of [layers] (nearest first) at [width] pixels wide, in dim grey on transparent. */
internal object AodContours {
    private const val LINE = 0xFF5E5E5E.toInt()

    fun render(layers: List<Bitmap>, width: Int = 720): Bitmap? {
        if (layers.size < 2) return null
        val first = layers.first()
        if (first.width <= 0 || first.height <= 0) return null
        val w = width.coerceAtMost(first.width)
        val h = (first.height.toLong() * w / first.width).toInt().coerceAtLeast(1)
        val alphas = layers.map { layer ->
            val scaled = layer.scale(w, h)
            val pixels = IntArray(w * h)
            scaled.getPixels(pixels, 0, w, 0, 0, w, h)
            if (scaled !== layer) scaled.recycle()
            IntArray(pixels.size) { pixels[it] ushr 24 }
        }
        val edges = ContourLines.edges(ContourLines.layerIndex(alphas, w * h), w, h)
        val out = IntArray(w * h) { if (edges[it]) LINE else 0 }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888)
    }
}
