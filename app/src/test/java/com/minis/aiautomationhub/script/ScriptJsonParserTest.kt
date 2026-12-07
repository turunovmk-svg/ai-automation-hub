package com.minis.aiautomationhub.script

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Unit-тесты для ScriptJsonParser (JVM, без Android runtime).
 */
class ScriptJsonParserTest {

    @Test
    fun rejectsExcessiveNestedStepsWithoutStackOverflow() {
        var nested: ScriptStep = ScriptStep.SetVariable("x", ScriptValue.Num(1.0))
        repeat(25) {
            nested = ScriptStep.Loop(count = 1, body = listOf(nested))
        }
        val json = ScriptJsonParser.serialize(ScriptDefinition(id = "deep", name = "Deep", version = 1, steps = listOf(nested)))
        try {
            ScriptJsonParser.parse(json)
            fail("Expected excessive nesting to be rejected")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("nesting"))
        }
    }

    @Test
    fun rejectsMoreThanMaximumTotalNestedSteps() {
        val leaf = ScriptStep.SetVariable("x", ScriptValue.Num(1.0))
        val steps = (1..501).map { ScriptStep.Loop(count = 1, body = listOf(leaf)) }
        val json = ScriptJsonParser.serialize(ScriptDefinition(id = "many", name = "Many", version = 1, steps = steps))
        try {
            ScriptJsonParser.parse(json)
            fail("Expected total step limit to be enforced")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("total steps"))
        }
    }

    @Test
    fun `parses valid JSON script`() {
        val json = """
            {
                "id": "test-script",
                "name": "Test Script",
                "version": 1,
                "steps": [
                    {
                        "type": "set-variable",
                        "key": "counter",
                        "value": { "type": "number", "value": 42 }
                    },
                    {
                        "type": "delay",
                        "ms": 500
                    }
                ]
            }
        """.trimIndent()

        val script = ScriptJsonParser.parse(json)

        assertEquals("test-script", script.id)
        assertEquals("Test Script", script.name)
        assertEquals(1, script.version)
        assertEquals(2, script.steps.size)

        val firstStep = script.steps[0]
        assertTrue(firstStep is ScriptStep.SetVariable)
        assertEquals("counter", (firstStep as ScriptStep.SetVariable).key)
        assertEquals(ScriptValue.Num(42.0), (firstStep as ScriptStep.SetVariable).value)

        val secondStep = script.steps[1]
        assertTrue(secondStep is ScriptStep.Delay)
        assertEquals(500L, (secondStep as ScriptStep.Delay).ms)
    }

    @Test
    fun `rejects invalid JSON`() {
        try {
            ScriptJsonParser.parse("{not valid json")
            fail("Expected IllegalArgumentException for invalid JSON")
        } catch (e: IllegalArgumentException) {
            // Ожидается
        }
    }

    @Test
    fun `rejects empty JSON`() {
        try {
            ScriptJsonParser.parse("")
            fail("Expected IllegalArgumentException for empty JSON")
        } catch (e: IllegalArgumentException) {
            // Ожидается
        }
    }

    @Test
    fun `rejects missing required fields`() {
        try {
            ScriptJsonParser.parse("""{"name": "Test"}""".trimIndent())
            fail("Expected IllegalArgumentException for missing id")
        } catch (e: IllegalArgumentException) {
            // Ожидается
        }
        try {
            ScriptJsonParser.parse("""{"id": "test"}""".trimIndent())
            fail("Expected IllegalArgumentException for missing name")
        } catch (e: IllegalArgumentException) {
            // Ожидается
        }
        try {
            ScriptJsonParser.parse("""{"id": "test", "name": "Test"}""".trimIndent())
            fail("Expected IllegalArgumentException for missing version")
        } catch (e: IllegalArgumentException) {
            // Ожидается
        }
        try {
            ScriptJsonParser.parse("""{"id": "test", "name": "Test", "version": 1}""".trimIndent())
            fail("Expected IllegalArgumentException for missing steps")
        } catch (e: IllegalArgumentException) {
            // Ожидается
        }
    }

    @Test
    fun `rejects empty steps`() {
        try {
            ScriptJsonParser.parse("""{"id": "test", "name": "Test", "version": 1, "steps": []}""".trimIndent())
            fail("Expected IllegalArgumentException for empty steps")
        } catch (e: IllegalArgumentException) {
            // Ожидается
        }
    }

    @Test
    fun `parses condition step with branches`() {
        val json = """
            {
                "id": "test-cond",
                "name": "Cond",
                "version": 1,
                "steps": [
                    {
                        "type": "condition",
                        "left": { "type": "string", "value": "{{flag}}" },
                        "operator": "==",
                        "right": { "type": "boolean", "value": true },
                        "onTrue": [
                            { "type": "notification", "title": "OK", "message": "yes" }
                        ],
                        "onFalse": [
                            { "type": "notification", "title": "OK", "message": "no" }
                        ]
                    }
                ]
            }
        """.trimIndent()

        val script = ScriptJsonParser.parse(json)
        val step = script.steps[0]
        assertTrue(step is ScriptStep.Condition)
        val cond = step as ScriptStep.Condition
        assertEquals("==", cond.operator)
        assertEquals(1, cond.onTrue.size)
        assertEquals(1, cond.onFalse.size)
    }

    @Test
    fun `parses user-confirmation step`() {
        val json = """
            {
                "id": "test-confirm",
                "name": "Confirm",
                "version": 1,
                "steps": [
                    {
                        "type": "user-confirmation",
                        "prompt": "Continue?",
                        "onConfirm": [
                            { "type": "notification", "title": "OK", "message": "confirmed" }
                        ],
                        "onCancel": [
                            { "type": "notification", "title": "OK", "message": "cancelled" }
                        ]
                    }
                ]
            }
        """.trimIndent()

        val script = ScriptJsonParser.parse(json)
        val step = script.steps[0]
        assertTrue(step is ScriptStep.UserConfirmation)
        val conf = step as ScriptStep.UserConfirmation
        assertEquals("Continue?", conf.prompt)
        assertEquals(1, conf.onConfirm.size)
        assertEquals(1, conf.onCancel.size)
    }

    @Test
    fun `parses launch-app step`() {
        val json = """
            {
                "id": "test-launch",
                "name": "Launch",
                "version": 1,
                "steps": [
                    {
                        "type": "launch-app",
                        "packageName": "com.example.app"
                    }
                ]
            }
        """.trimIndent()

        val script = ScriptJsonParser.parse(json)
        val step = script.steps[0]
        assertTrue(step is ScriptStep.LaunchApp)
        assertEquals("com.example.app", (step as ScriptStep.LaunchApp).packageName)
    }

    @Test
    fun `serializes and deserializes round-trip`() {
        val original = ScriptDefinition(
            id = "roundtrip",
            name = "Roundtrip",
            version = 2,
            steps = listOf(
                ScriptStep.SetVariable(key = "x", value = ScriptValue.Num(10.0)),
                ScriptStep.Delay(ms = 100),
                ScriptStep.Notification(title = "Hi", message = "There")
            )
        )

        val json = ScriptJsonParser.serialize(original)
        val parsed = ScriptJsonParser.parse(json)

        assertEquals(original.id, parsed.id)
        assertEquals(original.name, parsed.name)
        assertEquals(original.version, parsed.version)
        assertEquals(original.steps.size, parsed.steps.size)
    }

    @Test
    fun `rejects unknown step type`() {
        try {
            ScriptJsonParser.parse("""{"id": "t", "name": "T", "version": 1, "steps": [{"type": "unknown-step"}]}""".trimIndent())
            fail("Expected IllegalArgumentException for unknown step type")
        } catch (e: IllegalArgumentException) {
            // Ожидается
        }
    }

    @Test
    fun `rejects too many steps`() {
        val stepsBuilder = StringBuilder("""{"id": "t", "name": "T", "version": 1, "steps": [""")
        for (i in 0 until 1001) {
            if (i > 0) stepsBuilder.append(",")
            stepsBuilder.append("""{"type": "set-variable", "key": "k$i", "value": {"type": "number", "value": 0}}""")
        }
        stepsBuilder.append("]}")

        try {
            ScriptJsonParser.parse(stepsBuilder.toString())
            fail("Expected IllegalArgumentException for too many steps")
        } catch (e: IllegalArgumentException) {
            // Ожидается
        }
    }
}
