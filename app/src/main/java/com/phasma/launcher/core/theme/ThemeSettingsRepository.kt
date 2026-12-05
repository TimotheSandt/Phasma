package com.phasma.launcher.core.theme

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Launcher theme (T-71) in DataStore, [PhasmaThemeSettings.DEFAULT] until changed. Each setter
 * returns false if the write failed (disk error), the stored value then being unchanged; it never
 * throws, except [CancellationException].
 */
@Singleton
class ThemeSettingsRepository @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) {
    val settings: Flow<PhasmaThemeSettings> = dataStore.data
        .map { PhasmaThemeSettings.fromStored(it[STYLE], it[RADIUS], it[ACCENT], it[DOT_FONT], it[MONO_ICONS], it[TYPEFACE], it[WIDGET_STYLE], it[ICON_STYLE], it[MOTION], it[TRANSITION]) }
        .distinctUntilChanged()

    /**
     * With [applyLook] (T-109), the style's own accent, rounding, typeface, widget and icon looks, motion and transition replace the ones
     * chosen by hand (their stored values are removed, see [PhasmaThemeSettings.fromStored]), but
     * only when the style really changes: choosing the current style again keeps them (revue #111).
     */
    suspend fun setStyle(style: LauncherStyle, applyLook: Boolean = false): Boolean = write {
        val changed = LauncherStyle.fromStored(it[STYLE]) != style
        it[STYLE] = style.name
        if (applyLook && changed) {
            it.remove(RADIUS)
            it.remove(ACCENT)
            it.remove(TYPEFACE)
            it.remove(DOT_FONT)
            it.remove(WIDGET_STYLE)
            it.remove(ICON_STYLE)
            it.remove(MONO_ICONS)
            it.remove(MOTION)
            it.remove(TRANSITION)
        }
    }

    /**
     * Look of the app icons (T-112); null: the style's own. Keeps the "Icônes monochromes" key of
     * T-107 in step: off only for [AppIconStyle.ORIGINAL].
     */
    suspend fun setIconStyle(style: AppIconStyle?): Boolean = write {
        if (style == null) it.remove(ICON_STYLE) else it[ICON_STYLE] = style.name
        it[MONO_ICONS] = style != AppIconStyle.ORIGINAL
    }

    /** Look of the widget cards (T-112); null: the style's own. */
    suspend fun setWidgetStyle(style: WidgetCardStyle?): Boolean = write {
        if (style == null) it.remove(WIDGET_STYLE) else it[WIDGET_STYLE] = style.name
    }

    /** Motion of the launcher (T-116); null: the style's own. */
    suspend fun setMotion(motion: MotionStyle?): Boolean = write {
        if (motion == null) it.remove(MOTION) else it[MOTION] = motion.name
    }

    /** Screen State transition (T-116); null: the style's own. */
    suspend fun setTransition(transition: StateChangeStyle?): Boolean = write {
        if (transition == null) it.remove(TRANSITION) else it[TRANSITION] = transition.name
    }

    /** Saved within [PhasmaThemeSettings.MIN_RADIUS_DP]..[PhasmaThemeSettings.MAX_RADIUS_DP]. */
    suspend fun setCornerRadius(dp: Int): Boolean = write { it[RADIUS] = PhasmaThemeSettings.clampRadius(dp) }

    /** Null: the system colours. */
    suspend fun setAccent(argb: Int?): Boolean = write { it[ACCENT] = PhasmaThemeSettings.encodeAccent(argb) }

    /** The style's own accent again (T-109). */
    suspend fun useStyleAccent(): Boolean = write { it.remove(ACCENT) }

    /** Typeface of the clocks and titles (T-111); null: the style's own (and the "Police à points" switch on). */
    suspend fun setTypeface(typeface: PhasmaTypeface?): Boolean = write {
        if (typeface == null) {
            it.remove(TYPEFACE)
            it.remove(DOT_FONT)
        } else {
            it[TYPEFACE] = typeface.name
        }
    }

    /**
     * Dot-matrix typeface for clocks, big numbers and titles (T-106). The settings now write
     * [setTypeface] (T-111); this key is still read (a stored "off" means the system face).
     */
    suspend fun setDotFont(enabled: Boolean): Boolean = write { it[DOT_FONT] = enabled }

    /** App icons in one colour (T-107). */
    suspend fun setMonochromeIcons(enabled: Boolean): Boolean = write { it[MONO_ICONS] = enabled }

    /** Back to [PhasmaThemeSettings.DEFAULT] (the "Matrice" look since T-106). */
    suspend fun reset(): Boolean = write {
        it.remove(STYLE)
        it.remove(RADIUS)
        it.remove(ACCENT)
        it.remove(DOT_FONT)
        it.remove(MONO_ICONS)
        it.remove(TYPEFACE)
        it.remove(WIDGET_STYLE)
        it.remove(ICON_STYLE)
        it.remove(MOTION)
        it.remove(TRANSITION)
    }

    private suspend fun write(change: (MutablePreferences) -> Unit): Boolean = try {
        dataStore.edit(change)
        true
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        false
    }

    private companion object {
        val STYLE = stringPreferencesKey("theme_style")
        val RADIUS = intPreferencesKey("theme_corner_radius_dp")
        val ACCENT = stringPreferencesKey("theme_accent")
        val DOT_FONT = booleanPreferencesKey("theme_dot_font")
        val MONO_ICONS = booleanPreferencesKey("theme_monochrome_icons")
        val TYPEFACE = stringPreferencesKey("theme_typeface")
        val WIDGET_STYLE = stringPreferencesKey("theme_widget_style")
        val ICON_STYLE = stringPreferencesKey("theme_icon_style")
        val MOTION = stringPreferencesKey("theme_motion")
        val TRANSITION = stringPreferencesKey("theme_state_transition")
    }
}
