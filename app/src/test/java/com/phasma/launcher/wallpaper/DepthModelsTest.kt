package com.phasma.launcher.wallpaper

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** T-118: Depth Anything 3 first, MiDaS as the fallback, and the tensors of both. */
class DepthModelsTest {

    private val gb = 1024L * 1024 * 1024

    @Test
    fun `depth anything is preferred unless memory is short or it failed here`() {
        assertEquals(DepthModel.DEPTH_ANYTHING_3, DepthModel.preferred(6 * gb, lowRamDevice = false, broken = emptySet()))
        assertEquals(DepthModel.MIDAS_SMALL, DepthModel.preferred(2 * gb, lowRamDevice = false, broken = emptySet()))
        assertEquals(DepthModel.MIDAS_SMALL, DepthModel.preferred(6 * gb, lowRamDevice = true, broken = emptySet()))
        assertEquals(DepthModel.MIDAS_SMALL, DepthModel.preferred(6 * gb, lowRamDevice = false, broken = setOf(DepthModel.DEPTH_ANYTHING_3)))
    }

    @Test
    fun `the best model in place runs, an earlier midas keeps working`() {
        val both = setOf(DepthModel.MIDAS_SMALL, DepthModel.DEPTH_ANYTHING_3)
        assertEquals(DepthModel.DEPTH_ANYTHING_3, DepthModel.usable(both, emptySet()))
        assertEquals(DepthModel.MIDAS_SMALL, DepthModel.usable(setOf(DepthModel.MIDAS_SMALL), emptySet()))
        assertEquals(DepthModel.MIDAS_SMALL, DepthModel.usable(both, setOf(DepthModel.DEPTH_ANYTHING_3)))
        assertNull(DepthModel.usable(setOf(DepthModel.DEPTH_ANYTHING_3), setOf(DepthModel.DEPTH_ANYTHING_3)))
    }

    @Test
    fun `a depth anything time is brought back to the midas score`() {
        assertEquals(142L, DepthModel.midasEquivalentMillis(DepthModel.DEPTH_ANYTHING_3, 1_037))
        assertEquals(500L, DepthModel.midasEquivalentMillis(DepthModel.MIDAS_SMALL, 500))
    }

    @Test
    fun `depth anything takes plain 0 to 1 channels`() {
        val out = MidasTensors.toInput(intArrayOf(0xFFFF8000.toInt()), DepthInput.UNIT)
        assertArrayEquals(floatArrayOf(1f, 128 / 255f, 0f), out, 1e-6f)
        // MiDaS keeps the ImageNet normalization.
        assertArrayEquals(MidasTensors.toNormalizedRgb(intArrayOf(0xFF102030.toInt())), MidasTensors.toInput(intArrayOf(0xFF102030.toInt()), DepthInput.IMAGENET), 0f)
    }

    @Test
    fun `depth stays the right way round, inverse depth is flipped`() {
        val raw = floatArrayOf(2f, 4f, 3f, Float.NaN)
        assertArrayEquals(floatArrayOf(0f, 1f, 0.5f, 1f), MidasTensors.toNormalizedDepth(raw, inverse = false), 1e-6f)
        assertArrayEquals(floatArrayOf(1f, 0f, 0.5f, 1f), MidasTensors.toNormalizedDepth(raw, inverse = true), 1e-6f)
    }

    @Test
    fun `a 518 output is resampled to the 256 the layers expect`() {
        val side = 518
        // Left half near (0), right half far (1).
        val map = FloatArray(side * side) { if (it % side < side / 2) 0f else 1f }
        val out = MidasTensors.resample(map, side, side)
        assertEquals(MidasTensors.OUTPUT_SIZE * MidasTensors.OUTPUT_SIZE, out.size)
        assertEquals(0f, out[0], 0f)
        assertEquals(1f, out[MidasTensors.OUTPUT_SIZE - 1], 0f)
        assertEquals(0f, out[100 * MidasTensors.OUTPUT_SIZE + 60], 0f)
        assertEquals(1f, out[100 * MidasTensors.OUTPUT_SIZE + 200], 0f)
        // A map already at size is returned as it is.
        val same = FloatArray(256 * 256) { it.toFloat() }
        assertArrayEquals(same, MidasTensors.resample(same, 256, 256), 0f)
    }

    @Test
    fun `output shapes of both models are read, others refused`() {
        assertEquals(518 to 518, DepthOutputShape.sideOf(intArrayOf(1, 518, 518, 1)))
        assertEquals(256 to 256, DepthOutputShape.sideOf(intArrayOf(1, 256, 256)))
        assertEquals(240 to 320, DepthOutputShape.sideOf(intArrayOf(1, 1, 240, 320)))
        assertNull(DepthOutputShape.sideOf(intArrayOf(1, 256, 256, 3)))
        assertNull(DepthOutputShape.sideOf(intArrayOf(2, 256, 256)))
    }

    @Test
    fun `depth anything is dropped after two failures in a row, midas never`() {
        assertEquals(false, DepthFailures.giveUp(DepthModel.DEPTH_ANYTHING_3, 1))
        assertEquals(true, DepthFailures.giveUp(DepthModel.DEPTH_ANYTHING_3, DepthFailures.STRIKES))
        assertEquals(false, DepthFailures.giveUp(DepthModel.MIDAS_SMALL, 10))
    }

    @Test
    fun `a broken mark holds only for the version of the app that wrote it`() {
        assertEquals(true, DepthFailures.stillBroken(42, 42))
        assertEquals(false, DepthFailures.stillBroken(41, 42))
        assertEquals(false, DepthFailures.stillBroken(null, 42))
    }

    @Test
    fun `attempts never followed by a success count, a crash or a kill included`() {
        assertEquals(false, DepthFailures.isBroken(DepthModel.DEPTH_ANYTHING_3, null, 42, failuresInARow = 1))
        assertEquals(true, DepthFailures.isBroken(DepthModel.DEPTH_ANYTHING_3, null, 42, failuresInARow = 2))
        assertEquals(true, DepthFailures.isBroken(DepthModel.DEPTH_ANYTHING_3, 42, 42, failuresInARow = 0))
        assertEquals(false, DepthFailures.isBroken(DepthModel.MIDAS_SMALL, null, 42, failuresInARow = 5))
    }
}
