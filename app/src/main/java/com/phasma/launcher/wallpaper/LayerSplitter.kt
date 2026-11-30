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
    ): List<Bitmap> = withContext(Dispatchers.IO) {
        require(layerCount in 2..5) { "Layer count must be between 2 and 5" }
        val source = original.copy(Bitmap.Config.ARGB_8888, false)
        val sourcePixels = IntArray(source.width * source.height)
        source.getPixels(sourcePixels, 0, source.width, 0, 0, source.width, source.height)

        val depthWidth = 256
        val depthHeight = 256
        val layerBitmaps = mutableListOf<Bitmap>()

        repeat(layerCount) { index ->
            val minDepth = index.toFloat() / layerCount
            val maxDepth = (index + 1).toFloat() / layerCount
            val pixels = IntArray(sourcePixels.size)

            for (y in 0 until source.height) {
                val depthY = (y * (depthHeight - 1) / (source.height - 1).coerceAtLeast(1))
                for (x in 0 until source.width) {
                    val depthX = (x * (depthWidth - 1) / (source.width - 1).coerceAtLeast(1))
                    val depthValue = depthMap[depthY * depthWidth + depthX]
                    val sourceIndex = y * source.width + x

                    if (depthValue >= minDepth && (depthValue < maxDepth || index == layerCount - 1)) {
                        pixels[sourceIndex] = sourcePixels[sourceIndex]
                    } else {
                        pixels[sourceIndex] = 0
                    }
                }
            }

            val layerBitmap = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
            layerBitmap.setPixels(pixels, 0, source.width, 0, 0, source.width, source.height)

            val maskBitmap = buildTransparentMask(layerBitmap)
            val inpainted = inpaintingEngine.inpaint(layerBitmap, maskBitmap)
            layerBitmaps += inpainted
        }

        layerBitmaps
    }

    private fun buildTransparentMask(layer: Bitmap): Bitmap {
        val mask = Bitmap.createBitmap(layer.width, layer.height, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(layer.width * layer.height)
        layer.getPixels(pixels, 0, layer.width, 0, 0, layer.width, layer.height)

        for (index in pixels.indices) {
            val alpha = (pixels[index] ushr 24) and 0xFF
            pixels[index] = if (alpha == 0) 0xFFFFFFFF.toInt() else 0x00000000
        }

        mask.setPixels(pixels, 0, layer.width, 0, 0, layer.width, layer.height)
        return mask
    }
}
