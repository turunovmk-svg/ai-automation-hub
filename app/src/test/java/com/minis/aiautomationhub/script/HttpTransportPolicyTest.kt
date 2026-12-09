package com.minis.aiautomationhub.script

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HttpTransportPolicyTest {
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
            "http://api.example.com/post", """{"password":"value"}""",
            emptyMap(), emptyMap(), false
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
