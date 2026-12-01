package com.phasma.launcher.widgets

import com.phasma.launcher.core.security.LegacyTokenMigration
import com.phasma.launcher.core.security.SecretStore
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Secure storage for Bearer tokens used by JSON-imported widgets.
 *
 * Tokens are referenced by name in widget JSON files (e.g., {{TOKEN_F1}}) and kept in
 * [SecretStore] (AES-256-GCM, key in the Android Keystore). They are NEVER written to JSON files,
 * the Room database, logs or error messages. The first call of each process moves the tokens of
 * the old EncryptedSharedPreferences file ([LegacyTokenMigration]). Call off the main thread.
 */
@Singleton
class TokenRepository @Inject constructor(
    private val store: SecretStore,
    private val legacyMigration: LegacyTokenMigration,
) {

    fun getToken(key: String): String? = ready().get(key)

    fun setToken(key: String, value: String) {
        ready().set(key, value)
    }

    fun removeToken(key: String) {
        ready().remove(key)
    }

    fun getAllTokenKeys(): Set<String> = ready().keys()

    /**
     * Resolve token placeholders in a string.
     * Replaces {{TOKEN_NAME}} patterns with actual token values; unknown tokens are kept.
     */
    fun resolveTokens(input: String): String = TokenPlaceholders.resolve(input, ::getToken)

    private fun ready(): SecretStore {
        legacyMigration.ensureMigrated()
        return store
    }
}
