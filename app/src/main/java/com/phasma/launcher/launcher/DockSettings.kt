package com.phasma.launcher.launcher

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Apps of the dock (T-05, Q-23), kept in DataStore as an ordered list of ComponentName
 * ([DockApps.encode]); no Room table. Every change is one atomic `edit`, so two changes never
 * lose each other.
 */
@Singleton
class DockSettings @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) {
    /** Saved dock, or null while it was never saved (first launch after the v0.4 update). */
    val dock: Flow<List<ComponentKey>?> = dataStore.data
        .map { prefs -> prefs[KEY]?.let(DockApps::decode) }
        .distinctUntilChanged()

    /** Saves [initial] only if no dock was ever saved: the user's own dock, even empty, is kept. */
    suspend fun seedIfAbsent(initial: List<ComponentKey>) {
        dataStore.edit { prefs -> if (prefs[KEY] == null) prefs[KEY] = DockApps.encode(initial) }
    }

    /** Applies [change] to the saved dock (empty if never saved) and returns what it produced. */
    suspend fun <R> update(change: (List<ComponentKey>) -> Pair<List<ComponentKey>, R>): R {
        var outcome: Pair<List<ComponentKey>, R>? = null
        dataStore.edit { prefs ->
            val next = change(prefs[KEY]?.let(DockApps::decode).orEmpty())
            prefs[KEY] = DockApps.encode(next.first)
            outcome = next
        }
        return checkNotNull(outcome).second
    }

    private companion object {
        val KEY = stringPreferencesKey("dock_apps")
    }
}
