package com.minis.aiautomationhub.integration.connectors

import com.minis.aiautomationhub.script.HttpResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import kotlinx.coroutines.runBlocking

class TikTokConnectorTest {

    private lateinit var connector: TestTikTokConnector

    @Before
    fun setUp() {
        connector = TestTikTokConnector()
    }

    @Test
    fun `connector properties`() {
        assertEquals("tiktok", connector.id)
        assertEquals("TikTok", connector.name)
        assertEquals(ConnectorType.REST_API, connector.type)
        assertTrue(connector.capabilities.contains(ConnectorCapability.READ))
        assertFalse(connector.capabilities.contains(ConnectorCapability.WRITE))
        assertFalse(connector.capabilities.contains(ConnectorCapability.REQUIRES_PERMISSION))
        assertFalse(connector.requiresPermission)
        assertFalse(connector.availableActions.contains("publishText"))
    }

    @Test
    fun `test connection success`() = runBlocking {
        connector.setMakeRequestResult(
            url = "https://open.tiktokapis.com/v2/user/info/?fields=open_id,display_name",
            result = HttpResult(
                success = true,
                statusCode = 200,
                body = "{\"data\":{\"user\":{\"open_id\":\"user123\",\"display_name\":\"TestUser\"}},\"error\":{\"code\":\"ok\"}}",
                errorMessage = null
            )
        )
        connector.testSecrets.values["TIKTOK_ACCESS_TOKEN"] = "fake-token"

        val result = connector.testConnection()
        assertTrue(result.success)
        assertTrue(result.detail.contains("подтвердил"))
    }

    @Test
    fun `test connection token not configured`() = runBlocking {
        connector.testSecrets.values.remove("TIKTOK_ACCESS_TOKEN")

        val result = connector.testConnection()
        assertFalse(result.success)
        assertTrue(result.detail.contains("не настроен"))
    }

    @Test
    fun `test connection 401`() = runBlocking {
        connector.setMakeRequestResult(
            url = "https://open.tiktokapis.com/v2/user/info/?fields=open_id,display_name",
            result = HttpResult(
                success = false,
                statusCode = 401,
                body = "",
                errorMessage = "Unauthorized"
            )
        )
        connector.testSecrets.values["TIKTOK_ACCESS_TOKEN"] = "fake-token"

        val result = connector.testConnection()
        assertFalse(result.success)
        assertTrue(result.detail.contains("401"))
    }

    @Test
    fun `call verifyUser delegates to testEndpoint`() = runBlocking {
        connector.setMakeRequestResult(
            url = "https://open.tiktokapis.com/v2/user/info/?fields=open_id,display_name",
            result = HttpResult(
                success = true,
                statusCode = 200,
                body = "{\"data\":{\"user\":{\"open_id\":\"user123\"}}}",
                errorMessage = null
            )
        )
        connector.testSecrets.values["TIKTOK_ACCESS_TOKEN"] = "fake-token"

        val result = connector.call(action = "verifyUser", params = emptyMap())
        assertTrue(result is ConnectorResult.Success)
    }

    @Test
    fun `call publishText returns not supported`() = runBlocking {
        val result = connector.call(
            action = "publishText",
            params = mapOf("text" to "Тест")
        )
        assertTrue(result is ConnectorResult.Error)
        assertTrue(result.message.contains("не поддерживается"))
    }

    @Test
    fun `call unsupported action`() = runBlocking {
        val result = connector.call(action = "uploadVideo", params = emptyMap())
        assertTrue(result is ConnectorResult.Error)
        assertTrue(result.message.contains("не поддерживается"))
    }

    // ==================== TEST DOUBLE ====================

    private class TestTikTokConnector(
        val testSecrets: TestSecretStore = TestSecretStore()
    ) : TikTokConnector(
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
