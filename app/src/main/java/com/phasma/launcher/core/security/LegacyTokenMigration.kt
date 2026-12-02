package com.phasma.launcher.core.security

import android.content.Context
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.security.KeyStore
import javax.inject.Inject
import javax.inject.Singleton

/**
 * One-time move of the widget tokens from the old `EncryptedSharedPreferences` file
 * (`phasma_secure_tokens`, androidx `security-crypto`, deprecated) into [SecretStore].
 *
 * This file is the only place allowed to use `security-crypto`. Rules:
 * - idempotent: an entry already readable in the new store is kept (it is newer), the others are
 *   copied; running again after a success finds no old file and does nothing;
 * - no token lost: the old file is deleted only once every old key reads back from the new store;
 *   on any failure the old file stays and the next process start tries again;
 * - no token back: once every old key is in the new store, a durable marker ([COPIED_MARKER], in
 *   the new store) says so; while the old file survives a failed delete, later runs only retry
 *   the delete and never copy again, so a token removed meanwhile stays removed;
 * - no removed token back: while the old file exists, a token the user removes leaves a removal
 *   marker ([markRemoved], in the new store) and is never copied again; the markers go with the
 *   old file (review #62);
 * - no value ever reaches a log or an [Outcome] (only counts and the failed stage).
 */
@Singleton
class LegacyTokenMigration internal constructor(
    private val legacy: LegacyTokenSource,
    private val target: SecretStore,
    private val report: (Outcome) -> Unit,
) {

    @Inject
    constructor(@ApplicationContext context: Context, target: SecretStore) :
        this(EncryptedPrefsSource(context), target, ::logOutcome)

    sealed interface Outcome {
        data object NothingToMigrate : Outcome
        data class Migrated(val copied: Int, val kept: Int) : Outcome
        data class Failed(val stage: Stage, val errorType: String) : Outcome
    }

    enum class Stage { READ_OLD, WRITE_NEW, VERIFY, DELETE_OLD }

    @Volatile private var attempted = false

    /** Runs [migrate] once per process (callers block until it is done); later calls return at once. */
    fun ensureMigrated() {
        if (attempted) return
        synchronized(this) {
            if (attempted) return
            report(migrate())
            attempted = true
        }
    }

    /**
     * Called when the user removes [key] (`TokenRepository.removeToken`): while the old file
     * exists, the key is marked so that a later copy does not bring it back. Never throws.
     */
    fun markRemoved(key: String) {
        runCatching { if (legacy.exists()) target.set(removedMarker(key), "1") }
    }

    fun migrate(): Outcome {
        if (!legacy.exists()) return Outcome.NothingToMigrate
        if (target.contains(COPIED_MARKER)) return deleteOld(copied = 0, kept = 0)
        val old = try {
            legacy.readAll()
        } catch (e: Exception) {
            return Outcome.Failed(Stage.READ_OLD, e.javaClass.simpleName)
        }
        val removed = old.keys.filterTo(HashSet()) { target.contains(removedMarker(it)) }
        val toKeep = old.filterKeys { it !in removed }
        var copied = 0
        try {
            toKeep.forEach { (key, value) ->
                if (target.get(key) == null) {
                    target.set(key, value)
                    copied++
                }
            }
        } catch (e: Exception) {
            return Outcome.Failed(Stage.WRITE_NEW, e.javaClass.simpleName)
        }
        val missing = toKeep.keys.count { target.get(it) == null }
        if (missing > 0) return Outcome.Failed(Stage.VERIFY, "$missing missing")
        try {
            target.set(COPIED_MARKER, "1")
        } catch (e: Exception) {
            return Outcome.Failed(Stage.WRITE_NEW, e.javaClass.simpleName)
        }
        return deleteOld(copied = copied, kept = toKeep.size - copied)
    }

    private fun deleteOld(copied: Int, kept: Int): Outcome {
        val deleted = try {
            legacy.delete()
        } catch (e: Exception) {
            return Outcome.Failed(Stage.DELETE_OLD, e.javaClass.simpleName)
        }
        if (!deleted) return Outcome.Failed(Stage.DELETE_OLD, "not deleted")
        // The old file is gone: the markers have nothing left to protect (a leftover one is harmless).
        runCatching {
            target.remove(COPIED_MARKER)
            target.keys().filter { it.startsWith(REMOVED_PREFIX) }.forEach(target::remove)
        }
        return Outcome.Migrated(copied = copied, kept = kept)
    }

    /** The old store, behind an interface so the rules above are tested on the JVM. */
    internal interface LegacyTokenSource {
        fun exists(): Boolean
        fun readAll(): Map<String, String>
        /** Deletes the old file; true if it is gone. */
        fun delete(): Boolean
    }

    private class EncryptedPrefsSource(private val context: Context) : LegacyTokenSource {

        private val sharedPrefsDir: File
            get() = File(context.dataDir, "shared_prefs")

        override fun exists(): Boolean = legacyPrefsExist(sharedPrefsDir, FILE_NAME)

        // security-crypto is deprecated: only read here, to migrate. Fully qualified names (no
        // import) so the suppression covers every use.
        @Suppress("DEPRECATION")
        override fun readAll(): Map<String, String> {
            val prefs = androidx.security.crypto.EncryptedSharedPreferences.create(
                FILE_NAME,
                androidx.security.crypto.MasterKeys.getOrCreate(androidx.security.crypto.MasterKeys.AES256_GCM_SPEC),
                context,
                androidx.security.crypto.EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                androidx.security.crypto.EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
            return prefs.all.mapNotNull { (key, value) -> (value as? String)?.let { key to it } }.toMap()
        }

        override fun delete(): Boolean {
            val gone = context.deleteSharedPreferences(FILE_NAME) || !legacyPrefsExist(sharedPrefsDir, FILE_NAME)
            if (gone) {
                // The old master key served only this file; failing to remove it loses nothing.
                runCatching {
                    KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(MASTER_KEY_ALIAS)
                }
            }
            return gone
        }
    }

    internal companion object {
        /**
         * Entry of the new store set once every old token is copied. `@` cannot appear in a token
         * key (`\w+`), so it is never taken for a token (`TokenRepository.getAllTokenKeys`).
         */
        const val COPIED_MARKER = "@legacy_tokens_copied"

        /** Prefix of the removal markers ([markRemoved]); `@` keeps them from being taken for tokens. */
        const val REMOVED_PREFIX = "@legacy_removed:"

        fun removedMarker(key: String) = REMOVED_PREFIX + key

        private const val TAG = "LegacyTokenMigration"
        private const val FILE_NAME = "phasma_secure_tokens"
        /** Alias used by `MasterKeys.getOrCreate(AES256_GCM_SPEC)`. */
        private const val MASTER_KEY_ALIAS = "_androidx_security_master_key_"

        private fun logOutcome(outcome: Outcome) {
            when (outcome) {
                is Outcome.Failed ->
                    Log.w(TAG, "Token migration failed at ${outcome.stage} (${outcome.errorType}); retried at next start")
                is Outcome.Migrated -> Log.i(TAG, "Token migration done: ${outcome.copied} copied, ${outcome.kept} kept")
                Outcome.NothingToMigrate -> Unit
            }
        }
    }
}

/**
 * True if preferences file [name] exists in [sharedPrefsDir], or only its `.bak` backup: Android
 * leaves just the backup after a failed or interrupted write, and restores it when the file is opened.
 */
internal fun legacyPrefsExist(sharedPrefsDir: File, name: String): Boolean =
    File(sharedPrefsDir, "$name.xml").exists() || File(sharedPrefsDir, "$name.xml.bak").exists()
