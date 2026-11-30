package com.phasma.launcher.wallpaper

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class MidasTensorsTest {

    @Test
    fun `pixels are split into RGB and normalized with ImageNet mean and std`() {
        val white = 0xFFFFFFFF.toInt()
        val pureRed = 0xFFFF0000.toInt()
        val out = MidasTensors.toNormalizedRgb(intArrayOf(white, pureRed))

        assertEquals(6, out.size)
        assertEquals((1f - 0.485f) / 0.229f, out[0], 1e-5f)
        assertEquals((1f - 0.456f) / 0.224f, out[1], 1e-5f)
        assertEquals((1f - 0.406f) / 0.225f, out[2], 1e-5f)
        assertEquals((1f - 0.485f) / 0.229f, out[3], 1e-5f) // red channel of pure red
        assertEquals((0f - 0.456f) / 0.224f, out[4], 1e-5f)
        assertEquals((0f - 0.406f) / 0.225f, out[5], 1e-5f)
    }

    @Test
    fun `alpha channel is ignored`() {
        val opaque = MidasTensors.toNormalizedRgb(intArrayOf(0xFF336699.toInt()))
        val transparent = MidasTensors.toNormalizedRgb(intArrayOf(0x00336699))
        assertArrayEquals(opaque, transparent, 0f)
    }

    @Test
    fun `inverse depth becomes 0 for the nearest and 1 for the farthest`() {
        // MiDaS: bigger value = closer.
        val depth = MidasTensors.inverseDepthToNormalizedDepth(floatArrayOf(10f, 30f, 20f))
        assertArrayEquals(floatArrayOf(1f, 0f, 0.5f), depth, 1e-6f)
    }

    @Test
    fun `flat map carries no depth and does not divide by zero`() {
        assertArrayEquals(FloatArray(4), MidasTensors.inverseDepthToNormalizedDepth(FloatArray(4) { 7f }), 0f)
        assertArrayEquals(FloatArray(0), MidasTensors.inverseDepthToNormalizedDepth(FloatArray(0)), 0f)
    }

    @Test
    fun `flat map keeps non finite values in the background`() {
        assertArrayEquals(floatArrayOf(0f, 1f, 0f), MidasTensors.inverseDepthToNormalizedDepth(floatArrayOf(7f, Float.NaN, 7f)), 0f)
    }

    @Test
    fun `non finite values are pushed to the background`() {
        val depth = MidasTensors.inverseDepthToNormalizedDepth(floatArrayOf(0f, Float.NaN, 2f, Float.POSITIVE_INFINITY))
        assertArrayEquals(floatArrayOf(1f, 1f, 0f, 1f), depth, 1e-6f)
    }
}
