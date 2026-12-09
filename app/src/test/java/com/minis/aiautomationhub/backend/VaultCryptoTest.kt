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
    fun `wrong passphrase cannot decrypt the vault`() {
        val payload = VaultCrypto.encrypt("vault data", "correct-long-passphrase".toCharArray(), 1)
        assertThrows(Exception::class.java) {
            VaultCrypto.decrypt(payload, "wrong-long-passphrase".toCharArray())
        }
    }

    @Test
    fun `authenticated data binds ciphertext to vault version`() {
        val payload = VaultCrypto.encrypt("vault data", "correct-long-passphrase".toCharArray(), 3)
        val tampered = payload.copy(version = 4)
        assertThrows(Exception::class.java) {
            VaultCrypto.decrypt(tampered, "correct-long-passphrase".toCharArray())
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
            VaultCrypto.encrypt("data", "long-enough-passphrase".toCharArray(), 0)
        }
    }
}
