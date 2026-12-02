package com.phasma.launcher.core.security

import java.security.GeneralSecurityException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Test

/** Software AES key on the JVM: same cipher code as on the device, only the Keystore key differs. */
fun softwareAesKey(): SecretKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

class AesGcmSecretCipherTest {

    private val key = softwareAesKey()
    private val cipher = AesGcmSecretCipher { key }
    private val aad = "TOKEN_F1".toByteArray()
    private val secret = "Bearer secret-123".toByteArray()

    @Test
    fun `sealed value is a 12 byte IV followed by ciphertext and 16 byte tag`() {
        val sealed = cipher.encrypt(secret, aad)

        assertEquals(12 + secret.size + 16, sealed.size)
        // Opened with a plain JCE cipher: the first 12 bytes really are the GCM IV.
        val plain = Cipher.getInstance("AES/GCM/NoPadding").run {
            init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, sealed.copyOfRange(0, 12)))
            updateAAD(aad)
            doFinal(sealed, 12, sealed.size - 12)
        }
        assertArrayEquals(secret, plain)
    }

    @Test
    fun `round trip and a fresh IV at each encryption`() {
        val first = cipher.encrypt(secret, aad)
        val second = cipher.encrypt(secret, aad)

        assertNotEquals(first.copyOfRange(0, 12).toList(), second.copyOfRange(0, 12).toList())
        assertArrayEquals(secret, cipher.decrypt(first, aad))
        assertArrayEquals(secret, cipher.decrypt(second, aad))
    }

    @Test
    fun `ciphertext does not contain the plaintext`() {
        val sealed = cipher.encrypt(secret, aad)
        assertFalse(String(sealed, Charsets.ISO_8859_1).contains("secret-123"))
    }

    @Test
    fun `altered value, other entry name, other key or short input are rejected without echoing the secret`() {
        val sealed = cipher.encrypt(secret, aad)
        val tampered = sealed.copyOf().also { it[20] = (it[20].toInt() xor 1).toByte() }

        assertRejected { cipher.decrypt(tampered, aad) }
        assertRejected { cipher.decrypt(sealed, "TOKEN_OTHER".toByteArray()) }
        assertRejected { AesGcmSecretCipher { softwareAesKey() }.decrypt(sealed, aad) }
        assertRejected { cipher.decrypt(ByteArray(27), aad) }
    }

    private fun assertRejected(block: () -> Unit) {
        try {
            block()
        } catch (e: GeneralSecurityException) {
            assertFalse(e.message.orEmpty().contains("secret-123"))
            return
        }
        throw AssertionError("expected GeneralSecurityException")
    }
}
