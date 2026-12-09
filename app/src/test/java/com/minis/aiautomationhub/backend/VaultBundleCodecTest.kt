package com.minis.aiautomationhub.backend

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class VaultBundleCodecTest {
    private fun validBundle() = VaultBundle(
        secrets = mapOf("BOT_TOKEN" to "secret-value"),
        settings = mapOf(
            "theme_mode" to "dark",
            "notifications_enabled" to "true",
            "language" to "ru",
            "step_timeout_sec" to "30",
            "background_enabled" to "false"
        )
    )

    @Test
    fun `valid bundle round trips`() {
        val decoded = VaultBundleCodec.decode(VaultBundleCodec.encode(validBundle()))
        assertEquals(validBundle(), decoded)
    }

    @Test
    fun `bundle refuses invalid secret names and unexpected settings`() {
        assertFalse(VaultBundleCodec.isValid(validBundle().copy(secrets = mapOf("bad name" to "x"))))
        assertFalse(VaultBundleCodec.isValid(validBundle().copy(settings = validBundle().settings + ("backend_auth_token" to "not allowed"))))
        assertTrue(VaultBundleCodec.isValid(validBundle()))
    }

    @Test
    fun `decode rejects malformed bundle data`() {
        assertThrows(IllegalArgumentException::class.java) {
            VaultBundleCodec.decode("""{"formatVersion":1,"secrets":{"bad name":"x"},"settings":{}}""")
        }
    }
    @Test
    fun `bundle rejects oversized aggregate secret data and unsupported control characters`() {
        val large = validBundle().copy(secrets = mapOf("TOKEN1" to "x".repeat(60_000), "TOKEN2" to "y".repeat(60_000)))
        val control = validBundle().copy(secrets = mapOf("TOKEN" to "bad\u0001value"))
        assertFalse(VaultBundleCodec.isValid(large))
        assertFalse(VaultBundleCodec.isValid(control))
    }

}
