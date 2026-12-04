package com.phasma.launcher.launcher

import com.phasma.launcher.core.theme.AppIconStyle
import com.phasma.launcher.launcher.AppIconLook.Content
import com.phasma.launcher.launcher.AppIconLook.Frame
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * T-107: which drawing an icon gets, and where the monochrome layer is laid. Since T-112 the
 * T-107 switch on is the "Pointillés" look (glyph on a disc, now in dots), off the apps' colours.
 */
class MonochromeIconsTest {

    private fun look(monochrome: Boolean, hasGlyph: Boolean, hasIcon: Boolean) =
        AppIconLook.of(if (monochrome) AppIconStyle.DOTS else AppIconStyle.ORIGINAL, hasGlyph, hasIcon)

    @Test
    fun `glyph only when monochrome is on and the app has one`() {
        assertEquals(AppIconLook(Frame.DISC, Content.GLYPH, dotted = true), look(monochrome = true, hasGlyph = true, hasIcon = true))
        assertEquals(AppIconLook(Frame.DISC, Content.GLYPH, dotted = true), look(monochrome = true, hasGlyph = true, hasIcon = false))
        assertEquals(Content.ORIGINAL, look(monochrome = false, hasGlyph = true, hasIcon = true).content)
    }

    @Test
    fun `apps without a glyph lose their colour, nothing is a placeholder`() {
        assertEquals(Content.GRAYSCALE, look(monochrome = true, hasGlyph = false, hasIcon = true).content)
        assertEquals(Content.PLACEHOLDER, look(monochrome = true, hasGlyph = false, hasIcon = false).content)
        assertEquals(Content.PLACEHOLDER, look(monochrome = false, hasGlyph = false, hasIcon = false).content)
    }

    @Test
    fun `layer spans a quarter beyond each edge, as the system lays it`() {
        // A 72 px icon: 108 px layer, 18 px beyond each edge.
        assertEquals(listOf(-18, -18, 90, 90), MonochromeIcons.layerBounds(72, 72))
        assertEquals(listOf(-48, -24, 240, 120), MonochromeIcons.layerBounds(192, 96))
    }
}
