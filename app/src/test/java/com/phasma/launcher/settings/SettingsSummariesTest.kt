package com.phasma.launcher.settings

import com.phasma.launcher.core.theme.AodLayout
import com.phasma.launcher.core.theme.LauncherStyle
import com.phasma.launcher.core.theme.LockLayout
import com.phasma.launcher.core.theme.MotionStyle
import com.phasma.launcher.core.theme.PhasmaThemeSettings
import com.phasma.launcher.lockscreen.LockScreenMode
import org.junit.Assert.assertEquals
import org.junit.Test

/** T-115, RE1: the summaries of the settings groups. */
class SettingsSummariesTest {

    @Test
    fun `seven groups then about, in the order of the screen`() {
        assertEquals(
            listOf("Apparence", "Accueil", "Fond d'écran", "Widgets et comptes", "Screen States", "Verrouillage et AOD", "Son par application", "À propos"),
            SettingsGroup.entries.map { it.title },
        )
    }

    @Test
    fun `appearance names the style, the face, the icons and the motion actually used`() {
        assertEquals("Strates · Arrondie (Unbounded) · Trait fin · Ressort", SettingsSummaries.appearance(PhasmaThemeSettings(LauncherStyle.STRATA)))
        assertEquals(
            "Strates · Arrondie (Unbounded) · Trait fin · Sobre",
            SettingsSummaries.appearance(PhasmaThemeSettings(LauncherStyle.STRATA, motion = MotionStyle.SOBER)),
        )
    }

    @Test
    fun `home, wallpaper, widgets, states and lock say what is set`() {
        assertEquals("Index en grands mots · tiroir : liste de A à Z", SettingsSummaries.home("Index en grands mots", "Liste de A à Z"))
        assertEquals("Disposition, dossiers, tiroir", SettingsSummaries.home(null, null))
        assertEquals("Profondeur 3D prête · parallax activé", SettingsSummaries.wallpaper(true, null, true))
        assertEquals("Profondeur 3D : 42 % · parallax coupé", SettingsSummaries.wallpaper(false, 42, false))
        assertEquals("Sans profondeur 3D · parallax activé", SettingsSummaries.wallpaper(false, null, true))
        assertEquals("2 tokens · F1 TV, Health Connect", SettingsSummaries.widgets(2))
        assertEquals("Aucun token · F1 TV, Health Connect", SettingsSummaries.widgets(0))
        assertEquals("1 état", SettingsSummaries.states(1))
        assertEquals("Aucun état", SettingsSummaries.states(0))
        assertEquals("Écran plein", SettingsSummaries.lock(LockScreenMode.ACTIVITY))
        assertEquals(
            "Superposition · horloge derrière le sujet · AOD : courbes de niveau",
            SettingsSummaries.lock(LockScreenMode.OVERLAY, LockLayout.BEHIND_SUBJECT, AodLayout.CONTOURS),
        )
    }
}
