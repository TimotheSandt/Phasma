package com.phasma.launcher.widgets.sdk

import kotlin.coroutines.cancellation.CancellationException

/**
 * Result of [SdkAccessCheck.run]: the event for the machine, the uid allowed to reply, and the
 * exception when the check itself failed (for logging).
 */
data class SdkCheckOutcome(
    val event: SdkEvent.Checked,
    val allowedUid: Int?,
    val error: Exception? = null,
)

/**
 * The check run before every bind, with its I/O passed in so it runs on the JVM.
 * Call it off the main thread. A PackageManager or DataStore failure becomes
 * [RefusalReason.CHECK_FAILED] instead of reaching the coroutine scope (which would kill the
 * launcher process); cancellation is rethrown.
 */
object SdkAccessCheck {
    suspend fun run(
        packageName: String,
        readSigners: (String) -> PackageSigners?,
        currentAllowlist: suspend () -> Set<String>,
        resolveService: (String) -> SdkServiceRef?,
    ): SdkCheckOutcome = try {
        check(packageName, readSigners, currentAllowlist, resolveService)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        SdkCheckOutcome(
            SdkEvent.Checked(SignatureDecision.Refused(RefusalReason.CHECK_FAILED), null),
            allowedUid = null,
            error = e,
        )
    }

    private suspend fun check(
        packageName: String,
        readSigners: (String) -> PackageSigners?,
        currentAllowlist: suspend () -> Set<String>,
        resolveService: (String) -> SdkServiceRef?,
    ): SdkCheckOutcome {
        val signers = readSigners(packageName)
        val decision = SdkSignaturePolicy.decide(signers, currentAllowlist())
        return if (decision is SignatureDecision.Allowed && signers != null) {
            SdkCheckOutcome(SdkEvent.Checked(decision, resolveService(packageName)), signers.uid)
        } else {
            SdkCheckOutcome(SdkEvent.Checked(decision, null), null)
        }
    }
}
