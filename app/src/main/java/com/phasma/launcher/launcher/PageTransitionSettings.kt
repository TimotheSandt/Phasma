package com.phasma.launcher.launcher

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

/** Transition between home pages (T-16), kept in DataStore; [PageTransition.DEFAULT] until changed. */
@Singleton
class PageTransitionSettings @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) {
    val transition: Flow<PageTransition> = dataStore.data
        .map { PageTransition.fromStored(it[KEY]) }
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
        val KEY = stringPreferencesKey("home_page_transition")
    }
}
