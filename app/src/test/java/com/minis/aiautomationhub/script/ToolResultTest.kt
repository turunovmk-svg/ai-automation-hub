package com.minis.aiautomationhub.script

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Тестирование ToolResult контракта и выполнения шагов.
 */
class ToolResultTest {

    @Test
    fun `ToolResult success creation`() {
        val result = ToolResult.success("Test output")
        assertTrue(result.success)
        assertEquals("Test output", result.output)
        assertEquals(null, result.error)
        assertEquals(emptyMap<String, Any>(), result.metadata)
    }

    @Test
    fun `ToolResult error creation`() {
        val result = ToolResult.error("Test error")
        assertTrue(!result.success)
        assertEquals(null, result.output)
        assertEquals("Test error", result.error)
        assertEquals(emptyMap<String, Any>(), result.metadata)
    }

    @Test
    fun `ToolResult with metadata`() {
        val metadata = mapOf("key1" to "value1", "key2" to 42)
        val result = ToolResult.success("Test output", metadata)
        assertTrue(result.success)
        assertEquals("Test output", result.output)
        assertEquals(metadata, result.metadata)
    }

    @Test
    fun `HttpResult to ToolResult conversion`() {
        val httpResult = HttpResult(
            success = true,
            statusCode = 200,
            body = "Response body",
            errorMessage = null
        )
        val toolResult = ToolResult.fromHttp(httpResult)
        
        assertTrue(toolResult.success)
        assertEquals("HTTP 200 response received (13 characters)", toolResult.output)
        assertTrue(!toolResult.output.orEmpty().contains("Response body"))
        assertEquals(200, toolResult.metadata["statusCode"])
        assertEquals(13, toolResult.metadata["bodySize"])
    }

    @Test
    fun `HttpResult error details are not exposed in ToolResult`() {
        val secretLikeError = "request failed with Authorization: Bearer token-secret"
        val result = ToolResult.fromHttp(
            HttpResult(success = false, statusCode = 503, body = "", errorMessage = secretLikeError)
        )
        assertTrue(!result.success)
        assertEquals("HTTP 503: request failed", result.error)
        assertTrue(!result.error.orEmpty().contains("token-secret"))
    }

    @Test
    fun `HTTP network failure exposes retry guidance without raw transport details`() {
        val result = ToolResult.fromHttp(
            HttpResult(
                success = false,
                statusCode = 0,
                body = "",
                errorMessage = "Authorization: Bearer top-secret",
                retryableNetworkError = true
            )
        )

        assertEquals(ToolFailureKind.NETWORK, result.failureKind)
        assertTrue(result.retryable)
        assertEquals("HTTP transport failed", result.error)
        assertTrue(!result.error.orEmpty().contains("top-secret"))
    }

    @Test
    fun `HTTP authorization and rate limit failures are classified but not blindly retryable`() {
        val unauthorized = ToolResult.fromHttp(
            HttpResult(false, 401, "", "sensitive server body", retryableNetworkError = false)
        )
        val rateLimited = ToolResult.fromHttp(
            HttpResult(false, 429, "", "sensitive server body", retryableNetworkError = false)
        )

        assertEquals(ToolFailureKind.AUTHENTICATION, unauthorized.failureKind)
        assertEquals(false, unauthorized.retryable)
        assertEquals(ToolFailureKind.RATE_LIMITED, rateLimited.failureKind)
        assertEquals(false, rateLimited.retryable)
        assertTrue(!unauthorized.error.orEmpty().contains("sensitive"))
    }

    @Test
    fun `result output error and string metadata are bounded without changing status`() {
        val raw = ToolResult.error(
            message = "E".repeat(20),
            metadata = mapOf("detail" to "D".repeat(20), "statusCode" to 503),
            failureKind = ToolFailureKind.HTTP_STATUS,
            retryable = true
        )
        val bounded = raw.bounded(8)

        assertEquals(false, bounded.success)
        assertEquals("E".repeat(8), bounded.error)
        assertEquals("D".repeat(8), bounded.metadata["detail"])
        assertEquals(503, bounded.metadata["statusCode"])
        assertEquals(ToolFailureKind.HTTP_STATUS, bounded.failureKind)
        assertTrue(bounded.retryable)
    }

    @Test
    fun `HostResult to ToolResult conversion`() {
        val hostResult = HostResult(success = true, message = "profile@example.com token-secret")
        val toolResult = ToolResult.fromHost(hostResult)

        assertTrue(toolResult.success)
        assertEquals("Host operation completed", toolResult.output)
        assertTrue(!toolResult.output.orEmpty().contains("token-secret"))
        assertTrue(!toolResult.metadata.containsKey("message"))
    }

    @Test
    fun `SetVariable step execution`() = runBlocking {
        val step = ScriptStep.SetVariable(
            name = "testVar",
            value = ScriptValue.Str("testValue")
        )
        
        val host = object : ScriptHost {
            override fun postNotification(title: String, message: String): HostResult = HostResult(true, "")
            override fun launchApp(packageName: String): HostResult = HostResult(true, "")
            override fun executeHttp(request: HttpRequestSpec): HttpResult = HttpResult(true, 200, "", null)
            override fun resolveSecret(name: String): String? = null
            override fun isSecretCorrupted(name: String): Boolean = false
        }
        
        val variables = mutableMapOf<String, ScriptValue>()
        val result = step.executeTool(host, variables)
        
        assertTrue(result.success)
        assertEquals("Variable testVar set to testValue", result.output)
        assertEquals("testVar", result.metadata["variableName"])
        assertEquals("testValue", result.metadata["variableValue"])
        assertEquals(ScriptValue.Str("testValue"), variables["testVar"])
    }

    @Test
    fun `Notification step execution`() = runBlocking {
        val step = ScriptStep.Notification(
            title = "Test Title",
            text = "Test Message"
        )
        
        val host = object : ScriptHost {
            override fun postNotification(title: String, message: String): HostResult = HostResult(true, "Notification sent")
            override fun launchApp(packageName: String): HostResult = HostResult(true, "")
            override fun executeHttp(request: HttpRequestSpec): HttpResult = HttpResult(true, 200, "", null)
            override fun resolveSecret(name: String): String? = null
            override fun isSecretCorrupted(name: String): Boolean = false
        }
        
        val variables = mutableMapOf<String, ScriptValue>()
        val result = step.executeTool(SimpleToolContext(host, variables, confirmationHandler = { _, _ -> true }))
        
        assertTrue(result.success)
        assertEquals("Notification sent: Test Title", result.output)
        assertEquals("Test Title", result.metadata["title"])
        assertEquals("Test Message", result.metadata["text"])
    }
}
