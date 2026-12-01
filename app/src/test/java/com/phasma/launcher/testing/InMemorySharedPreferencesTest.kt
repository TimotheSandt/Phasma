package com.phasma.launcher.testing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/** The fake must behave like Android's SharedPreferences where tests rely on it. */
class InMemorySharedPreferencesTest {

    @Test
    fun `putting null removes the key like Android`() {
        val prefs = InMemorySharedPreferences(mapOf("token" to "abc"))
        prefs.edit().putStringSet("set", setOf("x")).apply()

        prefs.edit().putString("token", null).putStringSet("set", null).apply()

        assertFalse(prefs.contains("token"))
        assertFalse(prefs.contains("set"))
        assertNull(prefs.getString("token", null))
        assertEquals(emptySet<String>(), prefs.all.keys)
    }

    @Test
    fun `clear runs before puts of the same editor`() {
        val prefs = InMemorySharedPreferences(mapOf("a" to "1"))
        prefs.edit().putString("b", "2").clear().apply()
        assertEquals(mapOf("b" to "2"), prefs.all)
    }
}
