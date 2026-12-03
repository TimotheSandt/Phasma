package com.phasma.launcher.core.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** T-106: the "Matrice" look (surfaces, cards, typefaces) and the dot grid of its surfaces. */
class LauncherLookTest {

    private fun values(style: LauncherStyle, dotFont: Boolean) =
        LauncherThemeValues(style, 20.dp, Color.Red, dotFont = dotFont, monochromeIcons = false)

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
}
