package com.phasma.launcher.launcher

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import android.util.Log
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.io.IOException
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
    /** Reports a read error of [dock] (replaced in JVM tests, where `android.util.Log` is absent). */
    internal var onReadError: (IOException) -> Unit = { Log.w(TAG, "Dock unreadable, default dock shown", it) }

    /**
     * Saved dock, or null while it was never saved (first launch after the v0.4 update).
     * A read error (unreadable or corrupt file) is logged and also gives null: the default dock
     * is shown instead of closing the launcher. Writes then fail too (caught by the callers), so
     * the saved dock is never overwritten by the default one; it comes back on the next start.
     */
    val dock: Flow<List<ComponentKey>?> = dataStore.data
        .map<Preferences, List<ComponentKey>?> { prefs -> prefs[KEY]?.let(DockApps::decode) }
        .catch { e ->
            if (e !is IOException) throw e
            onReadError(e)
            emit(null)
        }
        .distinctUntilChanged()

    /** Saves [initial] only if no dock was ever saved: the user's own dock, even empty, is kept. */
    suspend fun seedIfAbsent(initial: List<ComponentKey>) {
        dataStore.edit { prefs -> if (prefs[KEY] == null) prefs[KEY] = DockApps.encode(initial) }
    }

    /**
     * Applies [change] to the saved dock and returns what it produced. A dock never saved starts
     * from [whenAbsent] (the default dock), in the same transaction: a change made before
     * [seedIfAbsent] ran never loses the default apps. A saved empty dock stays empty.
     */
    @Suppress("UNUSED_PARAMETER")
    suspend fun <R> update(
        whenAbsent: () -> List<ComponentKey>,
        change: (List<ComponentKey>) -> Pair<List<ComponentKey>, R>,
    ): R {
        var outcome: Pair<List<ComponentKey>, R>? = null
        dataStore.edit { prefs ->
            val next = change(prefs[KEY]?.let(DockApps::decode).orEmpty())
            prefs[KEY] = DockApps.encode(next.first)
            outcome = next
        }
        return checkNotNull(outcome).second
    }

    private companion object {
        const val TAG = "DockSettings"
        val KEY = stringPreferencesKey("dock_apps")
    }
}
