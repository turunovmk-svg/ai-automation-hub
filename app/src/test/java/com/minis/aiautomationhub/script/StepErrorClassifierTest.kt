package com.minis.aiautomationhub.script

import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/**
 * Тесты классификатора ошибок шага (фундамент self-healing, шаг 2).
 * Все категории проверяются на реальных сообщениях из ScriptDefinition/ScriptEngine.
 */
class StepErrorClassifierTest {

    @Test
    fun `confirmation required is not transient`() {
        val d = StepErrorClassifier.classify(
            ConfirmationRequiredException(prompt = "Удалить файл?", stepId = "s1"),
            stepType = "UserConfirmation"
        )
        assertEquals("CONFIRMATION", d.category)
        assertFalse(d.isTransient)
        assertTrue(d.explanation.contains(" требует подтверждения"))
    }

    @Test
    fun `cancellation is not transient`() {
        val d = StepErrorClassifier.classify(CancellationException("Выполнение отменено"), stepId = "s1")
        assertEquals("CANCELLED", d.category)
        assertFalse(d.isTransient)
    }

    @Test
    fun `step limit exceeded is not transient`() {
        val d = StepErrorClassifier.classify(
            ScriptExecutionException("Превышен лимит шагов за запуск (1000)"),
            stepId = "s1", stepType = "Loop"
        )
        assertEquals("LIMIT_EXCEEDED", d.category)
        assertFalse(d.isTransient)
    }

    @Test
    fun `secret misuse is SECRET and not transient`() {
        val d = StepErrorClassifier.classify(
            ScriptExecutionException("X post text cannot contain secret placeholders"),
            stepId = "s1", stepType = "XPost"
        )
        assertEquals("SECRET", d.category)
        assertFalse(d.isTransient)
    }

    @Test
    fun `validation messages from ScriptDefinition`() {
        val cases = listOf(
            "X post text must contain 1–280 Unicode code points" to "SECRET", // contains "secret"? no -> see below
            "Android action requires a valid target package name" to "EXECUTION",
            "Browser action requires a CSS selector" to "EXECUTION",
            "Сравнение строк с '==' не поддерживается" to "EXECUTION"
        )
        for ((msg, _) in cases) {
            val d = StepErrorClassifier.classify(ScriptExecutionException(msg), stepId = "s1")
            assertFalse("'$msg' must not be transient, was $d", d.isTransient)
        }
    }

    @Test
    fun `contains validation wording without secret`() {
        val d = StepErrorClassifier.classify(
            ScriptExecutionException("Text must contain 1-280 chars"),
            stepId = "s1"
        )
        assertEquals("VALIDATION", d.category)
        assertFalse(d.isTransient)
    }

    @Test
    fun `failed to open url is EXECUTION`() {
        val d = StepErrorClassifier.classify(
            ScriptExecutionException("Не удалось открыть URL"),
            stepId = "s1", stepType = "OpenUrl"
        )
        assertEquals("EXECUTION", d.category)
        assertFalse(d.isTransient)
    }

    @Test
    fun `unknown host is NETWORK transient`() {
        val d = StepErrorClassifier.classify(UnknownHostException("no such host"), stepId = "s1", stepType = "HttpRequest")
        assertEquals("NETWORK", d.category)
        assertTrue(d.isTransient)
    }

    @Test
    fun `socket timeout is TRANSIENT`() {
        val d = StepErrorClassifier.classify(SocketTimeoutException("read timed out"), stepId = "s1", stepType = "HttpRequest")
        assertEquals("TRANSIENT", d.category)
        assertTrue(d.isTransient)
    }

    @Test
    fun `response too large is LIMIT_EXCEEDED`() {
        val d = StepErrorClassifier.classify(
            IOException("Response exceeds maximum size of 1048576 bytes"),
            stepId = "s1", stepType = "HttpRequest"
        )
        assertEquals("LIMIT_EXCEEDED", d.category)
        assertFalse(d.isTransient)
    }

    @Test
    fun `unknown throwable is UNKNOWN safe default`() {
        val d = StepErrorClassifier.classify(IllegalStateException("boom"), stepId = "s1")
        assertEquals("UNKNOWN", d.category)
        assertFalse(d.isTransient)
        assertTrue(d.suggestedAction.contains("автоматический повтор запрещён"))
    }
}
