package com.minis.aiautomationhub.script

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HeaderSecretValidatorTest {
    @Test fun authorizationRequiresBearerSecretPlaceholder() {
        assertFalse(HeaderSecretValidator.hasUnsafeSensitiveHeaders(
            mapOf("Authorization" to "Bearer {{secret:API_TOKEN}}")
        ))
        assertFalse(HeaderSecretValidator.hasUnsafeSensitiveHeaders(
            mapOf("Proxy-Authorization" to "Bearer {{secret:proxy.token}}")
        ))
        listOf(
            "token",
            "Bearer token",
            "Basic {{secret:API_TOKEN}}",
            "Bearer {{API_TOKEN}}",
            "Bearer {{secret:API_TOKEN}} extra",
            "{{secret:API_TOKEN}}"
        ).forEach { value ->
            assertTrue(value, HeaderSecretValidator.hasUnsafeSensitiveHeaders(mapOf("Authorization" to value)))
        }
    }

    @Test fun otherSensitiveHeadersRequireWholeValuePlaceholder() {
        assertFalse(HeaderSecretValidator.hasUnsafeSensitiveHeaders(
            mapOf("X-Api-Key" to "{{secret:API_KEY}}")
        ))
        listOf("X-ApiKey", "XAccessKey", "XClientKey", "XPrivateKey").forEach { name ->
            assertTrue("Compact sensitive header must be protected: $name",
                HeaderSecretValidator.hasUnsafeSensitiveHeaders(mapOf(name to "hardcoded-token")))
            assertFalse("Whole-value secret placeholder should be accepted: $name",
                HeaderSecretValidator.hasUnsafeSensitiveHeaders(mapOf(name to "{{secret:API_KEY}}")))
        }
        assertFalse(HeaderSecretValidator.hasUnsafeSensitiveHeaders(
            mapOf("Cookie" to "{{sessionCookie}}")
        ) { name -> name == "sessionCookie" })
        assertTrue(HeaderSecretValidator.hasUnsafeSensitiveHeaders(
            mapOf("Cookie" to "{{sessionCookie}}")
        ))
        listOf(
            "key",
            "prefix {{secret:API_KEY}}",
            "{{secret:API_KEY}} suffix",
            ""
        ).forEach { value ->
            assertTrue(value, HeaderSecretValidator.hasUnsafeSensitiveHeaders(mapOf("X-Api-Key" to value)))
        }
    }

    @Test fun ordinaryHeadersRemainUnrestricted() {
        assertFalse(HeaderSecretValidator.hasUnsafeSensitiveHeaders(
            mapOf(
                "Content-Type" to "application/json",
                "X-Request-Id" to "abc-123",
                "Idempotency-Key" to "retry-123"
            )
        ))
    }
}
