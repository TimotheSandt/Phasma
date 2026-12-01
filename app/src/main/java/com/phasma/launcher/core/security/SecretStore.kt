package com.phasma.launcher.core.security

/**
 * Small key/value store for secrets (widget tokens). Values are encrypted at rest; key names are
 * not secret. Implementations never put a value in a log line or an exception message.
 *
 * Calls may touch the disk and the Android Keystore: run them off the main thread.
 */
interface SecretStore {
    /** The value of [key], or null if it is absent or can no longer be decrypted. */
    fun get(key: String): String?

    /** Stores [value] under [key]; throws [IllegalStateException] if the write did not reach the disk. */
    fun set(key: String, value: String)

    fun remove(key: String)

    /** True if a value is stored under [key] (it may still fail to decrypt, see [get]). */
    fun contains(key: String): Boolean

    fun keys(): Set<String>
}
