package com.phasma.launcher.wallpaper

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** T-127: what LaMa is given and what is kept of its answer. */
class LamaTensorsTest {

    private fun holeAt(width: Int, height: Int, rect: PixelRect) = BooleanArray(width * height) { i ->
        val x = i % width
        val y = i / width
        x in rect.left until rect.right && y in rect.top until rect.bottom
    }

    @Test
    fun `nothing to fill, nothing sent`() {
        assertNull(LamaTensors.cropAround(BooleanArray(100), 10, 10))
    }

    @Test
    fun `the crop keeps context around the hole, inside the image`() {
        val hole = holeAt(1000, 2000, PixelRect(400, 800, 600, 1200))
        // 200 × 400 hole: 50 and 100 pixels of context, inside the image.
        assertEquals(PixelRect(350, 700, 650, 1300), LamaTensors.cropAround(hole, 1000, 2000))
        val corner = holeAt(1000, 2000, PixelRect(0, 0, 10, 10))
        assertEquals(PixelRect(0, 0, 42, 42), LamaTensors.cropAround(corner, 1000, 2000))
    }

    @Test
    fun `inputs are RGB in 0 to 1, the hole and transparent pixels blacked out and masked`() {
        val width = 4
        val red = 0xFFFF0000.toInt()
        val blue = 0xFF0000FF.toInt()
        val context = intArrayOf(red, red, blue, 0, red, red, blue, blue)
        val fill = BooleanArray(8).also { it[2] = true }
        val (image, mask) = LamaTensors.toInputs(context, fill, width, PixelRect(0, 0, 4, 2), side = 4)
        // Row 0 (side 4, crop 2 rows high: source rows 0, 0, 1, 1).
        assertArrayEquals(floatArrayOf(1f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f), image.copyOfRange(0, 12), 0f)
        assertArrayEquals(floatArrayOf(0f, 0f, 1f, 1f), mask.copyOfRange(0, 4), 0f)
        assertArrayEquals(floatArrayOf(0f, 0f, 0f, 0f), mask.copyOfRange(8, 12), 0f)
        assertArrayEquals(floatArrayOf(0f, 0f, 1f), image.copyOfRange(8 * 3 + 9, 8 * 3 + 12), 0f)
    }

    @Test
    fun `only the pixels to fill take the answer, opaque`() {
        val width = 8
        val pixels = IntArray(64) { 0x80123456.toInt() }
        val fill = holeAt(8, 8, PixelRect(2, 2, 4, 4))
        val crop = PixelRect(0, 0, 8, 8)
        val green = FloatArray(4 * 4 * 3) { if (it % 3 == 1) 1f else 0f }
        val out = LamaTensors.composite(pixels, fill, width, crop, green, side = 4)
        for (i in 0 until 64) {
            if (fill[i]) assertEquals(0xFF00FF00.toInt(), out[i]) else assertEquals(pixels[i], out[i])
        }
    }

    @Test
    fun `the answer is read back where it was asked, stretched`() {
        // A crop 2 wide stretched to 4: the left half of the answer goes to the left pixel.
        val pixels = IntArray(2)
        val fill = booleanArrayOf(true, true)
        val painted = FloatArray(4 * 4 * 3) { i -> if ((i / 3) % 4 < 2) 0f else 1f }
        val out = LamaTensors.composite(pixels, fill, 2, PixelRect(0, 0, 2, 1), painted, side = 4)
        assertTrue((out[0] and 0xFF) < 0x40)
        assertTrue((out[1] and 0xFF) > 0xC0)
    }

    @Test
    fun `LaMa is set aside only after two failures in a row`() {
        assertTrue(!LamaModel.setAside(0))
        assertTrue(!LamaModel.setAside(1))
        assertTrue(LamaModel.setAside(2))
    }
}
