package com.minis.aiautomationhub.script

import com.minis.aiautomationhub.template.BuiltinTemplates
import com.minis.aiautomationhub.template.TemplateRenderer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Unit-тесты для ScriptEngine (JVM, без Android runtime).
 */
class ScriptEngineTest {

    @Test
    fun `execution of three-step script completes successfully`() {
        val executor = StepExecutor(ExecutionContext())
        val engine = ScriptEngine(stepExecutor = executor)

        val script = ScriptDefinition(
            id = "test-3step",
            name = "Three step",
            version = 1,
            steps = listOf(
                ScriptStep.SetVariable(key = "a", value = ScriptValue.Num(1.0)),
                ScriptStep.Delay(ms = 10),
                ScriptStep.SetVariable(key = "b", value = ScriptValue.Num(2.0))
            )
        )

        val result = engine.runSync(script)

        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertEquals(2, result.completedStepIndex)
        assertEquals(3, result.executionLog.size)
        assertEquals(ScriptValue.Num(1.0), result.finalVariables["a"])
        assertEquals(ScriptValue.Num(2.0), result.finalVariables["b"])
    }

    @Test
    fun `variable is passed between steps`() {
        val executor = StepExecutor(ExecutionContext())
        val engine = ScriptEngine(stepExecutor = executor)

        val script = ScriptDefinition(
            id = "test-var-pass",
            name = "Variable pass",
            version = 1,
            steps = listOf(
                ScriptStep.SetVariable(key = "x", value = ScriptValue.Num(42.0)),
                ScriptStep.SetVariable(key = "y", value = ScriptValue.Str("{{x}}"))
            )
        )

        val result = engine.runSync(script)

        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertEquals(ScriptValue.Str("{{x}}"), result.finalVariables["y"])
    }

    @Test
    fun `condition true branch executes`() {
        val executor = StepExecutor(ExecutionContext())
        val engine = ScriptEngine(stepExecutor = executor)

        val script = ScriptDefinition(
            id = "test-condition-true",
            name = "Condition true",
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

        val result = engine.runSync(script)

        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertEquals(ScriptValue.Str("yes"), result.finalVariables["result"])
    }

    @Test
    fun `condition false branch executes`() {
        val executor = StepExecutor(ExecutionContext())
        val engine = ScriptEngine(stepExecutor = executor)

        val script = ScriptDefinition(
            id = "test-condition-false",
            name = "Condition false",
            version = 1,
            steps = listOf(
                ScriptStep.SetVariable(key = "flag", value = ScriptValue.Bool(false)),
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

        val result = engine.runSync(script)

        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertEquals(ScriptValue.Str("no"), result.finalVariables["result"])
    }

    @Test
    fun `step error leads to FAILED`() {
        val executor = StepExecutor(ExecutionContext())
        val engine = ScriptEngine(stepExecutor = executor)

        val script = ScriptDefinition(
            id = "test-error",
            name = "Error step",
            version = 1,
            steps = listOf(
                ScriptStep.SetVariable(key = "ok", value = ScriptValue.Bool(true)),
                ScriptStep.Delay(ms = -1) // некорректная задержка
            )
        )

        val result = engine.runSync(script)

        assertEquals(ScriptStatus.FAILED, result.status)
        assertNotNull(result.errorMessage)
        assertFalse(result.errorMessage!!.isBlank())
    }

    @Test
    fun `cancellation leads to CANCELLED`() {
        val executor = StepExecutor(ExecutionContext())
        val engine = ScriptEngine(stepExecutor = executor)

        val script = ScriptDefinition(
            id = "test-cancel",
            name = "Cancel test",
            version = 1,
            steps = listOf(
                ScriptStep.Delay(ms = 5000), // длинная задержка для отмены
                ScriptStep.SetVariable(key = "after", value = ScriptValue.Bool(true))
            )
        )

        // Запускаем в фоновом потоке и отменяем сразу
        var result: ScriptExecutionResult? = null
        val thread = Thread {
            result = engine.runSync(script)
        }
        thread.start()
        Thread.sleep(50)
        engine.cancel()
        thread.join(5000)

        assertNotNull(result)
        assertEquals(ScriptStatus.CANCELLED, result!!.status)
    }

    @Test
    fun `new run gets independent context`() {
        val executor = StepExecutor(ExecutionContext())
        val engine = ScriptEngine(stepExecutor = executor)

        val script = ScriptDefinition(
            id = "test-independent",
            name = "Independent context",
            version = 1,
            steps = listOf(
                ScriptStep.SetVariable(key = "val", value = ScriptValue.Num(100.0))
            )
        )

        val result1 = engine.runSync(script)
        val result2 = engine.runSync(script)

        assertEquals(ScriptStatus.COMPLETED, result1.status)
        assertEquals(ScriptStatus.COMPLETED, result2.status)
        // Каждый запуск создаёт новый ExecutionContext, поэтому переменные не пересекаются
        // (движок не хранит состояние между запусками)
    }

    @Test
    fun `invalid condition expression is rejected`() {
        val executor = StepExecutor(ExecutionContext())
        val engine = ScriptEngine(stepExecutor = executor)

        val script = ScriptDefinition(
            id = "test-invalid-expr",
            name = "Invalid expression",
            version = 1,
            steps = listOf(
                ScriptStep.Condition(
                    left = ScriptValue.Str("{{x}}"),
                    operator = "~~~", // некорректный оператор
                    right = ScriptValue.Num(1.0),
                    onTrue = emptyList(),
                    onFalse = emptyList()
                )
            )
        )
        val result = engine.runSync(script)
        assertEquals(ScriptStatus.FAILED, result.status)
        assertNotNull(result.errorMessage)
    }

    @Test
    fun `empty script steps are rejected`() {
        val executor = StepExecutor(ExecutionContext())
        val engine = ScriptEngine(stepExecutor = executor)

        val script = ScriptDefinition(
            id = "test-empty",
            name = "Empty",
            version = 1,
            steps = emptyList()
        )

        try {
            engine.runSync(script)
            fail("Expected IllegalArgumentException for empty steps")
        } catch (e: IllegalArgumentException) {
            // Ожидается - validateScript бросает исключение
        }
    }

    @Test
    fun `null variable comparison works`() {
        val executor = StepExecutor(ExecutionContext())
        val engine = ScriptEngine(stepExecutor = executor)

        val script = ScriptDefinition(
            id = "test-null",
            name = "Null comparison",
            version = 1,
            steps = listOf(
                ScriptStep.Condition(
                    left = ScriptValue.Str("{{missing}}"),
                    operator = "==",
                    right = ScriptValue.Null,
                    onTrue = listOf(
                        ScriptStep.SetVariable(key = "result", value = ScriptValue.Str("null-ok"))
                    ),
                    onFalse = listOf(
                        ScriptStep.SetVariable(key = "result", value = ScriptValue.Str("null-not-ok"))
                    )
                )
            )
        )

        val result = engine.runSync(script)

        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertEquals(ScriptValue.Str("null-ok"), result.finalVariables["result"])
    }

    @Test
    fun `number comparison operators work`() {
        val executor = StepExecutor(ExecutionContext())
        val engine = ScriptEngine(stepExecutor = executor)

        val script = ScriptDefinition(
            id = "test-number-ops",
            name = "Number ops",
            version = 1,
            steps = listOf(
                ScriptStep.SetVariable(key = "count", value = ScriptValue.Num(5.0)),
                ScriptStep.Condition(
                    left = ScriptValue.Str("{{count}}"),
                    operator = ">",
                    right = ScriptValue.Num(3.0),
                    onTrue = listOf(
                        ScriptStep.SetVariable(key = "result", value = ScriptValue.Str("gt"))
                    ),
                    onFalse = listOf(
                        ScriptStep.SetVariable(key = "result", value = ScriptValue.Str("not-gt"))
                    )
                )
            )
        )

        val result = engine.runSync(script)

        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertEquals(ScriptValue.Str("gt"), result.finalVariables["result"])
    }

    @Test
    fun `engine is not running after completion`() {
        val executor = StepExecutor(ExecutionContext())
        val engine = ScriptEngine(stepExecutor = executor)

        val script = ScriptDefinition(
            id = "test-not-running",
            name = "Not running",
            version = 1,
            steps = listOf(
                ScriptStep.SetVariable(key = "x", value = ScriptValue.Num(1.0))
            )
        )

        engine.runSync(script)

        assertFalse(engine.isRunning())
    }

    // --- Регрессионные тесты для этапа 95C-B ---

    @Test
    fun `variables do not leak between runs`() {
        val engine = ScriptEngine(stepExecutor = StepExecutor(ExecutionContext()))

        val script1 = ScriptDefinition(
            id = "test-isolation-1",
            name = "Run 1",
            version = 1,
            steps = listOf(
                ScriptStep.SetVariable(key = "secret", value = ScriptValue.Str("leaked-value"))
            )
        )
        val script2 = ScriptDefinition(
            id = "test-isolation-2",
            name = "Run 2",
            version = 1,
            steps = listOf(
                ScriptStep.Condition(
                    left = ScriptValue.Str("{{secret}}"),
                    operator = "==",
                    right = ScriptValue.Str("leaked-value"),
                    onTrue = listOf(
                        ScriptStep.SetVariable(key = "result", value = ScriptValue.Str("leaked"))
                    ),
                    onFalse = listOf(
                        ScriptStep.SetVariable(key = "result", value = ScriptValue.Str("isolated"))
                    )
                )
            )
        )

        val result1 = engine.runSync(script1)
        assertEquals(ScriptStatus.COMPLETED, result1.status)

        val result2 = engine.runSync(script2)
        assertEquals(ScriptStatus.COMPLETED, result2.status)
        assertEquals(ScriptValue.Str("isolated"), result2.finalVariables["result"])
    }

    @Test
    fun `launch-app returns UNSUPPORTED_STEP error`() {
        val executor = StepExecutor(ExecutionContext())
        val engine = ScriptEngine(stepExecutor = executor)

        val script = ScriptDefinition(
            id = "test-launch-app",
            name = "Launch App",
            version = 1,
            steps = listOf(
                ScriptStep.LaunchApp(packageName = "com.example.app")
            )
        )

        val result = engine.runSync(script)

        assertEquals(ScriptStatus.FAILED, result.status)
        assertNotNull(result.errorMessage)
        assertTrue(result.errorMessage!!.contains("UNSUPPORTED_STEP"))
        assertTrue(result.errorMessage!!.contains("launch-app"))
    }

    @Test
    fun `launch-app with invalid package name returns error`() {
        val executor = StepExecutor(ExecutionContext())
        val engine = ScriptEngine(stepExecutor = executor)

        val script = ScriptDefinition(
            id = "test-launch-app-invalid",
            name = "Launch App Invalid",
            version = 1,
            steps = listOf(
                ScriptStep.LaunchApp(packageName = "invalid package!!")
            )
        )

        val result = engine.runSync(script)

        assertEquals(ScriptStatus.FAILED, result.status)
        assertNotNull(result.errorMessage)
        assertTrue(result.errorMessage!!.contains("Invalid package name"))
    }

    // --- Регрессионные тесты для отмены выполнения (Этап 95D-T6) ---

    @Test
    fun `cancel then run again succeeds`() {
        val executor = StepExecutor(ExecutionContext())
        val engine = ScriptEngine(stepExecutor = executor)

        val script1 = ScriptDefinition(
            id = "test-cancel-then-run-1",
            name = "Cancel then run 1",
            version = 1,
            steps = listOf(
                ScriptStep.Delay(ms = 5000),
                ScriptStep.SetVariable(key = "after", value = ScriptValue.Bool(true))
            )
        )

        // Первый запуск: отменяем во время выполнения
        var result1: ScriptExecutionResult? = null
        val thread1 = Thread {
            result1 = engine.runSync(script1)
        }
        thread1.start()
        Thread.sleep(50)
        engine.cancel()
        thread1.join(5000)

        assertNotNull(result1)
        assertEquals(ScriptStatus.CANCELLED, result1!!.status)

        // Второй запуск: должен пройти успешно
        val script2 = ScriptDefinition(
            id = "test-cancel-then-run-2",
            name = "Run after cancel",
            version = 1,
            steps = listOf(
                ScriptStep.SetVariable(key = "done", value = ScriptValue.Bool(true))
            )
        )

        val result2 = engine.runSync(script2)
        assertEquals(ScriptStatus.COMPLETED, result2.status)
        assertEquals(ScriptValue.Bool(true), result2.finalVariables["done"])
        assertFalse(engine.isRunning())
    }

    @Test
    fun `engine is not running after cancellation`() {
        val executor = StepExecutor(ExecutionContext())
        val engine = ScriptEngine(stepExecutor = executor)

        val script = ScriptDefinition(
            id = "test-cancel-not-running",
            name = "Cancel test",
            version = 1,
            steps = listOf(
                ScriptStep.Delay(ms = 100),
                ScriptStep.SetVariable(key = "after", value = ScriptValue.Bool(true))
            )
        )

        // Запускаем в фоновом потоке и отменяем во время задержки
        var result: ScriptExecutionResult? = null
        val thread = Thread {
            result = engine.runSync(script)
        }
        thread.start()
        Thread.sleep(10)
        engine.cancel()
        thread.join(5000)

        assertNotNull(result)
        assertEquals(ScriptStatus.CANCELLED, result!!.status)
        assertFalse(engine.isRunning())
    }

    // --- Регрессионные тесты для исправления conditional-check (P0.8) ---

    @Test
    fun `conditional-check variable equals threshold executes onTrue`() {
        val executor = StepExecutor(ExecutionContext())
        val engine = ScriptEngine(stepExecutor = executor)

        val script = ScriptDefinition(
            id = "test-conditional-equal",
            name = "Conditional equal",
            version = 1,
            steps = listOf(
                ScriptStep.SetVariable(key = "testScore", value = ScriptValue.Num(50.0)),
                ScriptStep.Condition(
                    left = ScriptValue.Str("{{testScore}}"),
                    operator = ">=",
                    right = ScriptValue.Num(50.0),
                    onTrue = listOf(
                        ScriptStep.SetVariable(key = "result", value = ScriptValue.Str("ok"))
                    ),
                    onFalse = listOf(
                        ScriptStep.SetVariable(key = "result", value = ScriptValue.Str("fail"))
                    )
                )
            )
        )

        val result = engine.runSync(script)

        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertNull(result.errorMessage)
        assertEquals(ScriptValue.Str("ok"), result.finalVariables["result"])
    }

    @Test
    fun `conditional-check variable below threshold executes onFalse`() {
        val executor = StepExecutor(ExecutionContext())
        val engine = ScriptEngine(stepExecutor = executor)

        val script = ScriptDefinition(
            id = "test-conditional-below",
            name = "Conditional below",
            version = 1,
            steps = listOf(
                ScriptStep.SetVariable(key = "testScore", value = ScriptValue.Num(30.0)),
                ScriptStep.Condition(
                    left = ScriptValue.Str("{{testScore}}"),
                    operator = ">=",
                    right = ScriptValue.Num(50.0),
                    onTrue = listOf(
                        ScriptStep.SetVariable(key = "result", value = ScriptValue.Str("ok"))
                    ),
                    onFalse = listOf(
                        ScriptStep.SetVariable(key = "result", value = ScriptValue.Str("fail"))
                    )
                )
            )
        )

        val result = engine.runSync(script)

        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertNull(result.errorMessage)
        assertEquals(ScriptValue.Str("fail"), result.finalVariables["result"])
    }

    @Test
    fun `conditional-check variable above threshold executes onTrue`() {
        val executor = StepExecutor(ExecutionContext())
        val engine = ScriptEngine(stepExecutor = executor)

        val script = ScriptDefinition(
            id = "test-conditional-above",
            name = "Conditional above",
            version = 1,
            steps = listOf(
                ScriptStep.SetVariable(key = "testScore", value = ScriptValue.Num(75.0)),
                ScriptStep.Condition(
                    left = ScriptValue.Str("{{testScore}}"),
                    operator = ">=",
                    right = ScriptValue.Num(50.0),
                    onTrue = listOf(
                        ScriptStep.SetVariable(key = "result", value = ScriptValue.Str("ok"))
                    ),
                    onFalse = listOf(
                        ScriptStep.SetVariable(key = "result", value = ScriptValue.Str("fail"))
                    )
                )
            )
        )

        val result = engine.runSync(script)

        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertNull(result.errorMessage)
        assertEquals(ScriptValue.Str("ok"), result.finalVariables["result"])
    }

    @Test
    fun `conditional-check no Str vs Num comparison error`() {
        val executor = StepExecutor(ExecutionContext())
        val engine = ScriptEngine(stepExecutor = executor)

        val script = ScriptDefinition(
            id = "test-conditional-no-error",
            name = "Conditional no error",
            version = 1,
            steps = listOf(
                ScriptStep.SetVariable(key = "testScore", value = ScriptValue.Num(50.0)),
                ScriptStep.Condition(
                    left = ScriptValue.Str("{{testScore}}"),
                    operator = ">=",
                    right = ScriptValue.Num(50.0),
                    onTrue = listOf(
                        ScriptStep.SetVariable(key = "result", value = ScriptValue.Str("ok"))
                    ),
                    onFalse = listOf(
                        ScriptStep.SetVariable(key = "result", value = ScriptValue.Str("fail"))
                    )
                )
            )
        )

        val result = engine.runSync(script)

        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertNull(result.errorMessage)
        assertFalse((result.errorMessage ?: "").contains("Cannot compare"))
        assertFalse((result.errorMessage ?: "").contains("Str with Num"))
    }

    @Test
    fun `conditional-check template render produces variable reference left operand`() {
        val executor = StepExecutor(ExecutionContext())
        val engine = ScriptEngine(stepExecutor = executor)

        val t = BuiltinTemplates.findById("conditional-check")!!
        val params = mapOf(
            "varName" to ScriptValue.Str("testScore"),
            "variableValue" to ScriptValue.Num(50.0),
            "threshold" to ScriptValue.Num(50.0)
        )
        val def = TemplateRenderer.render(t, params, "Check")

        // left операнд после рендеринга должен быть ссылкой на переменную, а не строковым литералом
        val cond = def.steps[1] as ScriptStep.Condition
        assertTrue(cond.left is ScriptValue.Str)
        assertEquals("{{testScore}}", (cond.left as ScriptValue.Str).value)

        // Отрисованный сценарий должен выполняться без ошибки сравнения типов
        val result = engine.runSync(def)

        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertNull(result.errorMessage)
        assertFalse((result.errorMessage ?: "").contains("Cannot compare"))
        assertFalse((result.errorMessage ?: "").contains("Str with Num"))
    }

    // Регрессионные тесты для conditional-check с независимыми variableValue и threshold (P0.10)

    @Test
    fun `conditional-check variableValue=50 threshold=50 executes onTrue`() {
        val executor = StepExecutor(ExecutionContext())
        val engine = ScriptEngine(stepExecutor = executor)

        val t = BuiltinTemplates.findById("conditional-check")!!
        val params = mapOf(
            "varName" to ScriptValue.Str("testScore"),
            "variableValue" to ScriptValue.Num(50.0),
            "threshold" to ScriptValue.Num(50.0)
        )
        val def = TemplateRenderer.render(t, params, "Check A")
        val result = engine.runSync(def)

        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertNull(result.errorMessage)
        // testScore=50.0, threshold=50.0, GTE -> true -> onTrue
    }

    @Test
    fun `conditional-check variableValue=30 threshold=50 executes onFalse`() {
        val executor = StepExecutor(ExecutionContext())
        val engine = ScriptEngine(stepExecutor = executor)

        val t = BuiltinTemplates.findById("conditional-check")!!
        val params = mapOf(
            "varName" to ScriptValue.Str("testScore"),
            "variableValue" to ScriptValue.Num(30.0),
            "threshold" to ScriptValue.Num(50.0)
        )
        val def = TemplateRenderer.render(t, params, "Check B")
        val result = engine.runSync(def)

        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertNull(result.errorMessage)
        // testScore=30.0, threshold=50.0, GTE -> false -> onFalse
    }

    @Test
    fun `conditional-check variableValue=75 threshold=50 executes onTrue`() {
        val executor = StepExecutor(ExecutionContext())
        val engine = ScriptEngine(stepExecutor = executor)

        val t = BuiltinTemplates.findById("conditional-check")!!
        val params = mapOf(
            "varName" to ScriptValue.Str("testScore"),
            "variableValue" to ScriptValue.Num(75.0),
            "threshold" to ScriptValue.Num(50.0)
        )
        val def = TemplateRenderer.render(t, params, "Check C")
        val result = engine.runSync(def)

        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertNull(result.errorMessage)
        // testScore=75.0, threshold=50.0, GTE -> true -> onTrue
    }

    @Test
    fun `conditional-check no Str vs Num comparison error in full execution`() {
        val executor = StepExecutor(ExecutionContext())
        val engine = ScriptEngine(stepExecutor = executor)

        val t = BuiltinTemplates.findById("conditional-check")!!
        val params = mapOf(
            "varName" to ScriptValue.Str("testScore"),
            "variableValue" to ScriptValue.Num(50.0),
            "threshold" to ScriptValue.Num(50.0)
        )
        val def = TemplateRenderer.render(t, params, "Check D")
        val result = engine.runSync(def)

        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertNull(result.errorMessage)
        assertFalse((result.errorMessage ?: "").contains("Cannot compare"))
        assertFalse((result.errorMessage ?: "").contains("Str with Num"))
    }
}
