package com.phasma.launcher.core.security

import android.content.SharedPreferences
import com.phasma.launcher.testing.DiskFailingSharedPreferences
import com.phasma.launcher.testing.InMemorySharedPreferences
import java.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class PreferencesSecretStoreTest {

    private val prefs = InMemorySharedPreferences()
    private val key = softwareAesKey()
    private val cipher = AesGcmSecretCipher { key }
    private val store = PreferencesSecretStore(prefs, cipher)

    @Test
    fun `set then get returns the value, stored as Base64 of IV and ciphertext`() {
        store.set("TOKEN_F1", "secret-123")

        assertEquals("secret-123", store.get("TOKEN_F1"))
        val raw = prefs.getString("TOKEN_F1", null)!!
        assertFalse(raw.contains("secret-123"))
        assertEquals(12 + "secret-123".length + 16, Base64.getDecoder().decode(raw).size)
    }

    @Test
    fun `contains, keys and remove`() {
        store.set("A", "1")
        store.set("B", "2")

        assertTrue(store.contains("A"))
        assertEquals(setOf("A", "B"), store.keys())
        store.remove("A")
        assertFalse(store.contains("A"))
        assertNull(store.get("A"))
        assertEquals(setOf("B"), store.keys())
    }

    @Test
    fun `value copied under another name, corrupted or not Base64 reads as null`() {
        store.set("A", "secret-123")
        val sealedA = prefs.getString("A", null)
        prefs.edit().putString("B", sealedA).putString("C", "not base64 !").putString("D", "AAAA").commit()

        assertNull(store.get("B"))
        assertNull(store.get("C"))
        assertNull(store.get("D"))
        assertNull(store.get("absent"))
    }

    @Test
    fun `failed disk write throws without the value in the message`() {
        val failing = PreferencesSecretStore(FailingCommitPrefs(prefs), cipher)
        try {
            failing.set("TOKEN_F1", "secret-123")
            fail("expected IllegalStateException")
        } catch (e: IllegalStateException) {
            assertFalse(e.message.orEmpty().contains("secret-123"))
        }
    }

    /** Every commit reports a failed disk write (nothing is written). */
    @Test
    fun `a value whose disk write failed does not read as stored (Android keeps it in memory)`() {
        val disk = DiskFailingSharedPreferences(failing = false)
        val store = PreferencesSecretStore(disk, cipher)
        store.set("OLD", "saved")
        disk.failing = true

        assertThrows(IllegalStateException::class.java) { store.set("NEW", "secret-123") }
        assertThrows(IllegalStateException::class.java) { store.set("OLD", "secret-456") }
        assertThrows(IllegalStateException::class.java) { store.remove("OLD") }

        assertNull(store.get("NEW"))
        assertFalse(store.contains("NEW"))
        assertEquals("saved", store.get("OLD"))
    }

    private class FailingCommitPrefs(private val delegate: SharedPreferences) : SharedPreferences by delegate {
        override fun edit(): SharedPreferences.Editor = FailingEditor(delegate.edit())

        private class FailingEditor(inner: SharedPreferences.Editor) : SharedPreferences.Editor by inner {
            override fun putString(key: String, value: String?) = this
            override fun remove(key: String) = this
            override fun commit(): Boolean = false
        }
    }
}
