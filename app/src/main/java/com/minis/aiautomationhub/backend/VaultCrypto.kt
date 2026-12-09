package com.minis.aiautomationhub.backend

import java.util.Base64
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.AEADBadTagException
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
    private const val MAX_PLAINTEXT_BYTES = 350_000
    private const val MAX_CIPHERTEXT_BYTES = 500_000

    fun encrypt(plaintext: String, passphrase: CharArray, version: Int): EncryptedVaultPayload {
        require(passphrase.size in 12..256) { "Vault passphrase must be 12 to 256 characters." }
        require(version > 0) { "Vault version must be positive." }
        require(plaintext.length <= MAX_PLAINTEXT_BYTES) { "Vault plaintext is too large." }
        val plaintextBytes = plaintext.toByteArray(Charsets.UTF_8)
        require(plaintextBytes.size <= MAX_PLAINTEXT_BYTES) { "Vault plaintext is too large." }
        val salt = ByteArray(SALT_BYTES).also(SecureRandom()::nextBytes)
        val iv = ByteArray(IV_BYTES).also(SecureRandom()::nextBytes)
        val keyBytes = deriveKey(passphrase, salt)
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.updateAAD(associatedData(version))
            val ciphertext = cipher.doFinal(plaintextBytes)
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

    fun decrypt(payload: EncryptedVaultPayload, passphrase: CharArray): String {
        require(passphrase.size in 12..256) { "Vault passphrase must be 12 to 256 characters." }
        require(payload.version > 0) { "Invalid vault version." }
        // Bound encoded input before Base64 decoding to avoid attacker-controlled large allocations.
        require(payload.salt.length <= 24 && payload.iv.length <= 16 && payload.ciphertext.length <= 700_000) {
            "Encrypted vault payload is too large."
        }
        val salt = Base64.getDecoder().decode(payload.salt)
        val iv = Base64.getDecoder().decode(payload.iv)
        val ciphertext = Base64.getDecoder().decode(payload.ciphertext)
        require(salt.size == SALT_BYTES && iv.size == IV_BYTES &&
            ciphertext.size in 16..MAX_CIPHERTEXT_BYTES) {
            "Invalid encrypted vault encoding."
        }
        val keyBytes = deriveKey(passphrase, salt)
        return try {
            val authenticatedCipher = Cipher.getInstance("AES/GCM/NoPadding")
            authenticatedCipher.init(
                Cipher.DECRYPT_MODE,
                SecretKeySpec(keyBytes, "AES"),
                GCMParameterSpec(GCM_TAG_BITS, iv)
            )
            authenticatedCipher.updateAAD(associatedData(payload.version))
            try {
                authenticatedCipher.doFinal(ciphertext).toVaultPlaintext()
            } catch (_: AEADBadTagException) {
                // Compatibility for encrypted backups created before version metadata
                // was bound as AES-GCM AAD. Only authentic legacy ciphertext can pass
                // this second tag check; newly written data always uses authenticated AAD.
                val legacyCipher = Cipher.getInstance("AES/GCM/NoPadding")
                legacyCipher.init(
                    Cipher.DECRYPT_MODE,
                    SecretKeySpec(keyBytes, "AES"),
                    GCMParameterSpec(GCM_TAG_BITS, iv)
                )
                legacyCipher.doFinal(ciphertext).toVaultPlaintext()
            }
        } finally {
            keyBytes.fill(0)
        }
    }

    private fun ByteArray.toVaultPlaintext(): String {
        require(size <= MAX_PLAINTEXT_BYTES) { "Vault plaintext is too large." }
        return String(this, Charsets.UTF_8)
    }

    /** Bind ciphertext to this app/protocol and the server-visible version metadata. */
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
