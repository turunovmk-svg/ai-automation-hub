package com.minis.aiautomationhub.backend

import android.util.Base64
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Client-side encryption for the cross-device vault.
 * The passphrase and plaintext bundle never leave the device.
 */
object VaultCrypto {
    const val KDF_ITERATIONS = 310_000
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val KEY_BITS = 256
    private const val GCM_TAG_BITS = 128

    fun encrypt(plaintext: String, passphrase: CharArray, version: Int): EncryptedVaultPayload {
        require(passphrase.size >= 12) { "Vault passphrase must be at least 12 characters." }
        require(version > 0) { "Vault version must be positive." }
        val salt = ByteArray(SALT_BYTES).also(SecureRandom()::nextBytes)
        val iv = ByteArray(IV_BYTES).also(SecureRandom()::nextBytes)
        val keyBytes = deriveKey(passphrase, salt)
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
            val ciphertext = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
            EncryptedVaultPayload(
                version = version,
                salt = Base64.encodeToString(salt, Base64.NO_WRAP),
                iv = Base64.encodeToString(iv, Base64.NO_WRAP),
                ciphertext = Base64.encodeToString(ciphertext, Base64.NO_WRAP)
            )
        } finally {
            keyBytes.fill(0)
        }
    }

    @Throws(AEADBadTagException::class)
    fun decrypt(payload: EncryptedVaultPayload, passphrase: CharArray): String {
        require(passphrase.size >= 12) { "Vault passphrase must be at least 12 characters." }
        require(payload.version > 0) { "Invalid vault version." }
        val salt = Base64.decode(payload.salt, Base64.DEFAULT)
        val iv = Base64.decode(payload.iv, Base64.DEFAULT)
        val ciphertext = Base64.decode(payload.ciphertext, Base64.DEFAULT)
        require(salt.size == SALT_BYTES && iv.size == IV_BYTES && ciphertext.size >= 16) {
            "Invalid encrypted vault encoding."
        }
        val keyBytes = deriveKey(passphrase, salt)
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(ciphertext), Charsets.UTF_8)
        } finally {
            keyBytes.fill(0)
        }
    }

    private fun deriveKey(passphrase: CharArray, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(passphrase, salt, KDF_ITERATIONS, KEY_BITS)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }
}
