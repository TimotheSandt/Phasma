package com.phasma.launcher.widgets.sdk

/** Service class of an SDK package (kept free of Android types so the machine runs on the JVM). */
data class SdkServiceRef(val packageName: String, val className: String)

/** Connection state of one SDK widget package. */
sealed interface SdkConnectionState {
    data object Disconnected : SdkConnectionState
    /** @param attempt 0 for the first bind, n for the n-th reconnection after a dead binding. */
    data class Connecting(val attempt: Int) : SdkConnectionState
    data object Connected : SdkConnectionState
    data class Refused(val reason: RefusalReason) : SdkConnectionState
}

/** Bounded reconnection after `onBindingDied`: exponential delay, then give up. */
data class ReconnectPolicy(
    val maxAttempts: Int = 3,
    val baseDelayMs: Long = 1_000,
    /** A connection that lasted this long resets the attempt counter. */
    val stableAfterMs: Long = 30_000,
) {
    /** Delay before reconnection number [attempt] (from 1), or null when attempts are exhausted. */
    fun delayFor(attempt: Int): Long? =
        if (attempt < 1 || attempt > maxAttempts) null else baseDelayMs shl (attempt - 1)
}

sealed interface SdkEvent {
    data object ConnectRequested : SdkEvent
    /** Result of the IO check: signature decision, plus the resolved service when allowed. */
    data class Checked(val decision: SignatureDecision, val service: SdkServiceRef?) : SdkEvent
    data class BindReturned(val accepted: Boolean) : SdkEvent
    data class ServiceConnected(val nowMs: Long) : SdkEvent
    data object ServiceDisconnected : SdkEvent
    data class BindingDied(val nowMs: Long) : SdkEvent
    data object NullBinding : SdkEvent
    data object RetryDue : SdkEvent
    data object DisconnectRequested : SdkEvent
}

sealed interface SdkAction {
    /** Read signers, decide, resolve the service (off the main thread), then send [SdkEvent.Checked]. */
    data object CheckAndResolve : SdkAction
    data class Bind(val service: SdkServiceRef) : SdkAction
    data object Unbind : SdkAction
    data class ScheduleRetry(val delayMs: Long) : SdkAction
    data object CancelRetry : SdkAction
}

/**
 * Pure state machine of one SDK binding. Not thread-safe: the bridge drives it from the main thread.
 * Events that do not fit the current state are ignored (stale callbacks).
 */
class SdkBindingMachine(private val policy: ReconnectPolicy = ReconnectPolicy()) {

    var state: SdkConnectionState = SdkConnectionState.Disconnected
        private set

    /** True between a `bindService` call and the matching `unbindService`. */
    var bound: Boolean = false
        private set

    private var retries = 0
    private var connectedAt: Long? = null

    fun on(event: SdkEvent): List<SdkAction> = when (event) {
        SdkEvent.ConnectRequested -> when (state) {
            SdkConnectionState.Disconnected, is SdkConnectionState.Refused -> {
                retries = 0
                state = SdkConnectionState.Connecting(0)
                listOf(SdkAction.CheckAndResolve)
            }
            else -> emptyList()
        }

        is SdkEvent.Checked -> {
            if (state !is SdkConnectionState.Connecting || bound) {
                emptyList()
            } else when (val d = event.decision) {
                is SignatureDecision.Refused -> refuse(d.reason)
                is SignatureDecision.Allowed ->
                    if (event.service == null) refuse(RefusalReason.NO_SERVICE)
                    else listOf(SdkAction.Bind(event.service))
            }
        }

        is SdkEvent.BindReturned -> {
            if (state !is SdkConnectionState.Connecting || bound) {
                emptyList()
            } else {
                // Android requires unbindService even when bindService returned false.
                bound = true
                if (event.accepted) emptyList() else refuse(RefusalReason.BIND_FAILED)
            }
        }

        is SdkEvent.ServiceConnected -> {
            if (!bound) {
                emptyList()
            } else {
                connectedAt = event.nowMs
                state = SdkConnectionState.Connected
                emptyList()
            }
        }

        // The SDK process died; the binding stays and Android reconnects by itself.
        SdkEvent.ServiceDisconnected -> {
            if (state == SdkConnectionState.Connected) {
                state = SdkConnectionState.Connecting(retries)
            }
            emptyList()
        }

        is SdkEvent.BindingDied -> {
            if (!bound) {
                emptyList()
            } else {
                val since = connectedAt
                if (since != null && event.nowMs - since >= policy.stableAfterMs) retries = 0
                connectedAt = null
                bound = false
                retries++
                val delay = policy.delayFor(retries)
                if (delay == null) {
                    state = SdkConnectionState.Refused(RefusalReason.RECONNECT_EXHAUSTED)
                    listOf(SdkAction.Unbind)
                } else {
                    state = SdkConnectionState.Connecting(retries)
                    listOf(SdkAction.Unbind, SdkAction.ScheduleRetry(delay))
                }
            }
        }

        SdkEvent.NullBinding -> if (bound) refuse(RefusalReason.NULL_BINDING) else emptyList()

        // Re-check the signature before every reconnection: the APK may have been replaced.
        SdkEvent.RetryDue ->
            if (state is SdkConnectionState.Connecting && !bound) listOf(SdkAction.CheckAndResolve)
            else emptyList()

        SdkEvent.DisconnectRequested -> {
            val actions = buildList {
                add(SdkAction.CancelRetry)
                if (bound) add(SdkAction.Unbind)
            }
            bound = false
            connectedAt = null
            retries = 0
            state = SdkConnectionState.Disconnected
            actions
        }
    }

    private fun refuse(reason: RefusalReason): List<SdkAction> {
        state = SdkConnectionState.Refused(reason)
        connectedAt = null
        return if (bound) {
            bound = false
            listOf(SdkAction.Unbind)
        } else {
            emptyList()
        }
    }
}
