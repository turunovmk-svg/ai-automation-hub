package com.minis.aiautomationhub.integration.connectors

import com.minis.aiautomationhub.script.SecretStore
import com.minis.aiautomationhub.script.HttpEngine
import com.minis.aiautomationhub.script.HttpRequestSpec
import com.minis.aiautomationhub.script.HttpResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import kotlinx.coroutines.runBlocking
import java.net.InetAddress

class ConnectorRegistryTest {

    private val secretStore = TestSecretStore(mapOf("API_KEY" to "test-key-123"))
    private val httpEngine = TestHttpEngine()

    @Before
    fun setUp() {
        ConnectorRegistry.getInstance().clear()
        httpEngine.responses.clear()
    }

    // ==================== REGISTRATION ====================

    @Test
    fun `register and get connector`() = runBlocking {
        val registry = ConnectorRegistry.getInstance()
        val connector = TestConnector("test-1", "Test Connector", ConnectorType.REST_API)
        registry.register(connector)

        assertEquals(connector, registry.get("test-1"))
        assertEquals(1, registry.all().size)
    }

    @Test
    fun `unregister connector`() = runBlocking {
        val registry = ConnectorRegistry.getInstance()
        registry.register(TestConnector("test-1", "Test", ConnectorType.REST_API))
        registry.unregister("test-1")

        assertNull(registry.get("test-1"))
        assertTrue(registry.all().isEmpty())
    }

    @Test
    fun `catalog returns info without secrets`() = runBlocking {
        val registry = ConnectorRegistry.getInstance()
        registry.register(TestConnector("tel", "Telegram", ConnectorType.REST_API))
        registry.register(TestConnector("x", "X (Twitter)", ConnectorType.REST_API))

        val catalog = registry.catalog()
        assertEquals(2, catalog.size)
        assertTrue(catalog.any { it.id == "tel" })
        assertTrue(catalog.any { it.id == "x" })
        // No secret values in catalog
        catalog.forEach { info ->
            assertFalse(info.name.contains("secret"))
            assertFalse(info.description?.contains("secret") ?: false)
        }
    }

    // ==================== SEARCH ====================

    @Test
    fun `search by name`() = runBlocking {
        val registry = ConnectorRegistry.getInstance()
        registry.register(TestConnector("tel", "Telegram Bot", ConnectorType.REST_API))
        registry.register(TestConnector("x", "X (Twitter)", ConnectorType.REST_API))

        val results = registry.search("Telegram")
        assertEquals(1, results.size)
        assertEquals("tel", results[0].id)
    }

    @Test
    fun `search by description`() = runBlocking {
        val registry = ConnectorRegistry.getInstance()
        registry.register(TestConnector("tel", "Telegram", ConnectorType.REST_API, "Send messages via Telegram"))
        registry.register(TestConnector("x", "X (Twitter)", ConnectorType.REST_API, "Post to X"))

        val results = registry.search("Post")
        assertEquals(1, results.size)
        assertEquals("x", results[0].id)
    }

    @Test
    fun `search by id`() = runBlocking {
        val registry = ConnectorRegistry.getInstance()
        registry.register(TestConnector("my-connector", "Test", ConnectorType.REST_API))

        val results = registry.search("my-connector")
        assertEquals(1, results.size)
    }

    @Test
    fun `search empty returns all`() = runBlocking {
        val registry = ConnectorRegistry.getInstance()
        registry.register(TestConnector("a", "A", ConnectorType.REST_API))
        registry.register(TestConnector("b", "B", ConnectorType.MCP))

        assertEquals(2, registry.search("").size)
    }

    // ==================== FILTERS ====================

    @Test
    fun `filter by type`() = runBlocking {
        val registry = ConnectorRegistry.getInstance()
        registry.register(TestConnector("tel", "Telegram", ConnectorType.REST_API))
        registry.register(TestConnector("mcp", "MCP Server", ConnectorType.MCP))
        registry.register(TestConnector("android", "Android Action", ConnectorType.ANDROID_ACTION))

        assertEquals(1, registry.filterByType(ConnectorType.MCP).size)
        assertEquals(1, registry.filterByType(ConnectorType.REST_API).size)
        assertEquals(1, registry.filterByType(ConnectorType.ANDROID_ACTION).size)
    }

    @Test
    fun `filter by auth state`() = runBlocking {
        val registry = ConnectorRegistry.getInstance()
        val connected = TestConnector("conn", "Connected", ConnectorType.REST_API)
        connected.updateAuthState(ConnectorAuthState.CONNECTED)
        val failed = TestConnector("fail", "Failed", ConnectorType.REST_API)
        failed.updateAuthState(ConnectorAuthState.FAILED)
        registry.register(connected)
        registry.register(failed)

        assertEquals(1, registry.filterByAuthState(ConnectorAuthState.CONNECTED).size)
        assertEquals(1, registry.filterByAuthState(ConnectorAuthState.FAILED).size)
    }

    @Test
    fun `filter by capabilities`() = runBlocking {
        val registry = ConnectorRegistry.getInstance()
        val readWrite = TestConnector("rw", "ReadWrite", ConnectorType.REST_API)
        readWrite.updateCapabilities(listOf(ConnectorCapability.READ, ConnectorCapability.WRITE))
        val readOnly = TestConnector("ro", "ReadOnly", ConnectorType.REST_API)
        readOnly.updateCapabilities(listOf(ConnectorCapability.READ))
        registry.register(readWrite)
        registry.register(readOnly)

        // Filter by READ only - both match
        assertEquals(2, registry.filterByCapabilities(ConnectorCapability.READ).size)
        // Filter by READ and WRITE - only readWrite matches
        assertEquals(1, registry.filterByCapabilities(ConnectorCapability.READ, ConnectorCapability.WRITE).size)
    }

    @Test
    fun `available for agent excludes unavailable and denied`() = runBlocking {
        val registry = ConnectorRegistry.getInstance()
        val ok = TestConnector("ok", "OK", ConnectorType.REST_API)
        ok.updateAuthState(ConnectorAuthState.CONNECTED)
        val unavailable = TestConnector("unavail", "Unavailable", ConnectorType.REST_API)
        unavailable.updateAuthState(ConnectorAuthState.UNAVAILABLE)
        val denied = TestConnector("denied", "Denied", ConnectorType.REST_API)
        denied.updateAuthState(ConnectorAuthState.DENIED)
        registry.register(ok)
        registry.register(unavailable)
        registry.register(denied)

        assertEquals(1, registry.availableForAgent().size)
        assertEquals("ok", registry.availableForAgent()[0].id)
    }

    @Test
    fun `requiring permission`() = runBlocking {
        val registry = ConnectorRegistry.getInstance()
        val withPerm = TestConnector("perm", "WithPerm", ConnectorType.REST_API)
        withPerm.updateRequiresPermission(true)
        val withoutPerm = TestConnector("noperm", "NoPerm", ConnectorType.REST_API)
        withoutPerm.updateRequiresPermission(false)
        registry.register(withPerm)
        registry.register(withoutPerm)

        assertEquals(1, registry.requiringPermission().size)
        assertEquals("perm", registry.requiringPermission()[0].id)
    }

    @Test
    fun `auto executable`() = runBlocking {
        val registry = ConnectorRegistry.getInstance()
        val auto = TestConnector("auto", "Auto", ConnectorType.REST_API)
        auto.updateAuthState(ConnectorAuthState.CONNECTED)
        auto.updateCapabilities(listOf(ConnectorCapability.READ))
        auto.updateRequiresPermission(false)
        val notAuto = TestConnector("notauto", "NotAuto", ConnectorType.REST_API)
        notAuto.updateAuthState(ConnectorAuthState.CONNECTED)
        notAuto.updateCapabilities(listOf(ConnectorCapability.WRITE, ConnectorCapability.REQUIRES_PERMISSION))
        notAuto.updateRequiresPermission(true)
        registry.register(auto)
        registry.register(notAuto)

        assertEquals(1, registry.autoExecutable().size)
        assertEquals("auto", registry.autoExecutable()[0].id)
    }

    // ==================== TEST ALL ====================

    @Test
    fun `test all connections`() = runBlocking {
        val registry = ConnectorRegistry.getInstance()
        val conn1 = TestConnector("c1", "Connector 1", ConnectorType.REST_API)
        conn1.setTestResult(ConnectorTestResult(success = true, detail = "OK", latencyMs = 100L))
        val conn2 = TestConnector("c2", "Connector 2", ConnectorType.REST_API)
        conn2.setTestResult(ConnectorTestResult(success = false, detail = "Failed"))
        registry.register(conn1)
        registry.register(conn2)

        val results = registry.testAllConnections()
        assertEquals(2, results.size)
        assertTrue(results["c1"]!!.success)
        assertFalse(results["c2"]!!.success)
    }

    // ==================== TEST DOUBLES ====================

    private class TestSecretStore(private val values: Map<String, String>) : SecretStore {
        override fun get(name: String): String? = values[name]
        override fun put(name: String, value: String) {}
        override fun delete(name: String) {}
        override fun names(): List<String> = values.keys.toList()
        override fun replaceAll(values: Map<String, String>) {}
        override fun corruptedNames(): Set<String> = emptySet()
    }

    private class TestHttpEngine : HttpEngine(
        addressChecker = { _, _ -> null },
        dnsResolver = { host -> listOf(InetAddress.getByName(host)) }
    ) {
        val responses = mutableMapOf<String, HttpResult>()

        fun setResponse(url: String, result: HttpResult) {
            responses[url] = result
        }

        override fun execute(request: HttpRequestSpec, isCancelled: () -> Boolean = { false }): HttpResult {
            return responses[request.url] ?: HttpResult(
                success = true,
                statusCode = 200,
                body = "{}",
                errorMessage = null
            )
        }
    }

    private class TestConnector(
        override val id: String,
        override val name: String,
        override val type: ConnectorType,
        override val description: String? = null
    ) : Connector {
        override val config: ConnectorConfig = ConnectorConfig(id = id, name = name, type = type)
        override val authState: ConnectorAuthState get() = _authState
        override val capabilities: List<ConnectorCapability> get() = _capabilities
        override val availableActions: List<String> get() = _availableActions
        override val requiresPermission: Boolean get() = _requiresPermission

        private var _authState = ConnectorAuthState.NOT_CONFIGURED
        private var _capabilities = listOf(ConnectorCapability.READ)
        private var _availableActions = listOf("test")
        private var _requiresPermission = false
        private var _testResult = ConnectorTestResult(success = true, detail = "OK")

        fun updateAuthState(state: ConnectorAuthState) { _authState = state }
        fun updateCapabilities(caps: List<ConnectorCapability>) { _capabilities = caps }
        fun updateRequiresPermission(req: Boolean) { _requiresPermission = req }
        fun setTestResult(result: ConnectorTestResult) { _testResult = result }

        override suspend fun testConnection(): ConnectorTestResult = _testResult

        override suspend fun call(
            action: String,
            params: Map<String, Any>,
            isCancelled: () -> Boolean = { false }
        ): ConnectorResult {
            return ConnectorResult.Success(data = "called $action")
        }

        override fun info(): ConnectorInfo = ConnectorInfo(
            id = id,
            name = name,
            description = description,
            type = type,
            authState = authState,
            capabilities = capabilities,
            availableActions = availableActions,
            requiresPermission = requiresPermission
        )
    }
}
