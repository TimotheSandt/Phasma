package com.phasma.launcher.wallpaper

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExifTransformTest {

    @Test
    fun `normal and unknown orientations change nothing`() {
        assertTrue(ExifTransform.of(1).isIdentity)
        assertTrue(ExifTransform.of(0).isIdentity)
        assertTrue(ExifTransform.of(42).isIdentity)
    }

    @Test
    fun `rotations`() {
        assertEquals(ExifTransform(false, 90), ExifTransform.of(6))
        assertEquals(ExifTransform(false, 180), ExifTransform.of(3))
        assertEquals(ExifTransform(false, 270), ExifTransform.of(8))
    }

    @Test
    fun `mirrored orientations`() {
        assertEquals(ExifTransform(true, 0), ExifTransform.of(2))
        assertEquals(ExifTransform(true, 180), ExifTransform.of(4))
        assertEquals(ExifTransform(true, 270), ExifTransform.of(5))
        assertEquals(ExifTransform(true, 90), ExifTransform.of(7))
    }
}
