package com.phasma.launcher.wallpaper

import android.util.Log
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Inpainting quality level, determined by GpuBenchmark.
 */
enum class InpaintingLevel {
    HIGH,     // LaMa TFLite full quality (score < 200ms)
    LOW,      // LaMa TFLite low resolution (score 200-800ms)
    EDGE_BLUR // Simple edge fill + blur fallback (score > 800ms)
}

/**
 * Fills the parts of a depth layer hidden by nearer layers (T-26).
 * Quality is adaptive based on device GPU capabilities.
 *
 * Thresholds (GpuBenchmark score for 256x256 render):
 *  - < 200ms  → LaMa TFLite full quality
 *  - 200-800ms → LaMa TFLite low resolution
 *  - > 800ms  → Edge fill + blur (fast, less precise)
 *
 * LaMa is not integrated yet (model choice open, docs/QUESTIONS.md Q-05): every level currently
 * uses the edge fill, which is honest about it in the log rather than silently pretending.
 */
@Singleton
class InpaintingEngine @Inject constructor() {

    private companion object {
        const val TAG = "InpaintingEngine"
    }

    private var level: InpaintingLevel = InpaintingLevel.EDGE_BLUR

    fun setLevel(level: InpaintingLevel) {
        if (level != InpaintingLevel.EDGE_BLUR) {
            Log.i(TAG, "Inpainting level $level requested; LaMa not available yet, using edge fill")
        }
        this.level = level
    }

    /**
     * Inpaint the masked region of a layer.
     * @param pixels ARGB pixels of the layer (row-major); transparent where the layer has no content
     * @param fillMask true where the layer must be filled (hidden behind nearer layers)
     * @return new ARGB pixels; pixels outside [fillMask] are returned unchanged
     */
    fun inpaint(pixels: IntArray, width: Int, height: Int, fillMask: BooleanArray): IntArray =
        EdgeFill.fill(pixels, width, height, fillMask)
}

/**
 * Fast, model-free inpainting: each masked pixel takes the colour of the nearest opaque pixel of the
 * layer (multi-source breadth-first fill), then the filled area is softened with a small box blur so
 * the stretched edges look less streaky. Pure JVM, unit-tested.
 */
object EdgeFill {

    private const val BLUR_PASSES = 2

    fun fill(pixels: IntArray, width: Int, height: Int, fillMask: BooleanArray): IntArray {
        require(pixels.size == width * height && fillMask.size == pixels.size) { "Size mismatch" }
        val out = pixels.copyOf()
        // Colour of the nearest source reached so far, for every pixel (masked or not): the search
        // must also cross unmasked transparent pixels (farther layers) to reach masked islands.
        val nearest = IntArray(pixels.size)
        val seen = BooleanArray(pixels.size)
        val queue = IntArray(pixels.size)
        var head = 0
        var tail = 0
        // Sources: opaque pixels of the layer itself.
        for (i in pixels.indices) {
            if (!fillMask[i] && pixels[i] ushr 24 != 0) {
                nearest[i] = pixels[i] or (0xFF shl 24)
                seen[i] = true
                queue[tail++] = i
            }
        }
        if (tail == 0) return out // nothing to propagate from

        while (head < tail) {
            val i = queue[head++]
            val x = i % width
            val y = i / width
            val colour = nearest[i]
            if (x > 0) tail = visit(i - 1, colour, nearest, seen, queue, tail)
            if (x < width - 1) tail = visit(i + 1, colour, nearest, seen, queue, tail)
            if (y > 0) tail = visit(i - width, colour, nearest, seen, queue, tail)
            if (y < height - 1) tail = visit(i + width, colour, nearest, seen, queue, tail)
        }
        // Write only where the layer must be filled; everything else stays as it was.
        for (i in out.indices) if (fillMask[i] && seen[i]) out[i] = nearest[i]

        repeat(BLUR_PASSES) { blurFilled(out, width, height, fillMask) }
        return out
    }

    private fun visit(j: Int, colour: Int, nearest: IntArray, seen: BooleanArray, queue: IntArray, tail: Int): Int {
        if (seen[j]) return tail
        seen[j] = true
        nearest[j] = colour
        queue[tail] = j
        return tail + 1
    }

    /** 3×3 box blur applied only to filled pixels, reading only opaque neighbours. */
    private fun blurFilled(out: IntArray, width: Int, height: Int, fillMask: BooleanArray) {
        val src = out.copyOf()
        for (y in 0 until height) for (x in 0 until width) {
            val i = y * width + x
            if (!fillMask[i] || src[i] ushr 24 == 0) continue
            var r = 0
            var g = 0
            var b = 0
            var n = 0
            for (dy in -1..1) for (dx in -1..1) {
                val nx = x + dx
                val ny = y + dy
                if (nx !in 0 until width || ny !in 0 until height) continue
                val c = src[ny * width + nx]
                if (c ushr 24 == 0) continue
                r += c shr 16 and 0xFF
                g += c shr 8 and 0xFF
                b += c and 0xFF
                n++
            }
            out[i] = (0xFF shl 24) or ((r / n) shl 16) or ((g / n) shl 8) or (b / n)
        }
    }
}
