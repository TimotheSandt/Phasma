package com.phasma.launcher.core.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** T-106: the "Matrice" look (surfaces, cards, typefaces) and the dot grid of its surfaces; T-109/T-111: the new styles and faces. */
class LauncherLookTest {

    private fun values(style: LauncherStyle, dotFont: Boolean) =
        LauncherThemeValues(style, 20.dp, Color.Red, typeface = if (dotFont) PhasmaTypeface.DOTS else PhasmaTypeface.SYSTEM, monochromeIcons = false)

    @Test
    fun `matrix surfaces are flat, dotted and near black`() {
        val matrix = values(LauncherStyle.MATRIX, dotFont = true)
        assertNull(matrix.borderColor)
        assertNull(matrix.cardBorder)
        assertNotNull(matrix.dotGridColor)
        assertEquals(LauncherThemeValues.MATRIX_CONTAINER, matrix.containerColor(blurred = true))
        assertEquals(LauncherThemeValues.MATRIX_CONTAINER, matrix.containerColor(blurred = false))
        assertTrue(matrix.containerColor(false).let { it.red < 0.1f && it.green < 0.1f && it.blue < 0.1f })
    }

    @Test
    fun `other styles keep their look, without dots`() {
        val glass = values(LauncherStyle.GLASSY, dotFont = false)
        assertNotNull(glass.borderColor)
        assertNotNull(glass.cardBorder)
        assertNull(glass.dotGridColor)
        assertNull(values(LauncherStyle.OPAQUE, dotFont = false).dotGridColor)
        assertEquals(LauncherThemeValues.OPAQUE_CONTAINER, values(LauncherStyle.OPAQUE, false).containerColor(false))
    }

    @Test
    fun `display text uses the dot face only with the dot font`() {
        val dotted = values(LauncherStyle.MATRIX, dotFont = true)
        assertEquals(PhasmaFonts.dot, dotted.displayFamily)
        assertEquals(FontWeight.Bold, dotted.displayStyle.fontWeight)
        assertEquals(PhasmaFonts.mono, dotted.captionFamily)
        val plain = values(LauncherStyle.MATRIX, dotFont = false)
        assertEquals(FontFamily.Default, plain.displayFamily)
        assertEquals(FontWeight.Light, plain.displayStyle.fontWeight)
        assertEquals(FontFamily.Default, plain.captionFamily)
    }

    @Test
    fun `dotted typography changes headings only`() {
        val base = Typography()
        val dotted = PhasmaFonts.typography(dotFont = true)
        assertEquals(PhasmaFonts.dot, dotted.headlineSmall.fontFamily)
        assertEquals(PhasmaFonts.dot, dotted.displayLarge.fontFamily)
        assertEquals(base.bodyMedium, dotted.bodyMedium)
        assertEquals(base.titleSmall, dotted.titleSmall)
        assertEquals(base, PhasmaFonts.typography(dotFont = false))
    }

    @Test
    fun `dot grid is centred with equal margins`() {
        val points = DotGrid.points(width = 30f, height = 15f, step = 7f)
        // 4 columns × 2 rows; margins (30 - 21) / 2 and (15 - 7) / 2.
        assertEquals(8, points.size)
        assertEquals(4.5f to 4f, points.first())
        assertEquals(25.5f to 11f, points.last())
    }

    @Test
    fun `dot grid is empty for a degenerate area`() {
        assertTrue(DotGrid.points(0f, 100f, 7f).isEmpty())
        assertTrue(DotGrid.points(100f, 100f, 0f).isEmpty())
        assertTrue(DotGrid.points(5f, 100f, 7f).isEmpty())
    }

    @Test
    fun `each typeface has its own display and caption faces`() {
        val faces = PhasmaTypeface.entries.map { PhasmaFonts.display(it) }
        assertEquals(faces.size, faces.toSet().size)
        assertEquals(PhasmaFonts.rounded, PhasmaFonts.display(PhasmaTypeface.ROUNDED))
        assertEquals(PhasmaFonts.serif, PhasmaFonts.display(PhasmaTypeface.SERIF))
        assertEquals(PhasmaFonts.technicalMono, PhasmaFonts.caption(PhasmaTypeface.TECHNICAL))
        assertEquals(PhasmaFonts.tight, PhasmaFonts.caption(PhasmaTypeface.SERIF))
        assertEquals(FontFamily.Default, PhasmaFonts.caption(PhasmaTypeface.SYSTEM))
        assertTrue(PhasmaFonts.capsCaptions(PhasmaTypeface.DOTS))
        assertTrue(PhasmaFonts.capsCaptions(PhasmaTypeface.TECHNICAL))
        assertFalse(PhasmaFonts.capsCaptions(PhasmaTypeface.SERIF))
    }

    @Test
    fun `typography follows the typeface, body text untouched`() {
        val base = Typography()
        val serif = PhasmaFonts.typography(PhasmaTypeface.SERIF)
        assertEquals(PhasmaFonts.serif, serif.displayLarge.fontFamily)
        assertEquals(FontWeight.Normal, serif.headlineSmall.fontWeight)
        assertEquals(base.bodyMedium, serif.bodyMedium)
        assertEquals(base, PhasmaFonts.typography(PhasmaTypeface.SYSTEM))
        assertEquals(PhasmaFonts.typography(dotFont = true), PhasmaFonts.typography(PhasmaTypeface.DOTS))
    }

    @Test
    fun `instrument draws dark ink on light surfaces, the others light`() {
        val instrument = values(LauncherStyle.INSTRUMENT, dotFont = false)
        assertTrue(instrument.containerColor(false).luminance() > 0.8f)
        assertTrue(instrument.cardColor.luminance() > 0.8f)
        assertTrue(instrument.surfaceContent.luminance() < 0.05f)
        assertTrue(instrument.cardContent.luminance() < 0.05f)
        // On the wallpaper itself, text stays light whatever the style.
        assertEquals(Color.White, instrument.contentColor)
        LauncherStyle.entries.filter { it != LauncherStyle.INSTRUMENT }.forEach {
            assertEquals(it.name, Color.White, values(it, false).surfaceContent)
            assertEquals(it.name, Color.White, values(it, false).cardContent)
        }
    }

    @Test
    fun `only glass and spectre blur the wallpaper`() {
        assertEquals(setOf(LauncherStyle.GLASSY, LauncherStyle.SPECTRE), LauncherStyle.entries.filter { it.blurs }.toSet())
        val spectre = values(LauncherStyle.SPECTRE, false)
        assertTrue(spectre.containerColor(blurred = true) != spectre.containerColor(blurred = false))
        assertNotNull(spectre.borderColor)
        assertNull(values(LauncherStyle.INDEX, false).cardBorder)
    }

    @Test
    fun `surface text keeps a readable contrast on every style`() {
        LauncherStyle.entries.forEach { style ->
            val v = values(style, false)
            // Opaque enough surfaces: WCAG AA (4.5:1) between the text and the surface over black.
            val surface = v.containerColor(blurred = false).compositeOver(Color.Black)
            val ratio = contrast(v.surfaceContent, surface)
            assertTrue("$style: $ratio", ratio >= 4.5f)
        }
    }

    @Test
    fun `widget card text keeps a readable contrast even over a white wallpaper`() {
        // The cards are never blurred: their veil alone must carry the text on a light wallpaper.
        // "Verre dépoli" and "Opaque" keep their T-71 veil (GAPS).
        LauncherStyle.entries.filter { it != LauncherStyle.GLASSY && it != LauncherStyle.OPAQUE }.forEach { style ->
            val v = values(style, false)
            val card = v.cardColor.compositeOver(Color.White)
            assertTrue("$style", contrast(v.cardContent, card) >= 4.5f)
        }
    }

    @Test
    fun `every widget look keeps its text readable over a white wallpaper`() {
        // "Verre dépoli" and "Opaque" are left out: their cards keep the black T-71 veil with white
        // text whatever the look (see the test above and GAPS).
        LauncherStyle.entries.filter { it != LauncherStyle.GLASSY && it != LauncherStyle.OPAQUE }.forEach { style ->
            WidgetCardStyle.entries.forEach { look ->
                val v = LauncherThemeValues(style, 20.dp, Color.Red, widgetStyle = look)
                listOf(true, false).forEach { blurred ->
                    val card = v.widgetCardColor(blurred).compositeOver(Color.White)
                    assertTrue("$style $look blurred=$blurred", contrast(v.cardContent, card) >= 4.5f)
                    // luminance() ignores alpha: the muted text is blended into the card first (revue #115).
                    val muted = contrast(v.cardMuted.compositeOver(card), card)
                    assertTrue("$style $look muted blurred=$blurred: $muted", muted >= 4.5f)
                }
            }
        }
    }

    @Test
    fun `instrument cards are light only as a card or a module`() {
        fun ink(look: WidgetCardStyle) = LauncherThemeValues(LauncherStyle.INSTRUMENT, 10.dp, Color.Red, widgetStyle = look).cardContent
        assertEquals(LauncherThemeValues.INSTRUMENT_INK, ink(WidgetCardStyle.CARD))
        assertEquals(LauncherThemeValues.INSTRUMENT_INK, ink(WidgetCardStyle.MODULE))
        assertEquals(Color.White, ink(WidgetCardStyle.GLASS))
        assertEquals(Color.White, ink(WidgetCardStyle.FLAT))
        assertNull(LauncherThemeValues(LauncherStyle.STRATA, 10.dp, Color.Red, widgetStyle = WidgetCardStyle.FLAT).widgetCardBorder)
    }

    private fun contrast(a: Color, b: Color): Float {
        val (hi, lo) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (hi + 0.05f) / (lo + 0.05f)
    }
}
