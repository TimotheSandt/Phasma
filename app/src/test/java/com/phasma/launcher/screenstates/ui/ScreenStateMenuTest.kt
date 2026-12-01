package com.phasma.launcher.screenstates.ui

import com.phasma.launcher.screenstates.ScreenState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** T-47: the bottom-zone menu opens only with an active state. */
class ScreenStateMenuTest {

    @Test
    fun `no active state, no menu`() {
        assertTrue(ScreenStateMenu.actionsFor(null).isEmpty())
    }

    @Test
    fun `with an active state, suspend, quit and go home in that order`() {
        assertEquals(
            listOf(ScreenStateMenuAction.SUSPEND, ScreenStateMenuAction.QUIT, ScreenStateMenuAction.GO_HOME),
            ScreenStateMenu.actionsFor(ScreenState("f1", "F1")),
        )
        assertEquals(listOf("Suspendre", "Quitter", "Aller à l'accueil"), ScreenStateMenuAction.entries.map { it.label })
    }

    @Test
    fun `a menu opened for a state that ended is not shown for the next one`() {
        val a = ScreenState("a", "A")
        val b = ScreenState("b", "B")
        assertEquals(ScreenStateMenuAction.entries, ScreenStateMenu.visibleActions("a", a))
        assertTrue(ScreenStateMenu.visibleActions("a", null).isEmpty())
        assertTrue(ScreenStateMenu.visibleActions("a", b).isEmpty())
        assertTrue(ScreenStateMenu.visibleActions(null, a).isEmpty())
    }
}
