package com.phasma.launcher.wallpaper

import com.phasma.launcher.testing.unused
import org.junit.Assert.assertEquals
import org.junit.Test

/** Inpainting thresholds from the technical spec (T-23 / T-26): < 200 ms, 200–800 ms, > 800 ms. */
class GpuBenchmarkTest {

    private val benchmark = GpuBenchmark(unused())

    @Test
    fun `fast GPU gets full LaMa`() {
        assertEquals(InpaintingLevel.HIGH, benchmark.scoreToInpaintingLevel(0))
        assertEquals(InpaintingLevel.HIGH, benchmark.scoreToInpaintingLevel(199))
    }

    @Test
    fun `mid GPU gets low-resolution LaMa, bounds included`() {
        assertEquals(InpaintingLevel.LOW, benchmark.scoreToInpaintingLevel(200))
        assertEquals(InpaintingLevel.LOW, benchmark.scoreToInpaintingLevel(800))
    }

    @Test
    fun `slow GPU falls back to edge blur`() {
        assertEquals(InpaintingLevel.EDGE_BLUR, benchmark.scoreToInpaintingLevel(801))
        assertEquals(InpaintingLevel.EDGE_BLUR, benchmark.scoreToInpaintingLevel(Long.MAX_VALUE))
    }
}
