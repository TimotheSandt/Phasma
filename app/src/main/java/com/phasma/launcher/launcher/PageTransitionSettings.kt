package com.phasma.launcher.launcher

import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.retryWhen
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/** Transition between home pages (T-16), kept in DataStore; [PageTransition.DEFAULT] until changed. */
@Singleton
class PageTransitionSettings @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) {
    /** Reports a read error of [transition] (replaced in JVM tests, where `android.util.Log` is absent). */
    internal var onReadError: (IOException) -> Unit = { Log.w(TAG, "Transition unreadable, default shown", it) }

    /**
     * Stored transition. A read error (unreadable or corrupt file) is logged and gives
     * [PageTransition.DEFAULT] instead of closing the launcher; the read is retried after a growing
     * delay (1 s, doubled up to 1 min), like [DockSettings.dock]. Other errors are thrown.
     */
    val transition: Flow<PageTransition> = dataStore.data
        .map { PageTransition.fromStored(it[KEY]) }
        .retryWhen { e, attempt ->
            if (e !is IOException) return@retryWhen false
            onReadError(e)
            emit(PageTransition.DEFAULT)
            delay((READ_RETRY_MS shl attempt.coerceAtMost(6).toInt()).coerceAtMost(MAX_READ_RETRY_MS))
            true
        }
        .distinctUntilChanged()

    /**
     * Saves [transition]; false if the write failed (disk error), in which case the stored choice
     * is unchanged. Never throws, except [CancellationException].
     */
    suspend fun setTransition(transition: PageTransition): Boolean = try {
        dataStore.edit { it[KEY] = transition.name }
        true
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        false // reported to the user by the settings screen (SettingsViewModel)
    }

    private companion object {
        const val TAG = "PageTransition"
        const val READ_RETRY_MS = 1_000L
        const val MAX_READ_RETRY_MS = 60_000L
        val KEY = stringPreferencesKey("home_page_transition")
    }
}
