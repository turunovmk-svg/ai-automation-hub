package com.minis.aiautomationhub.script

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HeaderSecretValidatorTest {
    @Test
    fun `accepts only full-value placeholders for sensitive headers`() {
        assertFalse(HeaderSecretValidator.hasUnsafeSensitiveHeaders(mapOf(
            "Authorization" to "Bearer {{secret:API_KEY}}",
            "Proxy-Authorization" to "Bearer {{secret:PROXY_KEY}}",
            "Proxy_Authorization" to "Bearer {{secret:PROXY_KEY}}",
            "X-Api-Key" to "{{secret:SERVICE_KEY}}",
            "X-Auth-Token" to "{{tokenVariable}}",
            "Content-Type" to "application/json"
        )))
    }

    @Test
    fun `rejects literal and partial sensitive header values`() {
        listOf(
            mapOf("Authorization" to "Bearer literal-token"),
            mapOf("Authorization" to "{{secret:API_KEY}}"),
            mapOf("Proxy_Authorization" to "{{secret:PROXY_KEY}}"),
            mapOf("Proxy_Authorization" to "Bearer {{secret:PROXY_KEY}} suffix"),
            mapOf("X-Api-Key" to "prefix {{secret:API_KEY}}"),
            mapOf("X_Api_Key" to "literal-api-key"),
            mapOf("X-Authorization" to "Bearer literal-token"),
            mapOf("X-Cookie" to "session=literal"),
            mapOf("X-Client-Key" to "client-secret"),
            mapOf("X-Signature" to "literal-signature"),
            mapOf("X-Auth-Token" to "{{tokenVariable}} suffix")
        ).forEach { headers ->
            assertTrue("Should reject $headers", HeaderSecretValidator.hasUnsafeSensitiveHeaders(headers))
        }
    }
}
