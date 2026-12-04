package com.phasma.launcher.launcher

import androidx.compose.ui.graphics.Color
import com.phasma.launcher.core.theme.AppIconStyle
import com.phasma.launcher.launcher.AppIconLook.Content
import com.phasma.launcher.launcher.AppIconLook.Frame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** T-112: the five icon looks of Q-52 (IC1 to IC5), their initials and their softened colours. */
class AppIconLookTest {

    @Test
    fun `each look draws the glyph on its own frame`() {
        assertEquals(AppIconLook(Frame.DISC, Content.GLYPH, dotted = true), AppIconLook.of(AppIconStyle.DOTS, hasGlyph = true, hasIcon = true))
        assertEquals(AppIconLook(Frame.RING, Content.GLYPH), AppIconLook.of(AppIconStyle.LINE, hasGlyph = true, hasIcon = true))
        assertEquals(AppIconLook(Frame.TILE, Content.GLYPH), AppIconLook.of(AppIconStyle.TILE, hasGlyph = true, hasIcon = true))
        assertEquals(AppIconLook(Frame.SOFT, Content.GLYPH), AppIconLook.of(AppIconStyle.SOFT, hasGlyph = true, hasIcon = true))
        assertEquals(AppIconLook(Frame.NONE, Content.ORIGINAL), AppIconLook.of(AppIconStyle.ORIGINAL, hasGlyph = true, hasIcon = true))
    }

    @Test
    fun `without a glyph the icon stays, grey except for the softened colours`() {
        listOf(AppIconStyle.DOTS, AppIconStyle.LINE, AppIconStyle.TILE).forEach {
            assertEquals(it.name, AppIconLook(Frame.NONE, Content.GRAYSCALE), AppIconLook.of(it, hasGlyph = false, hasIcon = true))
        }
        assertEquals(AppIconLook(Frame.NONE, Content.ORIGINAL), AppIconLook.of(AppIconStyle.SOFT, hasGlyph = false, hasIcon = true))
    }

    @Test
    fun `no icon is a placeholder, except the initials that need none`() {
        AppIconStyle.entries.filter { it != AppIconStyle.TEXT }.forEach {
            assertEquals(it.name, Content.PLACEHOLDER, AppIconLook.of(it, hasGlyph = false, hasIcon = false).content)
        }
        assertEquals(Content.INITIALS, AppIconLook.of(AppIconStyle.TEXT, hasGlyph = false, hasIcon = false).content)
        assertEquals(Content.INITIALS, AppIconLook.of(AppIconStyle.TEXT, hasGlyph = true, hasIcon = true).content)
    }

    @Test
    fun `initials take two words or two letters`() {
        assertEquals("GM", AppIconLook.initials("Google Maps"))
        assertEquals("Ag", AppIconLook.initials("agenda"))
        assertEquals("Ph", AppIconLook.initials("  Photos "))
        assertEquals("WC", AppIconLook.initials("wi-fi Calling"))
        assertEquals("?", AppIconLook.initials(""))
        assertEquals("?", AppIconLook.initials("  · "))
        assertEquals("X", AppIconLook.initials("x"))
    }

    @Test
    fun `softened colours keep the hue and carry a white glyph`() {
        val colours = listOf(
            Color(0xFFFFEB3B), Color(0xFF4CAF50), Color(0xFF2196F3), Color(0xFFE91E63),
            Color.White, Color.Black, Color(0xFF808080), Color(0xFF00E5FF), Color(0xFFFF9800),
        )
        colours.forEach { c ->
            val soft = AppIconLook.softened(c)
            assertTrue("$c → $soft", AppIconLook.contrastWithWhite(soft) >= 3f)
        }
        // Blue stays blue: its strongest channel is still blue.
        val blue = AppIconLook.softened(Color(0xFF2196F3))
        assertTrue("$blue", blue.blue > blue.red && blue.blue > blue.green)
        // A grey icon gives a grey.
        val grey = AppIconLook.softened(Color(0xFF808080))
        assertTrue("$grey", abs(grey.red - grey.blue) < 0.01f)
    }
}
