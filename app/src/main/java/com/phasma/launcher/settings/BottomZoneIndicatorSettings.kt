package com.phasma.launcher.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Indicator of the bottom zone (T-68, spec 01 §2.6): a handle at the bottom of the home while a
 * Screen State is active; a tap on it opens the state's menu (Q-31).
 */
enum class BottomZoneIndicator(val label: String, val description: String) {
    VISIBLE("Visible", "Une barre colorée, bien visible"),
    MINIMAL("Minimal", "Un trait fin et discret"),
    HIDDEN("Masqué", "Rien ; le menu reste sur la page de l'état");

    companion object {
        val DEFAULT = VISIBLE

        /** Stored name to value; unknown or missing → [DEFAULT]. */
        fun fromStored(name: String?): BottomZoneIndicator = entries.firstOrNull { it.name == name } ?: DEFAULT

        /**
         * Whether the indicator is drawn: a Screen State is active, the mode is not [HIDDEN], and
         * neither the edit mode (its bar takes the bottom) nor the drawer is shown.
         */
        fun isShown(mode: BottomZoneIndicator, screenStateActive: Boolean, editing: Boolean, drawerOpen: Boolean): Boolean =
            mode != HIDDEN && screenStateActive && !editing && !drawerOpen
    }
}

/** [BottomZoneIndicator] in DataStore, [BottomZoneIndicator.DEFAULT] until changed. */
@Singleton
class BottomZoneIndicatorSettings @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) {
    val mode: Flow<BottomZoneIndicator> = dataStore.data
        .map { BottomZoneIndicator.fromStored(it[KEY]) }
        .distinctUntilChanged()

    /** False if the write failed (the stored mode is unchanged); never throws, except [CancellationException]. */
    suspend fun setMode(mode: BottomZoneIndicator): Boolean = try {
        dataStore.edit { it[KEY] = mode.name }
        true
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        false
    }

    private companion object {
        val KEY = stringPreferencesKey("home_bottom_zone_indicator")
    }
}
