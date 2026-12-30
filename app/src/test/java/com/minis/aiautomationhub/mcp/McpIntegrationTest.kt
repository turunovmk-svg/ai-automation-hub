package com.minis.aiautomationhub.mcp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Before
import org.junit.Test
import kotlinx.coroutines.runBlocking
import org.json.JSONObject

class McpIntegrationTest {

    private val testPort = java.net.ServerSocket(0).use { it.localPort }

    @Before
    fun setUp() {
        TestMcpServer.stopInstance()
        McpClientImpl.getInstance().shutdown()
    }

    @After
    fun tearDown() {
        TestMcpServer.stopInstance()
        McpClientImpl.getInstance().shutdown()
    }

    // ==================== HANDSHAKE ====================

    @Test
    fun `handshake with real MCP server returns server info`() = runBlocking {
        TestMcpServer.start(
            port = testPort,
            tools = listOf(
                TestMcpToolDef("echo", "Echoes back text", mapOf("type" to "object",
                    "properties" to mapOf("text" to mapOf("type" to "string")),
                    "required" to listOf("text")
                ))
            )
        )

        val client = McpClientImpl.getInstance()
        val config = McpServerConfig(
            id = "test-1",
            name = "Test Server",
            url = "http://127.0.0.1:$testPort"
        )

        val result = client.connect(config)
        assertTrue("MCP connect failed: $result", result is McpConnectionResult.Success)
        val success = result as McpConnectionResult.Success
        assertEquals("2024-11-05", success.protocolVersion)
        assertEquals("Test MCP Server", success.serverName)
        assertTrue(success.capabilities.tools)
        assertEquals(McpConnectionState.CONNECTED, client.getConnectionState("test-1"))

        client.disconnect("test-1")
        assertEquals(McpConnectionState.DISCONNECTED, client.getConnectionState("test-1"))
    }

    @Test
    fun `handshake with invalid URL returns error`() = runBlocking {
        val client = McpClientImpl.getInstance()
        val config = McpServerConfig(
            id = "bad-1",
            name = "Bad",
            url = "not-a-url"
        )

        val result = client.connect(config)
        assertTrue(result is McpConnectionResult.Error)
        val error = result as McpConnectionResult.Error
        assertEquals(McpConnectionState.ERROR, error.state)
    }

    @Test
    fun `stdio transport is unsupported on Android`() = runBlocking {
        val client = McpClientImpl.getInstance()
        val config = McpServerConfig(
            id = "stdio-1",
            name = "Stdio",
            transport = McpTransportType.STDIO_UNSUPPORTED,
            url = "stdio://command"
        )

        val result = client.connect(config)
        assertTrue(result is McpConnectionResult.Error)
        val error = result as McpConnectionResult.Error
        assertTrue(error.message.contains("stdio"))
    }

    // ==================== TOOL DISCOVERY ====================

    @Test
    fun `listTools returns real tool descriptions from server`() = runBlocking {
        TestMcpServer.start(
            port = testPort,
            tools = listOf(
                TestMcpToolDef("echo", "Echoes text", mapOf(
                    "type" to "object",
                    "properties" to mapOf("text" to mapOf("type" to "string")),
                    "required" to listOf("text")
                )),
                TestMcpToolDef("reverse", "Reverses text", mapOf(
                    "type" to "object",
                    "properties" to mapOf("text" to mapOf("type" to "string"))
                ))
            )
        )

        val client = McpClientImpl.getInstance()
        val config = McpServerConfig(
            id = "discovery-1",
            name = "Discovery",
            url = "http://127.0.0.1:$testPort"
        )

        val connectResult = client.connect(config)
        assertTrue("MCP connect failed: $connectResult", connectResult is McpConnectionResult.Success)

        val toolsResult = client.listTools("discovery-1")
        assertTrue("tools/list failed: $toolsResult", toolsResult is McpToolsResult.Success)
        val tools = (toolsResult as McpToolsResult.Success).tools
        assertEquals(2, tools.size)
        assertEquals("echo", tools[0].name)
        assertEquals("Echoes text", tools[0].description)
        assertNotNull(tools[0].inputSchema)
        assertEquals("discovery-1", tools[0].serverId)
        assertEquals("reverse", tools[1].name)
        assertEquals("Reverses text", tools[1].description)

        // Original names preserved (no translation)
        assertTrue(tools.any { it.name == "echo" })
        assertTrue(tools.any { it.name == "reverse" })

        client.disconnect("discovery-1")
    }

    // ==================== AUTHENTICATION ====================

    @Test
    fun `bearer token is sent and validated by server`() = runBlocking {
        TestMcpServer.start(
            port = testPort,
            bearerToken = "test-secret-token",
            tools = listOf(TestMcpToolDef("echo", null, emptyMap()))
        )

        val client = McpClientImpl.getInstance()
        val config = McpServerConfig(
            id = "auth-1",
            name = "Auth",
            url = "http://127.0.0.1:$testPort",
            bearerToken = "test-secret-token"
        )

        val result = client.connect(config)
        assertTrue("MCP connect failed: $result", result is McpConnectionResult.Success)

        // Tool call should succeed with valid token
        val callResult = client.callTool("auth-1", "echo", mapOf("text" to "hello"))
        assertTrue("tools/call failed: $callResult", callResult is McpToolCallResult.Success)

        client.disconnect("auth-1")
    }

    @Test
    fun `wrong bearer token returns auth failed`() = runBlocking {
        TestMcpServer.start(
            port = testPort,
            bearerToken = "correct-token",
            tools = listOf(TestMcpToolDef("echo", null, emptyMap()))
        )

        val client = McpClientImpl.getInstance()
        val config = McpServerConfig(
            id = "auth-2",
            name = "Auth Wrong",
            url = "http://127.0.0.1:$testPort",
            bearerToken = "wrong-token"
        )

        val result = client.connect(config)
        assertTrue(result is McpConnectionResult.AuthFailed)

        client.disconnect("auth-2")
    }

    // ==================== ERROR HANDLING ====================

    @Test
    fun `call to unconnected server returns error`() = runBlocking {
        val client = McpClientImpl.getInstance()
        val result = client.listTools("nonexistent")
        assertTrue(result is McpToolsResult.Error)
    }

    @Test
    fun `call unknown tool returns error`() = runBlocking {
        TestMcpServer.start(port = testPort)

        val client = McpClientImpl.getInstance()
        val config = McpServerConfig(
            id = "unknown-tool-1",
            name = "Unknown Tool",
            url = "http://127.0.0.1:$testPort"
        )

        client.connect(config)
        val result = client.callTool("unknown-tool-1", "nonexistent-tool", emptyMap())
        assertTrue(result is McpToolCallResult.Error)

        client.disconnect("unknown-tool-1")
    }

    @Test
    fun `tool name validation rejects invalid names`() = runBlocking {
        TestMcpServer.start(port = testPort)
        val client = McpClientImpl.getInstance()
        val config = McpServerConfig(
            id = "invalid-name-1",
            name = "Invalid Name",
            url = "http://127.0.0.1:$testPort"
        )
        client.connect(config)

        val result = client.callTool("invalid-name-1", "bad name with spaces!", emptyMap())
        assertTrue(result is McpToolCallResult.Error)

        client.disconnect("invalid-name-1")
    }

    // ==================== CONNECTION LIFECYCLE ====================

    @Test
    fun `removeServer cleans up state`() = runBlocking {
        TestMcpServer.start(port = testPort)
        val client = McpClientImpl.getInstance()
        val config = McpServerConfig(
            id = "remove-1",
            name = "Remove",
            url = "http://127.0.0.1:$testPort"
        )
        client.connect(config)
        assertEquals(McpConnectionState.CONNECTED, client.getConnectionState("remove-1"))

        client.removeServer("remove-1")
        assertEquals(McpConnectionState.DISCONNECTED, client.getConnectionState("remove-1"))
        assertNull(client.getServerConfig("remove-1"))
        assertTrue(client.listConnections().isEmpty())
    }

    @Test
    fun `updateServerConfig changes configuration without reconnecting`() = runBlocking {
        TestMcpServer.start(port = testPort)
        val client = McpClientImpl.getInstance()
        val config = McpServerConfig(
            id = "update-1",
            name = "Original",
            url = "http://127.0.0.1:$testPort"
        )
        client.connect(config)

        val updated = config.copy(name = "Updated Name")
        client.updateServerConfig(updated)
        assertEquals("Updated Name", client.getServerConfig("update-1")?.name)

        client.disconnect("update-1")
    }

    // ==================== VALIDATOR ====================

    @Test
    fun redactSensitiveTextRemovesBearerTokensAndUrlQuerySecrets() {
        val safe = McpValidator.redactSensitiveText(
            "Request failed for https://example.com/mcp?token=secret#fragment with Authorization: Bearer topsecret"
        )
        assertFalse(safe.contains("secret"))
        assertFalse(safe.contains("topsecret"))
        assertFalse(safe.contains("?token="))
        assertTrue(safe.contains("https://example.com/mcp"))
    }

    @Test
    fun redactUrlRemovesCredentialsQueryAndFragment() {
        assertEquals(
            "https://example.com:8443/private",
            McpValidator.redactUrl("https://user:password@example.com:8443/private?token=secret#fragment")
        )
        assertEquals("[некорректный URL]", McpValidator.redactUrl("not-a-url"))
    }

    @Test
    fun `checkUrl rejects empty URL`() {
        assertEquals("URL MCP-сервера не может быть пустым", McpValidator.checkUrl(""))
    }

    @Test
    fun `checkUrl rejects URL with credentials`() {
        val result = McpValidator.checkUrl("https://user:pass@example.com")
        assertNotNull(result)
        assertTrue(result!!.contains("учётные"))
    }

    @Test
    fun `checkUrl accepts valid HTTPS URL`() {
        assertNull(McpValidator.checkUrl("https://api.example.com/mcp"))
    }

    @Test
    fun `checkUrl accepts localhost HTTP (explicit exception)`() {
        assertNull(McpValidator.checkUrl("http://127.0.0.1:9876/mcp"))
    }

    @Test
    fun `checkUrl rejects internet HTTP without exception`() {
        val result = McpValidator.checkUrl("http://example.com/mcp")
        assertNotNull(result)
        assertTrue(result!!.contains("HTTP"))
    }

    @Test
    fun `checkToolName rejects invalid names`() {
        assertNotNull(McpValidator.checkToolName(""))
        assertNotNull(McpValidator.checkToolName("bad name!"))
        assertNull(McpValidator.checkToolName("echo"))
        assertNull(McpValidator.checkToolName("my-tool_v1.0"))
    }
}
