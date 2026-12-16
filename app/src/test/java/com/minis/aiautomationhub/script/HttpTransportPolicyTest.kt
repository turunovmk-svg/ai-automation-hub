package com.minis.aiautomationhub.script

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HttpTransportPolicyTest {
    @Test
    fun `blocks sensitive credentials in URL queries even over HTTPS`() {
        assertTrue(containsSensitiveUrlCredential("https://example.com/callback?access_token=literal"))
        assertTrue(containsSensitiveUrlCredential("https://example.com/callback?api%5Fkey=literal"))
        assertFalse(containsSensitiveUrlCredential("https://example.com/callback?state=random"))
        assertFalse(containsSensitiveUrlCredential("https://example.com/path"))
    }

    @Test
    fun blocksSecretDerivedSubstitutionsOverCleartextHttp() {
        assertTrue(hasSecretDerivedSubstitution("Bearer {{secret:API_TOKEN}}") { false })
        assertTrue(hasSecretDerivedSubstitution("{{pageText}}") { name -> name == "pageText" })
        assertFalse(hasSecretDerivedSubstitution("{{ordinaryVariable}}") { false })
    }

    @Test
    fun blocksSensitiveHeadersQueryAndBodyOverHttp() {
        assertTrue(requiresHttpsForSensitiveHttpRequest(
            "http://api.example.com/post", null,
            mapOf("Authorization" to "Bearer token"), emptyMap(), false
        ))
        assertTrue(requiresHttpsForSensitiveHttpRequest(
            "http://api.example.com/post", null, emptyMap(),
            mapOf("access_token" to "value"), false
        ))
        assertTrue(requiresHttpsForSensitiveHttpRequest(
            "http://api.example.com/post?api_key=abc", null, emptyMap(), emptyMap(), false
        ))
        assertTrue(requiresHttpsForSensitiveHttpRequest(
            "http://api.example.com/bot123456:ABCDEFGHIJKLMNOPQRSTuvwx/sendMessage",
            null, emptyMap(), emptyMap(), false
        ))
        assertTrue(requiresHttpsForSensitiveHttpRequest(
            "http://api.example.com/api/access_token/literal-value",
            null, emptyMap(), emptyMap(), false
        ))
        assertFalse(requiresHttpsForSensitiveHttpRequest(
            "https://api.example.com/bot123456:ABCDEFGHIJKLMNOPQRSTuvwx/sendMessage",
            null, emptyMap(), emptyMap(), false
        ))
        assertTrue(requiresHttpsForSensitiveHttpRequest(
            "http://api.example.com/bot123456:ABCDEFGHIJKLMNOPQRSTUVWXYZ1234567890/sendMessage",
            null, emptyMap(), emptyMap(), false
        ))
        assertTrue(requiresHttpsForSensitiveHttpRequest(
            "http://api.example.com/post", """{"password":"value"}""",
            emptyMap(), emptyMap(), false
        ))
    }

    @Test
    fun `camelCase and header-style credential names are blocked over HTTP`() {
        listOf("accessToken", "clientSecret", "apiKey", "sessionId", "X-Refresh-Token", "XApiKey", "XAccessKey").forEach { name ->
            assertTrue("Expected sensitive header: $name", requiresHttpsForSensitiveHttpRequest(
                "http://api.example.com/post", null, mapOf(name to "literal-secret"), emptyMap(), false
            ))
            assertTrue("Expected sensitive query: $name", requiresHttpsForSensitiveHttpRequest(
                "http://api.example.com/post", null, emptyMap(), mapOf(name to "literal-secret"), false
            ))
        }
        listOf(
            """{"clientSecret":"secret"}""",
            """{"accessToken":"token"}""",
            """{"X-Api-Key":"key"}""",
            """{"refreshToken":"refresh"}"""
        ).forEach { body ->
            assertTrue("Expected sensitive body to require HTTPS: $body", requiresHttpsForSensitiveHttpRequest(
                "http://api.example.com/post", body, emptyMap(), emptyMap(), false
            ))
        }
        assertTrue(requiresHttpsForSensitiveHttpRequest(
            "http://api.example.com/api/accessToken/literal-value", null, emptyMap(), emptyMap(), false
        ))
        assertTrue(requiresHttpsForSensitiveHttpRequest(
            "http://api.example.com/api/clientSecret/literal-value", null, emptyMap(), emptyMap(), false
        ))
    }

    @Test
    fun permitsPublicCleartextRequestsOnlyWhenNoCredentialOrSecretDataIsPresent() {
        assertFalse(requiresHttpsForSensitiveHttpRequest(
            "http://api.example.com/status", null,
            mapOf("Accept" to "application/json"), emptyMap(), false
        ))
        assertFalse(requiresHttpsForSensitiveHttpRequest(
            "https://api.example.com/post", """{"password":"value"}""",
            mapOf("Authorization" to "Bearer token"), emptyMap(), true
        ))
        assertTrue(requiresHttpsForSensitiveHttpRequest(
            "http://api.example.com/post", null, emptyMap(), emptyMap(), true
        ))
    }
}
