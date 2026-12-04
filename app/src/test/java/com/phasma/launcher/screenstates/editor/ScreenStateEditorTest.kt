package com.phasma.launcher.screenstates.editor

import com.phasma.launcher.core.data.dao.ScreenStateDao
import com.phasma.launcher.core.data.entity.ScreenStateEntity
import com.phasma.launcher.core.data.entity.SuspendedStateEntity
import com.phasma.launcher.screenstates.FakeScreenStateDao
import com.phasma.launcher.screenstates.MutableClock
import com.phasma.launcher.screenstates.ScreenState
import com.phasma.launcher.screenstates.ScreenStateManager
import com.phasma.launcher.screenstates.ScreenStateRepository
import com.phasma.launcher.screenstates.EngineState
import com.phasma.launcher.screenstates.RejectionReason
import com.phasma.launcher.screenstates.TransitionResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.util.Collections

class ScreenStateEditorTest {

    private val crashes = Collections.synchronizedList(mutableListOf<Throwable>())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined + CoroutineExceptionHandler { _, e -> crashes += e })

    private val fake = FakeScreenStateDao()

    /** Awaited by the next [ScreenStateDao.getScreenStateById] calls while set. */
    @Volatile private var readGate: CompletableDeferred<Unit>? = null

    /** Makes the left stack unreadable (manager not loaded yet → every command fails). */
    @Volatile private var failStackRead = false

    private val dao = object : ScreenStateDao by fake {
        override suspend fun getScreenStateById(id: String): ScreenStateEntity? {
            readGate?.await()
            return fake.getScreenStateById(id)
        }
        override suspend fun getAllSuspendedOnce(): List<SuspendedStateEntity> {
            if (failStackRead) throw IllegalStateException("disk I/O error")
            return fake.getAllSuspendedOnce()
        }
    }
    private val repository = ScreenStateRepository(dao)
    private val manager = ScreenStateManager(repository, MutableClock(Instant.parse("2026-12-01T10:00:00Z")))

    private val meteo = WidgetChoice("w1", "Météo", listOf(FieldChoice("temp", "Température")))
    private var catalogGate = CompletableDeferred<Unit>().also { it.complete(Unit) }
    private var catalogFails = false
    private val editor = ScreenStateEditor(
        scope, repository, manager,
        catalog = {
            catalogGate.await()
            if (catalogFails) throw IllegalStateException("disk I/O error")
            WidgetCatalog(listOf(meteo), emptyList())
        },
        warn = { _, _ -> },
    )
    private val messages = Collections.synchronizedList(mutableListOf<String>())

    init {
        scope.launch { editor.messages.collect { messages += it } }
    }

    @After
    fun tearDown() = scope.cancel()

    private fun editPage() = editor.page.value as EditorPage.Edit

    @Test
    fun `a state opened before the widgets are read keeps its widgets`() = runBlocking {
        val stored = ScreenState(id = "s", name = "S", widgetIds = listOf("w1"))
        repository.save(stored)
        catalogGate = CompletableDeferred()
        editor.refreshWidgets()

        editor.edit(stored)
        catalogGate.complete(Unit)

        assertEquals(setOf("w1"), editPage().form.widgetIds)
        editor.update(editPage().form.copy(name = "S2"))
        editor.save()
        assertEquals(listOf("w1"), repository.get("s")?.widgetIds)
    }

    @Test
    fun `a state saved while the widgets cannot be read keeps its widgets`() = runBlocking {
        val stored = ScreenState(id = "s", name = "S", widgetIds = listOf("w1"))
        repository.save(stored)
        catalogFails = true
        editor.refreshWidgets()

        editor.edit(stored)
        editor.update(editPage().form.copy(name = "S2"))
        editor.save()

        assertEquals("S2", repository.get("s")?.name)
        assertEquals(listOf("w1"), repository.get("s")?.widgetIds)
    }

    @Test
    fun `two quick saves of a new state store it once`() = runBlocking {
        editor.refreshWidgets()
        editor.newState()
        editor.update(ScreenStateForm(name = "Concentration"))
        readGate = CompletableDeferred()

        editor.save()
        editor.save()
        readGate!!.complete(Unit)

        assertEquals(listOf("Concentration"), fake.states.value.values.map { it.name })
        assertEquals(EditorPage.List, editor.page.value)
    }

    @Test
    fun `a save that ends late does not close the form opened meanwhile`() = runBlocking {
        editor.refreshWidgets()
        editor.newState()
        editor.update(ScreenStateForm(name = "A"))
        readGate = CompletableDeferred()
        editor.save()

        editor.backToList()
        editor.newState()
        editor.update(editPage().form.copy(name = "B en cours"))
        readGate!!.complete(Unit)

        assertEquals("B en cours", editPage().form.name)
        assertEquals(listOf("A"), fake.states.value.values.map { it.name })
    }

    @Test
    fun `activation and deactivation failures are reported, not thrown`() = runBlocking {
        val state = ScreenState(id = "s", name = "S")
        repository.save(state)
        failStackRead = true

        editor.activateNow(state)
        editor.deactivate()

        assertEquals(emptyList<Throwable>(), crashes.toList())
        assertEquals(2, messages.size)
        assertTrue(messages.toString(), messages.all { it.startsWith("Activation impossible") || it.startsWith("Désactivation impossible") })
    }

    @Test
    fun `save and try stores the state, then starts its trial and closes the editor`() = runBlocking {
        val tried = mutableListOf<String>()
        val trying = ScreenStateEditor(
            scope, repository, manager,
            catalog = { WidgetCatalog(listOf(meteo), emptyList()) },
            trial = { id -> tried += id; TransitionResult.Applied(EngineState()) },
            warn = { _, _ -> },
        )
        val started = mutableListOf<String>()
        scope.launch { trying.trialStarted.collect { started += it } }
        trying.refreshWidgets()
        trying.newState()
        trying.update(ScreenStateForm(name = "Voyage"))

        trying.save(thenTry = true)

        val id = fake.states.value.values.single { it.name == "Voyage" }.id
        assertEquals(listOf(id), tried)
        assertEquals(listOf(id), started)
        assertTrue(trying.canTry)
    }

    @Test
    fun `a refused trial keeps the editor open`() = runBlocking {
        val state = ScreenState(id = "s", name = "S")
        repository.save(state)
        val trying = ScreenStateEditor(
            scope, repository, manager,
            catalog = { WidgetCatalog(emptyList(), emptyList()) },
            trial = { TransitionResult.Rejected(RejectionReason.ALREADY_ACTIVE) },
            warn = { _, _ -> },
        )
        val started = mutableListOf<String>()
        val said = mutableListOf<String>()
        scope.launch { trying.trialStarted.collect { started += it } }
        scope.launch { trying.messages.collect { said += it } }

        trying.tryOut(state)

        assertTrue(started.isEmpty())
        assertEquals(listOf("« S » est déjà affiché"), said)
        assertTrue(!editor.canTry)
    }
}
