package com.phasma.launcher.widgets.sdk

import java.security.MessageDigest

/**
 * Signing certificates of an installed SDK widget package, as normalized SHA-256 fingerprints
 * (64 uppercase hex characters, see [SdkFingerprints]).
 *
 * @param uid Linux uid of the package, used to check who sends Messenger replies.
 * @param currentSigners Certificates that sign the installed APK now.
 * @param pastSigners Older certificates from the verified rotation lineage (APK signature scheme
 *   v3, API 28+). Empty on API 26–27 and for packages signed by several keys.
 * @param hasMultipleSigners The APK is signed by several keys at once (no rotation possible).
 */
data class PackageSigners(
    val uid: Int,
    val currentSigners: Set<String>,
    val pastSigners: Set<String> = emptySet(),
    val hasMultipleSigners: Boolean = false,
)

/** Why the bridge refuses (or gave up on) an SDK widget package. */
enum class RefusalReason {
    /** The package is not installed (or not visible: `<queries>`). */
    NOT_INSTALLED,
    /** The package exposes no signing certificate. */
    UNSIGNED,
    /** No signing certificate of the package is in the allowlist. */
    NOT_ALLOWLISTED,
    /** The package has no exported service for [SdkWidgetContract.ACTION_BIND_WIDGET]. */
    NO_SERVICE,
    /** `bindService` returned false or threw. */
    BIND_FAILED,
    /** The service returned a null binder (`onNullBinding`). */
    NULL_BINDING,
    /** The binding died more often than [ReconnectPolicy] allows. */
    RECONNECT_EXHAUSTED,
    /** Reading the signers or the allowlist failed (PackageManager or DataStore error). */
    CHECK_FAILED,
}

sealed interface SignatureDecision {
    /**
     * @param matchedFingerprint Allowlisted fingerprint that granted access.
     * @param viaRotation True when the allowlisted key is an older key of the rotation lineage,
     *   not the key that signs the APK now.
     */
    data class Allowed(val matchedFingerprint: String, val viaRotation: Boolean) : SignatureDecision
    data class Refused(val reason: RefusalReason) : SignatureDecision
}

/** SHA-256 certificate fingerprints: computing and normalizing. */
object SdkFingerprints {
    private val HEX64 = Regex("^[0-9A-F]{64}$")

    /** SHA-256 of a DER-encoded certificate, as 64 uppercase hex characters. */
    fun of(certificate: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(certificate)
            .joinToString("") { "%02X".format(it.toInt() and 0xFF) }

    /**
     * Accepts `AB:CD:…` (apksigner / keytool output) or plain hex, any case, surrounding spaces.
     * Returns null for anything that is not exactly 32 bytes of hex.
     */
    fun normalize(raw: String): String? {
        val hex = raw.trim().replace(":", "").uppercase()
        return hex.takeIf { HEX64.matches(it) }
    }
}

/**
 * Pure decision: may the bridge bind to a package with these signers? Strict comparison of
 * normalized fingerprints; malformed allowlist entries are ignored.
 *
 * - Several signers at once: every one of them must be allowlisted (an extra unknown key refuses).
 * - Single signer: the current key must be allowlisted, or (key rotation) a key of the lineage that
 *   Android verified. The allowlisted key endorsed the new key, so trusting it does not widen trust
 *   (docs/QUESTIONS.md Q-11).
 */
object SdkSignaturePolicy {

    fun decide(signers: PackageSigners?, allowlist: Set<String>): SignatureDecision {
        if (signers == null) return SignatureDecision.Refused(RefusalReason.NOT_INSTALLED)
        val allowed = allowlist.mapNotNullTo(HashSet()) { SdkFingerprints.normalize(it) }
        val current = signers.currentSigners.mapNotNullTo(HashSet()) { SdkFingerprints.normalize(it) }
        if (current.isEmpty()) return SignatureDecision.Refused(RefusalReason.UNSIGNED)

        if (signers.hasMultipleSigners || current.size > 1) {
            return if (allowed.containsAll(current)) {
                SignatureDecision.Allowed(current.min(), viaRotation = false)
            } else {
                SignatureDecision.Refused(RefusalReason.NOT_ALLOWLISTED)
            }
        }

        val key = current.single()
        if (key in allowed) return SignatureDecision.Allowed(key, viaRotation = false)
        val past = signers.pastSigners.mapNotNull { SdkFingerprints.normalize(it) }
            .firstOrNull { it in allowed }
        return if (past != null) {
            SignatureDecision.Allowed(past, viaRotation = true)
        } else {
            SignatureDecision.Refused(RefusalReason.NOT_ALLOWLISTED)
        }
    }
}
