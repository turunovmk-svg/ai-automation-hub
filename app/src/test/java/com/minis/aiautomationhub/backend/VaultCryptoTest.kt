package com.minis.aiautomationhub.backend

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class VaultCryptoTest {
    @Test
    fun `encrypts and decrypts a vault with the same passphrase`() {
        val plaintext = """{"secrets":{"BOT_TOKEN":"not-logged"},"settings":{"theme_mode":"dark"}}"""
        val payload = VaultCrypto.encrypt(plaintext, "a-long-vault-passphrase".toCharArray(), 1)
        assertNotEquals(plaintext, payload.ciphertext)
        assertEquals(plaintext, VaultCrypto.decrypt(payload, "a-long-vault-passphrase".toCharArray()))
        assertTrue(payload.salt.isNotBlank() && payload.iv.isNotBlank())
    }

    @Test
    fun `decrypts legacy payloads created before version AAD was introduced`() {
        val passphrase = "legacy-vault-passphrase".toCharArray()
        val salt = ByteArray(16) { (it + 1).toByte() }
        val iv = ByteArray(12) { (it + 3).toByte() }
        val spec = javax.crypto.spec.PBEKeySpec(passphrase, salt, VaultCrypto.KDF_ITERATIONS, 256)
        val key = try {
            javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
        val plaintext = """{"formatVersion":1,"secrets":{"BOT_TOKEN":"legacy"},"settings":{}}"""
        val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            javax.crypto.Cipher.ENCRYPT_MODE,
            javax.crypto.spec.SecretKeySpec(key, "AES"),
            javax.crypto.spec.GCMParameterSpec(128, iv)
        )
        val legacy = EncryptedVaultPayload(
            version = 7,
            salt = java.util.Base64.getEncoder().encodeToString(salt),
            iv = java.util.Base64.getEncoder().encodeToString(iv),
            ciphertext = java.util.Base64.getEncoder().encodeToString(cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))),
            aadVersion = 0
        )
        key.fill(0)
        assertEquals(plaintext, VaultCrypto.decrypt(legacy, passphrase))
    }

    @Test
    fun `wrong passphrase cannot decrypt the vault`() {
        val payload = VaultCrypto.encrypt("vault data", "correct-long-passphrase".toCharArray(), 1)
        assertThrows(Exception::class.java) {
            VaultCrypto.decrypt(payload, "wrong-long-passphrase".toCharArray())
        }
    }

    @Test
    fun `authenticated data binds ciphertext to vault version`() {
        val payload = VaultCrypto.encrypt("vault data", "correct-long-passphrase".toCharArray(), 3)
        assertEquals(1, payload.aadVersion)
        val tampered = payload.copy(version = 4)
        assertThrows(Exception::class.java) {
            VaultCrypto.decrypt(tampered, "correct-long-passphrase".toCharArray())
        }
        val downgraded = payload.copy(aadVersion = 0)
        assertThrows(Exception::class.java) {
            VaultCrypto.decrypt(downgraded, "correct-long-passphrase".toCharArray())
        }
    }

    @Test
    fun `rejects oversized plaintext and encoded ciphertext before decoding`() {
        assertThrows(IllegalArgumentException::class.java) {
            VaultCrypto.encrypt("x".repeat(350_001), "valid-long-passphrase".toCharArray(), 1)
        }
        val valid = VaultCrypto.encrypt("data", "valid-long-passphrase".toCharArray(), 1)
        assertThrows(IllegalArgumentException::class.java) {
            VaultCrypto.decrypt(valid.copy(ciphertext = "A".repeat(700_001)), "valid-long-passphrase".toCharArray())
        }
        assertThrows(IllegalArgumentException::class.java) {
            VaultCrypto.decrypt(valid.copy(ciphertext = java.util.Base64.getEncoder().encodeToString(ByteArray(500_001))), "valid-long-passphrase".toCharArray())
        }
    }

    @Test
    fun `rejects weak passphrases and invalid versions`() {
        assertThrows(IllegalArgumentException::class.java) {
            VaultCrypto.encrypt("data", "short".toCharArray(), 1)
        }
        assertThrows(IllegalArgumentException::class.java) {
            VaultCrypto.encrypt("data", CharArray(257) { 'x' }, 1)
        }
        assertThrows(IllegalArgumentException::class.java) {
            VaultCrypto.decrypt(
                VaultCrypto.encrypt("data", "valid-long-passphrase".toCharArray(), 1),
                CharArray(257) { 'x' }
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            VaultCrypto.encrypt("data", "long-enough-passphrase".toCharArray(), 0)
        }
    }


    @Test
    fun `rejects UTF-8 payloads whose byte size exceeds the bound even when character count does not`() {
        // Each emoji occupies two UTF-16 code units but four UTF-8 bytes.
        val multibyte = "😀".repeat(100_000)
        assertTrue(multibyte.length < 350_000)
        assertThrows(IllegalArgumentException::class.java) {
            VaultCrypto.encrypt(multibyte, "valid-long-passphrase".toCharArray(), 1)
        }
    }
}
