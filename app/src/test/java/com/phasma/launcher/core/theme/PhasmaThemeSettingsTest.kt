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

    @Test
    fun `radius and accent never stored are the style's own`() {
        val strata = PhasmaThemeSettings.fromStored("STRATA", null, null)
        assertEquals(18, strata.cornerRadiusDp)
        assertEquals(0xFFFF7A59.toInt(), strata.accentArgb)
        assertEquals(PhasmaTypeface.ROUNDED, strata.effectiveTypeface)
        // Stored values win, "system" included.
        val chosen = PhasmaThemeSettings.fromStored("STRATA", 6, "system", typeface = "SERIF")
        assertEquals(6, chosen.cornerRadiusDp)
        assertNull(chosen.accentArgb)
        assertEquals(PhasmaTypeface.SERIF, chosen.effectiveTypeface)
    }

    @Test
    fun `the old styles keep the matrice look`() {
        listOf(LauncherStyle.MATRIX, LauncherStyle.GLASSY, LauncherStyle.OPAQUE).forEach {
            val settings = PhasmaThemeSettings.fromStored(it.name, null, null)
            assertEquals(PhasmaThemeSettings.DEFAULT_RADIUS_DP, settings.cornerRadiusDp)
            assertEquals(PhasmaThemeSettings.DEFAULT_ACCENT, settings.accentArgb)
            assertEquals(PhasmaTypeface.DOTS, settings.effectiveTypeface)
        }
    }

    @Test
    fun `dot font off means the system face unless a typeface is chosen`() {
        assertEquals(PhasmaTypeface.SYSTEM, PhasmaThemeSettings.fromStored("SPECTRE", null, null, dotFont = false).effectiveTypeface)
        assertEquals(
            PhasmaTypeface.TIGHT,
            PhasmaThemeSettings.fromStored("SPECTRE", null, null, dotFont = false, typeface = "TIGHT").effectiveTypeface,
        )
        assertNull(PhasmaTypeface.fromStored("serif"))
        PhasmaTypeface.entries.forEach { assertEquals(it, PhasmaTypeface.fromStored(it.name)) }
    }

    @Test
    fun `a screen state style brings its whole look, none keeps the settings`() {
        val mine = PhasmaThemeSettings(LauncherStyle.MATRIX, 6, null, dotFont = false, monochromeIcons = false, typeface = PhasmaTypeface.TIGHT, widgetStyle = WidgetCardStyle.FLAT)
        assertEquals(mine, mine.forState(null))
        assertEquals(mine, mine.forState(LauncherStyle.MATRIX))
        val spectre = mine.forState(LauncherStyle.SPECTRE)
        assertEquals(LauncherStyle.SPECTRE, spectre.style)
        assertEquals(26, spectre.cornerRadiusDp)
        assertEquals(0xFF9FE3FF.toInt(), spectre.accentArgb)
        assertEquals(PhasmaTypeface.SERIF, spectre.effectiveTypeface)
        assertEquals(WidgetCardStyle.GLASS, spectre.effectiveWidgetStyle)
        // The icon choice is not part of a style.
        assertEquals(false, spectre.monochromeIcons)
    }

    @Test
    fun `each style brings its icon look, the choice and a state keep theirs`() {
        // T-112: IC1 for Matrice and the T-71 styles, IC2 for Strates and Spectre, IC3 Instrument, IC5 Index.
        assertEquals(AppIconStyle.DOTS, PhasmaThemeSettings().effectiveIconStyle)
        assertEquals(AppIconStyle.LINE, PhasmaThemeSettings(LauncherStyle.STRATA).effectiveIconStyle)
        assertEquals(AppIconStyle.LINE, PhasmaThemeSettings(LauncherStyle.SPECTRE).effectiveIconStyle)
        assertEquals(AppIconStyle.TILE, PhasmaThemeSettings(LauncherStyle.INSTRUMENT).effectiveIconStyle)
        assertEquals(AppIconStyle.TEXT, PhasmaThemeSettings(LauncherStyle.INDEX).effectiveIconStyle)
        assertEquals(AppIconStyle.DOTS, PhasmaThemeSettings(LauncherStyle.OPAQUE).effectiveIconStyle)
        assertEquals(AppIconStyle.ORIGINAL, PhasmaThemeSettings(LauncherStyle.INDEX, monochromeIcons = false).effectiveIconStyle)
        assertEquals(AppIconStyle.SOFT, PhasmaThemeSettings(LauncherStyle.INDEX, monochromeIcons = false, iconStyle = AppIconStyle.SOFT).effectiveIconStyle)
        assertEquals(AppIconStyle.TILE, PhasmaThemeSettings.fromStored(null, null, null, iconStyle = "TILE").iconStyle)
        assertEquals(null, PhasmaThemeSettings.fromStored(null, null, null, iconStyle = "NEON").iconStyle)
        // A Screen State's style brings its icons unless some were chosen by hand.
        assertEquals(AppIconStyle.TILE, PhasmaThemeSettings().forState(LauncherStyle.INSTRUMENT).effectiveIconStyle)
        assertEquals(AppIconStyle.SOFT, PhasmaThemeSettings(iconStyle = AppIconStyle.SOFT).forState(LauncherStyle.INSTRUMENT).effectiveIconStyle)
    }

    @Test
    fun `each style brings its motion and transition, a choice and a state keep the rules`() {
        // T-116: MO3 + TR1 for Matrice, MO1 + TR2 Strates, MO4 + TR4 Spectre, MO1 + TR3 Instrument, MO5 + TR4 Index.
        assertEquals(MotionStyle.MATRIX, PhasmaThemeSettings().effectiveMotion)
        assertEquals(StateChangeStyle.DOTS, PhasmaThemeSettings().effectiveTransition)
        assertEquals(MotionStyle.SPRING, PhasmaThemeSettings(LauncherStyle.STRATA).effectiveMotion)
        assertEquals(StateChangeStyle.DEPTH, PhasmaThemeSettings(LauncherStyle.STRATA).effectiveTransition)
        assertEquals(MotionStyle.APPEAR, PhasmaThemeSettings(LauncherStyle.SPECTRE).effectiveMotion)
        assertEquals(StateChangeStyle.INK, PhasmaThemeSettings(LauncherStyle.INSTRUMENT).effectiveTransition)
        assertEquals(MotionStyle.SOBER, PhasmaThemeSettings(LauncherStyle.INDEX).effectiveMotion)
        assertEquals(StateChangeStyle.CROSSFADE, PhasmaThemeSettings(LauncherStyle.INDEX).effectiveTransition)
        val chosen = PhasmaThemeSettings.fromStored(null, null, null, motion = "SOBER", transition = "INK")
        assertEquals(MotionStyle.SOBER, chosen.effectiveMotion)
        assertEquals(StateChangeStyle.INK, chosen.effectiveTransition)
        assertEquals(null, PhasmaThemeSettings.fromStored(null, null, null, motion = "WOBBLE").motion)
        // A state with another style brings its own motion and transition; the same style keeps the choice.
        assertEquals(MotionStyle.APPEAR, chosen.forState(LauncherStyle.SPECTRE).effectiveMotion)
        assertEquals(StateChangeStyle.INK, chosen.forState(LauncherStyle.MATRIX).effectiveTransition)
    }
}
