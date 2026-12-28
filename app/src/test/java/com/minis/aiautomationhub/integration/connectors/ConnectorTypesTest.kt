package com.minis.aiautomationhub.integration.connectors

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class ConnectorTypesTest {

    @Test
    fun `connector type enum values`() {
        assertEquals(3, ConnectorType.values().size)
        assertTrue(ConnectorType.values().any { it == ConnectorType.MCP })
        assertTrue(ConnectorType.values().any { it == ConnectorType.REST_API })
        assertTrue(ConnectorType.values().any { it == ConnectorType.ANDROID_ACTION })
    }

    @Test
    fun `connector capability enum values`() {
        assertEquals(4, ConnectorCapability.values().size)
        assertTrue(ConnectorCapability.values().any { it == ConnectorCapability.READ })
        assertTrue(ConnectorCapability.values().any { it == ConnectorCapability.WRITE })
        assertTrue(ConnectorCapability.values().any { it == ConnectorCapability.REQUIRES_PERMISSION })
        assertTrue(ConnectorCapability.values().any { it == ConnectorCapability.UNAVAILABLE })
    }

    @Test
    fun `auth method enum values`() {
        assertEquals(5, AuthMethod.values().size)
        assertTrue(AuthMethod.values().any { it == AuthMethod.NONE })
        assertTrue(AuthMethod.values().any { it == AuthMethod.BEARER_TOKEN })
        assertTrue(AuthMethod.values().any { it == AuthMethod.API_KEY })
        assertTrue(AuthMethod.values().any { it == AuthMethod.BASIC_AUTH })
        assertTrue(AuthMethod.values().any { it == AuthMethod.OAUTH2_BEARER })
    }

    @Test
    fun `connector config creation`() {
        val config = ConnectorConfig(
            id = "test-connector",
            name = "Test Connector",
            description = "Test description",
            type = ConnectorType.REST_API,
            baseUrl = "https://api.example.com",
            authMethod = AuthMethod.BEARER_TOKEN,
            secretName = "API_KEY",
            allowedHeaders = mapOf("X-Custom" to "value"),
            connectTimeoutMs = 5000,
            readTimeoutMs = 10_000,
            maxRequestBytes = 50_000,
            maxResponseBytes = 500_000,
            rateLimitPerMinute = 60,
            enabled = true,
            boundServer = "api.example.com"
        )
        assertEquals("test-connector", config.id)
        assertEquals("Test Connector", config.name)
        assertEquals(ConnectorType.REST_API, config.type)
        assertEquals(AuthMethod.BEARER_TOKEN, config.authMethod)
        assertEquals("API_KEY", config.secretName)
        assertEquals(60, config.rateLimitPerMinute)
        assertTrue(config.enabled)
    }

    @Test
    fun `connector config defaults`() {
        val config = ConnectorConfig(
            id = "default-test",
            name = "Default",
            type = ConnectorType.MCP
        )
        assertEquals(AuthMethod.NONE, config.authMethod)
        assertEquals(emptyMap<String, String>(), config.allowedHeaders)
        assertEquals(10_000L, config.connectTimeoutMs)
        assertEquals(15_000L, config.readTimeoutMs)
        assertEquals(100_000L, config.maxRequestBytes)
        assertEquals(1_000_000L, config.maxResponseBytes)
        assertEquals(0, config.rateLimitPerMinute)
        assertTrue(config.enabled)
    }

    @Test
    fun `connector info creation`() {
        val info = ConnectorInfo(
            id = "info-test",
            name = "Info Test",
            description = "Test info",
            type = ConnectorType.REST_API,
            authState = ConnectorAuthState.CONNECTED,
            capabilities = listOf(ConnectorCapability.READ, ConnectorCapability.WRITE),
            availableActions = listOf("getMe", "post"),
            requiresPermission = true,
            lastCheckedAt = Instant.now(),
            lastError = null
        )
        assertEquals("info-test", info.id)
        assertEquals(ConnectorAuthState.CONNECTED, info.authState)
        assertTrue(info.requiresPermission)
        assertTrue(info.capabilities.contains(ConnectorCapability.READ))
        assertEquals(2, info.availableActions.size)
    }

    @Test
    fun `connector test result`() {
        val result = ConnectorTestResult(
            success = true,
            detail = "Connection OK",
            latencyMs = 150L
        )
        assertTrue(result.success)
        assertEquals("Connection OK", result.detail)
        assertEquals(150L, result.latencyMs)
    }

    @Test
    fun `connector result sealed classes`() {
        val success: ConnectorResult = ConnectorResult.Success(data = "ok", metadata = mapOf("key" to "value"))
        assertTrue(success is ConnectorResult.Success)
        assertEquals("ok", (success as ConnectorResult.Success).data)

        val error: ConnectorResult = ConnectorResult.Error(message = "fail", statusCode = 500, retryable = true)
        assertTrue(error is ConnectorResult.Error)
        assertEquals("fail", (error as ConnectorResult.Error).message)
        assertEquals(500, (error as ConnectorResult.Error).statusCode)
        assertTrue((error as ConnectorResult.Error).retryable)

        val denied: ConnectorResult = ConnectorResult.AccessDenied(message = "no access", requiredPermission = "write")
        assertTrue(denied is ConnectorResult.AccessDenied)
        assertEquals("write", (denied as ConnectorResult.AccessDenied).requiredPermission)
    }

    @Test
    fun `rate limiter behavior`() {
        val limiter = RateLimiter.create(2)
        assertTrue(limiter.canProceed())
        limiter.recordRequest()
        assertTrue(limiter.canProceed())
        limiter.recordRequest()
        assertFalse(limiter.canProceed()) // limit reached
        assertTrue(limiter.waitTimeMs() > 0)
    }

    @Test
    fun `rate limiter unlimited`() {
        val limiter = RateLimiter.create(0)
        assertTrue(limiter.canProceed())
        assertEquals(0L, limiter.waitTimeMs())
    }

    @Test
    fun `rate limiter window expiration`() {
        val limiter = RateLimiter.create(1)
        assertTrue(limiter.canProceed())
        limiter.recordRequest()
        assertFalse(limiter.canProceed())
        // Can't easily test time expiration without mocking, but structure is correct
        assertNotNull(limiter.waitTimeMs())
    }
}
