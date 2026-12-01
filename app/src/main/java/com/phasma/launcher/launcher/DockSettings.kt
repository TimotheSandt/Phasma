package com.phasma.launcher.launcher

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import android.util.Log
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.retryWhen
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
     * the saved dock is never overwritten by the default one. The read is retried after a growing
     * delay (1 s, doubled up to 1 min), so the saved dock comes back as soon as the file is
     * readable again, without restarting the launcher.
     */
    val dock: Flow<List<ComponentKey>?> = dataStore.data
        .map<Preferences, List<ComponentKey>?> { prefs -> prefs[KEY]?.let(DockApps::decode) }
        .retryWhen { e, attempt ->
            if (e !is IOException) return@retryWhen false
            onReadError(e)
            emit(null)
            delay((READ_RETRY_MS shl attempt.coerceAtMost(6).toInt()).coerceAtMost(MAX_READ_RETRY_MS))
            true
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
    suspend fun <R> update(
        whenAbsent: () -> List<ComponentKey>,
        change: (List<ComponentKey>) -> Pair<List<ComponentKey>, R>,
    ): R {
        var outcome: Pair<List<ComponentKey>, R>? = null
        dataStore.edit { prefs ->
            val next = change(prefs[KEY]?.let(DockApps::decode) ?: whenAbsent())
            prefs[KEY] = DockApps.encode(next.first)
            outcome = next
        }
        return checkNotNull(outcome).second
    }

    private companion object {
        const val TAG = "DockSettings"
        const val READ_RETRY_MS = 1_000L
        const val MAX_READ_RETRY_MS = 60_000L
        val KEY = stringPreferencesKey("dock_apps")
    }
}
