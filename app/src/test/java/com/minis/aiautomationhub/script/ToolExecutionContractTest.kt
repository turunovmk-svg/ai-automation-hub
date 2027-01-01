package com.minis.aiautomationhub.script

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolExecutionContractTest {
    @Test
    fun `timeout policy does not wrap structured control flow or delay steps`() {
        assertEquals(false, ScriptStep.Delay(5).usesLeafToolTimeout())
        assertEquals(false, ScriptStep.Loop(count = 2, body = emptyList()).usesLeafToolTimeout())
        assertEquals(false, ScriptStep.Foreach(collectionVariable = "items", itemVariable = "item", body = emptyList()).usesLeafToolTimeout())
        assertFalse(ScriptStep.HttpRequest(method = "GET", url = "https://example.com").usesLeafToolTimeout())
        assertTrue(ScriptStep.Notification("title", "body").usesLeafToolTimeout())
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
        assertEquals(ToolRetrySafety.NEVER_AUTOMATIC, publish.retrySafety)
        assertTrue(post.requiresConfirmation)
        assertTrue(publish.requiresConfirmation)
    }

    @Test
    fun `notification and social publishing are not retryable without implemented idempotency keys`() {
        val notification = ToolExecutionContract.forStep(
            ScriptStep.Notification("title", "body", id = "notify")
        )
        val publish = ToolExecutionContract.forStep(
            ScriptStep.XPublishText("hello", id = "publish")
        )

        // These handlers do not expose a durable idempotency-key contract. A process
        // restart after a side effect must therefore never trigger automatic replay.
        assertEquals(ToolRetrySafety.NEVER_AUTOMATIC, notification.retrySafety)
        assertEquals(ToolRetrySafety.NEVER_AUTOMATIC, publish.retrySafety)
        assertTrue(notification.requiresConfirmation)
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
    fun `Termux command is an approved external side effect and never auto-retries`() {
        val step = ScriptStep.TermuxCommand(
            executable = "\$PREFIX/bin/python",
            arguments = listOf("--version"),
            label = "Check runtime",
            timeoutMs = 8_000,
            maxOutputChars = 1_000,
            id = "termux"
        )
        val contract = ToolExecutionContract.forStep(step)
        val preflight = ScriptPreflight.inspect(
            ScriptDefinition(id = "termux-flow", name = "Termux flow", steps = listOf(step))
        ).actions.single()

        assertEquals(ToolCapability.TERMINAL_COMMAND, contract.capability)
        assertEquals(ToolSideEffect.EXTERNAL, contract.sideEffect)
        assertEquals(ToolRetrySafety.NEVER_AUTOMATIC, contract.retrySafety)
        assertTrue(contract.requiresConfirmation)
        assertFalse(contract.supportsCancellation)
        assertEquals(ToolCapability.TERMINAL_COMMAND, preflight.capability)
        assertTrue(preflight.requiresConfirmation)
        assertFalse(preflight.supportsCancellation)
        assertEquals(8_000L, preflight.timeoutMs)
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
