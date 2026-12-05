package com.phasma.launcher.wallpaper

import android.util.Log
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Inpainting quality level, determined by GpuBenchmark.
 */
enum class InpaintingLevel {
    HIGH,     // planned: LaMa full resolution (score < 200ms)
    LOW,      // planned: LaMa low resolution (score 200-800ms)
    EDGE_BLUR // quick fill (score > 800ms)
}

/**
 * Fills the parts of a depth layer hidden by nearer layers (T-26).
 * Quality is adaptive based on device GPU capabilities.
 *
 * Thresholds planned by the spec (GpuBenchmark score for 256x256 render): < 200ms LaMa full
 * quality, 200-800ms LaMa low resolution, > 800ms quick fill. Not applied yet (Q-05): the level
 * is only logged, and an installed LaMa works at 512 × 512 whatever the level.
 *
 * LaMa (T-127) is optional: once the user downloads it from the settings ([LamaInpainter]), it
 * rebuilds the hidden parts from the whole image, whatever the level; without it, or when it
 * cannot run on the phone, the quick pyramid fill ([PyramidFill], T-122) does the job.
 */
@Singleton
class InpaintingEngine @Inject constructor(
    private val lama: LamaInpainter,
) {

    private companion object {
        const val TAG = "InpaintingEngine"
    }

    private var level: InpaintingLevel = InpaintingLevel.EDGE_BLUR

    fun setLevel(level: InpaintingLevel) {
        if (level != InpaintingLevel.EDGE_BLUR && !lama.isUsable()) {
            Log.i(TAG, "Inpainting level $level requested; LaMa not downloaded, using the pyramid fill")
        }
        this.level = level
    }

    /**
     * Inpaint the masked region of a layer.
     * @param pixels ARGB pixels of the layer (row-major); transparent where the layer has no content
     * @param fillMask true where the layer must be filled (hidden behind nearer layers)
     * @param context the whole image, for LaMa (what surrounds the hidden part); [pixels] when absent
     * @return new ARGB pixels; pixels outside [fillMask] are returned unchanged
     */
    fun inpaint(pixels: IntArray, width: Int, height: Int, fillMask: BooleanArray, context: IntArray = pixels): IntArray =
        lama.inpaint(pixels, context, width, height, fillMask) ?: PyramidFill.fill(pixels, width, height, fillMask)

    /** A wallpaper is cut: the model's memory is freed until the next one. */
    fun release() = lama.release()
}
