package com.minis.aiautomationhub.script

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Unit-тесты движка исполнения сценариев (JVM, без Android).
 *
 * Проверяют: линейные шаги, ветвления, циклы, HTTP-моки,
 * подстановки переменных и секретов, статусы выполнения.
 */
class ScriptEngineTest {

    private lateinit var host: FakeScriptHost

    @Before
    fun setup() {
        SecretStore.clear()
        host = FakeScriptHost()
    }

    @Test
    fun `linear steps execute and log`() = runTest {
        val script = ScriptDefinition(
            id = "s1", name = "Линейный",
            steps = listOf(
                ScriptStep.SetVariable("x", ScriptValue.Num(5.0), id = "v1"),
                ScriptStep.Notification("Привет", "x={{x}}", id = "n1"),
                ScriptStep.Log("сообщение", id = "l1")
            )
        )
        val result = ScriptEngine(host).execute(script)
        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertEquals(1, host.notifications.size)
        assertEquals("Привет", host.notifications.first().first)
        assertEquals("x=5", host.notifications.first().second)
        assertTrue(result.log.any { it.contains("x = 5") })
    }

    @Test
    fun `condition true branch executes`() = runTest {
        val script = ScriptDefinition(
            id = "s1", name = "Условие TRUE",
            steps = listOf(
                ScriptStep.SetVariable("score", ScriptValue.Num(50.0), id = "v1"),
                ScriptStep.Condition(
                    left = ScriptValue.Str("{{score}}"),
                    operator = ">=",
                    right = ScriptValue.Num(30.0),
                    onTrue = listOf(ScriptStep.Notification("R", "порог пройден", id = "t1")),
                    onFalse = listOf(ScriptStep.Notification("R", "порог не пройден", id = "f1")),
                    id = "c1"
                )
            )
        )
        val result = ScriptEngine(host).execute(script)
        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertEquals("порог пройден", host.notifications.first().second)
    }

    @Test
    fun `condition false branch executes`() = runTest {
        val script = ScriptDefinition(
            id = "s1", name = "Условие FALSE",
            steps = listOf(
                ScriptStep.SetVariable("score", ScriptValue.Num(10.0), id = "v1"),
                ScriptStep.Condition(
                    left = ScriptValue.Str("{{score}}"),
                    operator = ">=",
                    right = ScriptValue.Num(30.0),
                    onTrue = listOf(ScriptStep.Notification("R", "пройден", id = "t1")),
                    onFalse = listOf(ScriptStep.Notification("R", "не пройден", id = "f1")),
                    id = "c1"
                )
            )
        )
        ScriptEngine(host).execute(script)
        assertEquals("не пройден", host.notifications.first().second)
    }

    @Test
    fun `unknown operator fails execution`() = runTest {
        val script = ScriptDefinition(
            id = "s1", name = "Битый оператор",
            steps = listOf(
                ScriptStep.Condition(
                    left = ScriptValue.Num(1.0),
                    operator = "%%",
                    right = ScriptValue.Num(2.0),
                    onTrue = emptyList(),
                    onFalse = emptyList(),
                    id = "c1"
                )
            )
        )
        val result = ScriptEngine(host).execute(script)
        assertEquals(ScriptStatus.FAILED, result.status)
        assertTrue(result.error?.contains("оператор", ignoreCase = true) == true)
    }

    @Test
    fun `http success stores response variable`() = runTest {
        host.nextHttpResult = HttpResult(200, "hello-body")
        val script = ScriptDefinition(
            id = "s1", name = "HTTP",
            steps = listOf(
                ScriptStep.HttpRequest(
                    method = "GET",
                    url = "https://example.com/api",
                    storeResponseAs = "resp",
                    id = "h1"
                )
            )
        )
        val result = ScriptEngine(host).execute(script)
        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertEquals(1, host.httpCalls.size)
        assertEquals("https://example.com/api", host.httpCalls.first().second)
        assertTrue(result.log.any { it.contains("resp") })
    }

    @Test
    fun `http failure fails execution`() = runTest {
        host.nextHttpResult = HttpResult(500, null, "Internal error")
        val script = ScriptDefinition(
            id = "s1", name = "HTTP fail",
            steps = listOf(ScriptStep.HttpRequest(method = "GET", url = "https://example.com", id = "h1"))
        )
        val result = ScriptEngine(host).execute(script)
        assertEquals(ScriptStatus.FAILED, result.status)
        assertTrue(result.error?.contains("500") == true)
    }

    @Test
    fun `secret placeholders are resolved from SecretStore`() = runTest {
        SecretStore.put("BOT_TOKEN", "12345:secret")
        val script = ScriptDefinition(
            id = "s1", name = "Секрет",
            steps = listOf(
                ScriptStep.Notification("T", "token={{secret:BOT_TOKEN}}", id = "n1")
            )
        )
        ScriptEngine(host).execute(script)
        assertEquals("token=12345:secret", host.notifications.first().second)
    }

    @Test
    fun `unknown secret resolves to empty string`() = runTest {
        val script = ScriptDefinition(
            id = "s1", name = "Нет секрета",
            steps = listOf(ScriptStep.Notification("T", "token={{secret:MISSING}}", id = "n1"))
        )
        ScriptEngine(host).execute(script)
        assertEquals("token=", host.notifications.first().second)
    }

    @Test
    fun `http url with secret is resolved`() = runTest {
        SecretStore.put("KEY", "abc123")
        host.nextHttpResult = HttpResult(200, "ok")
        val script = ScriptDefinition(
            id = "s1", name = "Секретный URL",
            steps = listOf(
                ScriptStep.HttpRequest(
                    method = "GET",
                    url = "https://api.example.com/{{secret:KEY}}",
                    id = "h1"
                )
            )
        )
        ScriptEngine(host).execute(script)
        assertEquals("https://api.example.com/abc123", host.httpCalls.first().second)
    }

    @Test
    fun `foreach iterates over collection`() = runTest {
        val script = ScriptDefinition(
            id = "s1", name = "Цикл",
            steps = listOf(
                ScriptStep.SetVariable("items", ScriptValue.Str("a,b,c"), id = "v1"),
                ScriptStep.Foreach(
                    collectionVariable = "items",
                    itemVariable = "item",
                    body = listOf(ScriptStep.Notification("Эл.", "={{item}}", id = "n1")),
                    id = "fe1"
                )
            )
        )
        val result = ScriptEngine(host).execute(script)
        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertEquals(3, host.notifications.size)
        assertEquals("=a", host.notifications[0].second)
        assertEquals("=c", host.notifications[2].second)
    }

    @Test
    fun `numeric comparison across operators`() = runTest {
        val script = ScriptDefinition(
            id = "s1", name = "Числа",
            steps = listOf(
                ScriptStep.Condition(
                    left = ScriptValue.Num(5.0),
                    operator = "<",
                    right = ScriptValue.Num(10.0),
                    onTrue = listOf(ScriptStep.Notification("R", "да", id = "t1")),
                    onFalse = listOf(ScriptStep.Notification("R", "нет", id = "f1")),
                    id = "c1"
                )
            )
        )
        ScriptEngine(host).execute(script)
        assertEquals("да", host.notifications.first().second)
    }

    @Test
    fun `string equality comparison`() = runTest {
        val script = ScriptDefinition(
            id = "s1", name = "Строки",
            steps = listOf(
                ScriptStep.Condition(
                    left = ScriptValue.Str("ok"),
                    operator = "==",
                    right = ScriptValue.Str("ok"),
                    onTrue = listOf(ScriptStep.Notification("R", "равно", id = "t1")),
                    onFalse = listOf(ScriptStep.Notification("R", "нет", id = "f1")),
                    id = "c1"
                )
            )
        )
        ScriptEngine(host).execute(script)
        assertEquals("равно", host.notifications.first().second)
    }

    /** Мок-хост без Android. */
    private class FakeScriptHost : ScriptHost {
        val notifications = mutableListOf<Pair<String, String>>()
        val httpCalls = mutableListOf<Triple<String, String, String?>>()
        var nextHttpResult: HttpResult = HttpResult(200, "mock")

        override fun notify(title: String, text: String) {
            notifications.add(title to text)
        }

        override fun log(message: String) {
            // no-op
        }

        override suspend fun httpRequest(
            method: String,
            url: String,
            body: String?,
            headers: Map<String, String>
        ): HttpResult {
            httpCalls.add(Triple(method, url, body))
            return nextHttpResult
        }

        override fun now(): Long = 0L
    }
}