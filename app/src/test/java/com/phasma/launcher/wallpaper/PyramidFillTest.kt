package com.phasma.launcher.wallpaper

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** T-122: the quick fill of what a layer hides keeps the contract of the former nearest-pixel fill (`EdgeFill`), without its streaks. */
class PyramidFillTest {

    private val red = 0xFFFF0000.toInt()
    private val blue = 0xFF0000FF.toInt()
    private val clear = 0
    private val redOf = { c: Int -> c shr 16 and 0xFF }
    private val blueOf = { c: Int -> c and 0xFF }

    @Test
    fun `masked hole takes the colour of the surrounding layer`() {
        val pixels = intArrayOf(red, red, clear, clear, red)
        val mask = booleanArrayOf(false, false, true, true, false)
        assertArrayEquals(IntArray(5) { red }, PyramidFill.fill(pixels, 5, 1, mask))
    }

    @Test
    fun `pixels outside the mask are never changed, filled ones are opaque`() {
        val pixels = intArrayOf(red, clear, clear, blue)
        val mask = booleanArrayOf(false, true, false, false)
        val out = PyramidFill.fill(pixels, 4, 1, mask)
        assertEquals(red, out[0])
        assertEquals(clear, out[2])
        assertEquals(blue, out[3])
        assertEquals(0xFF, out[1] ushr 24)
    }

    @Test
    fun `a wide hole blends its edges smoothly instead of copying the nearest pixel`() {
        // 9×1: red [7 holes] blue. The nearest-pixel fill gives pure red then pure blue; this one
        // goes from reddish to bluish, the middle holding both.
        val pixels = IntArray(9).also { it[0] = red; it[8] = blue }
        val mask = BooleanArray(9) { it in 1..7 }
        val out = PyramidFill.fill(pixels, 9, 1, mask)
        assertTrue(redOf(out[1]) > blueOf(out[1]))
        assertTrue(blueOf(out[7]) > redOf(out[7]))
        assertTrue(redOf(out[4]) > 40 && blueOf(out[4]) > 40)
        val reds = (1..7).map { redOf(out[it]) }
        assertEquals(reds.sortedDescending(), reds)
        assertEquals(red, out[0])
        assertEquals(blue, out[8])
    }

    @Test
    fun `masked island separated from the source by farther pixels is still filled`() {
        val pixels = intArrayOf(red, clear, clear, clear)
        val mask = booleanArrayOf(false, false, false, true)
        val out = PyramidFill.fill(pixels, 2, 2, mask)
        assertEquals(red, out[3])
        assertEquals(clear, out[1])
        assertEquals(clear, out[2])
    }

    @Test
    fun `on odd sizes the blend stays centred between two colours`() {
        // 7×3, red on the left column, blue on the right one: the middle column is as red as blue,
        // and each side mirrors the other (a 2×2 binning pulled the colours towards the left).
        val width = 7
        val pixels = IntArray(width * 3) { i -> when (i % width) { 0 -> red; width - 1 -> blue; else -> clear } }
        val mask = BooleanArray(pixels.size) { i -> i % width in 1 until width - 1 }
        val out = PyramidFill.fill(pixels, width, 3, mask)
        for (y in 0 until 3) {
            val row = y * width
            assertTrue(kotlin.math.abs(redOf(out[row + 3]) - blueOf(out[row + 3])) <= 2)
            for (x in 1..2) assertTrue(kotlin.math.abs(redOf(out[row + x]) - blueOf(out[row + width - 1 - x])) <= 2)
        }
    }

    @Test
    fun `half-transparent edge pixels count for their opacity only`() {
        // A pixel at 25 % opacity weighs a quarter of an opaque one in the blend.
        val faintBlue = 0x400000FF
        val pixels = intArrayOf(red, faintBlue, clear)
        val out = PyramidFill.fill(pixels, 3, 1, booleanArrayOf(false, false, true))
        assertTrue(redOf(out[2]) > blueOf(out[2]))
        assertEquals(faintBlue, out[1])
    }

    @Test
    fun `layer without any content, or nothing to fill, is left as is`() {
        assertArrayEquals(IntArray(4), PyramidFill.fill(IntArray(4), 2, 2, BooleanArray(4) { true }))
        val pixels = intArrayOf(red, clear, blue, clear)
        assertArrayEquals(pixels, PyramidFill.fill(pixels, 2, 2, BooleanArray(4)))
    }

    @Test
    fun `fill crosses rows, on odd sizes too`() {
        val pixels = IntArray(9).also { it[4] = red }
        val mask = BooleanArray(9) { it != 4 }
        assertArrayEquals(IntArray(9) { red }, PyramidFill.fill(pixels, 3, 3, mask))
        val tall = IntArray(7).also { it[0] = blue }
        assertArrayEquals(IntArray(7) { blue }, PyramidFill.fill(tall, 1, 7, BooleanArray(7) { it != 0 }))
    }

    @Test
    fun `a phone-sized layer is filled in under 3 s`() {
        val width = 1080
        val height = 2400
        val pixels = IntArray(width * height) { i -> if ((i % width) < width / 2) red else clear }
        val mask = BooleanArray(pixels.size) { i -> (i % width) in width / 3 until width / 2 }
        val start = System.nanoTime()
        val out = PyramidFill.fill(pixels, width, height, mask)
        val millis = (System.nanoTime() - start) / 1_000_000
        assertEquals(red, out[width / 3])
        assertTrue("took $millis ms", millis < 3_000)
    }
}
