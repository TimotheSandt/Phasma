package com.phasma.launcher.wallpaper

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** T-127 (review #150): a recut never removes the layers in use before the new ones are published. */
class DepthOutputsTest {

    private val tag = DepthOutputs.recutTag(1_700_000_000_000)

    @Test
    fun `a first cut keeps the names it always had`() {
        assertEquals("depth_7.bin", DepthOutputs.depthName(7))
        assertEquals("wallpaper_7_layer_2.png", DepthOutputs.layerName(7, 2))
    }

    @Test
    fun `a recut writes beside the layers in use`() {
        assertEquals("depth_7_r1700000000000.bin", DepthOutputs.depthName(7, tag))
        assertEquals("wallpaper_7_layer_0_r1700000000000.png", DepthOutputs.layerName(7, 0, tag))
    }

    @Test
    fun `a failed recut removes only its own files`() {
        assertTrue(DepthOutputs.belongsTo(DepthOutputs.layerName(7, 0, tag), 7, tag))
        assertTrue(DepthOutputs.belongsTo(DepthOutputs.depthName(7, tag), 7, tag))
        assertFalse(DepthOutputs.belongsTo(DepthOutputs.layerName(7, 0), 7, tag))
        assertFalse(DepthOutputs.belongsTo(DepthOutputs.depthName(7), 7, tag))
        assertFalse(DepthOutputs.belongsTo(DepthOutputs.layerName(7, 0, "_r1"), 7, tag))
    }

    @Test
    fun `all the outputs of a wallpaper, never those of another`() {
        listOf(DepthOutputs.depthName(1), DepthOutputs.layerName(1, 3), DepthOutputs.layerName(1, 0, tag), DepthOutputs.depthName(1, tag))
            .forEach { assertTrue(it, DepthOutputs.belongsTo(it, 1)) }
        listOf(DepthOutputs.depthName(12), DepthOutputs.layerName(12, 0), DepthOutputs.depthName(12, tag), "wallpaper_1700.jpg")
            .forEach { assertFalse(it, DepthOutputs.belongsTo(it, 1)) }
    }

    @Test
    fun `a published recut deletes only what it no longer uses`() {
        val old = listOf("/w/depth_7.bin", "/w/wallpaper_7_layer_0.png", "/w/wallpaper_7_layer_1.png")
        val new = listOf("/w/depth_7_r1.bin", "/w/wallpaper_7_layer_0_r1.png", "/w/wallpaper_7_layer_1.png")
        assertEquals(listOf("/w/depth_7.bin", "/w/wallpaper_7_layer_0.png"), DepthOutputs.replaced(old, new))
    }
}
