package com.phasma.launcher.wallpaper

/**
 * Quick model-free fill of what a depth layer hides behind nearer layers (T-122, Timothe's test of
 * 2026-12-05): a "push-pull" over an image pyramid. The colours of the layer are averaged into
 * smaller and smaller images until one pixel is left, then brought back up, each hole taking the
 * smoothly interpolated colour of the coarser level. Holes get a soft blend of the colours around
 * them, without the streaks of a nearest-pixel fill, in a few passes over the image (no download).
 * Pure JVM, unit-tested.
 */
object PyramidFill {

    /**
     * @param pixels ARGB pixels of the layer (row-major), transparent where it has no content
     * @param fillMask true where the layer must be filled (hidden behind nearer layers)
     * @return new ARGB pixels: masked pixels opaque and filled, every other pixel unchanged; the
     *         pixels as they are when the layer has no content to spread
     */
    fun fill(pixels: IntArray, width: Int, height: Int, fillMask: BooleanArray): IntArray {
        require(width > 0 && height > 0 && pixels.size == width * height && fillMask.size == pixels.size) { "Size mismatch" }
        val out = pixels.copyOf()
        if (fillMask.none { it }) return out

        // Level 1 straight from the pixels (level 0 is never copied into floats: memory).
        var level = Level.from(pixels, width, height, fillMask)
        if (level.isEmpty()) return out // nothing to spread
        val levels = ArrayList<Level>()
        levels += level
        while (level.width > 1 || level.height > 1) {
            level = level.down()
            levels += level
        }
        // Pull: from the 1-pixel top, each level takes the coarser colour where it has no weight.
        levels.last().normalize()
        for (k in levels.size - 2 downTo 0) levels[k].pullFrom(levels[k + 1])

        val top = levels[0]
        for (y in 0 until height) for (x in 0 until width) {
            val i = y * width + x
            if (fillMask[i]) out[i] = top.sample(x, y, width, height)
        }
        return out
    }

    /**
     * One level of the pyramid, half the size of the one below (rounded up): premultiplied colour
     * sums [r], [g], [b] and their weight [w] (capped to 1); after [normalize] or [pullFrom], plain
     * colours and a weight of 1 everywhere. Pixels go to the coarser level in proportion of the
     * sizes ([cell]) and come back the same way ([coord]): on odd sizes, a plain 2×2 binning would
     * push the last column a little further at each level and pull the colours off centre.
     */
    private class Level(val width: Int, val height: Int) {
        val r = FloatArray(width * height)
        val g = FloatArray(width * height)
        val b = FloatArray(width * height)
        val w = FloatArray(width * height)

        fun isEmpty(): Boolean = w.all { it == 0f }

        /** Half size: weighted average of each 2×2 block, weight capped to 1. */
        fun down(): Level {
            val next = Level((width + 1) / 2, (height + 1) / 2)
            for (y in 0 until height) for (x in 0 until width) {
                val i = y * width + x
                if (w[i] == 0f) continue
                val j = cell(y, height, next.height) * next.width + cell(x, width, next.width)
                next.r[j] += r[i]
                next.g[j] += g[i]
                next.b[j] += b[i]
                next.w[j] += w[i]
            }
            next.cap()
            return next
        }

        /** Keeps the average colour of each pixel and caps its weight to 1. */
        fun cap() {
            for (j in w.indices) {
                val weight = w[j]
                if (weight > 1f) {
                    r[j] /= weight
                    g[j] /= weight
                    b[j] /= weight
                    w[j] = 1f
                }
            }
        }

        /** Top level: plain colours, weight 1 (it is not empty). */
        fun normalize() {
            for (j in w.indices) {
                val weight = w[j]
                if (weight > 0f) {
                    r[j] /= weight
                    g[j] /= weight
                    b[j] /= weight
                }
                w[j] = 1f
            }
        }

        /** Completes each pixel with what its weight lacks, from the bilinear colour of [coarse]. */
        fun pullFrom(coarse: Level) {
            for (y in 0 until height) for (x in 0 until width) {
                val i = y * width + x
                val missing = 1f - w[i]
                if (missing > 0f) {
                    val fx = coord(x, width, coarse.width)
                    val fy = coord(y, height, coarse.height)
                    r[i] += missing * coarse.bilinear(coarse.r, fx, fy)
                    g[i] += missing * coarse.bilinear(coarse.g, fx, fy)
                    b[i] += missing * coarse.bilinear(coarse.b, fx, fy)
                }
                w[i] = 1f
            }
        }

        /** Opaque colour of the pixel ([x], [y]) of the full image, interpolated from this level. */
        fun sample(x: Int, y: Int, fullWidth: Int, fullHeight: Int): Int {
            val fx = coord(x, fullWidth, width)
            val fy = coord(y, fullHeight, height)
            val red = bilinear(r, fx, fy).toInt().coerceIn(0, 255)
            val green = bilinear(g, fx, fy).toInt().coerceIn(0, 255)
            val blue = bilinear(b, fx, fy).toInt().coerceIn(0, 255)
            return (0xFF shl 24) or (red shl 16) or (green shl 8) or blue
        }

        fun bilinear(channel: FloatArray, fx: Float, fy: Float): Float {
            val x = fx.coerceIn(0f, (width - 1).toFloat())
            val y = fy.coerceIn(0f, (height - 1).toFloat())
            val x0 = x.toInt()
            val y0 = y.toInt()
            val x1 = (x0 + 1).coerceAtMost(width - 1)
            val y1 = (y0 + 1).coerceAtMost(height - 1)
            val tx = x - x0
            val ty = y - y0
            val top = channel[y0 * width + x0] * (1 - tx) + channel[y0 * width + x1] * tx
            val bottom = channel[y1 * width + x0] * (1 - tx) + channel[y1 * width + x1] * tx
            return top * (1 - ty) + bottom * ty
        }

        companion object {
            /** Coarse cell (out of [coarseSize]) that the fine pixel [i] (out of [fineSize]) goes to. */
            fun cell(i: Int, fineSize: Int, coarseSize: Int): Int = i * coarseSize / fineSize

            /** Coarse coordinate, in pixel centres, of the centre of the fine pixel [i]. */
            fun coord(i: Int, fineSize: Int, coarseSize: Int): Float =
                (i + 0.5f) * coarseSize / fineSize - 0.5f

            /**
             * Level 1 from the layer: its pixels outside [fillMask] count with their opacity as
             * weight (a half-transparent edge pixel tints the blend less, revue #141).
             */
            fun from(pixels: IntArray, width: Int, height: Int, fillMask: BooleanArray): Level {
                val level = Level((width + 1) / 2, (height + 1) / 2)
                for (y in 0 until height) for (x in 0 until width) {
                    val i = y * width + x
                    val p = pixels[i]
                    val alpha = p ushr 24
                    if (fillMask[i] || alpha == 0) continue
                    val weight = alpha / 255f
                    val j = cell(y, height, level.height) * level.width + cell(x, width, level.width)
                    level.r[j] += (p shr 16 and 0xFF) * weight
                    level.g[j] += (p shr 8 and 0xFF) * weight
                    level.b[j] += (p and 0xFF) * weight
                    level.w[j] += weight
                }
                level.cap()
                return level
            }
        }
    }
}
