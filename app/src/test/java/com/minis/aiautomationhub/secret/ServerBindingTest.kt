package com.minis.aiautomationhub.secret

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ServerBindingTest {

    private val servers = listOf("api.example.com", "auth.example.com")

    @Test
    fun `isAuthorised allows exact host match`() {
        assertTrue(ServerBinding.isAuthorised("api.example.com", servers))
        assertTrue(ServerBinding.isAuthorised("API.EXAMPLE.COM", servers)) // case-insensitive
    }

    @Test
    fun `isAuthorised allows subdomain of authorised server`() {
        assertTrue(ServerBinding.isAuthorised("sub.api.example.com", servers))
    }

    @Test
    fun `isAuthorised rejects unrelated host`() {
        assertFalse(ServerBinding.isAuthorised("evil.com", servers))
        assertFalse(ServerBinding.isAuthorised("api.evil.com", servers))
        assertFalse(ServerBinding.isAuthorised("", servers))
        assertFalse(ServerBinding.isAuthorised("api.example.com", emptyList()))
    }

    @Test
    fun `extractHost returns null for invalid URL`() {
        assertNull(ServerBinding.extractHost("not-a-url"))
        assertNull(ServerBinding.extractHost(""))
    }

    @Test
    fun `extractHost returns host for valid HTTPS URL`() {
        assertEquals("api.example.com", ServerBinding.extractHost("https://api.example.com/v1/run"))
    }

    @Test
    fun `filterAuthHeaders keeps auth when host authorised`() {
        val headers = mapOf("Authorization" to "Bearer x", "Content-Type" to "application/json")
        val (result, stripped) = ServerBinding.filterAuthHeaders(headers, "api.example.com", servers)
        assertFalse(stripped)
        assertEquals("Bearer x", result["Authorization"])
    }

    @Test
    fun `filterAuthHeaders strips auth when host not authorised`() {
        val headers = mapOf("Authorization" to "Bearer x", "Content-Type" to "application/json")
        val (result, stripped) = ServerBinding.filterAuthHeaders(headers, "evil.com", servers)
        assertTrue(stripped)
        assertNull(result["Authorization"])
        assertEquals("application/json", result["Content-Type"])
    }

    @Test
    fun `isRedirectSafe allows same host`() {
        assertTrue(ServerBinding.isRedirectSafe("api.example.com", "https://api.example.com/new", servers))
    }

    @Test
    fun `isRedirectSafe allows subdomain redirect`() {
        assertTrue(ServerBinding.isRedirectSafe("api.example.com", "https://sub.api.example.com/new", servers))
    }

    @Test
    fun `isRedirectSafe rejects different host`() {
        assertFalse(ServerBinding.isRedirectSafe("api.example.com", "https://evil.com/new", servers))
        assertFalse(ServerBinding.isRedirectSafe("api.example.com", "https://api.evil.com/new", servers))
    }

    // Helper for assertNull since kotlin.test doesn't have it by default in JUnit4
    private fun assertNull(value: Any?) {
        org.junit.Assert.assertNull(value)
    }
}
