package com.minis.aiautomationhub.script

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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
        assertTrue("successful first step must be marked completed", result.log.contains("✓ v1"))
        assertTrue("successful notification step must be marked completed", result.log.contains("✓ n1"))
        assertTrue("successful final step must be marked completed", result.log.contains("✓ l1"))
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
        // Self-healing foundation (step 2): structured diagnosis lands in the log.
        assertTrue("log must contain diagnosis line", result.log.any { it.contains("Диагностика [") })
        assertTrue("log must name EXECUTION category", result.log.any { it.contains("[EXECUTION]") })
        assertFalse("failed step must not be marked completed", result.log.any { it.startsWith("✓ c1") })
    }

    @Test
    fun `progress listener reports active and completed top-level steps`() = runTest {
        val snapshots = mutableListOf<ScriptExecutionProgress>()
        val script = ScriptDefinition(
            id = "progress-test",
            name = "Прогресс",
            steps = listOf(ScriptStep.Log("готово", id = "step-1"))
        )

        val result = ScriptEngine(host, progressListener = { snapshots += it }).execute(script)

        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertTrue("listener should identify the active step", snapshots.any { it.currentStepId == "step-1" })
        assertTrue(
            "listener should report the completed step",
            snapshots.any { it.currentStepId == null && "step-1" in it.completedStepIds && it.totalSteps == 1 }
        )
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
    fun `missing JSON path clears a previously extracted value`() = runTest {
        host.nextHttpResult = HttpResult(
            success = true,
            statusCode = 200,
            body = """{"access_token":"stale-secret"}"""
        )
        var calls = 0
        host.onHttpCall = {
            calls++
            if (calls == 2) {
                host.nextHttpResult = HttpResult(success = true, statusCode = 200, body = "{}")
            }
        }
        val script = ScriptDefinition(
            id = "missing-json-path-clears-value",
            name = "Missing JSON path clears value",
            steps = listOf(
                ScriptStep.HttpRequest(
                    method = "GET", url = "https://example.com/first",
                    extract = mapOf("access_token" to "token"), id = "first-response"
                ),
                ScriptStep.HttpRequest(
                    method = "GET", url = "https://example.com/second",
                    extract = mapOf("access_token" to "token"), id = "second-response"
                ),
                ScriptStep.Condition(
                    left = ScriptValue.Str("{{token}}"),
                    operator = "==",
                    right = ScriptValue.Str("stale-secret"),
                    onTrue = listOf(ScriptStep.Log("STALE VALUE REUSED", id = "stale-value")),
                    onFalse = listOf(ScriptStep.Log("stale value cleared", id = "value-cleared")),
                    id = "check-stale-value"
                )
            )
        )

        val result = ScriptEngine(host).execute(script)
        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertTrue(result.log.any { it.contains("stale value cleared") })
        assertFalse(result.log.any { it.contains("STALE VALUE REUSED") })
        assertFalse(result.log.any { it.contains("stale-secret") })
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
        val result = ScriptEngine(host, confirmationHandler = { _, _ -> true }).execute(script)
        assertEquals(ScriptStatus.FAILED, result.status)
    }

    @Test
    fun `open url success completes`() = runTest {
        host.openUrlResult = HostResult(true, "opened")
        val script = ScriptDefinition(
            id = "s1", name = "URL ок",
            steps = listOf(ScriptStep.OpenUrl("https://example.com", id = "o1"))
        )
        val result = ScriptEngine(host, confirmationHandler = { _, _ -> true }).execute(script)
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
    fun `cancellation during delay prevents following steps`() {
        val script = ScriptDefinition(
            id = "s-cancel-delay", name = "Отмена во время Delay",
            steps = listOf(
                ScriptStep.Log("первый", id = "l1"),
                ScriptStep.Delay(ms = 5_000L, id = "d1"),
                ScriptStep.Notification("R", "не должен выполниться", id = "n1")
            )
        )
        val checkpoints = java.util.concurrent.CopyOnWriteArrayList<Int>()
        val stop = java.util.concurrent.atomic.AtomicBoolean(false)
        val cancellingEngine = ScriptEngine(
            host,
            isCancelled = { stop.get() },
            checkpointListener = { idx, _, _ -> checkpoints.add(idx) }
        )
        val resultRef = java.util.concurrent.atomic.AtomicReference<ExecutionResult?>(null)
        val worker = Thread {
            resultRef.set(kotlinx.coroutines.runBlocking { cancellingEngine.execute(script) })
        }.apply { isDaemon = true; start() }
        Thread.sleep(150L)
        stop.set(true)
        worker.join(2_000L)
        val result = resultRef.get()
        assertFalse("execution must finish after cancellation", worker.isAlive)
        assertTrue(result != null)
        assertEquals(ScriptStatus.CANCELLED, result!!.status)
        assertTrue(host.notifications.isEmpty())
        assertFalse(checkpoints.contains(1))
        assertFalse(checkpoints.contains(2))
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
            variables = emptyMap(),
            workflowFingerprint = workflowFingerprint(script)
        )
        val result = ScriptEngine(host).execute(script, resumeFrom = checkpoint)
        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertFalse(result.log.contains("шаг 1"))
        assertFalse(result.log.contains("шаг 2"))
        assertTrue(result.log.contains("шаг 3"))
    }


    @Test
    fun `resume rejects checkpoint when executable workflow changed`() = runTest {
        val original = ScriptDefinition(
            id = "fingerprint-check",
            name = "Checkpoint test",
            steps = listOf(ScriptStep.Log("original action", id = "step-1"))
        )
        val checkpoint = ExecutionCheckpoint(
            scriptId = original.id,
            stepIndex = 0,
            completedStepIds = emptySet(),
            workflowFingerprint = workflowFingerprint(original)
        )
        val changed = original.copy(
            steps = listOf(ScriptStep.Log("changed action", id = "step-1"))
        )

        val result = ScriptEngine(host).execute(changed, resumeFrom = checkpoint)

        assertEquals(ScriptStatus.FAILED, result.status)
        assertEquals("INVALID_RESUME_CHECKPOINT", result.error)
        assertFalse(result.log.contains("changed action"))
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
    fun `non-idempotent HTTP retries require an idempotency key`() = runTest {
        host.nextHttpResult = HttpResult(success = false, statusCode = 503, body = "")
        val unsafePost = ScriptDefinition(
            id = "post-no-key", name = "POST without idempotency key",
            steps = listOf(ScriptStep.HttpRequest(
                method = "POST", url = "https://example.com/publish",
                body = """{"message":"publish"}""", maxRetries = 5, retryDelayMs = 0
            ))
        )
        ScriptEngine(host, confirmationHandler = { _, _ -> true }).execute(unsafePost)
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
        ScriptEngine(host, confirmationHandler = { _, _ -> true }).execute(protectedPost)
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

    @Test
    fun `bounded exponential backoff retries idempotent HTTP on transient failures`() = runTest {
        host.nextHttpResult = HttpResult(success = false, statusCode = 503, body = "")
        val script = ScriptDefinition(
            id = "backoff-http-run",
            name = "Backoff HTTP",
            steps = listOf(ScriptStep.HttpRequest(
                method = "GET", url = "https://example.com/api",
                maxRetries = 3, retryDelayMs = 100
            ))
        )
        val result = ScriptEngine(host).execute(script)
        // GET is idempotent, 503 is transient, maxRetries=3 => 4 total attempts
        assertEquals(ScriptStatus.FAILED, result.status)
        assertEquals(4, host.httpCalls.size)
    }

    // This is an engine-level test with FakeScriptHost, not a full Android/UI/network end-to-end test.
    @Test
    fun engineExecutesMultiStepWorkflowAndRecordsEveryStepResult() = runTest {
        val host = FakeScriptHost()
        host.nextHttpResult = HttpResult(true, 200, "{\"status\":\"ok\"}")
        val script = ScriptDefinition(
            id = "wf-1",
            name = "Сквозной workflow",
            version = 1,
            steps = listOf(
                ScriptStep.SetVariable("code", ScriptValue.Num(200.0), id = "v-code"),
                ScriptStep.Notification("Статус", "код = {{code}}", id = "n-status"),
                ScriptStep.HttpRequest(
                    method = "GET",
                    url = "https://api.example.com/status",
                    id = "h-status",
                    storeResponseAs = "body",
                    storeStatusAs = "httpStatus"
                ),
                ScriptStep.Condition(
                    left = ScriptValue.Str("{{httpStatus}}"),
                    operator = "==",
                    right = ScriptValue.Num(200.0),
                    onTrue = listOf(ScriptStep.Log("статус верный", id = "l-ok")),
                    onFalse = listOf(ScriptStep.Log("статус неверный", id = "l-bad")),
                    id = "c-status"
                )
            )
        )

        val result = ScriptEngine(host).execute(script)

        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertNotNull(result.toolResults)

        assertTrue("ожидалось логирование шагов, лог: ${result.log.joinToString("\n")}",
            result.log.any { it.contains("▶ v-code SetVariable") })
        assertTrue(result.log.any { it.contains("▶ n-status Notification") })
        assertTrue(result.log.any { it.contains("▶ h-status HttpRequest") })
        assertTrue(result.log.any { it.contains("▶ c-status Condition") })
        assertTrue(result.log.any { it.contains("▶ l-ok Log") })

        assertTrue(result.log.any { it.contains("код = 200") })
        assertTrue(result.log.any { it.contains("статус верный") })

        val httpResult = result.toolResults.find { it.metadata.containsKey("storedResponseAs") }
        assertNotNull("ожидался toolResult с storedResponseAs, были: " +
            result.toolResults.map { it.metadata.keys.joinToString(",") }, httpResult)
        val httpResultNotNull = httpResult ?: error("httpResult is null")
        val storedResponseAsValue = httpResultNotNull.metadata["storedResponseAs"]?.toString()
        val storedStatusAsValue = httpResultNotNull.metadata["storedStatusAs"]?.toString()
        assertNotNull(storedResponseAsValue)
        assertNotNull(storedStatusAsValue)
        assertTrue("storedResponseAs should be body, was $storedResponseAsValue", storedResponseAsValue == "body")
        assertTrue("storedStatusAs should be httpStatus, was $storedStatusAsValue", storedStatusAsValue == "httpStatus")

        assertEquals(1, host.httpCalls.size)
        assertEquals("GET", host.httpCalls.first().method)
        assertEquals("https://api.example.com/status", host.httpCalls.first().url)
    }

    @Test
    fun failedHttpStepStopsEngineExecutionAndRecordsFailureWithoutRunningLaterSteps() = runTest {
        host.nextHttpResult = HttpResult(false, 503, "", "unavailable")
        val script = ScriptDefinition(
            id = "wf-fail",
            name = "Падающий workflow",
            steps = listOf(
                ScriptStep.Log("start", id = "s1"),
                ScriptStep.HttpRequest(
                    method = "GET",
                    url = "https://api.example.com/flaky",
                    id = "h-flaky",
                    maxRetries = 0
                ),
                ScriptStep.Log("after-http", id = "s3")
            )
        )

        val result = ScriptEngine(host).execute(script)

        assertEquals(ScriptStatus.FAILED, result.status)
        assertNotNull(result.error)
        assertTrue(result.error?.contains("HTTP") == true)
        assertFalse(result.log.any { it.contains("after-http") })
        assertEquals(1, host.httpCalls.size)
    }
    @Test
    fun notificationDisabledByAppSettingIsSkippedWithoutFailingWorkflow() = runTest {
        val suppressingHost = object : ScriptHost by host {
            override fun postNotification(title: String, message: String): HostResult =
                HostResult(
                    success = true,
                    message = "Notification suppressed by app settings",
                    suppressed = true
                )
        }
        val script = ScriptDefinition(
            id = "notifications-off",
            name = "Уведомления отключены",
            steps = listOf(
                ScriptStep.Notification("Проверка", "Не показывать", id = "n-suppressed"),
                ScriptStep.Log("сценарий продолжился", id = "after-notification")
            )
        )

        val result = ScriptEngine(suppressingHost).execute(script)

        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertTrue(result.log.any { it.contains("Уведомление пропущено") })
        assertTrue(result.log.any { it.contains("сценарий продолжился") })
        assertTrue(result.toolResults.any { it.metadata["delivered"] == false })
    }


    @Test
    fun `checkpoint inside unfinished loop body fails closed`() {
        val steps = listOf(
            ScriptStep.Loop(
                count = 3,
                body = listOf(ScriptStep.Log("side effect", id = "loop-child")),
                id = "loop"
            )
        )
        assertTrue(hasPartialRepeatedContainer(steps, setOf("loop-child")))
        assertFalse(hasPartialRepeatedContainer(steps, setOf("loop-child", "loop")))
    }

    @Test
    fun `checkpoint inside unfinished foreach body fails closed`() {
        val steps = listOf(
            ScriptStep.Foreach(
                collectionVariable = "items",
                itemVariable = "item",
                body = listOf(ScriptStep.Log("side effect", id = "foreach-child")),
                id = "foreach"
            )
        )
        assertTrue(hasPartialRepeatedContainer(steps, setOf("foreach-child")))
        assertFalse(hasPartialRepeatedContainer(steps, setOf("foreach-child", "foreach")))
    }

    @Test
    fun `duplicate nested step IDs fail before any side effect`() = runTest {
        val script = ScriptDefinition(
            id = "duplicate-step-ids",
            name = "Duplicate identities",
            steps = listOf(
                ScriptStep.Notification("first", "must not run", id = "same-id"),
                ScriptStep.Condition(
                    left = ScriptValue.Bool(true),
                    operator = "==",
                    right = ScriptValue.Bool(true),
                    onTrue = listOf(ScriptStep.Log("nested", id = "same-id")),
                    onFalse = emptyList(),
                    id = "condition"
                )
            )
        )

        val result = ScriptEngine(host).execute(script)

        assertEquals(ScriptStatus.FAILED, result.status)
        assertEquals("INVALID_STEP_IDENTITIES", result.error)
        assertTrue("no side effects may start when IDs are ambiguous", host.notifications.isEmpty())
    }


    @Test
    fun `checkpoint inside unfinished condition branch fails closed`() {
        val steps = listOf(
            ScriptStep.Condition(
                left = ScriptValue.Bool(true),
                operator = "==",
                right = ScriptValue.Bool(true),
                onTrue = listOf(ScriptStep.Log("external effect", id = "branch-child")),
                onFalse = emptyList(),
                id = "condition"
            )
        )
        assertTrue(hasPartialNestedContainer(steps, setOf("branch-child")))
        assertFalse(hasPartialNestedContainer(steps, setOf("branch-child", "condition")))
    }

    @Test
    fun `checkpoint inside unfinished confirmation branch fails closed`() {
        val steps = listOf(
            ScriptStep.UserConfirmation(
                prompt = "Continue?",
                onConfirm = listOf(ScriptStep.Log("external effect", id = "confirm-child")),
                onCancel = emptyList(),
                id = "confirmation"
            )
        )
        assertTrue(hasPartialNestedContainer(steps, setOf("confirm-child")))
        assertFalse(hasPartialNestedContainer(steps, setOf("confirm-child", "confirmation")))
    }


    @Test
    fun `malformed step ID fails before execution side effects`() = runTest {
        val script = ScriptDefinition(
            id = "malformed-step-id",
            name = "Malformed identity",
            steps = listOf(ScriptStep.Notification("title", "must not run", id = "bad id"))
        )

        val result = ScriptEngine(host).execute(script)

        assertEquals(ScriptStatus.FAILED, result.status)
        assertEquals("INVALID_STEP_IDENTITIES", result.error)
        assertTrue(host.notifications.isEmpty())
    }

}