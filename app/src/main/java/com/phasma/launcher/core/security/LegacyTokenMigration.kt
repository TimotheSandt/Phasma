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

    fun migrate(): Outcome {
        if (!legacy.exists()) return Outcome.NothingToMigrate
        val old = try {
            legacy.readAll()
        } catch (e: Exception) {
            return Outcome.Failed(Stage.READ_OLD, e.javaClass.simpleName)
        }
        var copied = 0
        try {
            old.forEach { (key, value) ->
                if (target.get(key) == null) {
                    target.set(key, value)
                    copied++
                }
            }
        } catch (e: Exception) {
            return Outcome.Failed(Stage.WRITE_NEW, e.javaClass.simpleName)
        }
        val missing = old.keys.count { target.get(it) == null }
        if (missing > 0) return Outcome.Failed(Stage.VERIFY, "$missing missing")
        val deleted = try {
            legacy.delete()
        } catch (e: Exception) {
            return Outcome.Failed(Stage.DELETE_OLD, e.javaClass.simpleName)
        }
        if (!deleted) return Outcome.Failed(Stage.DELETE_OLD, "not deleted")
        return Outcome.Migrated(copied = copied, kept = old.size - copied)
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

    private companion object {
        const val TAG = "LegacyTokenMigration"
        const val FILE_NAME = "phasma_secure_tokens"
        /** Alias used by `MasterKeys.getOrCreate(AES256_GCM_SPEC)`. */
        const val MASTER_KEY_ALIAS = "_androidx_security_master_key_"

        fun logOutcome(outcome: Outcome) {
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
