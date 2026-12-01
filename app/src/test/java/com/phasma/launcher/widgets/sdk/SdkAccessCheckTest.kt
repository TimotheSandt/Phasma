package com.phasma.launcher.widgets.sdk

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException

class SdkAccessCheckTest {

    private val key = "A".repeat(64)
    private val ref = SdkServiceRef("com.example.sdk", "com.example.sdk.WidgetService")
    private val signers = PackageSigners(uid = 10_321, currentSigners = setOf(key))

    @Test
    fun `allowed package gives its uid and service`() = runBlocking {
        val out = SdkAccessCheck.run("com.example.sdk", { signers }, { setOf(key) }, { ref })
        assertEquals(SdkEvent.Checked(SignatureDecision.Allowed(key, false), ref), out.event)
        assertEquals(10_321, out.allowedUid)
    }

    @Test
    fun `refused package gives no uid and is not resolved`() = runBlocking {
        val out = SdkAccessCheck.run("com.example.sdk", { signers }, { emptySet() }, { error("not called") })
        assertEquals(SignatureDecision.Refused(RefusalReason.NOT_ALLOWLISTED), out.event.decision)
        assertNull(out.allowedUid)
    }

    @Test
    fun `DataStore failure is a refusal, not a crash`() = runBlocking {
        val out = SdkAccessCheck.run("com.example.sdk", { signers }, { throw IOException("disk") }, { ref })
        assertEquals(SdkEvent.Checked(SignatureDecision.Refused(RefusalReason.CHECK_FAILED), null), out.event)
        assertNull(out.allowedUid)
    }

    @Test
    fun `PackageManager failure is a refusal, not a crash`() = runBlocking {
        val out = SdkAccessCheck.run("com.example.sdk", { throw IllegalStateException("pm") }, { setOf(key) }, { ref })
        assertEquals(SignatureDecision.Refused(RefusalReason.CHECK_FAILED), out.event.decision)
    }

    @Test(expected = CancellationException::class)
    fun `cancellation is propagated`() {
        runBlocking {
            SdkAccessCheck.run("com.example.sdk", { signers }, { throw CancellationException("stop") }, { ref })
        }
    }
}
