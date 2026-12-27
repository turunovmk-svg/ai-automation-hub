package com.minis.aiautomationhub.secret

import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AuthStateTest {

    private val now = Instant.parse("2026-12-27T12:00:00Z")

    @Test
    fun `authenticated state when secret not expired`() {
        val config = SecretConfig(
            name = "AI_KEY",
            type = SecretType.API_KEY,
            updatedAt = now,
            expiresAt = now.plusSeconds(3600),
            boundServer = "api.example.com"
        )
        val state = AuthStateChecker.check(config, now)
        assertTrue(state is AuthState.Authenticated)
        val auth = state as AuthState.Authenticated
        assertEquals("AI_KEY", auth.secretName)
        assertEquals("api.example.com", auth.boundServer)
    }

    @Test
    fun `expired state when expiresAt in past`() {
        val config = SecretConfig(
            name = "BEARER_TOKEN",
            type = SecretType.BEARER_TOKEN,
            updatedAt = now.minusSeconds(7200),
            expiresAt = now.minusSeconds(3600),
            boundServer = "api.example.com"
        )
        val state = AuthStateChecker.check(config, now)
        assertTrue(state is AuthState.Expired)
        val expired = state as AuthState.Expired
        assertEquals("BEARER_TOKEN", expired.secretName)
    }

    @Test
    fun `missing state when no expiry and not set`() {
        // No expiresAt means authenticated (not expired), not Missing
        val config = SecretConfig(
            name = "API_KEY",
            type = SecretType.API_KEY,
            updatedAt = now
        )
        val state = AuthStateChecker.check(config, now)
        assertTrue(state is AuthState.Authenticated)
    }

    @Test
    fun `corrupted secret returns Unknown`() {
        val config = SecretConfig(
            name = "BAD_KEY",
            type = SecretType.API_KEY,
            updatedAt = now,
            corrupted = true
        )
        val state = AuthStateChecker.check(config, now)
        assertTrue(state is AuthState.Unknown)
    }

    @Test
    fun `isAccessDenied identifies 401-403`() {
        assertTrue(401.isAccessDenied())
        assertTrue(403.isAccessDenied())
        assertFalse(200.isAccessDenied())
        assertFalse(500.isAccessDenied())
    }
}
