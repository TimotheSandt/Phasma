package com.phasma.launcher.core.theme

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** T-71: the launcher theme in a real DataStore (temporary file). */
class ThemeSettingsRepositoryTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val dataStore by lazy {
        PreferenceDataStoreFactory.create(scope = scope) { tmp.newFile("prefs.preferences_pb") }
    }
    private val repository by lazy { ThemeSettingsRepository(dataStore) }

    @After
    fun tearDown() = scope.cancel()

    @Test
    fun `defaults before any change`() = runBlocking {
        val settings = repository.settings.first()
        assertEquals(PhasmaThemeSettings.DEFAULT, settings)
        // T-106: the "Matrice" look, red accent, dot font and monochrome icons.
        assertEquals(LauncherStyle.MATRIX, settings.style)
        assertEquals(20, settings.cornerRadiusDp)
        assertEquals(PhasmaThemeSettings.DEFAULT_ACCENT, settings.accentArgb)
        assertTrue(settings.dotFont)
        assertTrue(settings.monochromeIcons)
    }

    @Test
    fun `written values are read back`() = runBlocking {
        assertTrue(repository.setStyle(LauncherStyle.OPAQUE))
        assertTrue(repository.setCornerRadius(8))
        assertTrue(repository.setAccent(0xFF64B5F6.toInt()))
        assertTrue(repository.setDotFont(false))
        assertTrue(repository.setMonochromeIcons(false))
        assertEquals(PhasmaThemeSettings(LauncherStyle.OPAQUE, 8, 0xFF64B5F6.toInt(), dotFont = false, monochromeIcons = false), repository.settings.first())
    }

    @Test
    fun `a fresh repository on the same file reads the saved theme`() = runBlocking {
        repository.setStyle(LauncherStyle.OPAQUE)
        repository.setAccent(0xFFFFC107.toInt())
        val again = ThemeSettingsRepository(dataStore)
        assertEquals(LauncherStyle.OPAQUE, again.settings.first().style)
        assertEquals(0xFFFFC107.toInt(), again.settings.first().accentArgb)
    }

    @Test
    fun `radius is saved within its bounds`() = runBlocking {
        repository.setCornerRadius(500)
        assertEquals(PhasmaThemeSettings.MAX_RADIUS_DP, repository.settings.first().cornerRadiusDp)
        assertEquals(PhasmaThemeSettings.MAX_RADIUS_DP, dataStore.data.first()[intPreferencesKey("theme_corner_radius_dp")])
        repository.setCornerRadius(-3)
        assertEquals(PhasmaThemeSettings.MIN_RADIUS_DP, repository.settings.first().cornerRadiusDp)
    }

    @Test
    fun `out of range or unknown stored values are repaired on read`() = runBlocking {
        dataStore.edit {
            it[intPreferencesKey("theme_corner_radius_dp")] = 99
            it[stringPreferencesKey("theme_style")] = "NEON"
            it[stringPreferencesKey("theme_accent")] = "#XYZ"
        }
        assertEquals(PhasmaThemeSettings(LauncherStyle.MATRIX, 32, null), repository.settings.first())
    }

    @Test
    fun `system colours are stored and read back as null`() = runBlocking {
        repository.setAccent(0xFF81C784.toInt())
        repository.setAccent(null)
        assertEquals(null, repository.settings.first().accentArgb)
        assertEquals("system", dataStore.data.first()[stringPreferencesKey("theme_accent")])
    }

    @Test
    fun `reset goes back to the defaults`() = runBlocking {
        repository.setStyle(LauncherStyle.OPAQUE)
        repository.setCornerRadius(4)
        repository.setAccent(0xFFFFFFFF.toInt())
        repository.setDotFont(false)
        repository.setMonochromeIcons(false)
        assertTrue(repository.reset())
        assertEquals(PhasmaThemeSettings.DEFAULT, repository.settings.first())
    }

    @Test
    fun `choosing a style with its look brings its accent, rounding and typeface`() = runBlocking {
        repository.setCornerRadius(4)
        repository.setAccent(0xFFFFFFFF.toInt())
        repository.setTypeface(PhasmaTypeface.SERIF)
        repository.setDotFont(false)
        assertTrue(repository.setStyle(LauncherStyle.INSTRUMENT, applyLook = true))
        val settings = repository.settings.first()
        assertEquals(LauncherStyle.INSTRUMENT, settings.style)
        assertEquals(10, settings.cornerRadiusDp)
        assertEquals(0xFFFF5A1F.toInt(), settings.accentArgb)
        assertEquals(null, settings.typeface)
        assertEquals(PhasmaTypeface.TECHNICAL, settings.effectiveTypeface)
    }

    @Test
    fun `choosing the current style again keeps the hand-made choices`() = runBlocking {
        repository.setStyle(LauncherStyle.STRATA, applyLook = true)
        repository.setCornerRadius(4)
        repository.setTypeface(PhasmaTypeface.SERIF)
        assertTrue(repository.setStyle(LauncherStyle.STRATA, applyLook = true))
        val settings = repository.settings.first()
        assertEquals(4, settings.cornerRadiusDp)
        assertEquals(PhasmaTypeface.SERIF, settings.effectiveTypeface)
        // Nothing stored is the Matrice style: choosing it keeps the choices too.
        repository.reset()
        repository.setCornerRadius(6)
        repository.setStyle(LauncherStyle.MATRIX, applyLook = true)
        assertEquals(6, repository.settings.first().cornerRadiusDp)
    }

    @Test
    fun `choosing a style alone keeps the hand-made choices`() = runBlocking {
        repository.setCornerRadius(4)
        repository.setTypeface(PhasmaTypeface.TIGHT)
        repository.setStyle(LauncherStyle.STRATA)
        val settings = repository.settings.first()
        assertEquals(4, settings.cornerRadiusDp)
        assertEquals(PhasmaTypeface.TIGHT, settings.effectiveTypeface)
        // Accent never chosen: the style's own coral.
        assertEquals(0xFFFF7A59.toInt(), settings.accentArgb)
    }

    @Test
    fun `typeface is stored, and null goes back to the style's own`() = runBlocking {
        repository.setDotFont(false)
        assertEquals(PhasmaTypeface.SYSTEM, repository.settings.first().effectiveTypeface)
        repository.setTypeface(PhasmaTypeface.ROUNDED)
        assertEquals("ROUNDED", dataStore.data.first()[stringPreferencesKey("theme_typeface")])
        assertEquals(PhasmaTypeface.ROUNDED, repository.settings.first().effectiveTypeface)
        repository.setTypeface(null)
        assertEquals(PhasmaTypeface.DOTS, repository.settings.first().effectiveTypeface)
    }

    @Test
    fun `style accent removes the chosen one`() = runBlocking {
        repository.setStyle(LauncherStyle.SPECTRE)
        repository.setAccent(null)
        assertEquals(null, repository.settings.first().accentArgb)
        assertTrue(repository.useStyleAccent())
        assertEquals(0xFF9FE3FF.toInt(), repository.settings.first().accentArgb)
    }

    @Test
    fun `widget look is stored, follows the style otherwise, and a new style brings its own`() = runBlocking {
        assertEquals(WidgetCardStyle.CARD, repository.settings.first().effectiveWidgetStyle)
        repository.setStyle(LauncherStyle.SPECTRE, applyLook = true)
        assertEquals(WidgetCardStyle.GLASS, repository.settings.first().effectiveWidgetStyle)
        assertTrue(repository.setWidgetStyle(WidgetCardStyle.FLAT))
        assertEquals("FLAT", dataStore.data.first()[stringPreferencesKey("theme_widget_style")])
        assertEquals(WidgetCardStyle.FLAT, repository.settings.first().effectiveWidgetStyle)
        repository.setStyle(LauncherStyle.INSTRUMENT, applyLook = true)
        assertEquals(WidgetCardStyle.MODULE, repository.settings.first().effectiveWidgetStyle)
        repository.setWidgetStyle(WidgetCardStyle.CARD)
        repository.setWidgetStyle(null)
        assertEquals(null, repository.settings.first().widgetStyle)
        assertEquals(WidgetCardStyle.MODULE, repository.settings.first().effectiveWidgetStyle)
    }

    @Test
    fun `the icon look is saved, follows the style when none is chosen, and goes with a new style`() = runBlocking {
        // T-112: nothing chosen, the style's own (Matrice: dots).
        assertEquals(AppIconStyle.DOTS, repository.settings.first().effectiveIconStyle)
        assertTrue(repository.setIconStyle(AppIconStyle.TILE))
        assertEquals(AppIconStyle.TILE, repository.settings.first().effectiveIconStyle)
        assertTrue(repository.settings.first().monochromeIcons)
        // The apps' own colours turn the T-107 switch off.
        assertTrue(repository.setIconStyle(AppIconStyle.ORIGINAL))
        assertEquals(false, repository.settings.first().monochromeIcons)
        assertEquals(AppIconStyle.ORIGINAL, repository.settings.first().effectiveIconStyle)
        // "Celui du style".
        assertTrue(repository.setIconStyle(null))
        assertEquals(null, repository.settings.first().iconStyle)
        assertEquals(AppIconStyle.DOTS, repository.settings.first().effectiveIconStyle)
        // A new style with its look brings its icons, even after "Couleurs d'origine".
        repository.setIconStyle(AppIconStyle.ORIGINAL)
        repository.setStyle(LauncherStyle.STRATA, applyLook = true)
        assertEquals(AppIconStyle.LINE, repository.settings.first().effectiveIconStyle)
        repository.setIconStyle(AppIconStyle.SOFT)
        assertTrue(repository.reset())
        assertEquals(PhasmaThemeSettings.DEFAULT, repository.settings.first())
    }

    @Test
    fun `the T-107 switch turned off still means the apps' colours`() = runBlocking {
        repository.setMonochromeIcons(false)
        assertEquals(AppIconStyle.ORIGINAL, repository.settings.first().effectiveIconStyle)
    }

    @Test
    fun `motion and transition are saved, cleared by a new style and by reset`() = runBlocking {
        // T-116.
        assertTrue(repository.setMotion(MotionStyle.SPRING))
        assertTrue(repository.setTransition(StateChangeStyle.INK))
        assertEquals(MotionStyle.SPRING, repository.settings.first().motion)
        assertEquals(StateChangeStyle.INK, repository.settings.first().transition)
        repository.setStyle(LauncherStyle.SPECTRE, applyLook = true)
        assertEquals(null, repository.settings.first().motion)
        assertEquals(MotionStyle.APPEAR, repository.settings.first().effectiveMotion)
        repository.setTransition(StateChangeStyle.DOTS)
        repository.setMotion(null)
        assertEquals(null, repository.settings.first().motion)
        repository.reset()
        assertEquals(PhasmaThemeSettings.DEFAULT, repository.settings.first())
    }
}
