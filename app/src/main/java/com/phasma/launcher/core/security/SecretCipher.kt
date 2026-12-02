package com.phasma.launcher.core.security

import java.security.GeneralSecurityException
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Authenticated encryption of a secret, bound to [associatedData] (the entry name). */
interface SecretCipher {
    /** Returns the sealed bytes: IV followed by ciphertext and tag. */
    fun encrypt(plaintext: ByteArray, associatedData: ByteArray): ByteArray

    /** Opens what [encrypt] returned; throws [GeneralSecurityException] if it was altered. */
    fun decrypt(sealed: ByteArray, associatedData: ByteArray): ByteArray
}

/**
 * AES-256-GCM, sealed format `IV (12 bytes) || ciphertext || tag (16 bytes)`.
 *
 * The IV is chosen by the cipher provider at each [encrypt] (the Android Keystore refuses a caller
 * IV by default), so two encryptions of the same value differ. [key] is read at each call so a
 * Keystore key is created lazily, off the main thread, on first use.
 */
class AesGcmSecretCipher(private val key: () -> SecretKey) : SecretCipher {

    override fun encrypt(plaintext: ByteArray, associatedData: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val iv = cipher.iv
        if (iv == null || iv.size != IV_SIZE) throw GeneralSecurityException("Unexpected GCM IV size")
        cipher.updateAAD(associatedData)
        return iv + cipher.doFinal(plaintext)
    }

    override fun decrypt(sealed: ByteArray, associatedData: ByteArray): ByteArray {
        if (sealed.size < IV_SIZE + TAG_SIZE) throw GeneralSecurityException("Sealed value too short")
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(TAG_SIZE * 8, sealed, 0, IV_SIZE))
        cipher.updateAAD(associatedData)
        return cipher.doFinal(sealed, IV_SIZE, sealed.size - IV_SIZE)
    }

    companion object {
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_SIZE = 12
        const val TAG_SIZE = 16
    }
}
