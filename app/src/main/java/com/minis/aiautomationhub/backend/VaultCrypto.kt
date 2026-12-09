package com.minis.aiautomationhub.backend

import java.util.Base64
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
            cipher.updateAAD(associatedData(version))
            val ciphertext = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
            EncryptedVaultPayload(
                version = version,
                salt = Base64.getEncoder().encodeToString(salt),
                iv = Base64.getEncoder().encodeToString(iv),
                ciphertext = Base64.getEncoder().encodeToString(ciphertext)
            )
        } finally {
            keyBytes.fill(0)
        }
    }

    @Throws(AEADBadTagException::class)
    fun decrypt(payload: EncryptedVaultPayload, passphrase: CharArray): String {
        require(passphrase.size >= 12) { "Vault passphrase must be at least 12 characters." }
        require(payload.version > 0) { "Invalid vault version." }
        val salt = Base64.getDecoder().decode(payload.salt)
        val iv = Base64.getDecoder().decode(payload.iv)
        val ciphertext = Base64.getDecoder().decode(payload.ciphertext)
        require(salt.size == SALT_BYTES && iv.size == IV_BYTES && ciphertext.size >= 16) {
            "Invalid encrypted vault encoding."
        }
        val keyBytes = deriveKey(passphrase, salt)
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.updateAAD(associatedData(payload.version))
            String(cipher.doFinal(ciphertext), Charsets.UTF_8)
        } finally {
            keyBytes.fill(0)
        }
    }

    /** Bind the ciphertext to this app/protocol and server version metadata. */
    private fun associatedData(version: Int): ByteArray =
        "AI-AUTOMATION-HUB-VAULT-v1:$version".toByteArray(Charsets.UTF_8)

    private fun deriveKey(passphrase: CharArray, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(passphrase, salt, KDF_ITERATIONS, KEY_BITS)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }
}
