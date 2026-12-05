package com.minis.aiautomationhub.script

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Тесты фабрики шагов, парсера значений и round-trip вложенных структур:
 * визуально собранный сценарий (программно) после сериализации в JSON
 * и обратного парсинга исполняется движком идентично.
 */
class StepFactoryAndParserTest {

    // ---------- ScriptValueParser ----------

    @Test
    fun `parseValueText detects types`() {
        assertEquals(ScriptValue.Str("{{x}}"), ScriptValueParser.parseValueText("{{x}}"))
        assertEquals(ScriptValue.Bool(true), ScriptValueParser.parseValueText("true"))
        assertEquals(ScriptValue.Num(42.0), ScriptValueParser.parseValueText("42"))
        assertEquals(ScriptValue.Num(-1.5), ScriptValueParser.parseValueText("-1.5"))
        assertEquals(ScriptValue.Null, ScriptValueParser.parseValueText("null"))
        assertEquals(ScriptValue.Str("hello"), ScriptValueParser.parseValueText("hello"))
    }

    @Test
    fun `value text round trip`() {
        for (v in listOf(
            ScriptValue.Str("{{a}}"), ScriptValue.Bool(true), ScriptValue.Num(3.0),
            ScriptValue.Num(2.5), ScriptValue.Null, ScriptValue.Str("текст")
        )) {
            assertEquals(v, ScriptValueParser.parseValueText(ScriptValueParser.toValueText(v)))
        }
    }

    @Test
    fun `key value lines parse and serialize`() {
        val map = ScriptValueParser.parseKeyValueLines("Content-Type: application/json\n\nAuthorization: Bearer {{secret:t}}\nbad line")
        assertEquals(2, map.size)
        assertEquals("application/json", map["Content-Type"])
        assertEquals(ScriptValueParser.toKeyValueLines(map), "Content-Type: application/json\nAuthorization: Bearer {{secret:t}}")
    }

    @Test
    fun `name path lines parse extract mapping`() {
        val map = ScriptValueParser.parseNamePathLines("messageId = result.message_id\nok = ok")
        assertEquals(mapOf("messageId" to "result.message_id", "ok" to "ok"), map)
    }

    // ---------- StepFactory ----------

    @Test
    fun `factory creates every advertised type as valid serializable step`() {
        for ((type, _) in StepFactory.AVAILABLE_TYPES) {
            val step = StepFactory.create(type)
            val script = ScriptDefinition(id = "t", name = "t", version = 1, steps = listOf(step))
            val json = ScriptJsonParser.serialize(script)
            val parsed = ScriptJsonParser.parse(json)
            assertEquals("round trip failed for $type", 1, parsed.steps.size)
            assertEquals(step::class, parsed.steps[0]::class)
        }
    }

    @Test
    fun `factory rejects unknown type`() {
        try {
            StepFactory.create("nope")
            org.junit.Assert.fail("expected exception")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("Unknown step type"))
        }
    }

    @Test
    fun `child branches and withBranch rebuild container steps`() {
        val condition = StepFactory.create("condition") as ScriptStep.Condition
        val branches = StepFactory.childBranches(condition)
        assertEquals(2, branches.size)
        val withTrue = StepFactory.withBranch(condition, 0, listOf(ScriptStep.Delay(1)))
        assertEquals(1, (withTrue as ScriptStep.Condition).onTrue.size)
        assertEquals(0, withTrue.onFalse.size)
    }

    // ---------- Nested round-trip + execution equivalence ----------

    @Test
    fun `nested script survives json round trip and executes identically`() {
        // Визуально собранная вложенная структура: цикл с условием внутри.
        val inner = ScriptStep.Condition(
            left = ScriptValue.Str("{{item}}"),
            operator = ">",
            right = ScriptValue.Num(2.0),
            onTrue = listOf(ScriptStep.Notification("big", "{{item}}")),
            onFalse = listOf(ScriptStep.Notification("small", "{{item}}"))
        )
        val script = ScriptDefinition(
            id = "nested",
            name = "Nested",
            version = 1,
            steps = listOf(
                ScriptStep.SetVariable("items", ScriptValue.Str("[1,2,3,4]")),
                ScriptStep.ForEach("items", "item", listOf(inner)),
                ScriptStep.Loop(2, listOf(ScriptStep.SetVariable("count", ScriptValue.Num(1.0))))
            )
        )

        // "Визуальное" сохранение = сериализация в JSON; "повторное открытие" = парсинг.
        val json = ScriptJsonParser.serialize(script)
        val reloaded = ScriptJsonParser.parse(json)
        assertEquals(script.steps.size, reloaded.steps.size)

        // Оба варианта исполняются движком с одинаковым результатом.
        val host1 = object : ScriptHost {
            val notifications = mutableListOf<String>()
            override fun postNotification(title: String, message: String): HostResult {
                notifications.add("$title:$message")
                return HostResult(true, "ok")
            }
            override fun launchApp(packageName: String): HostResult = HostResult(false, "no")
            override fun executeHttp(request: HttpRequestSpec): HttpResult = HttpResult(true, 200, "{}")
            override fun resolveSecret(name: String): String? = null
        }
        val host2 = object : ScriptHost {
            val notifications = mutableListOf<String>()
            override fun postNotification(title: String, message: String): HostResult {
                notifications.add("$title:$message")
                return HostResult(true, "ok")
            }
            override fun launchApp(packageName: String): HostResult = HostResult(false, "no")
            override fun executeHttp(request: HttpRequestSpec): HttpResult = HttpResult(true, 200, "{}")
            override fun resolveSecret(name: String): String? = null
        }

        val r1 = ScriptEngine(stepExecutor = StepExecutor(ExecutionContext(), host = host1)).runSync(script)
        val r2 = ScriptEngine(stepExecutor = StepExecutor(ExecutionContext(), host = host2)).runSync(reloaded)

        assertEquals(ScriptStatus.COMPLETED, r1.status)
        assertEquals(r1.status, r2.status)
        assertEquals(r1.executionLog, r2.executionLog)
        assertEquals(r1.finalVariables, r2.finalVariables)
        // Условие сработало по веткам: item>2 для 3 и 4 (числа форматируются без .0)
        assertEquals(listOf("big:3", "big:4", "small:1", "small:2").sorted(), host1.notifications.sorted())
        assertEquals(host1.notifications, host2.notifications)
    }
}
