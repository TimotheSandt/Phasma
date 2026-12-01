package com.phasma.launcher.widgets.sdk

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SdkAllowlistRepositoryTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val dataStore by lazy {
        PreferenceDataStoreFactory.create(scope = scope) { tmp.newFile("prefs.preferences_pb") }
    }
    private val repo by lazy { SdkAllowlistRepository(dataStore) }
    private val key = "ab".repeat(32)

    @After
    fun tearDown() = scope.cancel()

    @Test
    fun `empty by default`() = runBlocking {
        assertEquals(emptySet<String>(), repo.current())
    }

    @Test
    fun `stores the normalized fingerprint`() = runBlocking {
        assertTrue(repo.allow(key.chunked(2).joinToString(":")))
        assertEquals(setOf(key.uppercase()), repo.current())
    }

    @Test
    fun `malformed fingerprint is rejected and not stored`() = runBlocking {
        assertFalse(repo.allow("not a fingerprint"))
        assertEquals(emptySet<String>(), repo.current())
    }

    @Test
    fun `revoke removes it`() = runBlocking {
        repo.allow(key)
        repo.allow("CD".repeat(32))
        repo.revoke(key)
        assertEquals(setOf("CD".repeat(32)), repo.current())
    }
}
