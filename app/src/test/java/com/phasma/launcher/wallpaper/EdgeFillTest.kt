package com.phasma.launcher.wallpaper

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class EdgeFillTest {

    private val red = 0xFFFF0000.toInt()
    private val blue = 0xFF0000FF.toInt()
    private val clear = 0

    @Test
    fun `masked hole takes the colour of the surrounding layer`() {
        // 5×1: red red [hole] [hole] red
        val pixels = intArrayOf(red, red, clear, clear, red)
        val mask = booleanArrayOf(false, false, true, true, false)
        val out = EdgeFill.fill(pixels, 5, 1, mask)
        assertArrayEquals(IntArray(5) { red }, out)
    }

    @Test
    fun `pixels outside the mask are never changed`() {
        // Far-away area (transparent, not masked) must stay transparent: it belongs to deeper layers.
        val pixels = intArrayOf(red, clear, clear, blue)
        val mask = booleanArrayOf(false, true, false, false)
        val out = EdgeFill.fill(pixels, 4, 1, mask)
        assertEquals(red, out[0])
        assertEquals(clear, out[2])
        assertEquals(blue, out[3])
        assertEquals(0xFF, out[1] ushr 24) // filled pixel is opaque
    }

    @Test
    fun `each hole pixel gets the nearest source, then a light blur`() {
        // 7×1: red [h h h h h] blue -> left half reddish, right half bluish
        val pixels = intArrayOf(red, clear, clear, clear, clear, clear, blue)
        val mask = booleanArrayOf(false, true, true, true, true, true, false)
        val out = EdgeFill.fill(pixels, 7, 1, mask)
        val redOf = { c: Int -> c shr 16 and 0xFF }
        val blueOf = { c: Int -> c and 0xFF }
        assertEquals(true, redOf(out[1]) > blueOf(out[1]))
        assertEquals(true, blueOf(out[5]) > redOf(out[5]))
        assertEquals(red, out[0])
        assertEquals(blue, out[6])
    }

    @Test
    fun `masked island separated from the source by farther pixels is still filled`() {
        // 2×2: source top-left, a masked pixel bottom-right, the two others belong to farther layers.
        val pixels = intArrayOf(red, clear, clear, clear)
        val mask = booleanArrayOf(false, false, false, true)
        val out = EdgeFill.fill(pixels, 2, 2, mask)
        assertEquals(red, out[3])
        assertEquals(clear, out[1]) // traversed, but not written
        assertEquals(clear, out[2])
    }

    @Test
    fun `layer without any content is left as is`() {
        val pixels = IntArray(4)
        val out = EdgeFill.fill(pixels, 2, 2, BooleanArray(4) { true })
        assertArrayEquals(IntArray(4), out)
    }

    @Test
    fun `fill crosses rows (2D)`() {
        // 3×3, only the centre is opaque, the whole rest is masked.
        val pixels = IntArray(9).also { it[4] = red }
        val mask = BooleanArray(9) { it != 4 }
        val out = EdgeFill.fill(pixels, 3, 3, mask)
        assertArrayEquals(IntArray(9) { red }, out)
    }
}

class DepthLayersTest {

    @Test
    fun `depth bands map to layers, 0 = nearest`() {
        // 2×2 depth map read on a 2×2 image: one value per pixel.
        val depth = floatArrayOf(0f, 0.34f, 0.67f, 1f)
        val layers = DepthLayers.assign(2, 2, depth, depthSize = 2, layerCount = 3)
        assertArrayEquals(intArrayOf(0, 1, 2, 2), layers)
    }

    @Test
    fun `larger image samples the depth map proportionally`() {
        val depth = floatArrayOf(0f, 1f, 0f, 1f) // left column near, right column far
        val layers = DepthLayers.assign(4, 2, depth, depthSize = 2, layerCount = 2)
        assertArrayEquals(intArrayOf(0, 0, 0, 1, 0, 0, 0, 1), layers)
    }

    @Test
    fun `out of range depth is clamped`() {
        val layers = DepthLayers.assign(2, 1, floatArrayOf(-0.5f, 1.5f, 0f, 0f), depthSize = 2, layerCount = 4)
        assertArrayEquals(intArrayOf(0, 3), layers)
    }
}
