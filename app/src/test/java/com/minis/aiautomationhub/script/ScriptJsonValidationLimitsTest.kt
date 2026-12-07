package com.minis.aiautomationhub.script

import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Регрессионные тесты для четырёх пробелов в покрытии JSON-валидатора
 * (этап 95D-5, аудит). Каждый тест использует минимальный вход.
 */
class ScriptJsonValidationLimitsTest {

    @Test
    fun `json exceeding 64 KiB limit is rejected by parser`() {
        // Строим валидный JSON, но с очень длинным name (> 64 KiB всего документа)
        val hugeName = "A".repeat(70 * 1024)
        val json = """{"id":"big","name":"$hugeName","version":1,"steps":[{"type":"delay","ms":1}]}"""
        assertTrue("Тестовый JSON должен превышать 64 KiB", json.length > 64 * 1024)
        try {
            ScriptJsonParser.parse(json)
            fail("Expected IllegalArgumentException for oversized JSON")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("exceeds maximum size"))
        }
    }

    @Test
    fun blankScenarioIdNameAndNonPositiveVersionAreRejected() {
        val valid = """{"id":"id","name":"name","version":1,"steps":[{"type":"delay","ms":1}]}"""
        val invalidDocuments = listOf(
            valid.replace("\"id\":\"id\"", "\"id\":\"\""),
            valid.replace("\"name\":\"name\"", "\"name\":\"   \""),
            valid.replace("\"version\":1", "\"version\":0")
        )
        for (json in invalidDocuments) {
            try {
                ScriptJsonParser.parse(json)
                fail("Expected invalid scenario metadata to be rejected")
            } catch (e: IllegalArgumentException) {
                assertTrue(e.message!!.contains("cannot be blank") || e.message!!.contains("must be positive"))
            }
        }
    }

    @Test
    fun `unknown value type is rejected by parser`() {
        val json = """{"id":"t","name":"T","version":1,"steps":[{"type":"set-variable","key":"x","value":{"type":"weird-type","value":1}}]}"""
        try {
            ScriptJsonParser.parse(json)
            fail("Expected IllegalArgumentException for unknown value type")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("Unknown value type"))
        }
    }

    @Test
    fun `string value exceeding 10000 chars is rejected by parser`() {
        val longString = "B".repeat(10_001)
        val json = """{"id":"t","name":"T","version":1,"steps":[{"type":"set-variable","key":"x","value":{"type":"string","value":"$longString"}}]}"""
        try {
            ScriptJsonParser.parse(json)
            fail("Expected IllegalArgumentException for oversized string value")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("exceeds maximum length"))
        }
    }

    @Test
    fun `nesting depth exceeding 10 is rejected by engine validateScript`() {
        // Строим вложенность глубиной 11 через Condition (maxDepth = 10 в ScriptEngine)
        // Каждый уровень: condition с onTrue = [следующий condition]
        fun nestedCondition(depth: Int): ScriptStep.Condition {
            val inner: List<ScriptStep> = if (depth == 0) {
                listOf(ScriptStep.Notification(title = "leaf", message = "end"))
            } else {
                listOf(nestedCondition(depth - 1))
            }
            return ScriptStep.Condition(
                left = ScriptValue.Bool(true),
                operator = "==",
                right = ScriptValue.Bool(true),
                onTrue = inner,
                onFalse = emptyList()
            )
        }
        // 11 уровней вложенности: depth 0..10, при depth=11 проверка depth > 10 сработает
        val deepStep = nestedCondition(11)
        val script = ScriptDefinition(
            id = "deep",
            name = "Deep nesting",
            version = 1,
            steps = listOf(deepStep)
        )
        val engine = ScriptEngine(stepExecutor = StepExecutor(ExecutionContext()))
        try {
            engine.runSync(script)
            fail("Expected IllegalArgumentException for excessive nesting depth")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("nesting depth"))
        }
    }
    @Test
    fun nestedLoopsThatMultiplyBeyondExecutionBudgetAreRejectedBeforeRunning() {
        val leaf = ScriptStep.Notification(title = "leaf", message = "done")
        val nested = ScriptStep.Loop(
            count = 1000,
            body = listOf(ScriptStep.Loop(count = 1000, body = listOf(leaf)))
        )
        val script = ScriptDefinition(
            id = "expanded-budget",
            name = "Expanded execution budget",
            version = 1,
            steps = listOf(nested)
        )
        val engine = ScriptEngine(stepExecutor = StepExecutor(ExecutionContext()))
        try {
            engine.runSync(script)
            fail("Expected nested loop expansion to be rejected")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("expanded execution budget"))
        }
    }



    @Test
    fun nestedEmptyLoopsAreCountedInExecutionBudget() {
        val nested = ScriptStep.Loop(
            count = 1000,
            body = listOf(ScriptStep.Loop(count = 1000, body = emptyList()))
        )
        val script = ScriptDefinition(
            id = "empty-loop-budget",
            name = "Empty loop budget",
            version = 1,
            steps = listOf(nested)
        )
        val engine = ScriptEngine(stepExecutor = StepExecutor(ExecutionContext()))
        try {
            engine.runSync(script)
            fail("Expected empty nested loops to be rejected")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("expanded execution budget"))
        }
    }

}
