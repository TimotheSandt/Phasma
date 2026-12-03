package com.phasma.launcher.screenstates

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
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
    private val lock = StatePageLock()
    private val repository = ScreenStateRepository(dao, lock)
    private val store by lazy {
        StatePageStore(dao, PreferenceDataStoreFactory.create(scope = scope) { tmp.newFile("prefs.preferences_pb") }, lock)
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

    @Test
    fun `the editor's save waits for the page store, so a page given meanwhile is never overwritten`() = runBlocking {
        repository.save(ScreenState("f1", "F1"))
        lock.mutex.lock() // as if the store were giving the page
        val saving = launch(Dispatchers.IO) { repository.save(ScreenState("f1", "F1 renommé")) }
        delay(200)
        assertEquals("F1", repository.get("f1")!!.name) // still waiting
        lock.mutex.unlock()
        saving.join()
        assertEquals("F1 renommé", repository.get("f1")!!.name)
    }

    @Test
    fun `T-86 a state gets more pages up to the maximum, and keeps its buttons`() = runBlocking {
        repository.save(ScreenState("f1", "F1"))
        assertNull(store.addPage("f1")) // no first page yet
        val first = store.ensurePage("f1")!!
        assertEquals(1, store.addPage("f1"))
        assertEquals(2, store.addPage("f1"))
        val layout = StatePages.decode(dao.getScreenStateById("f1")!!.pagesJson)
        assertEquals(listOf(first, StatePages.pageIndex(first, 1), StatePages.pageIndex(first, 2)), layout.pages)
        assertTrue(store.setPageCount("f1", StatePages.MAX_PAGES))
        assertNull(store.addPage("f1"))
        assertTrue(store.setButtons("f1", StateButtons(0.25f, 0.5f, StateButtonStyle.ICONS)))
        assertEquals(StateButtons(0.25f, 0.5f, StateButtonStyle.ICONS), StatePages.decode(dao.getScreenStateById("f1")!!.pagesJson).buttons)
        assertFalse(store.setButtons("gone", StateButtons()))
    }
}
