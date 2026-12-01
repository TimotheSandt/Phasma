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
 *
 * Each token is bound to the origins (`scheme://host:port`, [TokenOrigins]) it may be sent to,
 * stored next to it in [SecretStore] under a name no token can have (Q-15). A token with no
 * binding is never sent: the import asks for it again ([TokenOriginMigration] binds the old ones).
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

    /** Removes the token and its bound origins; it does not come back from the old token file. */
    fun removeToken(key: String) {
        ready().remove(key)
        ready().remove(originsEntry(key))
        legacyMigration.markRemoved(key) // never copied back from the old file (review #62)
    }

    /** Names of the stored tokens (internal entries, such as bound origins, are left out). */
    fun getAllTokenKeys(): Set<String> = ready().keys().filterTo(LinkedHashSet()) { TokenPlaceholders.isKey(it) }

    /** Origins [key] may be sent to; null if it was never bound (then it is sent nowhere). */
    fun allowedOrigins(key: String): Set<String>? =
        ready().get(originsEntry(key))?.split(ORIGIN_SEPARATOR)?.filterTo(LinkedHashSet()) { it.isNotEmpty() }

    /** Replaces the origins of [key]; an empty set removes the binding. */
    fun setAllowedOrigins(key: String, origins: Set<String>) {
        if (origins.isEmpty()) ready().remove(originsEntry(key))
        else ready().set(originsEntry(key), origins.joinToString(ORIGIN_SEPARATOR))
    }

    /** True if [key] is stored and bound to [origin]. */
    fun isAllowed(key: String, origin: String): Boolean =
        allowedOrigins(key)?.contains(origin) == true && getToken(key) != null

    /**
     * Replaces the `{{KEY}}` placeholders of [input] whose token may be sent to [origin]; the
     * others (unknown or bound elsewhere) are kept as is.
     */
    fun resolveTokensFor(input: String, origin: String): String =
        TokenPlaceholders.resolve(input) { key -> if (isAllowed(key, origin)) getToken(key) else null }

    private fun ready(): SecretStore {
        legacyMigration.ensureMigrated()
        return store
    }

    private companion object {
        /** `@` is not allowed in a token key (`\w+`): this entry can never be a token. */
        fun originsEntry(key: String) = "$key@origins"

        const val ORIGIN_SEPARATOR = "\n"
    }
}
