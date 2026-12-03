package com.phasma.launcher.core.theme

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** T-71: theme serialisation, bounds, and the placement of the blurred backdrop. */
class PhasmaThemeSettingsTest {

    @Test
    fun `accent round trips through its stored form`() {
        listOf(0xFFBB86FC.toInt(), 0xFFFFFFFF.toInt(), 0x80000000.toInt(), 0).forEach { argb ->
            assertEquals(argb, PhasmaThemeSettings.decodeAccent(PhasmaThemeSettings.encodeAccent(argb)))
        }
        assertEquals("#FFBB86FC", PhasmaThemeSettings.encodeAccent(0xFFBB86FC.toInt()))
        assertEquals("system", PhasmaThemeSettings.encodeAccent(null))
        assertNull(PhasmaThemeSettings.decodeAccent("system"))
    }

    @Test
    fun `an accent never stored is the red of the Matrice look`() {
        assertEquals(PhasmaThemeSettings.DEFAULT_ACCENT, PhasmaThemeSettings.decodeAccent(null))
        assertEquals(PhasmaThemeSettings.DEFAULT_ACCENT, PhasmaThemeSettings.DEFAULT.accentArgb)
        assertEquals(PhasmaThemeSettings.DEFAULT_ACCENT, ThemeAccents.presets.first().second)
    }

    @Test
    fun `unreadable accents mean the system colours`() {
        listOf("", "#", "#FFF", "#GG112233", "FFBB86FC", "#FFBB86FC00").forEach {
            assertNull(it, PhasmaThemeSettings.decodeAccent(it))
        }
    }

    @Test
    fun `style names round trip, unknown ones fall back`() {
        LauncherStyle.entries.forEach { assertEquals(it, LauncherStyle.fromStored(it.name)) }
        assertEquals(LauncherStyle.MATRIX, LauncherStyle.fromStored(null))
        assertEquals(LauncherStyle.MATRIX, LauncherStyle.fromStored("glassy"))
    }

    @Test
    fun `dot font and monochrome icons are on unless stored off`() {
        val none = PhasmaThemeSettings.fromStored(null, null, null)
        assertEquals(true, none.dotFont)
        assertEquals(true, none.monochromeIcons)
        val off = PhasmaThemeSettings.fromStored(null, null, null, dotFont = false, monochromeIcons = false)
        assertEquals(false, off.dotFont)
        assertEquals(false, off.monochromeIcons)
    }

    @Test
    fun `radius bounds`() {
        assertEquals(0, PhasmaThemeSettings.clampRadius(-1))
        assertEquals(0, PhasmaThemeSettings.clampRadius(0))
        assertEquals(17, PhasmaThemeSettings.clampRadius(17))
        assertEquals(32, PhasmaThemeSettings.clampRadius(32))
        assertEquals(32, PhasmaThemeSettings.clampRadius(33))
        assertEquals(20, PhasmaThemeSettings.fromStored(null, null, null).cornerRadiusDp)
    }

    @Test
    fun `crop covers the area, centred, keeping the ratio`() {
        // Landscape image on a portrait screen: height fits, width overflows on both sides.
        val (offset, size) = BackdropGeometry.crop(400, 200, 1000f, 2000f)
        assertEquals(IntSize(4000, 2000), size)
        assertEquals(IntOffset(-1500, 0), offset)
        // Same ratio: exact fit.
        assertEquals(IntOffset.Zero to IntSize(1080, 1920), BackdropGeometry.crop(540, 960, 1080f, 1920f))
        // Empty image: nothing drawn.
        assertEquals(IntOffset.Zero to IntSize.Zero, BackdropGeometry.crop(0, 10, 100f, 100f))
    }

    @Test
    fun `backdrop origin is relative to the surface`() {
        val origin = BackdropGeometry.origin(Rect(0f, 0f, 1000f, 2000f), IntOffset(-1500, 0), Offset(40f, 1800f))
        assertEquals(Offset(-1540f, -1800f), origin)
    }
}
