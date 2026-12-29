package com.phasma.launcher.wallpaper

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

/** T-127, review #151: LaMa's memory is released even when a layer fails. */
class LayerFillTest {

    private val source = intArrayOf(1, 2, 3, 4)
    private val layerOf = intArrayOf(0, 1, 1, 0)

    @Test
    fun `each layer keeps its own pixels and fills only what nearer layers hide`() {
        var releases = 0
        val filled = mutableListOf<BooleanArray>()
        val layers = DepthLayers.fillLayers(source, layerOf, 2, fill = { pixels, hidden ->
            filled += hidden
            IntArray(pixels.size) { i -> if (hidden[i]) 9 else pixels[i] }
        }, release = { releases++ }) { it }
        // The front layer has nothing hidden: it is not filled.
        assertArrayEquals(intArrayOf(1, 0, 0, 4), layers[0])
        assertArrayEquals(intArrayOf(9, 2, 3, 9), layers[1])
        assertEquals(1, filled.size)
        assertEquals(1, releases)
    }

    @Test
    fun `a failing fill still releases`() {
        var releases = 0
        assertThrows(IllegalStateException::class.java) {
            DepthLayers.fillLayers(source, layerOf, 2, fill = { _, _ -> error("out of memory") }, release = { releases++ }) { it }
        }
        assertEquals(1, releases)
    }
}
