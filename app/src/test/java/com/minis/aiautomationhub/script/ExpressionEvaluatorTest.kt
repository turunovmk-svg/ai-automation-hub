package com.minis.aiautomationhub.script

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Unit-тесты для ExpressionEvaluator (JVM, без Android runtime).
 */
class ExpressionEvaluatorTest {

    @Test
    fun `boolean equality true`() {
        val context = ExecutionContext()
        context.put("flag", ScriptValue.Bool(true))
        val evaluator = ExpressionEvaluator()

        val result = evaluator.evaluate("{{flag}} == true", context)

        assertTrue(result.success)
        assertTrue(result.booleanValue == true)
    }

    @Test
    fun `boolean equality false`() {
        val context = ExecutionContext()
        context.put("flag", ScriptValue.Bool(false))
        val evaluator = ExpressionEvaluator()

        val result = evaluator.evaluate("{{flag}} == true", context)

        assertTrue(result.success)
        assertTrue(result.booleanValue == false)
    }

    @Test
    fun `boolean inequality`() {
        val context = ExecutionContext()
        context.put("flag", ScriptValue.Bool(true))
        val evaluator = ExpressionEvaluator()

        val result = evaluator.evaluate("{{flag}} != false", context)

        assertTrue(result.success)
        assertTrue(result.booleanValue == true)
    }

    @Test
    fun `number greater than`() {
        val context = ExecutionContext()
        context.put("count", ScriptValue.Num(10.0))
        val evaluator = ExpressionEvaluator()

        val result = evaluator.evaluate("{{count}} > 5", context)

        assertTrue(result.success)
        assertTrue(result.booleanValue == true)
    }

    @Test
    fun `number less than or equal`() {
        val context = ExecutionContext()
        context.put("count", ScriptValue.Num(3.0))
        val evaluator = ExpressionEvaluator()

        val result = evaluator.evaluate("{{count}} <= 5", context)

        assertTrue(result.success)
        assertTrue(result.booleanValue == true)
    }

    @Test
    fun `string equality`() {
        val context = ExecutionContext()
        context.put("name", ScriptValue.Str("hello"))
        val evaluator = ExpressionEvaluator()

        val result = evaluator.evaluate("{{name}} == \"hello\"", context)

        assertTrue(result.success)
        assertTrue(result.booleanValue == true)
    }

    @Test
    fun `null equality`() {
        val context = ExecutionContext()
        context.put("missing", ScriptValue.Null)
        val evaluator = ExpressionEvaluator()

        val result = evaluator.evaluate("{{missing}} == null", context)

        assertTrue(result.success)
        assertTrue(result.booleanValue == true)
    }

    @Test
    fun `empty expression is rejected`() {
        val context = ExecutionContext()
        val evaluator = ExpressionEvaluator()

        val result = evaluator.evaluate("", context)

        assertFalse(result.success)
        assertNotNull(result.errorMessage)
    }

    @Test
    fun `unknown operator is rejected`() {
        val context = ExecutionContext()
        val evaluator = ExpressionEvaluator()

        val result = evaluator.evaluate("{{x}} ~~~ 5", context)

        assertFalse(result.success)
        assertNotNull(result.errorMessage)
    }

    @Test
    fun `undefined variable returns null value`() {
        val context = ExecutionContext()
        val evaluator = ExpressionEvaluator()

        val result = evaluator.evaluate("{{undefined}} == null", context)

        assertTrue(result.success)
        assertTrue(result.booleanValue == true)
    }

    @Test
    fun `comparing different types with == returns false`() {
        val context = ExecutionContext()
        context.put("num", ScriptValue.Num(5.0))
        val evaluator = ExpressionEvaluator()

        val result = evaluator.evaluate("{{num}} == \"5\"", context)

        assertTrue(result.success)
        assertTrue(result.booleanValue == false)
    }

    @Test
    fun `number equality with floats`() {
        val context = ExecutionContext()
        context.put("price", ScriptValue.Num(9.99))
        val evaluator = ExpressionEvaluator()

        val result = evaluator.evaluate("{{price}} == 9.99", context)

        assertTrue(result.success)
        assertTrue(result.booleanValue == true)
    }

    @Test
    fun `missing variable reference is null`() {
        val context = ExecutionContext()
        // переменная не установлена
        val evaluator = ExpressionEvaluator()

        val result = evaluator.evaluate("{{missing}} == null", context)

        assertTrue(result.success)
        assertTrue(result.booleanValue == true)
    }

    // 12. conditional-check: переменная равна порогу (GTE) -> true (ветка onTrue)
    @Test
    fun conditionalCheckEqualToThresholdGteTrue() {
        val context = ExecutionContext()
        context.put("testScore", ScriptValue.Num(50.0))
        val evaluator = ExpressionEvaluator()

        val result = evaluator.evaluate("{{testScore}} >= 50", context)

        assertTrue(result.success)
        assertNull(result.errorMessage)
        assertTrue(result.booleanValue == true)
    }

    // 13. conditional-check: переменная ниже порога (GTE) -> false (ветка onFalse)
    @Test
    fun conditionalCheckBelowThresholdGteFalse() {
        val context = ExecutionContext()
        context.put("testScore", ScriptValue.Num(30.0))
        val evaluator = ExpressionEvaluator()

        val result = evaluator.evaluate("{{testScore}} >= 50", context)

        assertTrue(result.success)
        assertNull(result.errorMessage)
        assertTrue(result.booleanValue == false)
    }

    // 14. conditional-check: переменная выше порога (GTE) -> true (ветка onTrue)
    @Test
    fun conditionalCheckAboveThresholdGteTrue() {
        val context = ExecutionContext()
        context.put("testScore", ScriptValue.Num(75.0))
        val evaluator = ExpressionEvaluator()

        val result = evaluator.evaluate("{{testScore}} >= 50", context)

        assertTrue(result.success)
        assertNull(result.errorMessage)
        assertTrue(result.booleanValue == true)
    }

    // 15. conditional-check: отсутствие ошибки "Cannot compare Str with Num using GTE"
    @Test
    fun conditionalCheckNoStrNumComparisonError() {
        val context = ExecutionContext()
        context.put("testScore", ScriptValue.Num(50.0))
        val evaluator = ExpressionEvaluator()

        val result = evaluator.evaluate("{{testScore}} >= 50", context)

        assertTrue(result.success)
        assertFalse((result.errorMessage ?: "").contains("Cannot compare"))
        assertFalse((result.errorMessage ?: "").contains("Str with Num"))
    }
}
