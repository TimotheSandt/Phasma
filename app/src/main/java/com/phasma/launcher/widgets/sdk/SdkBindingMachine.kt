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

/**
 * True when the replies already received from the package must be forgotten: a refusal
 * (revoked or unknown signature, package gone, given up) means its content may no longer be
 * shown. A disconnection or a reconnection keeps them (the same package comes back).
 */
fun SdkConnectionState.dropsRenders(): Boolean = this is SdkConnectionState.Refused

/**
 * True when an allowlist change must be checked by the bridge itself: the machine only re-checks
 * a bound channel or a check in flight, so a disconnected package that still has replies in memory
 * would keep them after a revocation.
 */
fun SdkConnectionState.needsIdleRecheck(hasRenders: Boolean): Boolean =
    hasRenders && this is SdkConnectionState.Disconnected

/** Outcome of that idle check: the replies stay only if the signature is still allowed. */
fun SignatureDecision.keepsRenders(): Boolean = this is SignatureDecision.Allowed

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
    /** The allowlist changed: an open channel must be verified again. */
    data object RecheckRequested : SdkEvent
    data object DisconnectRequested : SdkEvent
}

sealed interface SdkAction {
    /**
     * Read signers, decide, resolve the service (off the main thread), then send [SdkEvent.Checked].
     * Replaces any check in flight: the executor must cancel it so its result is never delivered.
     */
    data object CheckAndResolve : SdkAction
    /** Drop the result of a check still running. */
    data object CancelCheck : SdkAction
    data class Bind(val service: SdkServiceRef) : SdkAction
    /** `unbindService`; also stops using the binder. */
    data object Unbind : SdkAction
    /** Expose the binder received in the last `onServiceConnected` (requests may be sent). */
    data object Activate : SdkAction
    /** Stop using the binder until the next [Activate]. */
    data object Deactivate : SdkAction
    data class ScheduleRetry(val delayMs: Long) : SdkAction
    /** Cancel a scheduled retry and any check still running. */
    data object CancelRetry : SdkAction
}

/**
 * Pure state machine of one SDK binding. Not thread-safe: the bridge drives it from the main thread.
 * Events that do not fit the current state are ignored (stale callbacks).
 *
 * Invariant: [SdkConnectionState.Connected] (binder exposed, replies accepted) requires a binder
 * received from Android **and** an allowed signature check made after the last time the channel
 * was lost. When Android rebinds by itself (after `onServiceDisconnected`) or the allowlist
 * changes, the signature is checked again before the channel is used; a refusal unbinds.
 */
class SdkBindingMachine(private val policy: ReconnectPolicy = ReconnectPolicy()) {

    var state: SdkConnectionState = SdkConnectionState.Disconnected
        private set

    /** True between a `bindService` call and the matching `unbindService`. */
    var bound: Boolean = false
        private set

    /** Replies from the SDK are accepted only while the channel is verified and open. */
    val acceptsReplies: Boolean get() = state == SdkConnectionState.Connected

    private var retries = 0
    private var connectedAt: Long? = null
    /** `onServiceConnected` received and not lost since. */
    private var binderReady = false
    /** An allowed check happened after the channel was last lost. */
    private var checkFresh = false
    private var checking = false

    fun on(event: SdkEvent): List<SdkAction> = when (event) {
        SdkEvent.ConnectRequested -> when (state) {
            SdkConnectionState.Disconnected, is SdkConnectionState.Refused -> {
                retries = 0
                state = SdkConnectionState.Connecting(0)
                startCheck()
            }
            else -> emptyList()
        }

        is SdkEvent.Checked -> onChecked(event)

        is SdkEvent.BindReturned -> {
            if (state !is SdkConnectionState.Connecting || bound || !checkFresh) {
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
                binderReady = true
                connectedAt = event.nowMs
                when {
                    checkFresh -> open()
                    checking -> emptyList()
                    else -> startCheck()
                }
            }
        }

        // The SDK process died. The binding stays and Android will rebind by itself, but the
        // package may have been revoked or replaced meanwhile: the next binder must be re-checked.
        SdkEvent.ServiceDisconnected -> {
            if (!bound) {
                emptyList()
            } else {
                close()
                state = SdkConnectionState.Connecting(retries)
                buildList {
                    add(SdkAction.Deactivate)
                    if (checking) add(SdkAction.CancelCheck)
                    checking = false
                }
            }
        }

        is SdkEvent.BindingDied -> {
            if (!bound) {
                emptyList()
            } else {
                val since = connectedAt
                if (since != null && event.nowMs - since >= policy.stableAfterMs) retries = 0
                val wasChecking = checking
                reset()
                retries++
                val delay = policy.delayFor(retries)
                buildList {
                    if (wasChecking) add(SdkAction.CancelCheck)
                    add(SdkAction.Unbind)
                    if (delay == null) {
                        state = SdkConnectionState.Refused(RefusalReason.RECONNECT_EXHAUSTED)
                    } else {
                        state = SdkConnectionState.Connecting(retries)
                        add(SdkAction.ScheduleRetry(delay))
                    }
                }
            }
        }

        SdkEvent.NullBinding -> if (bound) refuse(RefusalReason.NULL_BINDING) else emptyList()

        // Re-check the signature before every reconnection: the APK may have been replaced.
        SdkEvent.RetryDue ->
            if (state is SdkConnectionState.Connecting && !bound && !checking) startCheck()
            else emptyList()

        SdkEvent.RecheckRequested -> {
            if (!bound) {
                // A check in flight may have read the allowlist before the change: restart it, so
                // its (possibly Allowed) result can never lead to a Bind.
                if (checking) startCheck() else emptyList()
            } else {
                checkFresh = false
                state = SdkConnectionState.Connecting(retries)
                listOf(SdkAction.Deactivate) + startCheck()
            }
        }

        SdkEvent.DisconnectRequested -> {
            val actions = buildList {
                add(SdkAction.CancelRetry)
                if (bound) add(SdkAction.Unbind)
            }
            reset()
            retries = 0
            state = SdkConnectionState.Disconnected
            actions
        }
    }

    private fun onChecked(event: SdkEvent.Checked): List<SdkAction> {
        if (state !is SdkConnectionState.Connecting || !checking) return emptyList()
        checking = false
        return when (val d = event.decision) {
            is SignatureDecision.Refused -> refuse(d.reason)
            is SignatureDecision.Allowed -> when {
                event.service == null -> refuse(RefusalReason.NO_SERVICE)
                !bound -> {
                    checkFresh = true
                    listOf(SdkAction.Bind(event.service))
                }
                else -> {
                    checkFresh = true
                    if (binderReady) open() else emptyList()
                }
            }
        }
    }

    private fun startCheck(): List<SdkAction> {
        checking = true
        checkFresh = false
        return listOf(SdkAction.CheckAndResolve)
    }

    private fun open(): List<SdkAction> {
        state = SdkConnectionState.Connected
        return listOf(SdkAction.Activate)
    }

    /** The channel is lost: neither the binder nor the last check can be trusted any more. */
    private fun close() {
        binderReady = false
        checkFresh = false
        connectedAt = null
    }

    private fun reset() {
        close()
        bound = false
        checking = false
    }

    private fun refuse(reason: RefusalReason): List<SdkAction> {
        state = SdkConnectionState.Refused(reason)
        val wasBound = bound
        reset()
        return if (wasBound) listOf(SdkAction.Unbind) else emptyList()
    }
}
