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
}
