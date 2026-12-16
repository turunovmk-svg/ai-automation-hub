package com.minis.aiautomationhub.script

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HttpTransportPolicyTest {
    @Test
    fun `blocks sensitive credentials in URL queries even over HTTPS`() {
        assertTrue(containsSensitiveUrlCredential("https://example.com/callback?access_token=literal"))
        assertTrue(containsSensitiveUrlCredential("https://example.com/callback?api%5Fkey=literal"))
        assertTrue(containsSensitiveUrlCredential("https://example.com/callback?accessToken=literal"))
        assertTrue(containsSensitiveUrlCredential("https://example.com/callback?clientSecret=literal"))
        assertTrue(containsSensitiveUrlCredential("https://example.com/callback?user%5BsessionId%5D=literal"))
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
        assertTrue(requiresHttpsForSensitiveHttpRequest(
            "http://example.com/api/session/session-id", null, emptyMap(), emptyMap(), false
        ))
        assertTrue(requiresHttpsForSensitiveHttpRequest(
            "http://example.com/api/accessToken/literal-value", null, emptyMap(), emptyMap(), false
        ))
        assertTrue(requiresHttpsForSensitiveHttpRequest(
            "http://example.com/api/clientSecret/literal-value", null, emptyMap(), emptyMap(), false
        ))
        assertTrue(requiresHttpsForSensitiveHttpRequest(
            "http://example.com/api/signature/abc123", null, emptyMap(), emptyMap(), false
        ))
        assertTrue(requiresHttpsForSensitiveHttpRequest(
            "http://example.com/api/client_secret/abc123", null, emptyMap(), emptyMap(), false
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
        assertTrue(requiresHttpsForSensitiveHttpRequest(
            "http://api.example.com/post", """{"clientSecret":"literal-secret"}""",
            emptyMap(), emptyMap(), false
        ))
        assertTrue(requiresHttpsForSensitiveHttpRequest(
            "http://api.example.com/post", """{"accessToken":"literal-token"}""",
            emptyMap(), emptyMap(), false
        ))
        assertTrue(requiresHttpsForSensitiveHttpRequest(
            "http://api.example.com/post", """{"X-Api-Key":"header-shaped-secret"}""",
            emptyMap(), emptyMap(), false
        ))
        assertTrue(requiresHttpsForSensitiveHttpRequest(
            "http://api.example.com/post", """{"refreshToken":"refresh-secret"}""",
            emptyMap(), emptyMap(), false
        ))
    }

    @Test
    fun `camelCase credential names are sensitive in headers and query maps`() {
        listOf("accessToken", "clientSecret", "apiKey", "sessionId", "XRefreshToken").forEach { name ->
            assertTrue("Expected sensitive name: $name", requiresHttpsForSensitiveHttpRequest(
                "http://api.example.com/post", null,
                mapOf(name to "literal-secret"), emptyMap(), false
            ))
            assertTrue("Expected sensitive query name: $name", requiresHttpsForSensitiveHttpRequest(
                "http://api.example.com/post", null,
                emptyMap(), mapOf(name to "literal-secret"), false
            ))
        }
    }

    @Test
    fun sessionCredentialAndSignatureHeadersAreSensitiveAcrossPolicies() {
        listOf(
            "X-Session-Id",
            "X-Credential",
            "X-Signature",
            "X-Refresh-Token"
        ).forEach { name ->
            assertTrue("Header should be classified as sensitive: $name", HeaderSecretValidator.isSensitiveHeaderName(name))
            assertTrue(
                "Cleartext request should be blocked for $name",
                requiresHttpsForSensitiveHttpRequest(
                    "http://api.example.com/post",
                    null,
                    mapOf(name to "literal-secret"),
                    emptyMap(),
                    false
                )
            )
        }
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
