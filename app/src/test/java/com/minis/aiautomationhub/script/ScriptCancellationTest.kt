package com.minis.aiautomationhub.script

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Регрессионные тесты отмены выполнения.
 *
 * Покрывают случаи, не подтверждённые на реальном устройстве:
 * отмена во время delay, отмена во время ожидания user-confirmation,
 * отсутствие выполнения шагов после отмены, независимость контекстов.
 */
class ScriptCancellationTest {

    private fun engine(): ScriptEngine = ScriptEngine(
        stepExecutor = StepExecutor(ExecutionContext()),
        acquireLock = { _, _, _ -> true },
        releaseLock = { _, _ -> true },
    )

    @Test
    fun `cancel during delay stops execution and skips later steps`() {
        val engine = engine()
        val script = ScriptDefinition(
            id = "cancel-delay",
            name = "Cancel during delay",
            version = 1,
            steps = listOf(
                ScriptStep.Delay(ms = 5000),
                ScriptStep.SetVariable(key = "after_delay", value = ScriptValue.Bool(true))
            )
        )

        val done = CountDownLatch(1)
        var result: ScriptExecutionResult? = null
        val thread = Thread {
            result = engine.runSync(script)
            done.countDown()
        }
        thread.start()
        Thread.sleep(100)
        engine.cancel()
        assertTrue("Сценарий должен завершиться после отмены", done.await(10, TimeUnit.SECONDS))

        assertNotNull(result)
        assertEquals(ScriptStatus.CANCELLED, result!!.status)
        // Шаг после delay не должен был выполниться
        assertNull("Переменная после delay не должна существовать", result!!.finalVariables["after_delay"])
    }

    @Test
    fun `cancel while waiting for user confirmation prevents branch execution`() {
        val engine = engine()
        val script = ScriptDefinition(
            id = "cancel-confirm",
            name = "Cancel during confirmation",
            version = 1,
            steps = listOf(
                ScriptStep.UserConfirmation(
                    prompt = "Продолжить?",
                    onConfirm = listOf(
                        ScriptStep.SetVariable(key = "confirmed", value = ScriptValue.Bool(true))
                    ),
                    onCancel = listOf(
                        ScriptStep.SetVariable(key = "declined", value = ScriptValue.Bool(true))
                    )
                ),
                ScriptStep.SetVariable(key = "after_confirm", value = ScriptValue.Bool(true))
            )
        )

        val confirmationRequested = CountDownLatch(1)
        val done = CountDownLatch(1)
        var result: ScriptExecutionResult? = null

        val handler = object : UserConfirmationHandler {
            override fun requestConfirmation(prompt: String, callback: (Boolean) -> Unit) {
                confirmationRequested.countDown()
                // Пользователь не отвечает сразу — тест отменяет выполнение и отвечает "нет"
                Thread {
                    Thread.sleep(200)
                    callback(false)
                }.start()
            }
        }

        val thread = Thread {
            engine.runAsync(script, handler) { r ->
                result = r
                done.countDown()
            }
        }
        thread.start()

        assertTrue("Диалог подтверждения должен быть запрошен", confirmationRequested.await(5, TimeUnit.SECONDS))
        Thread.sleep(50)
        engine.cancel()
        assertTrue("Сценарий должен завершиться после отмены", done.await(10, TimeUnit.SECONDS))

        assertNotNull(result)
        assertEquals(ScriptStatus.CANCELLED, result!!.status)
        // Ни ветка подтверждения, ни шаги после неё не должны выполняться при отмене
        assertNull(result!!.finalVariables["confirmed"])
        assertNull(result!!.finalVariables["declined"])
        assertNull(result!!.finalVariables["after_confirm"])
    }

    @Test
    fun `cancel while confirmation handler never responds exits promptly`() {
        val engine = engine()
        val script = ScriptDefinition(
            id = "cancel-confirm-no-response",
            name = "Cancel without confirmation response",
            version = 1,
            steps = listOf(ScriptStep.UserConfirmation("Ожидание", emptyList(), emptyList()))
        )
        val requested = CountDownLatch(1)
        val done = CountDownLatch(1)
        var result: ScriptExecutionResult? = null
        val handler = object : UserConfirmationHandler {
            override fun requestConfirmation(prompt: String, callback: (Boolean) -> Unit) {
                requested.countDown()
                // Deliberately do not invoke callback: cancellation must release the wait.
            }
        }
        engine.runAsync(script, handler) { r -> result = r; done.countDown() }
        assertTrue("Подтверждение должно быть запрошено", requested.await(2, TimeUnit.SECONDS))
        engine.cancel()
        assertTrue("Отмена не должна ждать таймаут подтверждения", done.await(2, TimeUnit.SECONDS))
        assertNotNull(result)
        assertEquals(ScriptStatus.CANCELLED, result!!.status)
        assertFalse(engine.isRunning())
    }

    @Test
    fun `invalid async scenario fails before acquiring execution lock`() {
        var acquireCalls = 0
        var releaseCalls = 0
        val engine = ScriptEngine(
            stepExecutor = StepExecutor(ExecutionContext()),
            acquireLock = { _, _, _ -> acquireCalls++; true },
            releaseLock = { _, _ -> releaseCalls++; true }
        )
        val invalid = ScriptDefinition("invalid", "Invalid", 1, emptyList())
        var result: ScriptExecutionResult? = null
        engine.runAsync(invalid, object : UserConfirmationHandler {
            override fun requestConfirmation(prompt: String, callback: (Boolean) -> Unit) = Unit
        }) { result = it }

        assertNotNull(result)
        assertEquals(ScriptStatus.FAILED, result!!.status)
        assertEquals(0, acquireCalls)
        assertEquals(0, releaseCalls)
        assertFalse(engine.isRunning())
    }

    @Test
    fun `cancel after completion does not change finished result`() {
        val engine = engine()
        val script = ScriptDefinition(
            id = "cancel-after",
            name = "Cancel after completion",
            version = 1,
            steps = listOf(
                ScriptStep.SetVariable(key = "done", value = ScriptValue.Bool(true))
            )
        )

        val result = engine.runSync(script)
        assertEquals(ScriptStatus.COMPLETED, result.status)
        engine.cancel()
        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertFalse(engine.isRunning())
    }

    @Test
    fun `second run does not see variables of the first run`() {
        val engine = engine()
        val first = ScriptDefinition(
            id = "iso-1",
            name = "First",
            version = 1,
            steps = listOf(
                ScriptStep.SetVariable(key = "leak", value = ScriptValue.Str("value"))
            )
        )
        val second = ScriptDefinition(
            id = "iso-2",
            name = "Second",
            version = 1,
            steps = listOf(
                ScriptStep.Condition(
                    left = ScriptValue.Str("{{leak}}"),
                    operator = "==",
                    right = ScriptValue.Str("value"),
                    onTrue = listOf(ScriptStep.SetVariable(key = "leaked", value = ScriptValue.Bool(true))),
                    onFalse = listOf(ScriptStep.SetVariable(key = "leaked", value = ScriptValue.Bool(false)))
                )
            )
        )

        val firstResult = engine.runSync(first)
        assertEquals(ScriptStatus.COMPLETED, firstResult.status)
        assertEquals(ScriptValue.Str("value"), firstResult.finalVariables["leak"])

        val secondResult = engine.runSync(second)
        assertEquals(ScriptStatus.COMPLETED, secondResult.status)
        assertEquals(ScriptValue.Bool(false), secondResult.finalVariables["leaked"])
        assertNull(secondResult.finalVariables["leak"])
    }
}
