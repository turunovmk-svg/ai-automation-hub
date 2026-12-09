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
            "background_enabled" to "false",
            "ai_base_url" to "https://api.example.com/v1",
            "ai_model" to "example-model",
            "ai_secret_name" to "AI_API_KEY",
            "backend_base_url" to "https://hub.example.com",
            "experience_mode" to "professional",
            "x_oauth_client_id" to "clientID_123456",
            "x_token_expires_at" to "1799999999000",
            "tiktok_token_expires_at" to "1799999999000",
            "tiktok_refresh_expires_at" to "1800000000000"
        )
    )

    @Test
    fun `valid bundle round trips`() {
        val decoded = VaultBundleCodec.decode(VaultBundleCodec.encode(validBundle()))
        assertEquals(validBundle(), decoded)
    }

    @Test
    fun `legacy version one bundles migrate with safe defaults for new settings`() {
        val legacy = """{"formatVersion":1,"secrets":{"BOT_TOKEN":"secret-value"},"settings":{"theme_mode":"dark","notifications_enabled":"true","language":"ru","step_timeout_sec":"30","background_enabled":"false"}}"""
        val migrated = VaultBundleCodec.decode(legacy)
        assertEquals(VaultBundleCodec.FORMAT_VERSION, migrated.formatVersion)
        assertEquals("", migrated.settings["ai_base_url"])
        assertEquals("AI_API_KEY", migrated.settings["ai_secret_name"])
        assertEquals("", migrated.settings["backend_base_url"])
        assertTrue(VaultBundleCodec.isValid(migrated))
    }

    @Test
    fun `legacy version two bundles migrate with safe defaults for new settings`() {
        val legacy = """{"formatVersion":2,"secrets":{"BOT_TOKEN":"secret-value"},"settings":{"theme_mode":"dark","notifications_enabled":"true","language":"ru","step_timeout_sec":"30","background_enabled":"false","ai_base_url":"https://api.example.com/v1","ai_model":"example-model","ai_secret_name":"AI_API_KEY","backend_base_url":"https://hub.example.com"}}"""
        val migrated = VaultBundleCodec.decode(legacy)
        assertEquals(VaultBundleCodec.FORMAT_VERSION, migrated.formatVersion)
        assertEquals("simple", migrated.settings["experience_mode"])
        assertEquals("", migrated.settings["x_oauth_client_id"])
        assertEquals("", migrated.settings["x_token_expires_at"])
        assertTrue(VaultBundleCodec.isValid(migrated))
    }

    @Test
    fun `vault rejects invalid experience mode and OAuth metadata`() {
        assertFalse(VaultBundleCodec.isValid(validBundle().copy(
            settings = validBundle().settings + ("experience_mode" to "expert")
        )))
        assertFalse(VaultBundleCodec.isValid(validBundle().copy(
            settings = validBundle().settings + ("x_token_expires_at" to "not-a-timestamp")
        )))
    }

    @Test
    fun `vault rejects invalid endpoint URLs and credential-bearing URLs`() {
        assertFalse(VaultBundleCodec.isValid(validBundle().copy(
            settings = validBundle().settings + ("backend_base_url" to "http://hub.example.com")
        )))
        assertFalse(VaultBundleCodec.isValid(validBundle().copy(
            settings = validBundle().settings + ("ai_base_url" to "https://user:pass@api.example.com")
        )))
        assertFalse(VaultBundleCodec.isValid(validBundle().copy(
            settings = validBundle().settings + ("ai_base_url" to "http://api.example.com/v1")
        )))
        assertFalse(VaultBundleCodec.isValid(validBundle().copy(
            settings = validBundle().settings + ("ai_secret_name" to "bad name")
        )))
    }

    @Test
    fun `vault rejects invalid endpoint ports`() {
        assertFalse(VaultBundleCodec.isValid(validBundle().copy(
            settings = validBundle().settings + ("backend_base_url" to "https://hub.example.com:99999")
        )))
        assertFalse(VaultBundleCodec.isValid(validBundle().copy(
            settings = validBundle().settings + ("ai_base_url" to "http://127.0.0.1:70000")
        )))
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
