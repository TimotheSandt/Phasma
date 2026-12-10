package com.phasma.launcher.wallpaper

import android.graphics.Bitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Splits the original image into N depth layers (2-5) using the depth map.
 * Each layer is a Bitmap with an alpha mask based on depth thresholds.
 *
 * Each layer is then inpainted *only where nearer layers hide it*, so that when the front
 * layers move with the parallax, what appears behind them is plausible instead of a hole.
 * Areas farther than the layer stay transparent (they belong to the layers behind it).
 *
 * The result is cached locally so the processing happens only once per wallpaper.
 */
@Singleton
class LayerSplitter @Inject constructor(
    private val inpaintingEngine: InpaintingEngine
) {

    /**
     * Split an image into depth layers.
     *
     * @param original The original full-resolution image
     * @param depthMap Normalized depth values (256x256), 0 = nearest, 1 = farthest
     * @param layerCount Number of layers to generate (2–5)
     * @return List of Bitmaps with alpha masks, ordered front to back
     */
    suspend fun splitIntoLayers(
        original: Bitmap,
        depthMap: FloatArray,
        layerCount: Int = 3
    ): List<Bitmap> = withContext(Dispatchers.Default) {
        require(layerCount in 2..5) { "Layer count must be between 2 and 5" }
        val source = original.copy(Bitmap.Config.ARGB_8888, false)
        val width = source.width
        val height = source.height
        val sourcePixels = IntArray(width * height)
        source.getPixels(sourcePixels, 0, width, 0, 0, width, height)

        val layerOf = DepthLayers.assign(width, height, depthMap, MidasTensors.OUTPUT_SIZE, layerCount)

        DepthLayers.fillLayers(
            sourcePixels, layerOf, layerCount,
            fill = { pixels, hidden -> inpaintingEngine.inpaint(pixels, width, height, hidden, context = sourcePixels) },
            release = inpaintingEngine::release,
        ) { pixels ->
            // One layer at a time: its pixels are dropped once in its bitmap.
            Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { setPixels(pixels, 0, width, 0, 0, width, height) }
        }
    }
}

/** Pure mapping from the depth map to a layer index per image pixel (JVM-tested). */
object DepthLayers {

    /**
     * @param depthSize side of the square depth map ([depthMap] has depthSize² values)
     * @return for each image pixel (row-major), the index of its layer: 0 = nearest band
     *         `[0, 1/n)`, …, `n-1` = farthest band `[(n-1)/n, 1]`
     */
    fun assign(width: Int, height: Int, depthMap: FloatArray, depthSize: Int, layerCount: Int): IntArray {
        require(depthMap.size == depthSize * depthSize) { "Depth map must be $depthSize×$depthSize" }
        val layerOf = IntArray(width * height)
        for (y in 0 until height) {
            val depthY = y * (depthSize - 1) / (height - 1).coerceAtLeast(1)
            for (x in 0 until width) {
                val depthX = x * (depthSize - 1) / (width - 1).coerceAtLeast(1)
                val depth = depthMap[depthY * depthSize + depthX].coerceIn(0f, 1f)
                layerOf[y * width + x] = (depth * layerCount).toInt().coerceAtMost(layerCount - 1)
            }
        }
        return layerOf
    }

    /**
     * The pixels of each layer ([layerOf], front to back), filled by [fill] only where nearer
     * layers hide them; the front layer, and any layer nothing hides, is left as it is. Each
     * layer goes through [toLayer] before the next is made. [release] runs once at the end, even when a fill fails (T-127, review #150: LaMa's memory
     * is not kept between wallpapers).
     */
    fun <T> fillLayers(
        sourcePixels: IntArray,
        layerOf: IntArray,
        layerCount: Int,
        fill: (pixels: IntArray, hidden: BooleanArray) -> IntArray,
        release: () -> Unit,
        toLayer: (IntArray) -> T,
    ): List<T> = try {
        List(layerCount) { index ->
            val pixels = IntArray(sourcePixels.size) { i -> if (layerOf[i] == index) sourcePixels[i] else 0 }
            val hiddenByNearerLayers = BooleanArray(sourcePixels.size) { i -> layerOf[i] < index }
            toLayer(if (hiddenByNearerLayers.any { it }) fill(pixels, hiddenByNearerLayers) else pixels)
        }
    } finally {
        release()
    }
}
