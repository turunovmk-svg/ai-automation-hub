package com.minis.aiautomationhub.mcp.bridge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class McpFailureDisclosurePolicyTest {
    @Test
    fun `remote authorization errors never disclose untrusted server details`() {
        val secretBearingError = "Bearer abc123 private endpoint https://internal.example/path"
        val disclosed = safeMcpToolFailureMessage(authFailed = true, untrustedMessage = secretBearingError)

        assertEquals("Ошибка авторизации MCP-инструмента; подробности скрыты", disclosed)
        assertFalse(disclosed.contains("abc123"))
        assertFalse(disclosed.contains("internal.example"))
        assertFalse(disclosed.contains("Bearer"))
    }

    @Test
    fun `remote tool errors never disclose untrusted server details`() {
        val secretBearingError = "token=super-secret; request sent to https://private.example"
        val disclosed = safeMcpToolFailureMessage(authFailed = false, untrustedMessage = secretBearingError)

        assertEquals("MCP-инструмент завершился ошибкой; подробности скрыты", disclosed)
        assertFalse(disclosed.contains("super-secret"))
        assertFalse(disclosed.contains("private.example"))
        assertFalse(disclosed.contains("token="))
    }
}
