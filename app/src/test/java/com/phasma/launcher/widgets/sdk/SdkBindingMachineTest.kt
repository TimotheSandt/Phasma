package com.phasma.launcher.widgets.sdk

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SdkBindingMachineTest {

    private val ref = SdkServiceRef("com.example.sdk", "com.example.sdk.WidgetService")
    private val allowed = SignatureDecision.Allowed("A".repeat(64), viaRotation = false)
    private val machine = SdkBindingMachine(ReconnectPolicy(maxAttempts = 2, baseDelayMs = 1_000, stableAfterMs = 30_000))

    private fun connect(now: Long = 0) {
        machine.on(SdkEvent.ConnectRequested)
        machine.on(SdkEvent.Checked(allowed, ref))
        machine.on(SdkEvent.BindReturned(true))
        machine.on(SdkEvent.ServiceConnected(now))
    }

    @Test
    fun `connect checks the signature before binding`() {
        assertEquals(listOf(SdkAction.CheckAndResolve), machine.on(SdkEvent.ConnectRequested))
        assertEquals(SdkConnectionState.Connecting(0), machine.state)
        assertEquals(listOf(SdkAction.Bind(ref)), machine.on(SdkEvent.Checked(allowed, ref)))
        assertEquals(emptyList<SdkAction>(), machine.on(SdkEvent.BindReturned(true)))
        machine.on(SdkEvent.ServiceConnected(0))
        assertEquals(SdkConnectionState.Connected, machine.state)
    }

    @Test
    fun `refused signature never binds`() {
        machine.on(SdkEvent.ConnectRequested)
        val actions = machine.on(SdkEvent.Checked(SignatureDecision.Refused(RefusalReason.NOT_ALLOWLISTED), null))
        assertEquals(emptyList<SdkAction>(), actions)
        assertEquals(SdkConnectionState.Refused(RefusalReason.NOT_ALLOWLISTED), machine.state)
        assertFalse(machine.bound)
    }

    @Test
    fun `allowed package without service is refused`() {
        machine.on(SdkEvent.ConnectRequested)
        machine.on(SdkEvent.Checked(allowed, null))
        assertEquals(SdkConnectionState.Refused(RefusalReason.NO_SERVICE), machine.state)
    }

    @Test
    fun `bindService returning false is refused and still unbinds`() {
        machine.on(SdkEvent.ConnectRequested)
        machine.on(SdkEvent.Checked(allowed, ref))
        assertEquals(listOf(SdkAction.Unbind), machine.on(SdkEvent.BindReturned(false)))
        assertEquals(SdkConnectionState.Refused(RefusalReason.BIND_FAILED), machine.state)
    }

    @Test
    fun `connect while connected is a no-op`() {
        connect()
        assertEquals(emptyList<SdkAction>(), machine.on(SdkEvent.ConnectRequested))
        assertEquals(SdkConnectionState.Connected, machine.state)
    }

    @Test
    fun `first connection opens the channel`() {
        machine.on(SdkEvent.ConnectRequested)
        machine.on(SdkEvent.Checked(allowed, ref))
        machine.on(SdkEvent.BindReturned(true))
        assertFalse(machine.acceptsReplies)
        assertEquals(listOf(SdkAction.Activate), machine.on(SdkEvent.ServiceConnected(0)))
        assertTrue(machine.acceptsReplies)
    }

    @Test
    fun `reconnection by Android is re-checked before the channel opens`() {
        connect()
        assertEquals(listOf(SdkAction.Deactivate), machine.on(SdkEvent.ServiceDisconnected))
        assertEquals(SdkConnectionState.Connecting(0), machine.state)
        assertTrue(machine.bound)
        assertFalse(machine.acceptsReplies)
        assertEquals(listOf(SdkAction.CheckAndResolve), machine.on(SdkEvent.ServiceConnected(5)))
        assertEquals(listOf(SdkAction.Activate), machine.on(SdkEvent.Checked(allowed, ref)))
        assertEquals(SdkConnectionState.Connected, machine.state)
    }

    @Test
    fun `a check started before a disconnection cannot open the next binder`() {
        connect()
        machine.on(SdkEvent.RecheckRequested)
        assertEquals(listOf(SdkAction.Deactivate, SdkAction.CancelCheck), machine.on(SdkEvent.ServiceDisconnected))
        // Stale result of the cancelled check: ignored.
        assertEquals(emptyList<SdkAction>(), machine.on(SdkEvent.Checked(allowed, ref)))
        assertEquals(listOf(SdkAction.CheckAndResolve), machine.on(SdkEvent.ServiceConnected(5)))
        assertFalse(machine.acceptsReplies)
    }

    @Test
    fun `allowlist change re-checks an open channel and a revocation unbinds`() {
        connect()
        assertEquals(listOf(SdkAction.Deactivate, SdkAction.CheckAndResolve), machine.on(SdkEvent.RecheckRequested))
        assertFalse(machine.acceptsReplies)
        assertEquals(
            listOf(SdkAction.Unbind),
            machine.on(SdkEvent.Checked(SignatureDecision.Refused(RefusalReason.NOT_ALLOWLISTED), null)),
        )
        assertEquals(SdkConnectionState.Refused(RefusalReason.NOT_ALLOWLISTED), machine.state)
        assertFalse(machine.acceptsReplies)
    }

    @Test
    fun `allowlist change that keeps the key reopens the channel`() {
        connect()
        machine.on(SdkEvent.RecheckRequested)
        assertEquals(listOf(SdkAction.Activate), machine.on(SdkEvent.Checked(allowed, ref)))
        assertEquals(SdkConnectionState.Connected, machine.state)
    }

    @Test
    fun `recheck is ignored when nothing is bound`() {
        assertEquals(emptyList<SdkAction>(), machine.on(SdkEvent.RecheckRequested))
        assertEquals(SdkConnectionState.Disconnected, machine.state)
    }

    @Test
    fun `replies are refused after disconnect, refusal or exhaustion`() {
        connect()
        machine.on(SdkEvent.DisconnectRequested)
        assertFalse(machine.acceptsReplies)
        connect()
        machine.on(SdkEvent.NullBinding)
        assertFalse(machine.acceptsReplies)
    }

    @Test
    fun `binding died unbinds, retries with backoff and re-checks the signature`() {
        connect()
        assertEquals(
            listOf(SdkAction.Unbind, SdkAction.ScheduleRetry(1_000)),
            machine.on(SdkEvent.BindingDied(1_000)),
        )
        assertEquals(SdkConnectionState.Connecting(1), machine.state)
        assertEquals(listOf(SdkAction.CheckAndResolve), machine.on(SdkEvent.RetryDue))
        machine.on(SdkEvent.Checked(allowed, ref))
        machine.on(SdkEvent.BindReturned(true))
        assertEquals(
            listOf(SdkAction.Unbind, SdkAction.ScheduleRetry(2_000)),
            machine.on(SdkEvent.BindingDied(2_000)),
        )
    }

    @Test
    fun `reconnection is bounded`() {
        connect()
        repeat(2) {
            machine.on(SdkEvent.BindingDied(100))
            machine.on(SdkEvent.RetryDue)
            machine.on(SdkEvent.Checked(allowed, ref))
            machine.on(SdkEvent.BindReturned(true))
        }
        assertEquals(listOf(SdkAction.Unbind), machine.on(SdkEvent.BindingDied(200)))
        assertEquals(SdkConnectionState.Refused(RefusalReason.RECONNECT_EXHAUSTED), machine.state)
    }

    @Test
    fun `a stable connection resets the attempt counter`() {
        connect(now = 0)
        machine.on(SdkEvent.BindingDied(10))
        machine.on(SdkEvent.RetryDue)
        machine.on(SdkEvent.Checked(allowed, ref))
        machine.on(SdkEvent.BindReturned(true))
        machine.on(SdkEvent.ServiceConnected(100))
        val actions = machine.on(SdkEvent.BindingDied(100 + 30_000))
        assertEquals(listOf(SdkAction.Unbind, SdkAction.ScheduleRetry(1_000)), actions)
    }

    @Test
    fun `signature changed at reconnection is refused`() {
        connect()
        machine.on(SdkEvent.BindingDied(10))
        machine.on(SdkEvent.RetryDue)
        machine.on(SdkEvent.Checked(SignatureDecision.Refused(RefusalReason.NOT_ALLOWLISTED), null))
        assertEquals(SdkConnectionState.Refused(RefusalReason.NOT_ALLOWLISTED), machine.state)
        assertFalse(machine.bound)
    }

    @Test
    fun `null binding is refused and unbinds`() {
        machine.on(SdkEvent.ConnectRequested)
        machine.on(SdkEvent.Checked(allowed, ref))
        machine.on(SdkEvent.BindReturned(true))
        assertEquals(listOf(SdkAction.Unbind), machine.on(SdkEvent.NullBinding))
        assertEquals(SdkConnectionState.Refused(RefusalReason.NULL_BINDING), machine.state)
    }

    @Test
    fun `disconnect cancels retries and unbinds when bound`() {
        connect()
        assertEquals(listOf(SdkAction.CancelRetry, SdkAction.Unbind), machine.on(SdkEvent.DisconnectRequested))
        assertEquals(SdkConnectionState.Disconnected, machine.state)
        machine.on(SdkEvent.BindingDied(10))
        assertEquals(SdkConnectionState.Disconnected, machine.state)
    }

    @Test
    fun `stale check result after disconnect is ignored`() {
        machine.on(SdkEvent.ConnectRequested)
        machine.on(SdkEvent.DisconnectRequested)
        assertEquals(emptyList<SdkAction>(), machine.on(SdkEvent.Checked(allowed, ref)))
        assertEquals(SdkConnectionState.Disconnected, machine.state)
    }

    @Test
    fun `refused package can be retried by a new connect`() {
        machine.on(SdkEvent.ConnectRequested)
        machine.on(SdkEvent.Checked(SignatureDecision.Refused(RefusalReason.NOT_INSTALLED), null))
        assertEquals(listOf(SdkAction.CheckAndResolve), machine.on(SdkEvent.ConnectRequested))
    }

    @Test
    fun `backoff doubles then stops`() {
        val policy = ReconnectPolicy(maxAttempts = 3, baseDelayMs = 500)
        assertEquals(listOf(500L, 1_000L, 2_000L), (1..3).map { policy.delayFor(it) })
        assertNull(policy.delayFor(4))
        assertNull(policy.delayFor(0))
    }

    @Test
    fun `reconnection by Android after a revocation never restores the channel`() {
        connect()
        // The fingerprint is revoked, then the SDK process dies and Android rebinds by itself.
        machine.on(SdkEvent.ServiceDisconnected)
        val actions = machine.on(SdkEvent.ServiceConnected(10))
        assertEquals(SdkConnectionState.Connecting(0), machine.state)
        assertTrue(SdkAction.CheckAndResolve in actions)
        assertFalse(machine.acceptsReplies)
        assertEquals(
            listOf(SdkAction.Unbind),
            machine.on(SdkEvent.Checked(SignatureDecision.Refused(RefusalReason.NOT_ALLOWLISTED), null)),
        )
        assertEquals(SdkConnectionState.Refused(RefusalReason.NOT_ALLOWLISTED), machine.state)
        assertFalse(machine.bound)
    }

    @Test
    fun `revocation during the first check restarts it and the old result cannot bind`() {
        machine.on(SdkEvent.ConnectRequested)
        // The allowlist changes while the first check (already Allowed) is still in flight.
        assertEquals(listOf(SdkAction.CheckAndResolve), machine.on(SdkEvent.RecheckRequested))
        // The restarted check sees the revocation.
        val actions = machine.on(SdkEvent.Checked(SignatureDecision.Refused(RefusalReason.NOT_ALLOWLISTED), null))
        assertFalse(actions.any { it is SdkAction.Bind })
        assertEquals(SdkConnectionState.Refused(RefusalReason.NOT_ALLOWLISTED), machine.state)
    }

    @Test
    fun `revocation during a retry check restarts it`() {
        connect()
        machine.on(SdkEvent.BindingDied(10))
        machine.on(SdkEvent.RetryDue)
        assertEquals(listOf(SdkAction.CheckAndResolve), machine.on(SdkEvent.RecheckRequested))
    }

    @Test
    fun `replies are forgotten on a refusal, kept across a disconnection or a reconnection`() {
        RefusalReason.entries.forEach { assertTrue(it.name, SdkConnectionState.Refused(it).dropsRenders()) }
        assertFalse(SdkConnectionState.Disconnected.dropsRenders())
        assertFalse(SdkConnectionState.Connecting(1).dropsRenders())
        assertFalse(SdkConnectionState.Connected.dropsRenders())
    }

    @Test
    fun `a disconnected package with kept replies is re-checked, and loses them unless still allowed`() {
        assertTrue(SdkConnectionState.Disconnected.needsIdleRecheck(hasRenders = true))
        assertFalse(SdkConnectionState.Disconnected.needsIdleRecheck(hasRenders = false))
        assertFalse(SdkConnectionState.Connected.needsIdleRecheck(hasRenders = true)) // the machine re-checks it
        assertFalse(SdkConnectionState.Connecting(0).needsIdleRecheck(hasRenders = true))
        RefusalReason.entries.forEach { assertFalse(it.name, SignatureDecision.Refused(it).keepsRenders()) }
        assertTrue(SignatureDecision.Allowed("AB:CD", viaRotation = false).keepsRenders())
    }
}
