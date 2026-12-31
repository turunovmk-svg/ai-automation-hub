package com.minis.aiautomationhub.script

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolExecutionContractTest {
    @Test
    fun `timeout policy does not wrap structured control flow or delay steps`() {
        assertEquals(false, ScriptStep.Delay(5).usesLeafToolTimeout())
        assertEquals(false, ScriptStep.Loop(count = 2, body = emptyList()).usesLeafToolTimeoutForTest())
        assertEquals(false, ScriptStep.Foreach(collectionVariable = "items", itemVariable = "item", body = emptyList()).usesLeafToolTimeoutForTest())
        assertTrue(ScriptStep.HttpRequest(method = "GET", url = "https://example.com").usesLeafToolTimeoutForTest())
        assertTrue(ScriptStep.Notification("title", "body").usesLeafToolTimeoutForTest())
    }

    @Test
    fun `read-only HTTP is retry-safe only when transport confirms no effect`() {
        val contract = ToolExecutionContract.forStep(
            ScriptStep.HttpRequest(method = "GET", url = "https://example.com", id = "get")
        )
        assertEquals(ToolCapability.NETWORK_READ, contract.capability)
        assertEquals(ToolSideEffect.EXTERNAL, contract.sideEffect)
        assertEquals(ToolRetrySafety.SAFE_IF_TRANSPORT_CONFIRMS_NO_EFFECT, contract.retrySafety)
        assertTrue(contract.requiresConfirmation)
        assertTrue(contract.supportsCancellation)
    }

    @Test
    fun `mutating HTTP and publishing require idempotency-aware retry policy`() {
        val post = ToolExecutionContract.forStep(
            ScriptStep.HttpRequest(method = "POST", url = "https://example.com", id = "post")
        )
        val publish = ToolExecutionContract.forStep(ScriptStep.XPublishText("hello", id = "publish"))

        assertEquals(ToolCapability.NETWORK_WRITE, post.capability)
        assertEquals(ToolRetrySafety.REQUIRES_IDEMPOTENCY_KEY, post.retrySafety)
        assertEquals(ToolRetrySafety.REQUIRES_IDEMPOTENCY_KEY, publish.retrySafety)
        assertTrue(post.requiresConfirmation)
        assertTrue(publish.requiresConfirmation)
    }

    @Test
    fun `browser mutation is never automatically replayed but read is read-only`() {
        val read = ToolExecutionContract.forStep(
            ScriptStep.BrowserAction(BrowserOperation.READ_TEXT, id = "read")
        )
        val submit = ToolExecutionContract.forStep(
            ScriptStep.BrowserAction(BrowserOperation.SUBMIT, selector = "form", id = "submit")
        )

        assertEquals(ToolCapability.BROWSER_READ, read.capability)
        assertEquals(ToolSideEffect.NONE, read.sideEffect)
        assertFalse(read.requiresConfirmation)
        assertEquals(ToolRetrySafety.NEVER_AUTOMATIC, submit.retrySafety)
        assertTrue(submit.requiresConfirmation)
    }

    @Test
    fun `preflight publishes capability and retry contract without leaking action data`() {
        val privateUrl = "https://example.com/private-token"
        val preview = ScriptPreflight.inspect(
            ScriptDefinition(
                id = "contract-preview",
                name = "Contract preview",
                steps = listOf(
                    ScriptStep.HttpRequest(method = "POST", url = privateUrl, id = "send")
                )
            )
        )
        val action = preview.actions.single()

        assertEquals(ToolCapability.NETWORK_WRITE, action.capability)
        assertEquals(ToolSideEffect.EXTERNAL, action.sideEffect)
        assertEquals(ToolRetrySafety.REQUIRES_IDEMPOTENCY_KEY, action.retrySafety)
        assertTrue(action.requiresConfirmation)
        assertTrue(action.timeoutMs > 0)
        assertTrue(action.maxOutputChars > 0)
        assertFalse(action.label.contains(privateUrl))
        assertFalse(action.effect.contains(privateUrl))
    }
}
