package com.minis.aiautomationhub.integration.connectors

import com.minis.aiautomationhub.script.HttpResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import kotlinx.coroutines.runBlocking

class AiEndpointConnectorTest {

    private lateinit var connector: TestAiEndpointConnector

    @Before
    fun setUp() {
        connector = TestAiEndpointConnector()
    }

    @Test
    fun `connector properties`() {
        assertEquals("ai-endpoint", connector.id)
        assertEquals("AI Endpoint", connector.name)
        assertEquals(ConnectorType.REST_API, connector.type)
        assertTrue(connector.capabilities.contains(ConnectorCapability.READ))
        assertFalse(connector.capabilities.contains(ConnectorCapability.WRITE))
        assertFalse(connector.requiresPermission)
        assertEquals(listOf("checkHealth"), connector.availableActions)
    }

    @Test
    fun `test connection with base URL`() = runBlocking {
        connector.config = connector.config.copy(baseUrl = "https://api.example.com/generate")
        connector.setMakeRequestResult(
            url = "https://api.example.com/generate",
            result = HttpResult(
                success = true,
                statusCode = 200,
                body = "OK",
                errorMessage = null
            )
        )

        val result = connector.testConnection()
        assertTrue(result.success)
        assertTrue(result.detail.contains("ответил"))
    }

    @Test
    fun `test connection no base URL`() = runBlocking {
        connector.config = connector.config.copy(baseUrl = null)

        val result = connector.testConnection()
        assertFalse(result.success)
        assertTrue(result.detail.contains("не настроен"))
    }

    @Test
    fun `test connection invalid URL`() = runBlocking {
        connector.config = connector.config.copy(baseUrl = "not-a-url")

        val result = connector.testConnection()
        assertFalse(result.success)
        assertTrue(result.detail.contains("Некорректный"))
    }

    @Test
    fun `rejects unsafe URL forms before issuing a connectivity request`() = runBlocking {
        val unsafeUrls = listOf(
            "https://user:password@api.example.com/v1",
            "https://api.example.com/v1?token=secret",
            "https://api.example.com/v1#fragment",
            "https://api.example.com:99999/v1",
            "https://["
        )
        for (url in unsafeUrls) {
            connector.config = connector.config.copy(baseUrl = url)
            connector.resetRequestCount()
            val result = connector.testConnection()
            assertFalse("Expected $url to be rejected", result.success)
            assertEquals("Unsafe URL reached HTTP layer: $url", 0, connector.requestCount)
        }
    }

    @Test
    fun `test connection 500 error`() = runBlocking {
        connector.config = connector.config.copy(baseUrl = "https://api.example.com/generate")
        connector.setMakeRequestResult(
            url = "https://api.example.com/generate",
            result = HttpResult(
                success = false,
                statusCode = 500,
                body = "",
                errorMessage = "Internal Server Error"
            )
        )

        val result = connector.testConnection()
        assertFalse(result.success)
        assertTrue(result.detail.contains("HTTP 500"))
    }

    @Test
    fun `call checkHealth delegates to testEndpoint`() = runBlocking {
        connector.config = connector.config.copy(baseUrl = "https://api.example.com/generate")
        connector.setMakeRequestResult(
            url = "https://api.example.com/generate",
            result = HttpResult(
                success = true,
                statusCode = 200,
                body = "OK",
                errorMessage = null
            )
        )

        val result = connector.call(action = "checkHealth", params = emptyMap())
        assertTrue(result is ConnectorResult.Success)
        assertEquals("healthy", (result as ConnectorResult.Success).data)
    }

    @Test
    fun `call unsupported action`() = runBlocking {
        val result = connector.call(action = "generateText", params = emptyMap())
        assertTrue(result is ConnectorResult.Error)
        assertTrue(result.message.contains("не поддерживается"))
    }

    // ==================== TEST DOUBLE ====================

    private class TestAiEndpointConnector : AiEndpointConnector(
        secretStore = TestSecretStore(),
        httpEngine = com.minis.aiautomationhub.script.HttpEngine()
    ) {
        override var config: ConnectorConfig = super.config
        private val makeRequestResults = mutableMapOf<String, HttpResult>()
        var requestCount: Int = 0
            private set

        fun resetRequestCount() { requestCount = 0 }

        fun setMakeRequestResult(url: String, result: HttpResult) {
            makeRequestResults[url] = result
        }

        override suspend fun makeRequest(
            method: String,
            url: String,
            headers: Map<String, String>,
            body: String?,
            isCancelled: () -> Boolean
        ): com.minis.aiautomationhub.script.HttpResult {
            requestCount++
            return makeRequestResults[url] ?: super.makeRequest(method, url, headers, body, isCancelled)
        }
    }

    private class TestSecretStore : com.minis.aiautomationhub.script.SecretStore {
        val values = mutableMapOf<String, String>()

        override fun get(name: String): String? = values[name]
        override fun put(name: String, value: String) { values[name] = value }
        override fun delete(name: String) { values.remove(name) }
        override fun names(): List<String> = values.keys.toList()
        override fun replaceAll(values: Map<String, String>) { this.values.clear(); this.values.putAll(values) }
        override fun corruptedNames(): Set<String> = emptySet()
    }
}
