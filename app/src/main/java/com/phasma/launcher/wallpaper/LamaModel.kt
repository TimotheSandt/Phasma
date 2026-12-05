package com.phasma.launcher.wallpaper

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * LaMa-Dilated (T-127): a model that rebuilds what nearer layers hide, with texture and lines,
 * where [PyramidFill] only blends the colours around. Optional: downloaded only when the user asks
 * for it in the settings (~170 MB), never in the repository.
 *
 * LiteRT export of Qualcomm AI Hub (release v0.68.0, Apache 2.0 model), a zip holding
 * `lama_dilated.tflite`: inputs `image` 1×512×512×3 RGB in [0, 1] and `mask` 1×512×512×1 (1 where
 * the image is to be rebuilt), output `painted_image` 1×512×512×3 RGB in [0, 1] (zip's
 * `metadata.json`). SHA-256 of the zip computed on 2026-12-05.
 */
object LamaModel {
    const val FILE_NAME = "lama_dilated.tflite"

    /** Side of the square the model works on. */
    const val SIDE = 512

    /** Megabytes to download, as said to the user. */
    const val DOWNLOAD_MEGABYTES = 170

    /** Size of the model once in place, to tell a complete file from a partial one. */
    const val INSTALLED_SIZE_BYTES = 182_646_164L

    /** Below this much memory (the model takes about 0.6 GB while it runs), it is not offered. */
    const val MIN_MEMORY_BYTES = 4L * 1024 * 1024 * 1024

    val download = ModelDownloader.Spec(
        url = "https://qaihub-public-assets.s3.us-west-2.amazonaws.com/qai-hub-models/models/lama_dilated/releases/v0.68.0/lama_dilated-tflite-float.zip",
        expectedSizeBytes = 169_604_721L,
        sha256Hex = "9df13a3721e40587b8021de1ce57469529b1440695f6568fe5c687d4b5b1cead",
        archiveEntry = "lama_dilated-tflite-float/lama_dilated.tflite",
        entrySizeBytes = INSTALLED_SIZE_BYTES,
    )

    /** Failures in a row, with no success in between, before LaMa is set aside (review #150). */
    const val STRIKES = 2

    /** True when LaMa, after [failuresInARow] failures in a row, is set aside until the user retries. */
    fun setAside(failuresInARow: Int): Boolean = failuresInARow >= STRIKES

    /** True when this phone has the memory to run it. */
    fun fits(totalMemoryBytes: Long, lowRamDevice: Boolean): Boolean =
        !lowRamDevice && totalMemoryBytes >= MIN_MEMORY_BYTES
}

/** Area of an image, in pixels; [right] and [bottom] excluded. */
data class PixelRect(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
}

/**
 * Pixels to and from LaMa's tensors (T-127). Pure, tested on the JVM.
 *
 * The model sees a 512 × 512 square: only the part of the layer around what is to be filled is
 * sent (with some of its surroundings, for context), stretched to that square, and its answer is
 * stretched back. Only the pixels to fill change.
 */
object LamaTensors {

    /** Context kept around the area to fill, as a share of its size, at least [MIN_MARGIN] pixels. */
    const val MARGIN = 0.25f
    const val MIN_MARGIN = 32

    /** Area sent to the model: the box of [fill] widened by its margin, inside the image; null if nothing to fill. */
    fun cropAround(fill: BooleanArray, width: Int, height: Int): PixelRect? {
        var left = width
        var top = height
        var right = -1
        var bottom = -1
        for (y in 0 until height) {
            val row = y * width
            for (x in 0 until width) {
                if (!fill[row + x]) continue
                if (x < left) left = x
                if (x > right) right = x
                if (y < top) top = y
                if (y > bottom) bottom = y
            }
        }
        if (right < 0) return null
        val marginX = max(MIN_MARGIN, ((right - left + 1) * MARGIN).roundToInt())
        val marginY = max(MIN_MARGIN, ((bottom - top + 1) * MARGIN).roundToInt())
        return PixelRect(
            left = max(0, left - marginX),
            top = max(0, top - marginY),
            right = min(width, right + 1 + marginX),
            bottom = min(height, bottom + 1 + marginY),
        )
    }

    /**
     * The model's two inputs for [crop] of [context] (ARGB, row-major, [width] wide): the image,
     * RGB in [0, 1] with the pixels to rebuild blacked out, and the mask, 1 on them. A pixel is
     * rebuilt when it is to be filled ([fill]) or has no colour ([context] transparent there).
     */
    fun toInputs(context: IntArray, fill: BooleanArray, width: Int, crop: PixelRect, side: Int = LamaModel.SIDE): Pair<FloatArray, FloatArray> {
        val image = FloatArray(side * side * 3)
        val mask = FloatArray(side * side)
        for (y in 0 until side) {
            val sy = crop.top + min(crop.height - 1, (y * crop.height) / side)
            for (x in 0 until side) {
                val sx = crop.left + min(crop.width - 1, (x * crop.width) / side)
                val i = sy * width + sx
                val argb = context[i]
                val hole = fill[i] || (argb ushr 24) == 0
                val o = y * side + x
                if (hole) {
                    mask[o] = 1f
                } else {
                    image[o * 3] = ((argb shr 16) and 0xFF) / 255f
                    image[o * 3 + 1] = ((argb shr 8) and 0xFF) / 255f
                    image[o * 3 + 2] = (argb and 0xFF) / 255f
                }
            }
        }
        return image to mask
    }

    /**
     * [pixels] with the model's answer [painted] (RGB in [0, 1], [side] square, for [crop]) written
     * on the pixels of [fill], opaque, read back with a bilinear stretch. Every other pixel is
     * returned unchanged.
     */
    fun composite(pixels: IntArray, fill: BooleanArray, width: Int, crop: PixelRect, painted: FloatArray, side: Int = LamaModel.SIDE): IntArray {
        val out = pixels.copyOf()
        val scaleX = side.toFloat() / crop.width
        val scaleY = side.toFloat() / crop.height
        for (y in crop.top until crop.bottom) {
            val fy = ((y - crop.top + 0.5f) * scaleY - 0.5f).coerceIn(0f, side - 1f)
            val y0 = fy.toInt()
            val y1 = min(side - 1, y0 + 1)
            val ty = fy - y0
            for (x in crop.left until crop.right) {
                val i = y * width + x
                if (!fill[i]) continue
                val fx = ((x - crop.left + 0.5f) * scaleX - 0.5f).coerceIn(0f, side - 1f)
                val x0 = fx.toInt()
                val x1 = min(side - 1, x0 + 1)
                val tx = fx - x0
                var argb = 0xFF shl 24
                for (c in 0 until 3) {
                    val top = painted[(y0 * side + x0) * 3 + c] * (1 - tx) + painted[(y0 * side + x1) * 3 + c] * tx
                    val bottom = painted[(y1 * side + x0) * 3 + c] * (1 - tx) + painted[(y1 * side + x1) * 3 + c] * tx
                    val value = ((top * (1 - ty) + bottom * ty) * 255f).roundToInt().coerceIn(0, 255)
                    argb = argb or (value shl (16 - 8 * c))
                }
                out[i] = argb
            }
        }
        return out
    }
}
