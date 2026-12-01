package com.phasma.launcher.core.security

import android.content.SharedPreferences
import java.security.GeneralSecurityException
import java.security.ProviderException
import java.util.Base64

/**
 * [SecretStore] over a dedicated [SharedPreferences] file: each value is stored as
 * Base64(IV || ciphertext || tag) produced by [cipher], with the key name as associated data
 * (a value copied under another name does not decrypt). Writes use `commit()`: a normal return of
 * [set] / [remove] means the change is on disk, a failure throws and leaves the previous value.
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
        val encoded = Base64.getEncoder().encodeToString(sealed)
        writeOrRollBack(key) { putString(key, encoded) }
    }

    override fun remove(key: String) {
        writeOrRollBack(key) { remove(key) }
    }

    /**
     * Applies [change] with `commit()`. When the disk write fails, Android keeps the change in
     * memory: the previous value is put back so an unsaved secret never reads as stored, then
     * [IllegalStateException] is thrown (no key nor value in its message).
     */
    private fun writeOrRollBack(key: String, change: SharedPreferences.Editor.() -> Unit) {
        val previous = prefs.getString(key, null)
        if (prefs.edit().apply(change).commit()) return
        // apply(): the memory is restored at once; the disk already holds the previous value.
        prefs.edit().apply { if (previous == null) remove(key) else putString(key, previous) }.apply()
        throw IllegalStateException("Secret store write failed")
    }

    override fun contains(key: String): Boolean = prefs.contains(key)

    override fun keys(): Set<String> = prefs.all.keys.toSet()
}
