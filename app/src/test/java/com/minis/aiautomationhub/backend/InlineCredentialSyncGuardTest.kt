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
    fun `ignores ordinary non-sensitive headers`() {
        val script = mapOf(
            "steps" to listOf(mapOf(
                "headers" to mapOf("Content-Type" to "application/json", "Accept" to "*/*")
            ))
        )
        assertFalse(containsInlineSensitiveHeader(script))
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
    fun `blocks credentials in open-url including HTTPS and secret placeholders`() {
        assertTrue(containsInlineSensitiveHeader(mapOf("steps" to listOf(mapOf(
            "type" to "open-url", "url" to "https://example.com/?access_token=literal"
        )))))
        assertTrue(containsInlineSensitiveHeader(mapOf("steps" to listOf(mapOf(
            "type" to "open-url", "url" to "https://example.com/api-key/literal"
        )))))
        assertTrue(containsInlineSensitiveHeader(mapOf("steps" to listOf(mapOf(
            "type" to "open-url", "url" to "https://example.com/?token={{secret:API_TOKEN}}"
        )))))
        assertFalse(containsInlineSensitiveHeader(mapOf("steps" to listOf(mapOf(
            "type" to "open-url", "url" to "https://example.com/status"
        )))))
        // Secret placeholders remain valid for HTTP requests, which resolve them in a header/body.
        assertFalse(containsInlineSensitiveHeader(mapOf("steps" to listOf(mapOf(
            "type" to "http-request", "url" to "https://example.com/?access_token={{secret:API_TOKEN}}"
        )))))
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
