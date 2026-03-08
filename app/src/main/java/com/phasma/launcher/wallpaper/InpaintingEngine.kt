package com.phasma.launcher.wallpaper

import android.graphics.Bitmap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Inpainting quality level, determined by GpuBenchmark.
 */
enum class InpaintingLevel {
    HIGH,     // LaMa TFLite full quality (score < 200ms)
    LOW,      // LaMa TFLite low resolution (score 200-800ms)
    EDGE_BLUR // Simple edge blur fallback (score > 800ms)
}

/**
 * Fills gaps in depth layers created during splitting.
 * Quality is adaptive based on device GPU capabilities.
 *
 * Thresholds (GpuBenchmark score for 256x256 render):
 *  - < 200ms  → LaMa TFLite full quality
 *  - 200-800ms → LaMa TFLite low resolution
 *  - > 800ms  → Edge blur (fast, less precise)
 */
@Singleton
class InpaintingEngine @Inject constructor() {

    private var level: InpaintingLevel = InpaintingLevel.EDGE_BLUR

    fun setLevel(level: InpaintingLevel) {
        this.level = level
    }

    /**
     * Inpaint missing regions of a layer bitmap.
     * @param layer The layer with transparent/missing areas
     * @param mask Binary mask indicating areas to fill
     * @return Inpainted bitmap
     */
    suspend fun inpaint(layer: Bitmap, mask: Bitmap): Bitmap {
        return when (level) {
            InpaintingLevel.HIGH -> inpaintLamaFull(layer, mask)
            InpaintingLevel.LOW -> inpaintLamaLow(layer, mask)
            InpaintingLevel.EDGE_BLUR -> inpaintEdgeBlur(layer, mask)
        }
    }

    private suspend fun inpaintLamaFull(layer: Bitmap, mask: Bitmap): Bitmap {
        // TODO: LaMa TFLite inference at full resolution
        return layer
    }

    private suspend fun inpaintLamaLow(layer: Bitmap, mask: Bitmap): Bitmap {
        // TODO: LaMa TFLite inference at reduced resolution
        return layer
    }

    private suspend fun inpaintEdgeBlur(layer: Bitmap, mask: Bitmap): Bitmap {
        // TODO: Simple gaussian blur on edges of missing regions
        return layer
    }
}
