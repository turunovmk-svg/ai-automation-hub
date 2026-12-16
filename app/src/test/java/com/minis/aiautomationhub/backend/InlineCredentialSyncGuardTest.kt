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
    fun `allows any placeholder reference (not just secret) in sensitive headers`() {
        val script = mapOf(
            "steps" to listOf(mapOf(
                "headers" to mapOf(
                    "X-Session-Token" to "{{sessionToken}}",
                    "X-API-Key" to "{{apiKeyVar}}"
                )
            ))
        )
        assertFalse(containsInlineSensitiveHeader(script))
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
    fun `blocks hyphen and underscore variants of credential query names before sync`() {
        val literalUrls = listOf(
            "https://example.com/api?access_key=hardcoded",
            "https://example.com/api?x_access_key=hardcoded",
            "https://example.com/api?x-access-key=hardcoded",
            "https://example.com/api?x_api_key=hardcoded"
        )
        literalUrls.forEach { url ->
            assertTrue(url, containsInlineSensitiveHeader(mapOf("steps" to listOf(
                mapOf("type" to "http-request", "url" to url)
            ))))
        }

        val templated = mapOf("steps" to listOf(mapOf(
            "type" to "http-request",
            "url" to "https://example.com/api?x_access_key={{secret:API_KEY}}"
        )))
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

    // --- Strict sensitive header validation (AH-STRICT-HEADER-VALIDATION-01) ---

    @Test
    fun `authorization accepts exact Bearer secret placeholder`() {
        val script = mapOf(
            "steps" to listOf(mapOf(
                "type" to "http-request",
                "headers" to mapOf("Authorization" to "Bearer {{secret:API_TOKEN}}")
            ))
        )
        assertFalse(containsInlineSensitiveHeader(script))
    }

    @Test
    fun `authorization rejects Bearer secret placeholder with trailing text`() {
        val script = mapOf(
            "steps" to listOf(mapOf(
                "type" to "http-request",
                "headers" to mapOf("Authorization" to "Bearer {{secret:API_TOKEN}} extra")
            ))
        )
        assertTrue(containsInlineSensitiveHeader(script))
    }

    @Test
    fun `authorization rejects prefix before Bearer secret placeholder`() {
        val script = mapOf(
            "steps" to listOf(mapOf(
                "type" to "http-request",
                "headers" to mapOf("Authorization" to "prefix Bearer {{secret:API_TOKEN}}")
            ))
        )
        assertTrue(containsInlineSensitiveHeader(script))
    }

    @Test
    fun `authorization rejects literal pasted before secret placeholder`() {
        val script = mapOf(
            "steps" to listOf(mapOf(
                "type" to "http-request",
                "headers" to mapOf("Authorization" to "Bearer pasted{{secret:API_TOKEN}}")
            ))
        )
        assertTrue(containsInlineSensitiveHeader(script))
    }

    @Test
    fun `authorization rejects variable placeholder without Bearer`() {
        val script = mapOf(
            "steps" to listOf(mapOf(
                "type" to "http-request",
                "headers" to mapOf("Authorization" to "{{tokenVar}}")
            ))
        )
        assertTrue(containsInlineSensitiveHeader(script))
    }

    @Test
    fun `authorization rejects empty secret name`() {
        val script = mapOf(
            "steps" to listOf(mapOf(
                "type" to "http-request",
                "headers" to mapOf("Authorization" to "Bearer {{secret:}}")
            ))
        )
        assertTrue(containsInlineSensitiveHeader(script))
    }

    @Test
    fun `authorization rejects two placeholders in one value`() {
        val script = mapOf(
            "steps" to listOf(mapOf(
                "type" to "http-request",
                "headers" to mapOf("Authorization" to "Bearer {{secret:API_TOKEN}} {{other}}")
            ))
        )
        assertTrue(containsInlineSensitiveHeader(script))
    }

    @Test
    fun `other sensitive header accepts exact full-string placeholder`() {
        val script = mapOf(
            "steps" to listOf(mapOf(
                "type" to "http-request",
                "headers" to mapOf("X-API-Key" to "{{secret:API_KEY}}")
            ))
        )
        assertFalse(containsInlineSensitiveHeader(script))
    }

    @Test
    fun `other sensitive header rejects prefix before placeholder`() {
        val script = mapOf(
            "steps" to listOf(mapOf(
                "type" to "http-request",
                "headers" to mapOf("X-API-Key" to "prefix {{secret:API_TOKEN}}")
            ))
        )
        assertTrue(containsInlineSensitiveHeader(script))
    }

    @Test
    fun `other sensitive header rejects suffix after placeholder`() {
        val script = mapOf(
            "steps" to listOf(mapOf(
                "type" to "http-request",
                "headers" to mapOf("X-API-Key" to "{{secret:API_TOKEN}} suffix")
            ))
        )
        assertTrue(containsInlineSensitiveHeader(script))
    }

    @Test
    fun `other sensitive header rejects two placeholders in one value`() {
        val script = mapOf(
            "steps" to listOf(mapOf(
                "type" to "http-request",
                "headers" to mapOf("X-API-Key" to "{{secret:KEY1}}{{secret:KEY2}}")
            ))
        )
        assertTrue(containsInlineSensitiveHeader(script))
    }

    @Test
    fun `other sensitive header rejects unclosed or extra braces`() {
        val unclosed = mapOf(
            "steps" to listOf(mapOf(
                "type" to "http-request",
                "headers" to mapOf("X-API-Key" to "{{secret:API_TOKEN")
            ))
        )
        val extraBrace = mapOf(
            "steps" to listOf(mapOf(
                "type" to "http-request",
                "headers" to mapOf("X-API-Key" to "{{secret:API_TOKEN}}}")
            ))
        )
        assertTrue(containsInlineSensitiveHeader(unclosed))
        assertTrue(containsInlineSensitiveHeader(extraBrace))
    }

    @Test
    fun `empty variables are not rejected solely by isEmpty`() {
        // An empty variable value resolved at runtime is a runtime concern,
        // not a template validation failure. The template {{secret:EMPTY_VAR}}
        // has a valid non-empty secret name and correct syntax.
        val script = mapOf(
            "steps" to listOf(mapOf(
                "type" to "http-request",
                "headers" to mapOf("X-Custom-Token" to "{{secret:EMPTY_VAR}}")
            ))
        )
        assertFalse(containsInlineSensitiveHeader(script))
    }

    @Test
    fun `other sensitive header accepts valid variable placeholder`() {
        // Variables (not just secrets) are accepted in non-auth sensitive headers.
        val script = mapOf(
            "steps" to listOf(mapOf(
                "type" to "http-request",
                "headers" to mapOf("X-Session-Token" to "{{sessionToken}}")
            ))
        )
        assertFalse(containsInlineSensitiveHeader(script))
    }

    @Test
    fun `other sensitive header rejects invalid variable name`() {
        // Variable names must start with a letter or underscore and contain
        // only letters, digits, and underscores.
        val script = mapOf(
            "steps" to listOf(mapOf(
                "type" to "http-request",
                "headers" to mapOf("X-API-Key" to "{{123invalid}}")
            ))
        )
        assertTrue(containsInlineSensitiveHeader(script))
    }

    @Test
    fun `other sensitive header rejects variable with special characters`() {
        val script = mapOf(
            "steps" to listOf(mapOf(
                "type" to "http-request",
                "headers" to mapOf("X-Custom-Token" to "{{my-var!}}")
            ))
        )
        assertTrue(containsInlineSensitiveHeader(script))
    }

    @Test
    fun `authorization accepts exact Bearer secret placeholder via helper consistency`() {
        val script = mapOf(
            "steps" to listOf(mapOf(
                "type" to "http-request",
                "headers" to mapOf("Authorization" to "Bearer {{secret:API_TOKEN}}")
            ))
        )
        assertFalse(containsInlineSensitiveHeader(script))
    }

    @Test
    fun `proxy-authorization accepts exact Bearer secret placeholder`() {
        val script = mapOf(
            "steps" to listOf(mapOf(
                "type" to "http-request",
                "headers" to mapOf("Proxy-Authorization" to "Bearer {{secret:PROXY_TOKEN}}")
            ))
        )
        assertFalse(containsInlineSensitiveHeader(script))
    }

    @Test
    fun `proxy-authorization rejects variable placeholder`() {
        val script = mapOf(
            "steps" to listOf(mapOf(
                "type" to "http-request",
                "headers" to mapOf("Proxy-Authorization" to "Bearer {{tokenVar}}")
            ))
        )
        assertTrue(containsInlineSensitiveHeader(script))
    }

    @Test
    fun `cookie header accepts secret placeholder`() {
        val script = mapOf(
            "steps" to listOf(mapOf(
                "type" to "http-request",
                "headers" to mapOf("Cookie" to "{{secret:SESSION_ID}}")
            ))
        )
        assertFalse(containsInlineSensitiveHeader(script))
    }

    @Test
    fun `cookie header accepts variable placeholder`() {
        val script = mapOf(
            "steps" to listOf(mapOf(
                "type" to "http-request",
                "headers" to mapOf("Cookie" to "{{sessionId}}")
            ))
        )
        assertFalse(containsInlineSensitiveHeader(script))
    }

    // --- Sensitive body fields with variables (AH-HEADER-RULES-CONSISTENCY-04) ---

    @Test
    fun `body accepts secret placeholder in sensitive field`() {
        val script = mapOf(
            "steps" to listOf(mapOf(
                "type" to "http-request",
                "body" to """{"password":"{{secret:API_KEY}}"}"""
            ))
        )
        assertFalse(containsInlineSensitiveHeader(script))
    }

    @Test
    fun `body accepts variable placeholder in sensitive field`() {
        val script = mapOf(
            "steps" to listOf(mapOf(
                "type" to "http-request",
                "body" to """{"api_key":"{{apiToken}}"}"""
            ))
        )
        assertFalse(containsInlineSensitiveHeader(script))
    }

    @Test
    fun `body rejects literal token in sensitive field`() {
        val script = mapOf(
            "steps" to listOf(mapOf(
                "type" to "http-request",
                "body" to """{"password":"hardcoded-secret"}"""
            ))
        )
        assertTrue(containsInlineSensitiveHeader(script))
    }

    @Test
    fun `body rejects variable prefix in sensitive field`() {
        val script = mapOf(
            "steps" to listOf(mapOf(
                "type" to "http-request",
                "body" to """{"password":"prefix {{secret:API_KEY}}"}"""
            ))
        )
        assertTrue(containsInlineSensitiveHeader(script))
    }

    @Test
    fun `body rejects variable suffix in sensitive field`() {
        val script = mapOf(
            "steps" to listOf(mapOf(
                "type" to "http-request",
                "body" to """{"api_key":"{{secret:API_KEY}} suffix"}"""
            ))
        )
        assertTrue(containsInlineSensitiveHeader(script))
    }

    @Test
    fun `body rejects authorization with variable placeholder`() {
        val script = mapOf(
            "steps" to listOf(mapOf(
                "type" to "http-request",
                "headers" to mapOf("Authorization" to "{{apiToken}}"),
                "body" to """{"password":"{{apiToken}}"}"""
            ))
        )
        assertTrue(containsInlineSensitiveHeader(script))
    }

    @Test
    fun `body accepts non-sensitive field without credentials`() {
        val script = mapOf(
            "steps" to listOf(mapOf(
                "type" to "http-request",
                "body" to """{"message":"hello world"}"""
            ))
        )
        assertFalse(containsInlineSensitiveHeader(script))
    }

}
