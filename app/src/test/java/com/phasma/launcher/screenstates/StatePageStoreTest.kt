package com.phasma.launcher.screenstates

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** T-81: a state gets its page once, never the page of a deleted state. */
class StatePageStoreTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val dao = FakeScreenStateDao()
    private val repository = ScreenStateRepository(dao)
    private val store by lazy {
        StatePageStore(dao, PreferenceDataStoreFactory.create(scope = scope) { tmp.newFile("prefs.preferences_pb") })
    }

    @After
    fun tearDown() = scope.cancel()

    @Test
    fun `a state gets its page once, the next state the next one, a deleted state's page is never reused`() = runBlocking {
        repository.save(ScreenState("f1", "F1"))
        repository.save(ScreenState("bourse", "Bourse"))
        assertEquals(1000, store.ensurePage("f1"))
        assertEquals(1000, store.ensurePage("f1"))
        assertEquals(1001, store.ensurePage("bourse"))
        repository.delete("bourse")
        repository.save(ScreenState("meteo", "Météo"))
        assertEquals(1002, store.ensurePage("meteo"))
        assertNull(store.ensurePage("gone"))
    }

    @Test
    fun `the title is saved with the page, and an editor saving an old copy keeps both`() = runBlocking {
        val old = ScreenState("f1", "F1")
        repository.save(old)
        val page = store.ensurePage("f1")
        val title = StateTitle(0.2f, 0.8f, StateTitleStyle.CAPITALS)
        assertTrue(store.setTitle("f1", title))
        repository.save(old.copy(name = "F1 renommé")) // read before the page was given
        val layout = StatePages.decode(repository.get("f1")!!.pagesJson)
        assertEquals(StatePageLayout(page, title), layout)
        assertEquals("F1 renommé", repository.get("f1")!!.name)
        assertFalse(store.setTitle("gone", title))
    }
}
