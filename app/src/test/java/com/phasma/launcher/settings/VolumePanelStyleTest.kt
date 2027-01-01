package com.phasma.launcher.settings

import com.phasma.launcher.core.theme.LauncherStyle
import com.phasma.launcher.core.theme.PhasmaThemeSettings
import com.phasma.launcher.core.theme.PhasmaTypeface
import com.phasma.volume.style.Apparence
import com.phasma.volume.style.PoliceStyle
import com.phasma.volume.style.StylePhasma
import org.junit.Assert.assertEquals
import org.junit.Test

/** T-144: the styles of `:volume` are the launcher's, one for one. */
class VolumePanelStyleTest {

    @Test
    fun `each launcher style exists in the volume panel with the same look`() {
        assertEquals(LauncherStyle.entries.map { it.name to it.label }, StylePhasma.entries.map { it.name to it.nom })
        LauncherStyle.entries.forEach { style ->
            val settings = PhasmaThemeSettings.fromStored(style.name, null, null)
            assertEquals(Apparence(StylePhasma.valueOf(style.name)), VolumePanelStyle.of(settings, systemAccent = 0))
        }
    }

    @Test
    fun `each typeface exists in the volume panel`() {
        assertEquals(PhasmaTypeface.entries.map { it.name }, PoliceStyle.entries.map { it.name })
    }

    @Test
    fun `the choices made by hand follow`() {
        val settings = PhasmaThemeSettings(LauncherStyle.INDEX, cornerRadiusDp = 4, accentArgb = null, typeface = PhasmaTypeface.SYSTEM)
        assertEquals(Apparence(StylePhasma.INDEX, 7, 4, PoliceStyle.SYSTEM), VolumePanelStyle.of(settings, systemAccent = 7))
    }
}
