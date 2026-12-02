package com.phasma.launcher.launcher

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException

/** T-16: the page transition is kept in DataStore. */
class PageTransitionSettingsTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val dataStore by lazy {
        PreferenceDataStoreFactory.create(scope = scope) { tmp.newFile("prefs.preferences_pb") }
    }
    private val settings by lazy { PageTransitionSettings(dataStore) }

    @After
    fun tearDown() = scope.cancel()

    @Test
    fun `slide until the user changes it`() = runBlocking {
        assertEquals(PageTransition.SLIDE, settings.transition.first())
    }

    @Test
    fun `choice is saved and read back`() = runBlocking {
        assertTrue(settings.setTransition(PageTransition.DEPTH))
        assertEquals(PageTransition.DEPTH, settings.transition.first())
        settings.setTransition(PageTransition.FADE)
        assertEquals(PageTransition.FADE, settings.transition.first())
    }

    @Test
    fun `a failed write is reported, never thrown, and keeps the stored choice`() = runBlocking {
        settings.setTransition(PageTransition.FADE)
        val failing = object : DataStore<Preferences> {
            override val data: Flow<Preferences> = dataStore.data
            override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
                throw IOException("disk full")
        }
        val broken = PageTransitionSettings(failing)
        assertFalse(broken.setTransition(PageTransition.DEPTH))
        assertEquals(PageTransition.FADE, broken.transition.first())
    }

    @Test
    fun `cancellation is not swallowed`() {
        val cancelling = object : DataStore<Preferences> {
            override val data: Flow<Preferences> = dataStore.data
            override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
                throw CancellationException("cancelled")
        }
        assertThrows(CancellationException::class.java) {
            runBlocking { PageTransitionSettings(cancelling).setTransition(PageTransition.DEPTH) }
        }
    }

    @Test
    fun `unknown stored value falls back to slide`() = runBlocking {
        dataStore.edit { it[stringPreferencesKey("home_page_transition")] = "ZOOM" }
        assertEquals(PageTransition.SLIDE, settings.transition.first())
    }

    @Test
    fun `an unreadable file gives the default transition instead of crashing, then the saved one once readable`() = runBlocking {
        settings.setTransition(PageTransition.FADE)
        var reads = 0
        val flaky = object : DataStore<Preferences> {
            override val data: Flow<Preferences> = flow {
                if (reads++ == 0) throw IOException("disque illisible")
                emit(dataStore.data.first())
            }
            override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
                throw IOException("lecture seule")
        }
        val errors = mutableListOf<IOException>()
        val broken = PageTransitionSettings(flaky).apply { onReadError = { errors += it } }

        val seen = withTimeout(5_000) { broken.transition.take(2).toList() }

        assertEquals(listOf(PageTransition.DEFAULT, PageTransition.FADE), seen)
        assertEquals(1, errors.size)
    }
}
