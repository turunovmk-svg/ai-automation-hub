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
 * Проверяют: линейные шаги, ветвления, циклы (с лимитом), HTTP-моки,
 * подстановки переменных и секретов, отмену, статусы выполнения.
 */
class ScriptEngineTest {

    private lateinit var host: FakeScriptHost

    @Before
    fun setup() {
        AppSecrets.names().forEach { AppSecrets.delete(it) }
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
    fun `global HTTP timeout caps longer step timeout`() = runTest {
        val script = ScriptDefinition(
            id = "timeout-cap",
            name = "Timeout cap",
            steps = listOf(ScriptStep.HttpRequest(
                method = "GET",
                url = "https://example.com/",
                timeoutMs = 120_000L,
                id = "timeout-step"
            ))
        )
        val result = ScriptEngine(host, maxHttpTimeoutMs = 30_000L).execute(script)
        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertEquals(30_000L, host.httpCalls.single().timeoutMs)
    }

    @Test
    fun `global HTTP timeout does not extend shorter step timeout`() = runTest {
        val script = ScriptDefinition(
            id = "timeout-shorter",
            name = "Short timeout",
            steps = listOf(ScriptStep.HttpRequest(
                method = "GET",
                url = "https://example.com/",
                timeoutMs = 10_000L,
                id = "short-timeout-step"
            ))
        )
        val result = ScriptEngine(host, maxHttpTimeoutMs = 60_000L).execute(script)
        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertEquals(10_000L, host.httpCalls.single().timeoutMs)
    }

    @Test
    fun httpRetriesAreBoundedAndClientErrorsAreNotRetried() = runTest {
        host.nextHttpResult = HttpResult(success = false, statusCode = 503, body = "", errorMessage = "unavailable")
        val retryScript = ScriptDefinition(
            id = "retry-bounds", name = "Retry bounds",
            steps = listOf(ScriptStep.HttpRequest(
                method = "GET", url = "https://example.com/", maxRetries = 99,
                retryDelayMs = 0, id = "retry-step"
            ))
        )
        val result = ScriptEngine(host).execute(retryScript)
        assertEquals(ScriptStatus.FAILED, result.status)
        assertEquals(6, host.httpCalls.size)

        host.httpCalls.clear()
        host.nextHttpResult = HttpResult(success = false, statusCode = 400, body = "", errorMessage = "bad request")
        val clientErrorScript = ScriptDefinition(
            id = "no-retry-4xx", name = "No retry 4xx",
            steps = listOf(ScriptStep.HttpRequest(
                method = "GET", url = "https://example.com/", maxRetries = 5, retryDelayMs = 0
            ))
        )
        ScriptEngine(host).execute(clientErrorScript)
        assertEquals(1, host.httpCalls.size)
    }

    @Test
    fun `http error details are not persisted in execution log`() = runTest {
        val sensitiveDetail = "private-api-token-should-not-leak"
        host.nextHttpResult = HttpResult(
            success = false,
            statusCode = 502,
            body = "",
            errorMessage = sensitiveDetail
        )
        val script = ScriptDefinition(
            id = "http-error-redaction",
            name = "HTTP error redaction",
            steps = listOf(ScriptStep.HttpRequest(
                method = "GET",
                url = "https://example.com/api",
                id = "http-error-step"
            ))
        )

        val result = ScriptEngine(host).execute(script)
        assertEquals(ScriptStatus.FAILED, result.status)
        assertFalse(result.log.any { it.contains(sensitiveDetail) })
        assertFalse(result.error.orEmpty().contains(sensitiveDetail))
    }

    @Test
    fun `http success stores response and status`() = runTest {
        host.nextHttpResult = HttpResult(success = true, statusCode = 200, body = "hello-body")
        val script = ScriptDefinition(
            id = "s1", name = "HTTP",
            steps = listOf(
                ScriptStep.HttpRequest(
                    method = "GET",
                    url = "https://example.com/api",
                    storeResponseAs = "resp",
                    storeStatusAs = "code",
                    id = "h1"
                )
            )
        )
        val result = ScriptEngine(host).execute(script)
        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertEquals(1, host.httpCalls.size)
        assertEquals("https://example.com/api", host.httpCalls.first().url)
        assertTrue(result.log.any { it.contains("resp") })
        assertTrue(result.log.any { it.contains("code") })
    }

    @Test
    fun `http extract extracts json field`() = runTest {
        host.nextHttpResult = HttpResult(
            success = true,
            statusCode = 200,
            body = """{"data":{"value":42}}"""
        )
        val script = ScriptDefinition(
            id = "s1", name = "HTTP extract",
            steps = listOf(
                ScriptStep.HttpRequest(
                    method = "GET",
                    url = "https://example.com/api",
                    extract = mapOf("data.value" to "extracted"),
                    id = "h1"
                )
            )
        )
        val result = ScriptEngine(host).execute(script)
        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertTrue(result.log.any { it.contains("extracted") })
    }

    @Test
    fun `http response variables are masked when later logged`() = runTest {
        host.nextHttpResult = HttpResult(
            success = true,
            statusCode = 200,
            body = """{"access_token":"server-issued-secret"}"""
        )
        val script = ScriptDefinition(
            id = "http-response-secret",
            name = "HTTP response masking",
            steps = listOf(
                ScriptStep.HttpRequest(
                    method = "GET",
                    url = "https://example.com/api",
                    extract = mapOf("access_token" to "token"),
                    storeResponseAs = "response",
                    id = "http-response-step"
                ),
                ScriptStep.Log("token={{token}} response={{response}}", id = "log-http-response")
            )
        )

        val result = ScriptEngine(host).execute(script)
        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertFalse(result.log.any { it.contains("server-issued-secret") })
        assertTrue(result.log.any { it.contains("token=***") })
        assertTrue(result.log.any { it.contains("response=***") })
    }

    @Test
    fun `overwriting secret-derived variable clears its taint`() = runTest {
        host.nextHttpResult = HttpResult(
            success = true,
            statusCode = 200,
            body = """{"access_token":"server-issued-secret"}"""
        )
        val script = ScriptDefinition(
            id = "secret-taint-reset",
            name = "Secret taint reset",
            steps = listOf(
                ScriptStep.HttpRequest(
                    method = "GET",
                    url = "https://example.com/api",
                    extract = mapOf("access_token" to "token"),
                    id = "http-secret"
                ),
                ScriptStep.SetVariable("token", ScriptValue.Str("public-value"), id = "overwrite"),
                ScriptStep.Log("token={{token}}", id = "log-public-value")
            )
        )

        val result = ScriptEngine(host).execute(script)
        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertTrue(result.log.any { it == "token=public-value" })
        assertFalse(result.log.any { it.contains("server-issued-secret") })
    }

    @Test
    fun `browser page text is masked in subsequent logs`() = runTest {
        host.browserResult = BrowserActionResult(true, "profile-email@example.com session-token-123")
        val script = ScriptDefinition(
            id = "browser-page-mask",
            name = "Browser page masking",
            steps = listOf(
                ScriptStep.BrowserAction(
                    operation = BrowserOperation.READ_TEXT,
                    storeAs = "page",
                    id = "browser-read"
                ),
                ScriptStep.Log("page={{page}}", id = "log-page")
            )
        )

        val result = ScriptEngine(host).execute(script)
        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertFalse(result.log.any { it.contains("profile-email@example.com") || it.contains("session-token-123") })
        assertTrue(result.log.any { it.contains("page=***") })
    }

    @Test
    fun `http failure fails execution`() = runTest {
        host.nextHttpResult = HttpResult(success = false, statusCode = 500, body = "", errorMessage = "Internal error")
        val script = ScriptDefinition(
            id = "s1", name = "HTTP fail",
            steps = listOf(ScriptStep.HttpRequest(method = "GET", url = "https://example.com", id = "h1"))
        )
        val result = ScriptEngine(host).execute(script)
        assertEquals(ScriptStatus.FAILED, result.status)
        assertTrue(result.error?.contains("500") == true)
    }

    @Test
    fun `http retries on failure`() = runTest {
        host.nextHttpResult = HttpResult(success = false, statusCode = 503, body = "", errorMessage = "unavailable")
        val script = ScriptDefinition(
            id = "s1", name = "HTTP retry",
            steps = listOf(
                ScriptStep.HttpRequest(
                    method = "GET",
                    url = "https://example.com/api",
                    maxRetries = 2,
                    retryDelayMs = 1,
                    id = "h1"
                )
            )
        )
        ScriptEngine(host).execute(script)
        assertEquals(3, host.httpCalls.size) // 1 + 2 retries
    }

    @Test
    fun `secret placeholders are resolved from AppSecrets`() = runTest {
        AppSecrets.put("BOT_TOKEN", "12345:secret")
        val script = ScriptDefinition(
            id = "s1", name = "Секрет",
            steps = listOf(ScriptStep.Notification("T", "token={{secret:BOT_TOKEN}}", id = "n1"))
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
    fun `launch app host failure fails execution`() = runTest {
        val script = ScriptDefinition(
            id = "s1", name = "Запуск приложения",
            steps = listOf(ScriptStep.LaunchApp("com.example.app", id = "l1"))
        )
        val result = ScriptEngine(host).execute(script)
        assertEquals(ScriptStatus.FAILED, result.status)
        assertTrue(result.error?.contains("приложение", ignoreCase = true) == true)
    }

    @Test
    fun `launch app host success completes`() = runTest {
        host.launchResult = HostResult(true, "launched")
        val script = ScriptDefinition(
            id = "s1", name = "Запуск приложения ок",
            steps = listOf(ScriptStep.LaunchApp("com.example.app", id = "l1"))
        )
        val result = ScriptEngine(host).execute(script)
        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertEquals(1, host.launchCalls.size)
        assertEquals("com.example.app", host.launchCalls.first())
    }

    @Test
    fun `open url host failure fails execution`() = runTest {
        val script = ScriptDefinition(
            id = "s1", name = "Открытие URL",
            steps = listOf(ScriptStep.OpenUrl("https://example.com", id = "o1"))
        )
        val result = ScriptEngine(host).execute(script)
        assertEquals(ScriptStatus.FAILED, result.status)
    }

    @Test
    fun `open url rejects secret placeholders before calling host`() = runTest {
        AppSecrets.put("URL_TOKEN", "private-url-token-value")
        val script = ScriptDefinition(
            id = "secret-url", name = "Reject secret URL",
            steps = listOf(ScriptStep.OpenUrl("https://example.com/{{secret:URL_TOKEN}}", id = "o-secret"))
        )

        val result = ScriptEngine(host).execute(script)

        assertEquals(ScriptStatus.FAILED, result.status)
        assertTrue(host.openUrlCalls.isEmpty())
        assertFalse(result.log.joinToString("\n").contains("private-url-token-value"))
        assertFalse(result.error.orEmpty().contains("private-url-token-value"))
    }

    @Test
    fun `open url rejects user info before logging it`() = runTest {
        val script = ScriptDefinition(
            id = "userinfo-url", name = "Reject user info URL",
            steps = listOf(ScriptStep.OpenUrl("https://user:private-password@example.com/path", id = "o-userinfo"))
        )

        val result = ScriptEngine(host).execute(script)

        assertEquals(ScriptStatus.FAILED, result.status)
        assertTrue(host.openUrlCalls.isEmpty())
        assertFalse(result.log.joinToString("\n").contains("private-password"))
        assertFalse(result.error.orEmpty().contains("private-password"))
    }

    @Test
    fun `open url success completes`() = runTest {
        host.openUrlResult = HostResult(true, "opened")
        val script = ScriptDefinition(
            id = "s1", name = "URL ок",
            steps = listOf(ScriptStep.OpenUrl("https://example.com", id = "o1"))
        )
        val result = ScriptEngine(host).execute(script)
        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertEquals("https://example.com", host.openUrlCalls.first())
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
    fun `loop limited by engine safety limit`() = runTest {
        val script = ScriptDefinition(
            id = "s1", name = "Огромный цикл",
            steps = listOf(
                ScriptStep.Loop(
                    count = 5000, // > MAX_LOOP_ITERATIONS (1000)
                    body = listOf(ScriptStep.Log("итерация", id = "l1")),
                    id = "loop1"
                )
            )
        )
        val result = ScriptEngine(host).execute(script)
        // Движок ограничивает до MAX_LOOP_ITERATIONS и завершается успешно
        assertEquals(ScriptStatus.COMPLETED, result.status)
        val iterations = result.log.count { it == "итерация" }
        assertTrue("Ожидалось ≤1000 итераций, было $iterations", iterations <= MAX_LOOP_ITERATIONS)
    }

    @Test
    fun `cancellation stops execution`() = runTest {
        val script = ScriptDefinition(
            id = "s1", name = "Отмена",
            steps = listOf(
                ScriptStep.Log("шаг 1", id = "l1"),
                ScriptStep.Log("шаг 2", id = "l2"),
                ScriptStep.Log("шаг 3", id = "l3")
            )
        )
        // Отмена срабатывает после первого шага
        var calls = 0
        val engine = ScriptEngine(host, isCancelled = { calls++ > 0 })
        val result = engine.execute(script)
        assertEquals(ScriptStatus.CANCELLED, result.status)
    }

    @Test
    fun `user confirmation without handler fails`() = runTest {
        val script = ScriptDefinition(
            id = "s1", name = "Подтверждение без UI",
            steps = listOf(
                ScriptStep.UserConfirmation(
                    prompt = "Продолжить?",
                    onConfirm = listOf(ScriptStep.Log("да", id = "c1")),
                    onCancel = listOf(ScriptStep.Log("нет", id = "c2")),
                    id = "u1"
                )
            )
        )
        val result = ScriptEngine(host).execute(script)
        assertEquals(ScriptStatus.WAITING_CONFIRMATION, result.status)
        assertTrue(result.error?.contains("Продолжить?", ignoreCase = true) == true)
    }

    @Test
    fun `user confirmation with handler runs branch`() = runTest {
        val script = ScriptDefinition(
            id = "s1", name = "Подтверждение с UI",
            steps = listOf(
                ScriptStep.UserConfirmation(
                    prompt = "Продолжить?",
                    onConfirm = listOf(ScriptStep.Notification("R", "подтверждено", id = "c1")),
                    onCancel = listOf(ScriptStep.Notification("R", "отменено", id = "c2")),
                    id = "u1"
                )
            )
        )
        val result = ScriptEngine(host, confirmationHandler = { _, _ -> true }).execute(script)
        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertEquals("подтверждено", host.notifications.first().second)
    }

    @Test
    fun `checkpoint listener invoked per top-level step`() = runTest {
        val script = ScriptDefinition(
            id = "s1", name = "Чекпоинты",
            steps = listOf(
                ScriptStep.Log("1", id = "l1"),
                ScriptStep.Log("2", id = "l2"),
                ScriptStep.Log("3", id = "l3")
            )
        )
        val checkpoints = mutableListOf<Pair<Int, Map<String, ScriptValue>>>()
        ScriptEngine(host, checkpointListener = { idx, vars, _ -> checkpoints.add(idx to vars) })
            .execute(script)
        assertEquals(listOf(0, 1, 2), checkpoints.map { it.first })
    }

    @Test
    fun `resume from checkpoint skips executed steps`() = runTest {
        val script = ScriptDefinition(
            id = "s1", name = "Resume",
            steps = listOf(
                ScriptStep.Log("шаг 1", id = "l1"),
                ScriptStep.Log("шаг 2", id = "l2"),
                ScriptStep.Log("шаг 3", id = "l3")
            )
        )
        val checkpoint = ExecutionCheckpoint(
            scriptId = "s1",
            stepIndex = 2, // два шага уже выполнены
            variables = emptyMap()
        )
        val result = ScriptEngine(host).execute(script, resumeFrom = checkpoint)
        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertFalse(result.log.contains("шаг 1"))
        assertFalse(result.log.contains("шаг 2"))
        assertTrue(result.log.contains("шаг 3"))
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

    /** Мок-хост без Android (FPC100 интерфейс). */
    private class FakeScriptHost : ScriptHost {
        val notifications = mutableListOf<Pair<String, String>>()
        val httpCalls = mutableListOf<HttpRequestSpec>()
        val launchCalls = mutableListOf<String>()
        val openUrlCalls = mutableListOf<String>()
        var nextHttpResult: HttpResult = HttpResult(success = true, statusCode = 200, body = "mock")
        var launchResult: HostResult = HostResult(false, "not installed")
        var openUrlResult: HostResult = HostResult(false, "no browser")
        var browserResult: BrowserActionResult = BrowserActionResult(false, "browser unavailable")

        override fun postNotification(title: String, message: String): HostResult {
            notifications.add(title to message)
            return HostResult(true, "delivered")
        }

        override fun launchApp(packageName: String): HostResult {
            launchCalls.add(packageName)
            return launchResult
        }

        override fun openUrl(url: String): HostResult {
            openUrlCalls.add(url)
            return openUrlResult
        }

        var onHttpCall: (() -> Unit)? = null

        override fun executeHttp(request: HttpRequestSpec): HttpResult {
            httpCalls.add(request)
            onHttpCall?.invoke()
            return nextHttpResult
        }

        override suspend fun executeBrowser(request: BrowserActionRequest): BrowserActionResult = browserResult

        override fun resolveSecret(name: String): String? = AppSecrets.get(name)
    }
    @Test
    fun `browser actions reject secret placeholders before requesting confirmation`() = runTest {
        AppSecrets.put("API_KEY", "test-secret-value")
        listOf("{{secret:API_KEY}}", "{{ secret:API_KEY }}").forEachIndexed { index, secretTemplate ->
            val script = ScriptDefinition(
                id = "browser-secret-input-$index",
                name = "Reject browser secret",
                steps = listOf(ScriptStep.BrowserAction(
                    operation = BrowserOperation.FILL,
                    selector = "#email",
                    value = secretTemplate,
                    id = "unsafe-browser-fill-$index"
                ))
            )

            val result = ScriptEngine(host).execute(script)

            assertEquals(ScriptStatus.FAILED, result.status)
            assertTrue(result.error.orEmpty().contains("cannot use secret or secret-derived values"))
            assertTrue(result.log.none { it.contains("test-secret-value") })
        }
    }

    @Test
    fun `Android click cannot bypass confirmation when imported workflow disables it`() = runTest {
        val script = ScriptDefinition(
            id = "android-click-no-confirmation",
            name = "Require approval for click",
            steps = listOf(ScriptStep.AndroidAppAction(
                operation = AndroidActionOperation.CLICK_VIEW_ID,
                targetPackage = "com.example.target",
                selector = "com.example.target:id/submit",
                requireConfirmation = false,
                id = "unsafe-click"
            ))
        )

        val result = ScriptEngine(host).execute(script)

        assertEquals(ScriptStatus.WAITING_CONFIRMATION, result.status)
        assertTrue(result.confirmationStepId == "unsafe-click")
        assertTrue(result.log.none { it.contains("Android action click-view-id") })
    }

    @Test
    fun `Android action cannot disable sensitive output tracking`() = runTest {
        val script = ScriptDefinition(
            id = "android-output-not-sensitive",
            name = "Reject unsafe output policy",
            steps = listOf(ScriptStep.AndroidAppAction(
                operation = AndroidActionOperation.READ_TEXT_BY_VIEW_ID,
                targetPackage = "com.example.target",
                selector = "com.example.target:id/message",
                storeAs = "pageText",
                requireConfirmation = false,
                sensitiveOutput = false,
                id = "unsafe-read"
            ))
        )

        val result = ScriptEngine(host).execute(script)

        assertEquals(ScriptStatus.FAILED, result.status)
        assertTrue(result.error.orEmpty().contains("must remain marked sensitive"))
    }

    @Test
    fun `Android action cannot enable password field automation`() = runTest {
        val script = ScriptDefinition(
            id = "android-password-input",
            name = "Reject password automation",
            steps = listOf(ScriptStep.AndroidAppAction(
                operation = AndroidActionOperation.SET_TEXT_BY_VIEW_ID,
                targetPackage = "com.example.target",
                selector = "com.example.target:id/password",
                value = "not-a-real-password",
                requireConfirmation = false,
                allowPasswordField = true,
                sensitiveOutput = true,
                id = "unsafe-password"
            ))
        )

        val result = ScriptEngine(host).execute(script)

        assertEquals(ScriptStatus.FAILED, result.status)
        assertTrue(result.error.orEmpty().contains("Password-field automation is disabled"))
    }

    @Test
    fun `HTTP execution rejects unsafe sensitive headers before network access`() = runTest {
        val script = ScriptDefinition(
            id = "unsafe-sensitive-header",
            name = "Reject inline credentials",
            steps = listOf(ScriptStep.HttpRequest(
                method = "GET",
                url = "https://example.com/private",
                headers = mapOf(
                    "Authorization" to "Bearer literal-token",
                    "X_Api_Key" to "prefix {{secret:API_KEY}}"
                ),
                id = "unsafe-http"
            ))
        )

        val result = ScriptEngine(host).execute(script)

        assertEquals(ScriptStatus.FAILED, result.status)
        assertTrue(result.error.orEmpty().contains("Sensitive HTTP headers"))
        assertTrue("unsafe headers must be rejected before invoking the host", host.httpCalls.isEmpty())
        assertFalse(result.log.any { it.contains("literal-token") || it.contains("API_KEY") })
    }

    @Test
    fun `HTTP execution accepts approved full-value secret placeholders`() = runTest {
        AppSecrets.put("API_KEY", "test-secret-value")
        val script = ScriptDefinition(
            id = "safe-sensitive-header",
            name = "Resolve approved credential",
            steps = listOf(ScriptStep.HttpRequest(
                method = "GET",
                url = "https://example.com/private",
                headers = mapOf(
                    "Authorization" to "Bearer {{secret:API_KEY}}",
                    "X_Api_Key" to "{{secret:API_KEY}}"
                ),
                id = "safe-http"
            ))
        )

        val result = ScriptEngine(host).execute(script)

        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertEquals(1, host.httpCalls.size)
        assertEquals("Bearer test-secret-value", host.httpCalls.single().headers["Authorization"])
        assertEquals("test-secret-value", host.httpCalls.single().headers["X_Api_Key"])
        assertFalse(result.log.any { it.contains("test-secret-value") })
    }

    @Test
    fun `non-idempotent HTTP retries require an idempotency key`() = runTest {
        host.nextHttpResult = HttpResult(success = false, statusCode = 503, body = "")
        val unsafePost = ScriptDefinition(
            id = "post-no-key", name = "POST without idempotency key",
            steps = listOf(ScriptStep.HttpRequest(
                method = "POST", url = "https://example.com/publish",
                body = """{"message":"publish"}""", maxRetries = 5, retryDelayMs = 0
            ))
        )
        ScriptEngine(host).execute(unsafePost)
        assertEquals(1, host.httpCalls.size)

        host.httpCalls.clear()
        val protectedPost = unsafePost.copy(
            id = "post-with-key",
            steps = listOf(ScriptStep.HttpRequest(
                method = "POST", url = "https://example.com/publish",
                headers = mapOf("Idempotency-Key" to "test-run-123"),
                body = """{"message":"publish"}""", maxRetries = 2, retryDelayMs = 0
            ))
        )
        ScriptEngine(host).execute(protectedPost)
        assertEquals(3, host.httpCalls.size)
    }

    @Test
    fun `cancellation during HTTP request remains cancelled not failed`() = runTest {
        var cancelled = false
        host.onHttpCall = { cancelled = true }
        host.nextHttpResult = HttpResult(false, 0, "", "Request cancelled")
        val script = ScriptDefinition(
            id = "cancel-http-run",
            name = "Cancel HTTP",
            steps = listOf(ScriptStep.HttpRequest(
                method = "GET", url = "https://example.com/slow", maxRetries = 3, retryDelayMs = 0
            ))
        )
        val result = ScriptEngine(host, isCancelled = { cancelled }).execute(script)
        assertEquals(ScriptStatus.CANCELLED, result.status)
        assertEquals(1, host.httpCalls.size)
    }

}