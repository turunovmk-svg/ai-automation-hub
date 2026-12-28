package com.minis.aiautomationhub.ui

import com.minis.aiautomationhub.mcp.McpJson
import com.minis.aiautomationhub.mcp.McpNotification
import com.minis.aiautomationhub.mcp.McpRequest
import com.minis.aiautomationhub.mcp.McpResponse
import com.minis.aiautomationhub.mcp.McpServerConfig
import com.minis.aiautomationhub.mcp.McpTransportType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * JVM-level checks for MCP connection configuration and protocol flows.
 * These tests avoid constructing Activity instances outside Android instrumentation.
 */
class UiFlowsTest {
    @Test
    fun mcpConfigurationDefaultsToSupportedHttpTransport() {
        val config = McpServerConfig(
            id = "test-server",
            name = "Test MCP",
            url = "https://example.com/mcp"
        )
        assertEquals(McpTransportType.HTTP, config.transport)
        assertTrue(config.enabled)
        assertTrue(config.extraHeaders.isEmpty())
    }

    @Test
    fun requestRoundTripsThroughJsonRpcCodec() {
        val original = McpRequest(
            id = "request-1",
            method = "tools/list",
            params = mapOf("cursor" to "next")
        )
        val parsed = McpJson.parseMessage(McpJson.requestToJson(original))
        assertTrue(parsed is McpRequest)
        parsed as McpRequest
        assertEquals(original.id, parsed.id)
        assertEquals(original.method, parsed.method)
        assertEquals("next", parsed.params?.get("cursor"))
    }

    @Test
    fun notificationDoesNotAcquireRequestId() {
        val original = McpNotification(method = "notifications/initialized")
        val parsed = McpJson.parseMessage(McpJson.notificationToJson(original))
        assertTrue(parsed is McpNotification)
        assertFalse((parsed as McpNotification).params?.containsKey("id") == true)
    }

    @Test
    fun responsePreservesResultPayload() {
        val parsed = McpJson.parseMessage("""{"jsonrpc":"2.0","id":"r-1","result":{"ok":true}}""")
        assertTrue(parsed is McpResponse)
        assertEquals(true, (parsed as McpResponse).result.let { (it as Map<*, *>)["ok"] })
    }

    @Test
    fun rejectsNonJsonRpcMessages() {
        val failure = runCatching { McpJson.parseMessage("""{"jsonrpc":"1.0","method":"tools/list"}""") }
        assertTrue(failure.isFailure)
    }
}
