package com.phasma.launcher.wallpaper

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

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
