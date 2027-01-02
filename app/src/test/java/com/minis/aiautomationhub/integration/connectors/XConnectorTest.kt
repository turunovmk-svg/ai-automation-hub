package com.minis.aiautomationhub.integration.connectors

import com.minis.aiautomationhub.script.HttpResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import kotlinx.coroutines.runBlocking

class XConnectorTest {

    private lateinit var connector: TestXConnector

    @Before
    fun setUp() {
        connector = TestXConnector()
    }

    @Test
    fun `connector properties`() {
        assertEquals("x", connector.id)
        assertEquals("X (Twitter)", connector.name)
        assertEquals(ConnectorType.REST_API, connector.type)
        assertTrue(connector.capabilities.contains(ConnectorCapability.READ))
        assertTrue(connector.capabilities.contains(ConnectorCapability.WRITE))
        assertTrue(connector.capabilities.contains(ConnectorCapability.REQUIRES_PERMISSION))
        assertTrue(connector.requiresPermission)
        assertTrue(connector.availableActions.contains("verifyCredentials"))
        assertTrue(connector.availableActions.contains("publishText"))
    }

    @Test
    fun `test connection success`() = runBlocking {
        connector.setMakeRequestResult(
            url = "https://api.x.com/2/users/me",
            result = HttpResult(
                success = true,
                statusCode = 200,
                body = "{\"data\":{\"id\":\"12345\",\"username\":\"testuser\"}}",
                errorMessage = null
            )
        )
        connector.testSecrets.values["X_ACCESS_TOKEN"] = "fake-token"

        val result = connector.testConnection()
        assertTrue(result.success)
        assertTrue(result.detail.contains("подтвердил"))
    }

    @Test
    fun `test connection token not configured`() = runBlocking {
        connector.testSecrets.values.remove("X_ACCESS_TOKEN")

        val result = connector.testConnection()
        assertFalse(result.success)
        assertTrue(result.detail.contains("не настроен"))
    }

    @Test
    fun `test connection rate limit 429`() = runBlocking {
        connector.setMakeRequestResult(
            url = "https://api.x.com/2/users/me",
            result = HttpResult(
                success = false,
                statusCode = 429,
                body = "",
                errorMessage = "Too Many Requests"
            )
        )
        connector.testSecrets.values["X_ACCESS_TOKEN"] = "fake-token"

        val result = connector.testConnection()
        assertFalse(result.success)
        assertTrue(result.detail.contains("429"))
    }

    @Test
    fun `verifyCredentials is read only and does not require confirmation`() = runBlocking {
        connector.setMakeRequestResult(
            url = "https://api.x.com/2/users/me",
            result = HttpResult(true, 200, """{"data":{"id":"12345","username":"testuser"}}""")
        )
        connector.testSecrets.values["X_ACCESS_TOKEN"] = "fake-token"
        val result = connector.call("verifyCredentials", emptyMap())
        assertTrue(result is ConnectorResult.Success)
    }

    @Test
    fun `publishText requires explicit user confirmation`() = runBlocking {
        connector.testSecrets.values["X_ACCESS_TOKEN"] = "fake-token"
        val result = connector.call(
            action = "publishText",
            params = mapOf("text" to "Тест")
        )
        assertTrue(result is ConnectorResult.RequiresConfirmation)
    }

    @Test
    fun `call publishText success`() = runBlocking {
        connector.setMakeRequestResult(
            url = "https://api.x.com/2/tweets",
            result = HttpResult(
                success = true,
                statusCode = 200,
                body = "{\"data\":{\"id\":\"1234567890\"}}",
                errorMessage = null
            )
        )
        connector.testSecrets.values["X_ACCESS_TOKEN"] = "fake-token"

        val result = connector.callEndpointForTest(
            action = "publishText",
            params = mapOf("text" to "Привет из AI Automation Hub")
        )
        assertTrue(result is ConnectorResult.Success)
        val success = result as ConnectorResult.Success
        assertNotNull(success.metadata["postId"])
    }

    @Test
    fun `call publishText text too long`() = runBlocking {
        val longText = "A".repeat(281)
        val result = connector.callEndpointForTest(
            action = "publishText",
            params = mapOf("text" to longText)
        )
        assertTrue(result is ConnectorResult.Error)
        assertTrue(result.message.contains("280 символов"))
    }

    @Test
    fun `call publishText empty text`() = runBlocking {
        val result = connector.callEndpointForTest(
            action = "publishText",
            params = mapOf("text" to "")
        )
        assertTrue(result is ConnectorResult.Error)
        assertTrue(result.message.contains("1 до 280"))
    }

    @Test
    fun `call publishText 401 unauthorized`() = runBlocking {
        connector.setMakeRequestResult(
            url = "https://api.x.com/2/tweets",
            result = HttpResult(
                success = false,
                statusCode = 401,
                body = "",
                errorMessage = "Unauthorized"
            )
        )
        connector.testSecrets.values["X_ACCESS_TOKEN"] = "fake-token"

        val result = connector.callEndpointForTest(
            action = "publishText",
            params = mapOf("text" to "Тест")
        )
        assertTrue(result is ConnectorResult.Error)
        assertTrue(result.message.contains("отклонил"))
    }

    @Test
    fun `call publishText 429 rate limit`() = runBlocking {
        connector.setMakeRequestResult(
            url = "https://api.x.com/2/tweets",
            result = HttpResult(
                success = false,
                statusCode = 429,
                body = "",
                errorMessage = "Too Many Requests"
            )
        )
        connector.testSecrets.values["X_ACCESS_TOKEN"] = "fake-token"

        val result = connector.callEndpointForTest(
            action = "publishText",
            params = mapOf("text" to "Тест")
        )
        assertTrue(result is ConnectorResult.Error)
        val error = result as ConnectorResult.Error
        assertTrue(error.retryable)
    }

    // ==================== TEST DOUBLE ====================

    private class TestXConnector(
        val testSecrets: TestSecretStore = TestSecretStore()
    ) : XConnector(
        secretStore = testSecrets,
        httpEngine = com.minis.aiautomationhub.script.HttpEngine()
    ) {
        override var config: ConnectorConfig = super.config
        private val makeRequestResults = mutableMapOf<String, HttpResult>()

        fun setMakeRequestResult(url: String, result: HttpResult) {
            makeRequestResults[url] = result
        }

        suspend fun callEndpointForTest(action: String, params: Map<String, Any>): ConnectorResult =
            callEndpoint(action, params) { false }

        override suspend fun makeRequest(
            method: String,
            url: String,
            headers: Map<String, String>,
            body: String?,
            isCancelled: () -> Boolean
        ): com.minis.aiautomationhub.script.HttpResult {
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
