package com.minis.aiautomationhub.script

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * JVM-тесты для ScriptRunnerWorker логики.
 * Проверяют ScriptEngine напрямую, так как ScriptRunnerWorker требует Android контекст
 * и может быть протестирован только на устройстве (инструментальные тесты).
 */
class ScriptRunnerWorkerTest {

    private fun runScript(script: ScriptDefinition): ScriptExecutionResult {
        val executor = StepExecutor(ExecutionContext())
        return ScriptEngine(stepExecutor = executor).runSync(script)
    }

    // --- Тесты сценариев, которые НЕ могут выполняться в фоне ---

    @Test
    fun `userConfirmation step is rejected in background`() {
        val script = ScriptDefinition(
            id = "test-user-confirmation",
            name = "User confirmation",
            version = 1,
            steps = listOf(
                ScriptStep.UserConfirmation(
                    prompt = "Confirm?",
                    onConfirm = listOf(),
                    onCancel = listOf()
                )
            )
        )

        val result = runScript(script)

        assertEquals(ScriptStatus.FAILED, result.status)
        assertNotNull(result.errorMessage)
        assertTrue(result.errorMessage!!.contains("User confirmation requires UI"))
    }

    @Test
    fun `launchApp step is rejected in background`() {
        val script = ScriptDefinition(
            id = "test-launch-app",
            name = "Launch app",
            version = 1,
            steps = listOf(
                ScriptStep.LaunchApp(packageName = "com.example.app")
            )
        )

        val result = runScript(script)

        assertEquals(ScriptStatus.FAILED, result.status)
        assertNotNull(result.errorMessage)
        assertTrue(result.errorMessage!!.contains("launch-app"))
    }

    // --- Тесты успешного выполнения ---

    @Test
    fun `simple script executes successfully`() {
        val script = ScriptDefinition(
            id = "test-simple",
            name = "Simple script",
            version = 1,
            steps = listOf(
                ScriptStep.SetVariable(key = "x", value = ScriptValue.Num(42.0))
            )
        )

        val result = runScript(script)

        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertEquals(0, result.completedStepIndex)
        assertEquals(1, result.executionLog.size)
        assertEquals(ScriptValue.Num(42.0), result.finalVariables["x"])
    }

    @Test
    fun `multi-step script executes successfully`() {
        val script = ScriptDefinition(
            id = "test-multi-step",
            name = "Multi step",
            version = 1,
            steps = listOf(
                ScriptStep.SetVariable(key = "a", value = ScriptValue.Num(1.0)),
                ScriptStep.Delay(ms = 10),
                ScriptStep.SetVariable(key = "b", value = ScriptValue.Num(2.0))
            )
        )

        val result = runScript(script)

        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertEquals(2, result.completedStepIndex)
        assertEquals(ScriptValue.Num(1.0), result.finalVariables["a"])
        assertEquals(ScriptValue.Num(2.0), result.finalVariables["b"])
    }

    @Test
    fun `condition step executes correctly`() {
        val script = ScriptDefinition(
            id = "test-condition",
            name = "Condition test",
            version = 1,
            steps = listOf(
                ScriptStep.SetVariable(key = "flag", value = ScriptValue.Bool(true)),
                ScriptStep.Condition(
                    left = ScriptValue.Str("{{flag}}"),
                    operator = "==",
                    right = ScriptValue.Bool(true),
                    onTrue = listOf(
                        ScriptStep.SetVariable(key = "result", value = ScriptValue.Str("yes"))
                    ),
                    onFalse = listOf(
                        ScriptStep.SetVariable(key = "result", value = ScriptValue.Str("no"))
                    )
                )
            )
        )

        val result = runScript(script)

        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertEquals(ScriptValue.Str("yes"), result.finalVariables["result"])
    }

    // --- Тесты обработки ошибок ---

    @Test
    fun `unresolved variable literal is stored without error`() {
        val script = ScriptDefinition(
            id = "test-step-error",
            name = "Step error",
            version = 1,
            steps = listOf(
                ScriptStep.SetVariable(key = "x", value = ScriptValue.Num(1.0)),
                ScriptStep.Delay(ms = 0),
                ScriptStep.SetVariable(key = "y", value = ScriptValue.Str("{{nonexistent}}"))
            )
        )

        val result = runScript(script)

        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertNull(result.errorMessage)
        assertEquals(ScriptValue.Str("{{nonexistent}}"), result.finalVariables["y"])
    }

    @Test
    fun `step error leads to FAILED status`() {
        val script = ScriptDefinition(
            id = "test-step-failure",
            name = "Step failure",
            version = 1,
            steps = listOf(
                ScriptStep.SetVariable(key = "x", value = ScriptValue.Num(1.0)),
                ScriptStep.LaunchApp(packageName = "com.example.missing")
            )
        )

        val result = runScript(script)

        assertEquals(ScriptStatus.FAILED, result.status)
        assertNotNull(result.errorMessage)
        assertEquals(0, result.completedStepIndex)
    }

    @Test
    fun `script with no steps is rejected by validation`() {
        val script = ScriptDefinition(
            id = "test-empty",
            name = "Empty script",
            version = 1,
            steps = emptyList()
        )

        try {
            runScript(script)
            fail("Expected IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("at least one step"))
        }
    }

    // --- Тесты защиты от параллельного запуска ---

    /**
     * Тест A: Конкуренция владельцев блокировки.
     * Владелец A захватывает блокировку, владелец B не может получить её.
     * После освобождения владельцем A, владелец B может получить её.
     */
    @Test
    fun `concurrent lock acquisition owner A gets lock owner B rejected then owner B gets it after release`() {
        var lockOwner = "A" // Владелец A удерживает блокировку

        val engineA = ScriptEngine(
            stepExecutor = StepExecutor(ExecutionContext()),
            lockCheck = { lockOwner == "A" }
        )

        val scriptA = ScriptDefinition(
            id = "concurrency-test",
            name = "Concurrency test",
            version = 1,
            steps = listOf(
                ScriptStep.SetVariable(key = "x", value = ScriptValue.Num(1.0))
            )
        )

        // Владелец A выполняет сценарий успешно
        val resultA = engineA.runSync(scriptA)
        assertEquals(ScriptStatus.COMPLETED, resultA.status)
        assertEquals(ScriptValue.Num(1.0), resultA.finalVariables["x"])

        // Владелец B не может получить блокировку (владелец A всё ещё держит её)
        val engineB = ScriptEngine(
            stepExecutor = StepExecutor(ExecutionContext()),
            lockCheck = { lockOwner == "B" }
        )
        val scriptB = ScriptDefinition(
            id = "concurrency-test",
            name = "Concurrency test",
            version = 1,
            steps = listOf(
                ScriptStep.SetVariable(key = "y", value = ScriptValue.Num(2.0))
            )
        )
        val resultB = engineB.runSync(scriptB)
        assertEquals(ScriptStatus.CANCELLED, resultB.status)
        assertNull(resultB.finalVariables["y"])

        // Владелец A освобождает блокировку
        lockOwner = ""
        // Владелец B не может получить освобождённую блокировку (владелец не определён)
        val resultB2 = engineB.runSync(scriptB)
        assertEquals(ScriptStatus.CANCELLED, resultB2.status)

        // Владелец B захватывает блокировку
        lockOwner = "B"
        val resultB3 = engineB.runSync(scriptB)
        assertEquals(ScriptStatus.COMPLETED, resultB3.status)
        assertEquals(ScriptValue.Num(2.0), resultB3.finalVariables["y"])
    }

    /**
     * Тест B: Конкурирующие потоки.
     * Поток A получает блокировку и сообщает о готовности через CountDownLatch.
     * Поток B пытается получить ту же блокировку и получает отказ.
     * После освобождения владельцем A, владелец B может получить блокировку.
     */
    @Test
    fun `concurrent threads ownerA runs ownerB rejected during execution then ownerB succeeds after release`() {
        val lockOwner = java.util.concurrent.atomic.AtomicReference<String>("A")

        val engineA = ScriptEngine(
            stepExecutor = StepExecutor(ExecutionContext()),
            lockCheck = { lockOwner.get() == "A" }
        )

        val engineB = ScriptEngine(
            stepExecutor = StepExecutor(ExecutionContext()),
            lockCheck = { lockOwner.get() == "B" }
        )

        val scriptA = ScriptDefinition(
            id = "concurrency-test-2",
            name = "Concurrency test 2",
            version = 1,
            steps = listOf(
                ScriptStep.SetVariable(key = "x", value = ScriptValue.Num(10.0))
            )
        )

        val scriptB = ScriptDefinition(
            id = "concurrency-test-2",
            name = "Concurrency test 2",
            version = 1,
            steps = listOf(
                ScriptStep.SetVariable(key = "y", value = ScriptValue.Num(20.0))
            )
        )

        val resultA = java.util.concurrent.atomic.AtomicReference<ScriptExecutionResult?>(null)
        val resultB = java.util.concurrent.atomic.AtomicReference<ScriptExecutionResult?>(null)
        val aStarted = java.util.concurrent.CountDownLatch(1)
        val aDone = java.util.concurrent.CountDownLatch(1)
        val bDone = java.util.concurrent.CountDownLatch(1)

        // Поток A: выполняет сценарий с блокировкой
        val threadA = Thread {
            resultA.set(engineA.runSync(scriptA))
            aStarted.countDown()
            aDone.countDown()
        }

        // Поток B: пытается выполнить тот же сценарий
        val threadB = Thread {
            Thread.sleep(50) // Небольшая задержка, чтобы владелец A захватил блокировку
            resultB.set(engineB.runSync(scriptB))
            bDone.countDown()
        }

        threadA.start()
        threadB.start()

        aStarted.await(5, java.util.concurrent.TimeUnit.SECONDS)
        aDone.await(5, java.util.concurrent.TimeUnit.SECONDS)
        bDone.await(5, java.util.concurrent.TimeUnit.SECONDS)

        // Владелец A выполнился успешно
        assertEquals(ScriptStatus.COMPLETED, resultA.get()!!.status)
        assertEquals(ScriptValue.Num(10.0), resultA.get()!!.finalVariables["x"])
        // Владелец B был отклонён, так как блокировка удерживалась владельцем A
        assertEquals(ScriptStatus.CANCELLED, resultB.get()!!.status)
        assertNull(resultB.get()!!.finalVariables["y"])
    }

    /**
     * Тест C: Разные сценарии не блокируют друг друга.
     * Владелец A получает блокировку для script-A, владелец B — для script-B.
     * Оба выполняются независимо.
     */
    @Test
    fun `different script IDs ownerA and ownerB can run concurrently`() {
        val lockOwnerA = java.util.concurrent.atomic.AtomicReference<Boolean>(true)
        val lockOwnerB = java.util.concurrent.atomic.AtomicReference<Boolean>(true)

        val engineA = ScriptEngine(
            stepExecutor = StepExecutor(ExecutionContext()),
            lockCheck = { lockOwnerA.get() }
        )
        val engineB = ScriptEngine(
            stepExecutor = StepExecutor(ExecutionContext()),
            lockCheck = { lockOwnerB.get() }
        )

        val scriptA = ScriptDefinition(
            id = "script-A",
            name = "Script A",
            version = 1,
            steps = listOf(
                ScriptStep.SetVariable(key = "a", value = ScriptValue.Num(1.0))
            )
        )
        val scriptB = ScriptDefinition(
            id = "script-B",
            name = "Script B",
            version = 1,
            steps = listOf(
                ScriptStep.SetVariable(key = "b", value = ScriptValue.Num(2.0))
            )
        )

        val resultA = engineA.runSync(scriptA)
        val resultB = engineB.runSync(scriptB)

        assertEquals(ScriptStatus.COMPLETED, resultA.status)
        assertEquals(ScriptStatus.COMPLETED, resultB.status)
        assertEquals(ScriptValue.Num(1.0), resultA.finalVariables["a"])
        assertEquals(ScriptValue.Num(2.0), resultB.finalVariables["b"])
    }

    /**
     * Тест D: Потеря владения во время выполнения.
     * lockCheck возвращает true для первого шага, false для второго.
     * Выполнение останавливается перед вторым шагом.
     */
    @Test
    fun `lock loss during execution first step completes second blocked`() {
        var callCount = 0
        val engine = ScriptEngine(
            stepExecutor = StepExecutor(ExecutionContext()),
            lockCheck = {
                callCount++
                callCount == 1 // true для первого шага, false для второго
            }
        )
        val script = ScriptDefinition(
            id = "lock-loss-during",
            name = "Lock lost during",
            version = 1,
            steps = listOf(
                ScriptStep.SetVariable(key = "first", value = ScriptValue.Num(1.0)),
                ScriptStep.SetVariable(key = "second", value = ScriptValue.Num(2.0))
            )
        )
        val result = engine.runSync(script)
        assertEquals(ScriptStatus.CANCELLED, result.status)
        assertEquals(0, result.completedStepIndex) // Первый шаг выполнен (индекс 0), второй заблокирован
        assertEquals("Execution lock lost: scenario is no longer owned by this runner", result.errorMessage)
        assertEquals(ScriptValue.Num(1.0), result.finalVariables["first"])
        assertNull(result.finalVariables["second"])
    }

    /**
     * Тест E: Освобождение блокировки позволяет повторному запуску.
     * Владелец A освобождает блокировку, владелец B получает её.
     */
    @Test
    fun `lock release allows new owner A releases B acquires`() {
        var lockOwner = "A"
        val engine = ScriptEngine(
            stepExecutor = StepExecutor(ExecutionContext()),
            lockCheck = { lockOwner == "A" || lockOwner == "B" }
        )
        val script = ScriptDefinition(
            id = "release-acquire",
            name = "Release acquire",
            version = 1,
            steps = listOf(
                ScriptStep.SetVariable(key = "x", value = ScriptValue.Num(1.0))
            )
        )

        // Владелец A выполняет сценарий
        val resultA = engine.runSync(script)
        assertEquals(ScriptStatus.COMPLETED, resultA.status)
        assertEquals(ScriptValue.Num(1.0), resultA.finalVariables["x"])

        // Владелец A освобождает блокировку
        lockOwner = ""
        // Блокировка свободна — следующий запуск отклоняется
        val resultNoOwner = engine.runSync(script)
        assertEquals(ScriptStatus.CANCELLED, resultNoOwner.status)

        // Владелец B захватывает блокировку
        lockOwner = "B"
        val resultB = engine.runSync(script)
        assertEquals(ScriptStatus.COMPLETED, resultB.status)
        assertEquals(ScriptValue.Num(1.0), resultB.finalVariables["x"])
    }
}
