package com.phasma.launcher.launcher

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.withTimeout
import androidx.datastore.preferences.core.preferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Dock saved in DataStore (T-05, Q-23): seeded once, then the user's own list. */
class DockSettingsTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val dataStore by lazy {
        PreferenceDataStoreFactory.create(scope = scope) { tmp.newFile("prefs.preferences_pb") }
    }
    private val settings by lazy { DockSettings(dataStore) }

    private fun k(n: Int) = ComponentKey("pkg$n", "pkg$n.Main")
    private val none: () -> List<ComponentKey> = { emptyList() }

    @After
    fun tearDown() = scope.cancel()

    @Test
    fun `no dock is saved before the first launch`() = runBlocking {
        assertNull(settings.dock.first())
    }

    @Test
    fun `first launch saves the previous dock once`() = runBlocking {
        settings.seedIfAbsent(listOf(k(1), k(2)))
        settings.seedIfAbsent(listOf(k(5)))
        assertEquals(listOf(k(1), k(2)), settings.dock.first())
    }

    @Test
    fun `a dock emptied by the user is not seeded again`() = runBlocking {
        settings.seedIfAbsent(listOf(k(1)))
        settings.update(none) { DockApps.remove(it, k(1)) to Unit }
        settings.seedIfAbsent(listOf(k(1), k(2)))
        assertEquals(emptyList<ComponentKey>(), settings.dock.first())
    }

    @Test
    fun `update returns the outcome and keeps the order`() = runBlocking {
        settings.seedIfAbsent(listOf(k(1), k(2)))
        val added = settings.update(none) { dock ->
            val r = DockApps.add(dock, k(3))
            ((r as? DockAdd.Added)?.dock ?: dock) to r
        }
        assertEquals(DockAdd.Added(listOf(k(1), k(2), k(3))), added)
        settings.update(none) { DockApps.move(it, k(3), 0) to Unit }
        assertEquals(listOf(k(3), k(1), k(2)), settings.dock.first())
    }

    @Test
    fun `unreadable preferences give the default dock instead of crashing`() = runBlocking {
        val broken = object : DataStore<Preferences> {
            override val data: Flow<Preferences> = flow { throw IOException("disque illisible") }
            override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
                throw IOException("disque illisible")
        }
        val errors = mutableListOf<IOException>()
        val settings = DockSettings(broken).apply { onReadError = { errors += it } }
        assertNull(settings.dock.first())
        assertEquals(1, errors.size)
    }

    @Test
    fun `a change before the first seed starts from the default dock`() = runBlocking {
        val added = settings.update({ listOf(k(1), k(2)) }) { dock ->
            val r = DockApps.add(dock, k(3))
            ((r as? DockAdd.Added)?.dock ?: dock) to r
        }
        assertEquals(DockAdd.Added(listOf(k(1), k(2), k(3))), added)
        settings.seedIfAbsent(listOf(k(1), k(2)))
        assertEquals(listOf(k(1), k(2), k(3)), settings.dock.first())
    }

    @Test
    fun `a saved empty dock does not take the default apps`() = runBlocking {
        settings.seedIfAbsent(emptyList())
        settings.update({ listOf(k(1), k(2)) }) { DockApps.add(it, k(3)).let { r -> ((r as DockAdd.Added).dock) to r } }
        assertEquals(listOf(k(3)), settings.dock.first())
    }

    @Test
    fun `a passing read error does not freeze the dock`() = runBlocking {
        var reads = 0
        val saved = preferencesOf(stringPreferencesKey("dock_apps") to DockApps.encode(listOf(k(1))))
        val flaky = object : DataStore<Preferences> {
            override val data: Flow<Preferences> = flow {
                if (reads++ == 0) throw IOException("lecture interrompue")
                emit(saved)
            }
            override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
                throw IOException("lecture seule")
        }
        val settings = DockSettings(flaky).apply { onReadError = {} }
        val seen = withTimeout(10_000) { settings.dock.take(2).toList() }
        assertEquals(listOf(null, listOf(k(1))), seen)
    }
}
