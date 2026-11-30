package com.phasma.launcher.wallpaper

import org.junit.Assert.assertEquals
import org.junit.Test

class WallpaperSizingTest {

    @Test
    fun `small images are decoded at full size`() {
        assertEquals(1, WallpaperRepository.sampleSizeFor(1080, 1920, 2048))
        assertEquals(1, WallpaperRepository.sampleSizeFor(2048, 2048, 2048))
    }

    @Test
    fun `large photos are halved until they fit`() {
        assertEquals(2, WallpaperRepository.sampleSizeFor(4000, 3000, 2048)) // -> 2000 x 1500
        assertEquals(2, WallpaperRepository.sampleSizeFor(1080, 2400, 2048)) // -> 540 x 1200
        assertEquals(4, WallpaperRepository.sampleSizeFor(8000, 6000, 2048)) // -> 2000 x 1500
        assertEquals(8, WallpaperRepository.sampleSizeFor(12000, 9000, 2048)) // -> 1500 x 1125
    }

    @Test
    fun `front layer moves fully, deepest about half`() {
        assertEquals(1f, ParallaxController.layerFactor(0, 3), 0f)
        assertEquals(1f - 0.5f * 2 / 3, ParallaxController.layerFactor(2, 3), 1e-6f)
    }

    @Test
    fun `empty layer list does not divide by zero`() {
        assertEquals(1f, ParallaxController.layerFactor(0, 0), 0f)
    }
}
