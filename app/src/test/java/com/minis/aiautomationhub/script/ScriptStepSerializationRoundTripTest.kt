package com.minis.aiautomationhub.script

import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Критические тесты round-trip модели через [ScriptStepTypeAdapterFactory].
 *
 * До появления адаптера Gson не мог десериализовать sealed-классы
 * (возвращал LinkedTreeMap) — импорт/экспорт/AI были сломаны.
 */
class ScriptStepSerializationRoundTripTest {

    private val gson: Gson = ModelGson.gson

    @Test
    fun `set variable round trip`() {
        val step = ScriptStep.SetVariable("x", ScriptValue.Num(42.0), id = "v1")
        val json = gson.toJson(step)
        val back = gson.fromJson(json, ScriptStep::class.java)
        assertTrue(back is ScriptStep.SetVariable)
        back as ScriptStep.SetVariable
        assertEquals("v1", back.id)
        assertEquals("x", back.name)
        assertTrue(back.value is ScriptValue.Num)
        assertEquals(42.0, (back.value as ScriptValue.Num).value, 0.0001)
    }

    @Test
    fun browserActionRoundTrip() {
        val step = ScriptStep.BrowserAction(
            operation = BrowserOperation.FILL,
            selector = "input[name=email]",
            value = "{{user_email}}",
            storeAs = null,
            id = "browser-step-1"
        )
        val back = gson.fromJson(gson.toJson(step), ScriptStep::class.java) as ScriptStep.BrowserAction
        assertEquals("browser-step-1", back.id)
        assertEquals(BrowserOperation.FILL, back.operation)
        assertEquals("input[name=email]", back.selector)
        assertEquals("{{user_email}}", back.value)
    }

    @Test
    fun `X publishing step round trip`() {
        val step = ScriptStep.XPublishText(text = "Hello from a workflow", id = "x-post-1")
        val restored = gson.fromJson(gson.toJson(step), ScriptStep::class.java) as ScriptStep.XPublishText
        assertEquals(step, restored)
    }

    @Test
    fun `Android accessibility action round trip`() {
        val step = ScriptStep.AndroidAppAction(
            operation = AndroidActionOperation.SET_TEXT_BY_VIEW_ID,
            targetPackage = "com.example.target",
            selector = "com.example.target:id/input",
            value = "{{secret:FORM_VALUE}}",
            storeAs = "fieldText",
            timeoutMs = 4_000,
            requireConfirmation = true,
            allowPasswordField = false,
            sensitiveOutput = true,
            id = "android-action-1"
        )
        val restored = gson.fromJson(gson.toJson(step), ScriptStep::class.java) as ScriptStep.AndroidAppAction
        assertEquals(step, restored)
    }

    @Test
    fun `string value round trip`() {
        val step = ScriptStep.SetVariable("s", ScriptValue.Str("hello"), id = "v2")
        val back = gson.fromJson(gson.toJson(step), ScriptStep::class.java) as ScriptStep.SetVariable
        assertEquals("hello", (back.value as ScriptValue.Str).value)
    }

    @Test
    fun `bool value round trip`() {
        val step = ScriptStep.SetVariable("b", ScriptValue.Bool(true), id = "v3")
        val back = gson.fromJson(gson.toJson(step), ScriptStep::class.java) as ScriptStep.SetVariable
        assertTrue((back.value as ScriptValue.Bool).value)
    }

    @Test
    fun `condition with both branches round trip`() {
        val step = ScriptStep.Condition(
            left = ScriptValue.Str("{{score}}"),
            operator = ">=",
            right = ScriptValue.Num(30.0),
            onTrue = listOf(ScriptStep.Notification("T", "да", id = "t1")),
            onFalse = listOf(ScriptStep.Notification("T", "нет", id = "f1")),
            id = "c1"
        )
        val back = gson.fromJson(gson.toJson(step), ScriptStep::class.java) as ScriptStep.Condition
        assertEquals(">=", back.operator)
        assertEquals("c1", back.id)
        assertEquals(1, back.onTrue.size)
        assertEquals(1, back.onFalse.size)
        assertEquals("t1", back.onTrue.first().id)
        assertEquals("f1", back.onFalse.first().id)
    }

    @Test
    fun `nested branches survive deep round trip`() {
        val inner = ScriptStep.Condition(
            left = ScriptValue.Num(1.0),
            operator = "<",
            right = ScriptValue.Num(2.0),
            onTrue = listOf(ScriptStep.Log("deep", id = "l1")),
            onFalse = emptyList(),
            id = "inner"
        )
        val outer = ScriptStep.Loop(3, listOf(inner), id = "loop1")
        val back = gson.fromJson(gson.toJson(outer), ScriptStep::class.java) as ScriptStep.Loop
        assertEquals(3, back.count)
        val parsedInner = back.body.first() as ScriptStep.Condition
        assertEquals("inner", parsedInner.id)
        assertEquals(1, parsedInner.onTrue.size)
        assertEquals("l1", parsedInner.onTrue.first().id)
    }

    @Test
    fun `http request full round trip`() {
        val step = ScriptStep.HttpRequest(
            method = "POST",
            url = "https://api.example.com",
            body = "{\"a\":1}",
            headers = mapOf("Authorization" to "Bearer x"),
            query = mapOf("q" to "1"),
            timeoutMs = 20_000,
            maxRetries = 2,
            retryDelayMs = 500,
            storeResponseAs = "resp",
            storeStatusAs = "code",
            extract = mapOf("name" to "data.name"),
            failOnHttpError = false,
            id = "h1"
        )
        val back = gson.fromJson(gson.toJson(step), ScriptStep::class.java) as ScriptStep.HttpRequest
        assertEquals("POST", back.method)
        assertEquals(20_000L, back.timeoutMs)
        assertEquals(2, back.maxRetries)
        assertEquals("Bearer x", back.headers["Authorization"])
        assertEquals("name" to "data.name", back.extract.entries.first().toPair())
        assertFalse(back.failOnHttpError)
        assertEquals("h1", back.id)
    }

    @Test
    fun `launch app and open url round trip`() {
        val launch = gson.fromJson(
            gson.toJson(ScriptStep.LaunchApp("com.example", id = "la1")),
            ScriptStep::class.java
        ) as ScriptStep.LaunchApp
        assertEquals("com.example", launch.packageName)

        val url = gson.fromJson(
            gson.toJson(ScriptStep.OpenUrl("https://example.com", id = "ou1")),
            ScriptStep::class.java
        ) as ScriptStep.OpenUrl
        assertEquals("https://example.com", url.url)
    }

    @Test
    fun `Termux command round trip preserves bounded arguments and output bindings`() {
        val step = ScriptStep.TermuxCommand(
            executable = "\$PREFIX/bin/python",
            arguments = listOf("-c", "print('ok')"),
            workingDirectory = "~/project",
            timeoutMs = 15_000,
            maxOutputChars = 2_000,
            label = "Run checked task",
            storeStdoutAs = "stdout",
            storeStderrAs = "stderr",
            storeExitCodeAs = "exitCode",
            id = "termux-1"
        )
        val back = gson.fromJson(gson.toJson(step), ScriptStep::class.java) as ScriptStep.TermuxCommand
        assertEquals(step.executable, back.executable)
        assertEquals(step.arguments, back.arguments)
        assertEquals(step.workingDirectory, back.workingDirectory)
        assertEquals(step.timeoutMs, back.timeoutMs)
        assertEquals(step.maxOutputChars, back.maxOutputChars)
        assertEquals(step.label, back.label)
        assertEquals("stdout", back.storeStdoutAs)
        assertEquals("stderr", back.storeStderrAs)
        assertEquals("exitCode", back.storeExitCodeAs)
        assertEquals("termux-1", back.id)
    }

    @Test
    fun `user confirmation round trip`() {
        val step = ScriptStep.UserConfirmation(
            prompt = "Продолжить?",
            onConfirm = listOf(ScriptStep.Log("ok", id = "l1")),
            onCancel = listOf(ScriptStep.Log("cancel", id = "l2")),
            id = "u1"
        )
        val back = gson.fromJson(gson.toJson(step), ScriptStep::class.java) as ScriptStep.UserConfirmation
        assertEquals("u1", back.id)
        assertEquals("Продолжить?", back.prompt)
        assertEquals(1, back.onCancel.size)
    }

    @Test
    fun `script definition round trip preserves steps and layout`() {
        val script = ScriptDefinition(
            id = "s1",
            name = "Полный",
            version = 1,
            steps = listOf(
                ScriptStep.SetVariable("x", ScriptValue.Num(1.0), id = "v1"),
                ScriptStep.Delay(100L, id = "d1")
            ),
            layout = mapOf("v1" to NodePosition(10f, 20f, 200f, 80f)),
            connections = mapOf("v1" to listOf("d1"))
        )
        val json = gson.toJson(script)
        val back = gson.fromJson(json, ScriptDefinition::class.java)
        assertEquals(script.id, back.id)
        assertEquals(2, back.steps.size)
        assertEquals("v1", back.steps[0].id)
        assertEquals(mapOf("v1" to listOf("d1")), back.connections)
        assertEquals(20f, back.layout?.get("v1")?.y)
    }

    @Test
    fun `fromJsonSafe parses typed steps not raw maps`() {
        val json = """{"id":"s2","name":"Типизированный","version":1,"steps":[{"type":"set-variable","key":"x","value":{"type":"num","value":5},"id":"v1"}]}"""
        val parsed = ScriptDefinition.fromJsonSafe(gson, json)!!
        val step = parsed.steps.first()
        assertTrue("Шаг должен быть типизирован", step is ScriptStep.SetVariable)
        step as ScriptStep.SetVariable
        assertEquals("x", step.name)
        assertEquals(5.0, (step.value as ScriptValue.Num).value, 0.0001)
    }
}