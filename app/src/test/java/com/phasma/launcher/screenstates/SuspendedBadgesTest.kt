package com.phasma.launcher.screenstates

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

/** T-48: when a badge appears and disappears. */
class SuspendedBadgesTest {

    private fun s(id: String, event: Boolean) = SuspendedScreenState(id, 0, event)

    @Test
    fun `a badge appears only when the event goes back from false to true`() {
        val off = SuspendedBadges.update(null, listOf(s("f1", false)), emptySet(), null)
        assertEquals(SuspendedBadges.Update(emptySet(), emptyList()), off)

        val on = SuspendedBadges.update(listOf(s("f1", false)), listOf(s("f1", true)), emptySet(), null)
        assertEquals(SuspendedBadges.Update(setOf("f1"), listOf("f1")), on)

        // Still true afterwards: no second raise, the badge stays.
        val again = SuspendedBadges.update(listOf(s("f1", true)), listOf(s("f1", true)), setOf("f1"), null)
        assertEquals(SuspendedBadges.Update(setOf("f1"), emptyList()), again)
    }

    @Test
    fun `no badge for a new suspension, the first stack or a true to false change`() {
        assertEquals(emptySet<String>(), SuspendedBadges.update(emptyList(), listOf(s("f1", true)), emptySet(), null).badges)
        assertEquals(emptySet<String>(), SuspendedBadges.update(null, listOf(s("f1", true)), emptySet(), null).badges)
        assertEquals(emptySet<String>(), SuspendedBadges.update(listOf(s("f1", true)), listOf(s("f1", false)), emptySet(), null).badges)
    }

    @Test
    fun `no badge while its page is on screen, and seeing the page removes it`() {
        val visible = SuspendedBadges.update(listOf(s("f1", false)), listOf(s("f1", true)), emptySet(), visibleStateId = "f1")
        assertEquals(SuspendedBadges.Update(emptySet(), emptyList()), visible)
        assertEquals(setOf("bourse"), SuspendedBadges.seen(setOf("f1", "bourse"), "f1"))
    }

    @Test
    fun `a state leaving the stack loses its badge, others keep theirs`() {
        val update = SuspendedBadges.update(
            listOf(s("f1", true), s("bourse", false)),
            listOf(s("bourse", true)),
            setOf("f1"),
            null,
        )
        assertEquals(SuspendedBadges.Update(setOf("bourse"), listOf("bourse")), update)
    }

    @Test
    fun `a failed badge write keeps the writes done before it, so a later clear still reaches the database`() = runBlocking {
        val database = mutableMapOf<String, Boolean>()
        var failOn: String? = "b"
        val write: suspend (String, Boolean) -> Unit = { id, pending ->
            if (id == failOn) throw IllegalStateException("disk I/O error")
            database[id] = pending
        }

        val stored = SuspendedBadges.persist(emptySet(), linkedSetOf("a", "b"), write) {}
        assertEquals(setOf("a"), stored)

        failOn = null
        assertEquals(emptySet<String>(), SuspendedBadges.persist(stored, emptySet(), write) {})
        assertEquals(mapOf("a" to false), database)
    }
}
