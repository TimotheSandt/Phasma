package com.phasma.launcher.widgets

import android.content.SharedPreferences
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Secure storage for Bearer tokens used by JSON-imported widgets.
 *
 * Tokens are referenced by name in widget JSON files (e.g., {{TOKEN_F1}})
 * and stored in EncryptedSharedPreferences (Android Keystore-backed).
 * They are NEVER written to JSON files or the Room database.
 */
@Singleton
class TokenRepository @Inject constructor(
    private val encryptedPrefs: SharedPreferences
) {

    fun getToken(key: String): String? = encryptedPrefs.getString(key, null)

    fun setToken(key: String, value: String) {
        encryptedPrefs.edit().putString(key, value).apply()
    }

    fun removeToken(key: String) {
        encryptedPrefs.edit().remove(key).apply()
    }

    fun getAllTokenKeys(): Set<String> {
        return encryptedPrefs.all.keys
    }

    /**
     * Resolve token placeholders in a string.
     * Replaces {{TOKEN_NAME}} patterns with actual token values.
     */
    fun resolveTokens(input: String): String {
        val pattern = Regex("\\{\\{(\\w+)\\}\\}")
        return pattern.replace(input) { matchResult ->
            val tokenKey = matchResult.groupValues[1]
            getToken(tokenKey) ?: matchResult.value
        }
    }
}
