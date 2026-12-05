package com.phasma.launcher.aod

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

/** T-115, VE2: the level lines of the AOD. */
class ContourLinesTest {

    @Test
    fun `each pixel belongs to the nearest layer opaque there, else the farthest`() {
        val near = intArrayOf(255, 0, 127, 128)
        val middle = intArrayOf(255, 255, 0, 0)
        val far = intArrayOf(255, 255, 255, 255)
        assertArrayEquals(intArrayOf(0, 1, 2, 0), ContourLines.layerIndex(listOf(near, middle, far), 4))
        assertArrayEquals(intArrayOf(1, 1), ContourLines.layerIndex(listOf(intArrayOf(0, 0), intArrayOf(0, 0)), 2))
    }

    @Test
    fun `a line runs along every border between two layers, nowhere else`() {
        // 4 × 3: a subject (0) in the top-left 2 × 2 corner, the background (1) elsewhere.
        val index = intArrayOf(
            0, 0, 1, 1,
            0, 0, 1, 1,
            1, 1, 1, 1,
        )
        val edges = ContourLines.edges(index, 4, 3).map { if (it) 1 else 0 }
        assertEquals(
            listOf(
                0, 1, 0, 0,
                1, 1, 0, 0,
                0, 0, 0, 0,
            ),
            edges,
        )
        assertEquals(List(6) { false }, ContourLines.edges(IntArray(6), 3, 2).toList())
    }
}
