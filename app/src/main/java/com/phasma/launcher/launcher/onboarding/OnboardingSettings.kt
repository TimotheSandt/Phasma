package com.phasma.launcher.launcher.onboarding

import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Onboarding progress in DataStore (T-63): `onboarding_completed` (absent = never finished, so it
 * shows on a new install and after an update from v0.6) and `onboarding_postponed` (names of the
 * steps put off; unknown names are ignored).
 */
@Singleton
class OnboardingSettings @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) {
    val progress: Flow<OnboardingProgress> = dataStore.data.map(::read).distinctUntilChanged()

    /** Applies [transform] to the stored progress, in one edit; false if it could not be written. */
    suspend fun update(transform: (OnboardingProgress) -> OnboardingProgress): Boolean = try {
        dataStore.edit { prefs ->
            val next = transform(read(prefs))
            prefs[COMPLETED] = next.completed
            prefs[POSTPONED] = next.postponed.mapTo(HashSet()) { it.name }
        }
        true
    } catch (e: IOException) {
        Log.w(TAG, "Onboarding progress not saved", e)
        false
    }

    private fun read(prefs: Preferences) = OnboardingProgress(
        completed = prefs[COMPLETED] ?: false,
        postponed = prefs[POSTPONED].orEmpty()
            .mapNotNullTo(HashSet()) { name -> OnboardingStep.entries.firstOrNull { it.name == name } },
    )

    private companion object {
        const val TAG = "Onboarding"
        val COMPLETED = booleanPreferencesKey("onboarding_completed")
        val POSTPONED = stringSetPreferencesKey("onboarding_postponed")
    }
}
