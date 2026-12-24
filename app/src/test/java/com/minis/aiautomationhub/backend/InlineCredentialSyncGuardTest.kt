package com.minis.aiautomationhub.backend

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InlineCredentialSyncGuardTest {
    @Test
    fun `detects inline authorization headers`() {
        val script = mapOf(
            "id" to "one",
            "steps" to listOf(mapOf(
                "type" to "http-request",
                "headers" to mapOf("Authorization" to "Bearer pasted-token")
            ))
        )
        assertTrue(containsInlineSensitiveHeader(script))
    }

    @Test
    fun `allows secret placeholders in sensitive headers`() {
        val script = mapOf(
            "steps" to listOf(mapOf(
                "headers" to mapOf(
                    "Authorization" to "Bearer {{secret:API_TOKEN}}",
                    "X-Session-Token" to "{{sessionToken}}"
                )
            ))
        )
        assertFalse(containsInlineSensitiveHeader(script))
    }

    @Test
    fun `blocks secret placeholders in X post text before cloud sync`() {
        assertTrue(containsInlineSensitiveHeader(mapOf(
            "steps" to listOf(mapOf(
                "type" to "x-publish-text",
                "text" to "Key: {{secret:API_KEY}}"
            ))
        )))
        assertFalse(containsInlineSensitiveHeader(mapOf(
            "steps" to listOf(mapOf(
                "type" to "x-publish-text",
                "text" to "Hello from workflow"
            ))
        )))
    }

    @Test
    fun `checks nested workflow steps`() {
        val script = mapOf(
            "steps" to listOf(mapOf(
                "type" to "loop",
                "body" to listOf(mapOf(
                    "type" to "http-request",
                    "headers" to mapOf("X-API-Key" to "hardcoded-key")
                ))
            ))
        )
        assertTrue(containsInlineSensitiveHeader(script))
    }

    @Test
    fun `detects custom auth key credential and session headers`() {
        val unsafe = mapOf("headers" to mapOf(
            "X-Auth-Key" to "pasted-auth-key",
            "X-Client-Credential" to "pasted-credential",
            "X-Session-Id" to "pasted-session",
            "X-Feature-Flag" to "enabled"
        ))
        assertTrue(containsInlineSensitiveHeader(unsafe))
    }

    @Test
    fun `allows whole placeholders for custom sensitive headers`() {
        val safe = mapOf("headers" to mapOf(
            "X-Auth-Key" to "{{secret:AUTH_KEY}}",
            "X-Client-Credential" to "{{credentialVar}}",
            "X-Session-Id" to "{{sessionId}}"
        ))
        assertFalse(containsInlineSensitiveHeader(safe))
    }

    @Test
    fun `ignores ordinary non-sensitive headers`() {
        val script = mapOf(
            "steps" to listOf(mapOf(
                "headers" to mapOf("Content-Type" to "application/json", "Accept" to "*/*", "Idempotency-Key" to "retry-123")
            ))
        )
        assertFalse(containsInlineSensitiveHeader(script))
    }
    @Test
    fun `rejects authorization secret placeholders without Bearer scheme`() {
        assertTrue(containsInlineSensitiveHeader(mapOf(
            "headers" to mapOf("Authorization" to "{{secret:API_TOKEN}}")
        )))
        assertTrue(containsInlineSensitiveHeader(mapOf(
            "headers" to mapOf("Proxy-Authorization" to "{{secret:PROXY_TOKEN}}")
        )))
        assertFalse(containsInlineSensitiveHeader(mapOf(
            "headers" to mapOf("Authorization" to "Bearer {{secret:API_TOKEN}}")
        )))
    }

    @Test
    fun `rejects ordinary variable placeholders in sensitive headers`() {
        val script = mapOf("headers" to mapOf("Authorization" to "{{tokenVar}}"))
        assertTrue(containsInlineSensitiveHeader(script))
    }

    @Test
    fun `rejects literals even when a placeholder is embedded in the header`() {
        val script = mapOf(
            "steps" to listOf(mapOf(
                "headers" to mapOf("Authorization" to "Bearer pasted{{secret:API_TOKEN}}")
            ))
        )
        assertTrue(containsInlineSensitiveHeader(script))
    }

    @Test
    fun `blocks legacy literal credential query values before cloud sync`() {
        val literal = mapOf("steps" to listOf(mapOf(
            "type" to "http-request",
            "url" to "https://example.com/api?access_token=hardcoded"
        )))
        val templated = mapOf("steps" to listOf(mapOf(
            "type" to "http-request",
            "url" to "https://example.com/api?access_token={{secret:API_TOKEN}}"
        )))
        assertTrue(containsInlineSensitiveHeader(literal))
        assertFalse(containsInlineSensitiveHeader(templated))
    }

    @Test
    fun `blocks literal credentials embedded in legacy HTTP bodies`() {
        val literal = mapOf("steps" to listOf(mapOf(
            "type" to "http-request",
            "body" to """{"access_token":"hardcoded-secret"}"""
        )))
        val templated = mapOf("steps" to listOf(mapOf(
            "type" to "http-request",
            "body" to """{"access_token":"{{secret:API_TOKEN}}"}"""
        )))
        assertTrue(containsInlineSensitiveHeader(literal))
        assertFalse(containsInlineSensitiveHeader(templated))
    }

}
