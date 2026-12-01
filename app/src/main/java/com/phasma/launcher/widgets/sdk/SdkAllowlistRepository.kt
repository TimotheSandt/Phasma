package com.phasma.launcher.widgets.sdk

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Persisted allowlist of SDK widget signing certificates (SHA-256, normalized by [SdkFingerprints]).
 * Only packages signed by one of these keys can be bound (T-39).
 */
@Singleton
class SdkAllowlistRepository @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) {
    val allowlist: Flow<Set<String>> = dataStore.data.map { it[KEY].orEmpty() }

    suspend fun current(): Set<String> = allowlist.first()

    /** Adds a fingerprint; returns false (and stores nothing) when it is malformed. */
    suspend fun allow(fingerprint: String): Boolean {
        val normalized = SdkFingerprints.normalize(fingerprint) ?: return false
        dataStore.edit { it[KEY] = it[KEY].orEmpty() + normalized }
        return true
    }

    suspend fun revoke(fingerprint: String) {
        val normalized = SdkFingerprints.normalize(fingerprint) ?: return
        dataStore.edit { it[KEY] = it[KEY].orEmpty() - normalized }
    }

    private companion object {
        val KEY = stringSetPreferencesKey("sdk_widget_allowed_sha256")
    }
}
