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
        .map { PhasmaThemeSettings.fromStored(it[STYLE], it[RADIUS], it[ACCENT], it[DOT_FONT], it[MONO_ICONS]) }
        .distinctUntilChanged()

    suspend fun setStyle(style: LauncherStyle): Boolean = write { it[STYLE] = style.name }

    /** Saved within [PhasmaThemeSettings.MIN_RADIUS_DP]..[PhasmaThemeSettings.MAX_RADIUS_DP]. */
    suspend fun setCornerRadius(dp: Int): Boolean = write { it[RADIUS] = PhasmaThemeSettings.clampRadius(dp) }

    /** Null: the system colours. */
    suspend fun setAccent(argb: Int?): Boolean = write { it[ACCENT] = PhasmaThemeSettings.encodeAccent(argb) }

    /** Dot-matrix typeface for clocks, big numbers and titles (T-106). */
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
    }
}
