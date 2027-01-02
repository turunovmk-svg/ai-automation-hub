package com.minis.aiautomationhub.secret

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SecretMaskerTest {

    @Test
    fun `maskSecret hides value`() {
        assertEquals("", SecretMasker.maskSecret(null))
        assertEquals("", SecretMasker.maskSecret(""))
        assertEquals("••••", SecretMasker.maskSecret("abc"))
        assertEquals("••••••••abcd", SecretMasker.maskSecret("secret1234abcd"))
        assertEquals("••••••••1234", SecretMasker.maskSecret("my-secret-1234"))
    }

    @Test
    fun `mask replaces secret template with name only`() {
        val text = "Connecting to {{secret:AI_API_KEY}} endpoint"
        val result = SecretMasker.mask(text)
        assertFalse(result.contains("AI_API_KEY_VALUE"))
        assertTrue(result.contains("[SECRET:AI_API_KEY]"))
        assertFalse(result.contains("{{secret:"))
    }

    @Test
    fun `mask replaces exact secret values`() {
        val secrets = mapOf("API_KEY" to "sk-1234567890abcdef")
        val text = "Key is sk-1234567890abcdef"
        val result = SecretMasker.mask(text, secrets)
        assertFalse(result.contains("sk-1234567890abcdef"))
        assertTrue(result.contains("••••••••cdef"))
    }

    @Test
    fun `mask hides bearer token in authorization header`() {
        val text = "Authorization: Bearer eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9"
        val result = SecretMasker.mask(text)
        assertFalse(result.contains("eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9"))
        assertTrue(result.contains("Authorization: Bearer ••••"))
    }

    @Test
    fun `safeErrorMessage masks secrets in throwable`() {
        val secrets = mapOf("KEY" to "super-secret-value")
        val ex = RuntimeException("Failed with super-secret-value")
        val result = SecretMasker.safeErrorMessage(ex, secrets)
        assertFalse(result.contains("super-secret-value"))
    }

    @Test
    fun `maskHeaders masks authorization`() {
        val headers = mapOf(
            "Authorization" to "Bearer token123",
            "Content-Type" to "application/json",
            "X-Api-Key" to "secret-key-456"
        )
        val result = SecretMasker.maskHeaders(headers)
        assertEquals("Authorization: ••••", result["Authorization"])
        assertEquals("application/json", result["Content-Type"])
        assertEquals("••••", result["X-Api-Key"])
    }

    @Test
    fun `containsUnmaskedSecret detects leaks`() {
        val secrets = mapOf("TOKEN" to "abc123secret")
        assertTrue(SecretMasker.containsUnmaskedSecret("log abc123secret here", secrets))
        assertFalse(SecretMasker.containsUnmaskedSecret("log [SECRET:TOKEN] here", secrets))
        assertFalse(SecretMasker.containsUnmaskedSecret("clean log", secrets))
    }
}
