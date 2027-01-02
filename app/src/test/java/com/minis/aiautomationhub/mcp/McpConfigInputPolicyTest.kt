package com.minis.aiautomationhub.mcp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class McpConfigInputPolicyTest {
    @Test fun parsesCustomHeaders() {
        val result = parseMcpExtraHeaders("X-Workspace: staging\nX-Client: mobile")
        assertEquals(mapOf("X-Workspace" to "staging", "X-Client" to "mobile"), (result as McpExtraHeadersResult.Success).headers)
    }

    @Test fun rejectsReservedDuplicateAndMalformedHeaders() {
        assertTrue(parseMcpExtraHeaders("Authorization: Bearer secret") is McpExtraHeadersResult.Failure)
        assertTrue(parseMcpExtraHeaders("X-Test: one\nx-test: two") is McpExtraHeadersResult.Failure)
        assertTrue(parseMcpExtraHeaders("MissingColon") is McpExtraHeadersResult.Failure)
        assertTrue(parseMcpExtraHeaders("X-Test: ok\nInjected: yes\r\nX-Evil: yes") is McpExtraHeadersResult.Failure)
    }

    @Test fun emptyHeaderBlockIsValid() {
        assertEquals(emptyMap<String, String>(), (parseMcpExtraHeaders("  ") as McpExtraHeadersResult.Success).headers)
    }
}
