package com.minis.aiautomationhub.backend

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackendClientUrlPolicyTest {
    @Test
    fun acceptsOnlyValidHttpsUrlsWithoutEmbeddedCredentialsOrParameters() {
        assertTrue(isValidHttpsBackendUrl("https://api.example.com"))
        assertTrue(isValidHttpsBackendUrl("https://api.example.com/v1"))
        assertTrue(isValidHttpsBackendUrl("https://api.example.com:443/v1"))

        listOf(
            "",
            "http://api.example.com",
            "file:///tmp/backend",
            "https://user:pass@api.example.com",
            "https://api.example.com?token=secret",
            "https://api.example.com#fragment",
            "https://api.example.com:0",
            "https://api.example.com:65536",
            "https://api.example.com:99999",
            "https://",
            "https://["
        ).forEach { assertFalse("Expected rejection for $it", isValidHttpsBackendUrl(it)) }
    }
}
