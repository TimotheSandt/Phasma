package com.phasma.launcher.screenstates.ui

import com.phasma.launcher.screenstates.RejectionReason
import com.phasma.launcher.screenstates.TransitionResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException

/** A failed or refused action gives a message instead of crashing the launcher. */
class ScreenStateActionsTest {

    @Test
    fun `applied gives no message, refused gives the reason`() = runBlocking {
        assertNull(ScreenStateActions.run("Suspendre") { TransitionResult.Unchanged })
        assertNull(ScreenStateActions.run("Aller à l'accueil") { null })
        assertEquals(
            "« Suspendre » refusé (NO_ACTIVE_STATE)",
            ScreenStateActions.run("Suspendre") { TransitionResult.Rejected(RejectionReason.NO_ACTIVE_STATE) },
        )
    }

    @Test
    fun `a storage error gives a message`() = runBlocking {
        val message = ScreenStateActions.run("Suspendre") { throw IOException("disk full") }
        assertEquals("« Suspendre » a échoué (disk full)", message)
    }

    @Test
    fun `cancellation is not swallowed`() = runBlocking {
        try {
            ScreenStateActions.run("Suspendre") { throw CancellationException("left") }
            fail("cancellation swallowed")
        } catch (e: CancellationException) {
            assertEquals("left", e.message)
        }
    }
}
