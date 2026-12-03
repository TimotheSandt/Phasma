package com.phasma.launcher.launcher

import com.phasma.launcher.launcher.MonochromeIcons.Look
import org.junit.Assert.assertEquals
import org.junit.Test

/** T-107: which drawing an icon gets, and where the monochrome layer is laid. */
class MonochromeIconsTest {

    @Test
    fun `glyph only when monochrome is on and the app has one`() {
        assertEquals(Look.GLYPH, MonochromeIcons.look(monochrome = true, hasGlyph = true, hasIcon = true))
        assertEquals(Look.GLYPH, MonochromeIcons.look(monochrome = true, hasGlyph = true, hasIcon = false))
        assertEquals(Look.ORIGINAL, MonochromeIcons.look(monochrome = false, hasGlyph = true, hasIcon = true))
    }

    @Test
    fun `apps without a glyph lose their colour, nothing is a placeholder`() {
        assertEquals(Look.GRAYSCALE, MonochromeIcons.look(monochrome = true, hasGlyph = false, hasIcon = true))
        assertEquals(Look.NONE, MonochromeIcons.look(monochrome = true, hasGlyph = false, hasIcon = false))
        assertEquals(Look.NONE, MonochromeIcons.look(monochrome = false, hasGlyph = false, hasIcon = false))
    }

    @Test
    fun `layer spans a quarter beyond each edge, as the system lays it`() {
        // A 72 px icon: 108 px layer, 18 px beyond each edge.
        assertEquals(listOf(-18, -18, 90, 90), MonochromeIcons.layerBounds(72, 72))
        assertEquals(listOf(-48, -24, 240, 120), MonochromeIcons.layerBounds(192, 96))
    }
}
