package com.minis.aiautomationhub.integration.connectors

import com.minis.aiautomationhub.script.HttpResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import kotlinx.coroutines.runBlocking

class TelegramConnectorTest {

    private lateinit var connector: TestTelegramConnector

    @Before
    fun setUp() {
        connector = TestTelegramConnector()
    }

    @Test
    fun `connector properties`() {
        assertEquals("telegram", connector.id)
        assertEquals("Telegram", connector.name)
        assertEquals(ConnectorType.REST_API, connector.type)
        assertTrue(connector.capabilities.contains(ConnectorCapability.READ))
        assertFalse(connector.capabilities.contains(ConnectorCapability.WRITE))
        assertFalse(connector.requiresPermission)
        assertEquals(listOf("getMe"), connector.availableActions)
    }

    @Test
    fun `test connection success`() = runBlocking {
        connector.setMakeRequestResult(
            url = "https://api.telegram.org/botfake-token/getMe",
            result = HttpResult(
                success = true,
                statusCode = 200,
                body = "{\"ok\":true,\"result\":{\"id\":12345,\"name\":\"TestBot\"}}",
                errorMessage = null
            )
        )
        connector.testSecrets.values["BOT_TOKEN"] = "fake-token"

        val result = connector.testConnection()
        assertTrue(result.success)
        assertTrue(result.detail.contains("подтвердил"))
    }

    @Test
    fun `test connection token not configured`() = runBlocking {
        connector.testSecrets.values.remove("BOT_TOKEN")

        val result = connector.testConnection()
        assertFalse(result.success)
        assertTrue(result.detail.contains("не настроен"))
    }

    @Test
    fun `test connection API error`() = runBlocking {
        connector.setMakeRequestResult(
            url = "https://api.telegram.org/botfake-token/getMe",
            result = HttpResult(
                success = false,
                statusCode = 401,
                body = "",
                errorMessage = "Unauthorized"
            )
        )
        connector.testSecrets.values["BOT_TOKEN"] = "fake-token"

        val result = connector.testConnection()
        assertFalse(result.success)
        assertTrue(result.detail.contains("401"))
    }

    @Test
    fun `call getMe action`() = runBlocking {
        connector.setMakeRequestResult(
            url = "https://api.telegram.org/botfake-token/getMe",
            result = HttpResult(
                success = true,
                statusCode = 200,
                body = "{\"ok\":true}",
                errorMessage = null
            )
        )
        connector.testSecrets.values["BOT_TOKEN"] = "fake-token"

        val result = connector.call(action = "getMe", params = emptyMap())
        assertTrue(result is ConnectorResult.Success)
    }

    @Test
    fun `call unsupported action returns error`() = runBlocking {
        val result = connector.call(action = "sendMessage", params = emptyMap())
        assertTrue(result is ConnectorResult.Error)
        assertTrue(result.message.contains("не поддерживается"))
    }

    // ==================== TEST DOUBLE ====================

    private class TestTelegramConnector(
        val testSecrets: TestSecretStore = TestSecretStore()
    ) : TelegramConnector(
        secretStore = testSecrets,
        httpEngine = com.minis.aiautomationhub.script.HttpEngine()
    ) {
        override var config: ConnectorConfig = super.config
        private val makeRequestResults = mutableMapOf<String, HttpResult>()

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
