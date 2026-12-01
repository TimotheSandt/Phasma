package com.phasma.launcher.screenstates

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

/** `suspended_states.badgePending` (schema v5, Q-19): rewriting the stack must not lose it. */
class SuspendedBadgeTest {

    private val dao = FakeScreenStateDao()
    private val repository = ScreenStateRepository(dao)

    @Test
    fun `the engine rewriting the stack keeps a pending badge, setBadgePending clears it`() = runBlocking {
        repository.saveSuspendedStack(listOf(SuspendedScreenState("f1", 100, true), SuspendedScreenState("bourse", 200, true)))
        dao.setBadgePending("f1", true)

        // The manager rewrites the stack (new order, new eventStillActive) without knowing the flag.
        repository.saveSuspendedStack(listOf(SuspendedScreenState("bourse", 200, false), SuspendedScreenState("f1", 100, true)))
        assertEquals(mapOf("bourse" to false, "f1" to true), dao.getAllSuspendedOnce().associate { it.screenStateId to it.badgePending })

        dao.setBadgePending("f1", false)
        repository.saveSuspendedStack(listOf(SuspendedScreenState("f1", 100, true)))
        assertEquals(listOf(false), dao.getAllSuspendedOnce().map { it.badgePending })
        dao.setBadgePending("gone", true) // unknown id: nothing
        assertEquals(listOf("f1"), dao.getAllSuspendedOnce().map { it.screenStateId })
    }
}
