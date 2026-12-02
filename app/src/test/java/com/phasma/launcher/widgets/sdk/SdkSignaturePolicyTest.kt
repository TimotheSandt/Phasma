package com.phasma.launcher.widgets.sdk

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SdkSignaturePolicyTest {

    private val keyA = "A".repeat(64)
    private val keyB = "B".repeat(64)
    private val keyC = "C".repeat(64)

    private fun single(current: String, past: Set<String> = emptySet()) =
        PackageSigners(uid = 10_123, currentSigners = setOf(current), pastSigners = past)

    @Test
    fun `not installed is refused`() {
        assertEquals(
            SignatureDecision.Refused(RefusalReason.NOT_INSTALLED),
            SdkSignaturePolicy.decide(null, setOf(keyA)),
        )
    }

    @Test
    fun `no certificate is refused`() {
        assertEquals(
            SignatureDecision.Refused(RefusalReason.UNSIGNED),
            SdkSignaturePolicy.decide(PackageSigners(1, emptySet()), setOf(keyA)),
        )
    }

    @Test
    fun `allowlisted current key is allowed`() {
        assertEquals(
            SignatureDecision.Allowed(keyA, viaRotation = false),
            SdkSignaturePolicy.decide(single(keyA), setOf(keyB, keyA)),
        )
    }

    @Test
    fun `unknown key is refused, empty allowlist too`() {
        val refused = SignatureDecision.Refused(RefusalReason.NOT_ALLOWLISTED)
        assertEquals(refused, SdkSignaturePolicy.decide(single(keyA), setOf(keyB)))
        assertEquals(refused, SdkSignaturePolicy.decide(single(keyA), emptySet()))
    }

    @Test
    fun `comparison is strict, a one character difference refuses`() {
        val almost = "A".repeat(63) + "B"
        assertEquals(
            SignatureDecision.Refused(RefusalReason.NOT_ALLOWLISTED),
            SdkSignaturePolicy.decide(single(keyA), setOf(almost)),
        )
    }

    @Test
    fun `allowlist entries in keytool format and lower case match`() {
        val colons = keyA.lowercase().chunked(2).joinToString(":")
        assertEquals(
            SignatureDecision.Allowed(keyA, viaRotation = false),
            SdkSignaturePolicy.decide(single(keyA), setOf(" $colons ")),
        )
    }

    @Test
    fun `malformed allowlist entries are ignored`() {
        assertEquals(
            SignatureDecision.Refused(RefusalReason.NOT_ALLOWLISTED),
            SdkSignaturePolicy.decide(single(keyA), setOf("", "*", keyA.take(40), "Z".repeat(64))),
        )
    }

    @Test
    fun `rotated key whose lineage holds an allowlisted key is allowed via rotation`() {
        assertEquals(
            SignatureDecision.Allowed(keyA, viaRotation = true),
            SdkSignaturePolicy.decide(single(keyB, past = setOf(keyA)), setOf(keyA)),
        )
    }

    @Test
    fun `rotation lineage without allowlisted key is refused`() {
        assertEquals(
            SignatureDecision.Refused(RefusalReason.NOT_ALLOWLISTED),
            SdkSignaturePolicy.decide(single(keyB, past = setOf(keyC)), setOf(keyA)),
        )
    }

    @Test
    fun `multiple signers all allowlisted are allowed`() {
        val signers = PackageSigners(1, setOf(keyB, keyA), hasMultipleSigners = true)
        assertEquals(
            SignatureDecision.Allowed(keyA, viaRotation = false),
            SdkSignaturePolicy.decide(signers, setOf(keyA, keyB)),
        )
    }

    @Test
    fun `multiple signers with one unknown key are refused`() {
        val signers = PackageSigners(1, setOf(keyA, keyC), hasMultipleSigners = true)
        assertEquals(
            SignatureDecision.Refused(RefusalReason.NOT_ALLOWLISTED),
            SdkSignaturePolicy.decide(signers, setOf(keyA)),
        )
    }

    @Test
    fun `several current signers without the flag (API 26-27) need all keys`() {
        val signers = PackageSigners(1, setOf(keyA, keyC))
        assertEquals(
            SignatureDecision.Refused(RefusalReason.NOT_ALLOWLISTED),
            SdkSignaturePolicy.decide(signers, setOf(keyA)),
        )
    }

    @Test
    fun `fingerprint of a certificate is its SHA-256 in upper case hex`() {
        // SHA-256("abc"), FIPS 180-2 test vector.
        assertEquals(
            "BA7816BF8F01CFEA414140DE5DAE2223B00361A396177A9CB410FF61F20015AD",
            SdkFingerprints.of("abc".toByteArray()),
        )
    }

    @Test
    fun `normalize rejects wrong lengths and non hex`() {
        assertNull(SdkFingerprints.normalize("AB:CD"))
        assertNull(SdkFingerprints.normalize("G".repeat(64)))
        assertEquals(keyA, SdkFingerprints.normalize(keyA.lowercase()))
    }
}
