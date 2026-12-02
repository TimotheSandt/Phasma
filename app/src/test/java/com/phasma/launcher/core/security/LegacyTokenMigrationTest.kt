package com.phasma.launcher.core.security

import com.phasma.launcher.core.security.LegacyTokenMigration.Outcome
import com.phasma.launcher.core.security.LegacyTokenMigration.Stage
import com.phasma.launcher.testing.InMemorySecretStore
import com.phasma.launcher.testing.InMemorySharedPreferences
import com.phasma.launcher.widgets.TokenRepository
import java.security.GeneralSecurityException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LegacyTokenMigrationTest {

    private val oldTokens = mapOf("TOKEN_F1" to "secret-f1", "API_KEY" to "secret-api")

    /** The old EncryptedSharedPreferences file (null tokens = no file). */
    private class FakeLegacy(var tokens: Map<String, String>?) : LegacyTokenMigration.LegacyTokenSource {
        var readError: Exception? = null
        var deleteResult = true
        var reads = 0
        override fun exists() = tokens != null
        override fun readAll(): Map<String, String> {
            reads++
            readError?.let { throw it }
            return tokens!!
        }
        override fun delete(): Boolean {
            if (deleteResult) tokens = null
            return deleteResult
        }
    }

    /** Fails the [failAt]-th write (1-based), with an error message that contains the value. */
    private class FlakyStore(private val delegate: SecretStore, var failAt: Int) : SecretStore by delegate {
        private var writes = 0
        override fun set(key: String, value: String) {
            if (++writes == failAt) throw IllegalStateException("could not write $value")
            delegate.set(key, value)
        }
    }

    private fun migration(legacy: FakeLegacy, target: SecretStore, outcomes: MutableList<Outcome> = mutableListOf()) =
        LegacyTokenMigration(legacy, target) { outcomes += it }

    private fun SecretStore.content() = keys().associateWith { get(it) }

    @Test
    fun `no old file - nothing read, nothing written`() {
        val legacy = FakeLegacy(null)
        val target = InMemorySecretStore()

        assertEquals(Outcome.NothingToMigrate, migration(legacy, target).migrate())
        assertEquals(0, legacy.reads)
        assertTrue(target.keys().isEmpty())
    }

    @Test
    fun `copies every token, then deletes the old file, then is a no-op`() {
        val legacy = FakeLegacy(oldTokens)
        val target = InMemorySecretStore()
        val migration = migration(legacy, target)

        assertEquals(Outcome.Migrated(copied = 2, kept = 0), migration.migrate())
        assertEquals(oldTokens, target.content())
        assertFalse(legacy.exists())
        assertEquals(Outcome.NothingToMigrate, migration.migrate())
        assertEquals(oldTokens, target.content())
    }

    @Test
    fun `a token already in the new store is kept (it is newer)`() {
        val target = InMemorySecretStore(mapOf("TOKEN_F1" to "newer"))

        assertEquals(Outcome.Migrated(copied = 1, kept = 1), migration(FakeLegacy(oldTokens), target).migrate())
        assertEquals("newer", target.get("TOKEN_F1"))
        assertEquals("secret-api", target.get("API_KEY"))
    }

    @Test
    fun `unreadable old file is kept and nothing is written`() {
        val legacy = FakeLegacy(oldTokens).apply { readError = GeneralSecurityException("keyset") }
        val target = InMemorySecretStore()

        assertEquals(Outcome.Failed(Stage.READ_OLD, "GeneralSecurityException"), migration(legacy, target).migrate())
        assertTrue(legacy.exists())
        assertTrue(target.keys().isEmpty())
    }

    @Test
    fun `partial write keeps the old file, the next start finishes the job`() {
        val legacy = FakeLegacy(oldTokens)
        val memory = InMemorySecretStore()
        val flaky = FlakyStore(memory, failAt = 2)

        val failed = migration(legacy, flaky).migrate()
        assertEquals(Outcome.Failed(Stage.WRITE_NEW, "IllegalStateException"), failed)
        assertFalse(failed.toString().contains("secret"))
        assertTrue(legacy.exists())
        assertEquals(1, memory.keys().size)

        flaky.failAt = 0
        assertEquals(Outcome.Migrated(copied = 1, kept = 1), migration(legacy, flaky).migrate())
        assertEquals(oldTokens, memory.content())
        assertFalse(legacy.exists())
    }

    @Test
    fun `a value that does not read back keeps the old file`() {
        val legacy = FakeLegacy(oldTokens)
        val blackHole = object : SecretStore by InMemorySecretStore() {
            override fun set(key: String, value: String) = Unit
        }

        assertEquals(Outcome.Failed(Stage.VERIFY, "2 missing"), migration(legacy, blackHole).migrate())
        assertTrue(legacy.exists())
    }

    @Test
    fun `old file not deleted - tokens are already safe, retried later`() {
        val legacy = FakeLegacy(oldTokens).apply { deleteResult = false }
        val target = InMemorySecretStore()

        assertEquals(Outcome.Failed(Stage.DELETE_OLD, "not deleted"), migration(legacy, target).migrate())
        assertEquals(oldTokens + (LegacyTokenMigration.COPIED_MARKER to "1"), target.content())

        legacy.deleteResult = true
        // The copy is already done (marker): the retry only deletes, without reading the old file.
        assertEquals(Outcome.Migrated(copied = 0, kept = 0), migration(legacy, target).migrate())
        assertEquals(1, legacy.reads)
        assertFalse(legacy.exists())
        assertEquals(oldTokens, target.content())
    }

    @Test
    fun `works against the real encrypted store`() {
        val key = softwareAesKey()
        val store = PreferencesSecretStore(InMemorySharedPreferences(), AesGcmSecretCipher { key })

        assertEquals(Outcome.Migrated(copied = 2, kept = 0), migration(FakeLegacy(oldTokens), store).migrate())
        assertEquals(oldTokens, store.content())
    }

    @Test
    fun `ensureMigrated runs once per process, even after a failure`() {
        val legacy = FakeLegacy(oldTokens).apply { readError = IllegalStateException("boom") }
        val outcomes = mutableListOf<Outcome>()
        val migration = migration(legacy, InMemorySecretStore(), outcomes)

        migration.ensureMigrated()
        migration.ensureMigrated()

        assertEquals(1, legacy.reads)
        assertEquals(listOf<Outcome>(Outcome.Failed(Stage.READ_OLD, "IllegalStateException")), outcomes)
    }

    @Test
    fun `a token removed after a failed delete of the old file does not come back`() {
        val legacy = FakeLegacy(oldTokens).apply { deleteResult = false }
        val target = InMemorySecretStore()
        assertEquals(Outcome.Failed(Stage.DELETE_OLD, "not deleted"), migration(legacy, target).migrate())

        // The user removes a token; the old file is still there at the next process start.
        TokenRepository(target, migration(legacy, target)).removeToken("API_KEY")
        legacy.deleteResult = true
        val outcomes = mutableListOf<Outcome>()
        TokenRepository(target, migration(legacy, target, outcomes)).getToken("TOKEN_F1")

        assertEquals(null, target.get("API_KEY"))
        assertEquals("secret-f1", target.get("TOKEN_F1"))
        assertFalse("old file deleted on retry", legacy.exists())
    }

    @Test
    fun `a token removed before the copy is confirmed does not come back`() {
        // Review #62 point 4: a run copied the tokens but could not confirm it (no marker), the
        // old file stays. In the next process the old file cannot be read, and the user removes
        // a token in the settings.
        val legacy = FakeLegacy(oldTokens)
        val memory = InMemorySecretStore()
        val noMarker = object : SecretStore by memory {
            override fun set(key: String, value: String) {
                if (key == LegacyTokenMigration.COPIED_MARKER) throw IllegalStateException("disk full")
                memory.set(key, value)
            }
        }
        assertEquals(Outcome.Failed(Stage.WRITE_NEW, "IllegalStateException"), migration(legacy, noMarker).migrate())

        legacy.readError = GeneralSecurityException("keystore locked")
        TokenRepository(memory, migration(legacy, memory)).removeToken("API_KEY")

        // Next start: the old file reads again.
        legacy.readError = null
        assertEquals(Outcome.Migrated(copied = 0, kept = 1), migration(legacy, memory).migrate())
        assertEquals(null, memory.get("API_KEY"))
        assertEquals("secret-f1", memory.get("TOKEN_F1"))
        assertFalse(legacy.exists())
        assertEquals("no removal marker left once the old file is gone", setOf("TOKEN_F1"), memory.keys())
    }

    @Test
    fun `token repository migrates before its first read`() {
        val store = InMemorySecretStore()
        val repo = TokenRepository(store, migration(FakeLegacy(oldTokens), store))

        assertEquals("secret-f1", repo.getToken("TOKEN_F1"))
        assertEquals(setOf("TOKEN_F1", "API_KEY"), repo.getAllTokenKeys())
    }
}
