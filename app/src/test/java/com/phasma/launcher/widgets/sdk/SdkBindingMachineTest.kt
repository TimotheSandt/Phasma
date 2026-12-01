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
    fun `service disconnected waits for Android to reconnect`() {
        connect()
        assertEquals(emptyList<SdkAction>(), machine.on(SdkEvent.ServiceDisconnected))
        assertEquals(SdkConnectionState.Connecting(0), machine.state)
        assertTrue(machine.bound)
        machine.on(SdkEvent.ServiceConnected(5))
        assertEquals(SdkConnectionState.Connected, machine.state)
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
}
