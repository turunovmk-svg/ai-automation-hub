package com.minis.aiautomationhub.script

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Регрессионные тесты для дефектов, найденных на Poco M5 (этап 95D-2C):
 *
 * 1. Пустой сценарий не должен приводить к необработанному исключению —
 *    validateScript бросает IllegalArgumentException, UI должен его перехватить.
 * 2. Сценарий с реальными шагами запускается и завершается COMPLETED.
 * 3. Изоляция переменных между запусками сохраняется (регрессия 95C-B).
 */
class ScriptRunRegressionTest {

    @Test
    fun `empty script throws IllegalArgumentException from validateScript (UI must catch)`() {
        val engine = ScriptEngine(stepExecutor = StepExecutor(ExecutionContext()))
        val emptyScript = ScriptDefinition(id = "empty", name = "Empty", version = 1, steps = emptyList())
        try {
            engine.runSync(emptyScript)
            fail("Expected IllegalArgumentException for empty steps")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("at least one step"))
        }
    }

    @Test
    fun `script with real steps runs to COMPLETED`() {
        val engine = ScriptEngine(stepExecutor = StepExecutor(ExecutionContext()))
        val script = ScriptDefinition(
            id = "real-steps",
            name = "Real steps",
            version = 1,
            steps = listOf(
                ScriptStep.SetVariable(key = "x", value = ScriptValue.Num(1.0)),
                ScriptStep.Delay(ms = 10),
                ScriptStep.Notification(title = "Done", message = "ok")
            )
        )
        val result = engine.runSync(script)
        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertEquals(ScriptValue.Num(1.0), result.finalVariables["x"])
        assertTrue(result.executionLog.isNotEmpty())
    }

    @Test
    fun `repeated runs keep isolated contexts`() {
        val engine = ScriptEngine(stepExecutor = StepExecutor(ExecutionContext()))
        val script = ScriptDefinition(
            id = "iso",
            name = "Iso",
            version = 1,
            steps = listOf(ScriptStep.SetVariable(key = "v", value = ScriptValue.Str("run")))
        )
        val r1 = engine.runSync(script)
        val r2 = engine.runSync(script)
        assertEquals(ScriptStatus.COMPLETED, r1.status)
        assertEquals(ScriptStatus.COMPLETED, r2.status)
        assertEquals(ScriptValue.Str("run"), r1.finalVariables["v"])
        assertEquals(ScriptValue.Str("run"), r2.finalVariables["v"])
    }

    @Test
    fun `engine is not running after completion and can run again`() {
        val engine = ScriptEngine(stepExecutor = StepExecutor(ExecutionContext()))
        val script = ScriptDefinition(
            id = "rerun",
            name = "Rerun",
            version = 1,
            steps = listOf(ScriptStep.SetVariable(key = "x", value = ScriptValue.Bool(true)))
        )
        assertEquals(ScriptStatus.COMPLETED, engine.runSync(script).status)
        assertEquals(ScriptStatus.COMPLETED, engine.runSync(script).status)
        assertTrue(!engine.isRunning())
    }
}
