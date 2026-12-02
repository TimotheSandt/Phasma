package com.phasma.launcher.screenstates

import com.phasma.launcher.widgets.WidgetPlacementLock
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DefaultStateRepositoryTest {

    private val dao = FakeDefaultStateDao()
    private val repository = DefaultStateRepository(dao)

    @Test
    fun `ensureActive creates one active Default State once`() = runBlocking {
        val first = repository.ensureActive("Default")
        assertTrue(first.isActive)
        assertEquals(first, repository.ensureActive("Other"))
        assertEquals(1, dao.count())
        assertEquals(first, repository.observeActive().first())
    }

    @Test
    fun `setActive keeps exactly one active and ignores unknown ids`() = runBlocking {
        val a = repository.ensureActive().id
        val b = repository.create("Travail")
        assertTrue(repository.setActive(b))
        assertEquals(listOf(b), repository.observeAll().first().filter { it.isActive }.map { it.id })
        assertFalse(repository.setActive("nope"))
        assertEquals(b, repository.getActive()?.id)
        assertEquals(listOf(a, b), repository.observeAll().first().map { it.id })
    }

    @Test
    fun `the last Default State cannot be deleted, deleting the active one activates the first left`() = runBlocking {
        val a = repository.ensureActive().id
        assertFalse(repository.delete(a))
        val b = repository.create("B")
        val c = repository.create("C")
        repository.setActive(c)
        assertTrue(repository.delete(c))
        assertEquals(a, repository.getActive()?.id)
        assertFalse(repository.delete("nope"))
        assertEquals(setOf(a, b), dao.rows.value.keys)
    }

    @Test
    fun `duplicate copies the configuration, inactive, at the end`() = runBlocking {
        val a = repository.ensureActive()
        dao.update(a.copy(dockAppsJson = """["x"]"""))
        val copy = repository.duplicate(a.id, "Copie")!!
        val row = repository.get(copy)!!
        assertEquals("Copie", row.name)
        assertEquals("""["x"]""", row.dockAppsJson)
        assertFalse(row.isActive)
        assertEquals(1, row.orderIndex)
        assertNull(repository.duplicate("nope", "x"))
    }

    @Test
    fun `new and duplicated states go after the last one even after deletions`() = runBlocking {
        val a = repository.ensureActive("A").id
        val b = repository.create("B")
        val c = repository.create("C")
        repository.setActive(c)
        assertTrue(repository.delete(a))
        assertTrue(repository.delete(b))
        // Only C/2 is left: count() is 1, but the next index must be 3.
        val d = repository.create("D")
        assertEquals(3, repository.get(d)?.orderIndex)
        val copy = repository.duplicate(c, "C bis")!!
        assertEquals(4, repository.get(copy)?.orderIndex)
        assertEquals(listOf(c, d, copy), repository.observeAll().first().map { it.id })
    }

    @Test
    fun `concurrent switches publish the state that is active in the database`() = runBlocking {
        val manager = DefaultStateManager(repository)
        manager.initialize()
        val a = manager.createDefaultState("A")
        val b = manager.createDefaultState("B")
        // Pause switchTo(a) after its write, on the read that precedes the publication.
        val gate = CompletableDeferred<Unit>()
        var readsOfA = 0
        dao.beforeGetById = { id -> if (id == a && ++readsOfA == 2) gate.await() }

        val first = launch(start = CoroutineStart.UNDISPATCHED) { manager.switchTo(a) }
        val second = launch(start = CoroutineStart.UNDISPATCHED) { manager.switchTo(b) }
        gate.complete(Unit)
        first.join()
        second.join()

        assertEquals(repository.getActive()?.id, manager.activeDefaultState.value?.id)
    }

    @Test
    fun `DefaultStateManager keeps its behaviour on top of the repository`() = runBlocking {
        val manager = DefaultStateManager(repository)
        manager.initialize()
        val first = manager.activeDefaultState.value!!
        val second = manager.createDefaultState("Week-end")
        manager.switchTo(second)
        assertEquals(second, manager.activeDefaultState.value?.id)
        manager.deleteDefaultState(second)
        assertEquals(first.id, manager.activeDefaultState.value?.id)
        assertTrue(runCatching { manager.deleteDefaultState(first.id) }.exceptionOrNull() is IllegalArgumentException)
        assertEquals("Week-end 2", repository.get(manager.duplicateDefaultState(first.id, "Week-end 2"))?.name)
    }

    @Test
    fun `copying a page waits for the page layout lock, so a page removed meanwhile cannot keep the copy`() = runBlocking {
        val placementLock = WidgetPlacementLock()
        val manager = DefaultStateManager(repository, placementLock)
        manager.initialize()
        val held = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        // As if setPageCount were between its read of the apps and its moves.
        val holder = launch(Dispatchers.Default) { placementLock.withLock { held.complete(Unit); release.await() } }
        held.await()

        val copying = launch(Dispatchers.Default) { manager.createDefaultStateCopyingPage("Copie", 0) }
        delay(200)
        assertEquals(1, dao.count()) // still waiting
        release.complete(Unit)
        holder.join()
        copying.join()

        assertEquals(2, dao.count())
    }
}
