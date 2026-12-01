package com.phasma.launcher.core.security

import android.content.SharedPreferences
import java.security.GeneralSecurityException
import java.security.ProviderException
import java.util.Base64

/**
 * [SecretStore] over a dedicated [SharedPreferences] file: each value is stored as
 * Base64(IV || ciphertext || tag) produced by [cipher], with the key name as associated data
 * (a value copied under another name does not decrypt). Writes use `commit()` so a caller
 * (the legacy migration) knows the value is on disk.
 */
class PreferencesSecretStore(
    private val prefs: SharedPreferences,
    private val cipher: SecretCipher,
) : SecretStore {

    override fun get(key: String): String? {
        val stored = prefs.getString(key, null) ?: return null
        return try {
            cipher.decrypt(Base64.getDecoder().decode(stored), key.toByteArray(Charsets.UTF_8))
                .toString(Charsets.UTF_8)
        } catch (e: GeneralSecurityException) {
            null
        } catch (e: IllegalArgumentException) {
            null
        } catch (e: ProviderException) {
            null
        }
    }

    override fun set(key: String, value: String) {
        val sealed = cipher.encrypt(value.toByteArray(Charsets.UTF_8), key.toByteArray(Charsets.UTF_8))
        val written = prefs.edit().putString(key, Base64.getEncoder().encodeToString(sealed)).commit()
        check(written) { "Secret store write failed" }
    }

    override fun remove(key: String) {
        check(prefs.edit().remove(key).commit()) { "Secret store write failed" }
    }

    override fun contains(key: String): Boolean = prefs.contains(key)

    override fun keys(): Set<String> = prefs.all.keys.toSet()
}
