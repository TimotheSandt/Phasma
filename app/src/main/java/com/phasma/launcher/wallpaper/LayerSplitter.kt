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
class LayerSplitter @Inject constructor() {

    /**
     * Split an image into depth layers.
     *
     * @param original The original full-resolution image
     * @param depthMap Normalized depth values (256x256)
     * @param layerCount Number of layers to generate (2–5)
     * @return List of Bitmaps with alpha masks, ordered front to back
     */
    suspend fun splitIntoLayers(
        original: Bitmap,
        depthMap: FloatArray,
        layerCount: Int = 3
    ): List<Bitmap> = withContext(Dispatchers.IO) {
        require(layerCount in 2..5) { "Layer count must be between 2 and 5" }

        // TODO: Implement layer splitting
        //  1. Define depth thresholds (evenly spaced or custom)
        //  2. For each layer, create a bitmap with alpha mask
        //     based on depth values within that layer's range
        //  3. Apply inpainting to fill gaps (via InpaintingEngine)

        // Placeholder: return N copies of the original
        List(layerCount) { original.copy(original.config ?: Bitmap.Config.ARGB_8888, true) }
    }
}
