package com.minis.aiautomationhub.mcp

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class McpValidatorRedactionTest {
    @Test
    fun redactsBearerTokensAndUrlQueryCredentials() {
        val message = "Request failed for https://user:password@example.com/mcp?token=private&session=secret Bearer abc123"
        val safe = McpValidator.redactSensitiveText(message)

        assertFalse(safe.contains("password"))
        assertFalse(safe.contains("private"))
        assertFalse(safe.contains("session=secret"))
        assertFalse(safe.contains("abc123"))
        assertTrue(safe.contains("https://example.com/mcp"))
        assertTrue(safe.contains("Bearer [скрыто]"))
    }

    @Test
    fun redactsTokenSecretAndAuthorizationAssignmentsAndMalformedUrls() {
        val safe = McpValidator.redactSensitiveText(
            "token: one-time-token; secret=secret-value; apiKey=camelSecret; authorization=auth-secret; https://?token=bad"
        )

        assertFalse(safe.contains("one-time-token"))
        assertFalse(safe.contains("secret-value"))
        assertFalse(safe.contains("camelSecret"))
        assertFalse(safe.contains("auth-secret"))
        assertFalse(safe.contains("bad"))
        assertTrue(safe.contains("[некорректный URL]"))
    }

    @Test
    fun redactsInlineSecretAssignmentsAndBoundsLongMessages() {
        val safe = McpValidator.redactSensitiveText("authorization: Bearer xyz api_key=supersecret " + "x".repeat(800))

        assertFalse(safe.contains("xyz"))
        assertFalse(safe.contains("supersecret"))
        assertTrue(safe.length <= 500)
    }
}
