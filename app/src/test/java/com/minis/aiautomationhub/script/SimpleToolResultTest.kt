package com.minis.aiautomationhub.script

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Simple test to verify ToolResult functionality without full Android build.
 */
class SimpleToolResultTest {

    @Test
    fun `ToolResult basic creation`() {
        val result = ToolResult(success = true, output = "Test output")
        assertTrue(result.success)
        assertEquals("Test output", result.output)
        assertEquals(null, result.error)
        assertEquals(emptyMap<String, Any>(), result.metadata)
    }

    @Test
    fun `ToolResult error creation`() {
        val result = ToolResult(success = false, error = "Test error")
        assertTrue(!result.success)
        assertEquals(null, result.output)
        assertEquals("Test error", result.error)
        assertEquals(emptyMap<String, Any>(), result.metadata)
    }

    @Test
    fun `ToolResult with metadata`() {
        val metadata = mapOf("key1" to "value1", "key2" to 42)
        val result = ToolResult(success = true, output = "Test output", metadata = metadata)
        assertTrue(result.success)
        assertEquals("Test output", result.output)
        assertEquals(metadata, result.metadata)
    }

    @Test
    fun `ToolResult factory methods`() {
        val successResult = ToolResult.success("Success message")
        assertTrue(successResult.success)
        assertEquals("Success message", successResult.output)

        val errorResult = ToolResult.error("Error message")
        assertTrue(!errorResult.success)
        assertEquals("Error message", errorResult.error)

        val successWithMeta = ToolResult.success("Success", mapOf("key" to "value"))
        assertTrue(successWithMeta.success)
        assertEquals("Success", successWithMeta.output)
        assertEquals(mapOf("key" to "value"), successWithMeta.metadata)
    }
}
