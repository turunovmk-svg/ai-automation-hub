package com.minis.aiautomationhub.script

import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.CancellationException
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
        val result = ScriptEngine(host, confirmationHandler = { _, _ -> true }).execute(script)
        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertEquals(setOf("v1", "n1", "l1"), result.verification.attemptedStepIds)
        assertEquals(setOf("v1", "n1", "l1"), result.verification.completedStepIds)
        assertEquals(setOf("v1"), result.verification.verifiedStepIds)
        assertEquals(setOf("n1", "l1"), result.verification.unverifiedStepIds)
        assertTrue(result.verification.note.contains("внешние эффекты"))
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
        val result = ScriptEngine(host, confirmationHandler = { _, _ -> true }).execute(script)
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
        ScriptEngine(host, confirmationHandler = { _, _ -> true }).execute(script)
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
        val result = ScriptEngine(host, confirmationHandler = { _, _ -> true }).execute(script)
        assertEquals(ScriptStatus.FAILED, result.status)
        assertTrue(result.error?.contains("оператор", ignoreCase = true) == true)
    }

    @Test
    fun `side-effecting local tools require approval before host calls`() = runTest {
        val notification = ScriptDefinition(
            id = "notify-approval", name = "Notify approval",
            steps = listOf(ScriptStep.Notification("title", "message", id = "notify-step"))
        )
        val notificationResult = ScriptEngine(host).execute(notification)
        assertEquals(ScriptStatus.WAITING_CONFIRMATION, notificationResult.status)
        assertTrue(host.notifications.isEmpty())

        val launch = ScriptDefinition(
            id = "launch-approval", name = "Launch approval",
            steps = listOf(ScriptStep.LaunchApp("com.example.target", id = "launch-step"))
        )
        val launchResult = ScriptEngine(host).execute(launch)
        assertEquals(ScriptStatus.WAITING_CONFIRMATION, launchResult.status)
        assertTrue(host.launchCalls.isEmpty())

        val open = ScriptDefinition(
            id = "open-approval", name = "Open approval",
            steps = listOf(ScriptStep.OpenUrl("https://example.com", id = "open-step"))
        )
        val openResult = ScriptEngine(host).execute(open)
        assertEquals(ScriptStatus.WAITING_CONFIRMATION, openResult.status)
        assertTrue(host.openUrlCalls.isEmpty())
    }

    @Test
    fun `Termux workflow step requires approval and never logs command output`() = runTest {
        val step = ScriptStep.TermuxCommand(
            executable = "\$PREFIX/bin/python",
            arguments = listOf("--version"),
            label = "Check Python",
            storeStdoutAs = "termuxStdout",
            storeExitCodeAs = "termuxExit",
            id = "termux-step"
        )
        val script = ScriptDefinition(id = "termux-approval", name = "Termux approval", steps = listOf(step))

        val waiting = ScriptEngine(host).execute(script)
        assertEquals(ScriptStatus.WAITING_CONFIRMATION, waiting.status)
        assertTrue(host.termuxCalls.isEmpty())

        host.termuxOutcome = com.minis.aiautomationhub.workspace.TermuxCommandOutcome.Completed(
            exitCode = 0,
            stdout = "PRIVATE_TERMUX_OUTPUT",
            stderr = "",
            outputTruncated = false
        )
        val completed = ScriptEngine(host, confirmationHandler = { _, _ -> true }).execute(script)

        assertEquals(ScriptStatus.COMPLETED, completed.status)
        assertEquals(1, host.termuxCalls.size)
        assertTrue(completed.log.none { it.contains("PRIVATE_TERMUX_OUTPUT") })
        assertTrue(completed.toolResults.none { it.output?.contains("PRIVATE_TERMUX_OUTPUT") == true })
    }

    @Test
    fun `imported Android mutation cannot bypass confirmation with false flag`() = runTest {
        val script = ScriptDefinition(
            id = "android-write-approval", name = "Android write approval",
            steps = listOf(ScriptStep.AndroidAppAction(
                operation = AndroidActionOperation.SET_TEXT_BY_VIEW_ID,
                targetPackage = "com.example.target",
                selector = "input",
                value = "new value",
                requireConfirmation = false,
                id = "android-write-step"
            ))
        )
        val result = ScriptEngine(host).execute(script)
        assertEquals(ScriptStatus.WAITING_CONFIRMATION, result.status)
        assertEquals("android-write-step", result.confirmationStepId)
    }

    @Test
    fun `HTTP request without handler pauses before network side effect`() = runTest {
        val script = ScriptDefinition(
            id = "http-await-approval", name = "Await HTTP approval",
            steps = listOf(ScriptStep.HttpRequest(method = "POST", url = "https://example.com/send", body = "{\"text\":\"hello\"}", id = "http-approval"))
        )
        val result = ScriptEngine(host).execute(script)
        assertEquals(ScriptStatus.WAITING_CONFIRMATION, result.status)
        assertEquals("http-approval", result.confirmationStepId)
        assertTrue(host.httpCalls.isEmpty())
    }

    @Test
    fun `connected graph pauses for HTTP approval before calling host`() = runTest {
        val script = ScriptDefinition(
            id = "graph-http-approval", name = "Graph HTTP approval",
            steps = listOf(
                ScriptStep.HttpRequest(method = "GET", url = "https://example.com/read", id = "graph-http"),
                ScriptStep.Log("after", id = "graph-after")
            ),
            connections = mapOf("graph-http" to listOf("graph-after"))
        )
        val result = ScriptEngine(host).execute(script)
        assertEquals(ScriptStatus.WAITING_CONFIRMATION, result.status)
        assertEquals("graph-http", result.confirmationStepId)
        assertTrue(host.httpCalls.isEmpty())
    }

    @Test
    fun `connected graph denial clears in flight marker`() = runTest {
        val snapshots = mutableListOf<Set<String>>()
        val script = ScriptDefinition(
            id = "graph-http-denied", name = "Graph HTTP denial",
            steps = listOf(
                ScriptStep.HttpRequest(method = "DELETE", url = "https://example.com/item", id = "graph-delete"),
                ScriptStep.Log("after", id = "graph-after-delete")
            ),
            connections = mapOf("graph-delete" to listOf("graph-after-delete"))
        )
        val result = ScriptEngine(
            host,
            confirmationHandler = { _, _ -> false },
            checkpointStateListener = { _, _, _, _, inFlight -> snapshots.add(inFlight) }
        ).execute(script)
        assertEquals(ScriptStatus.CANCELLED, result.status)
        assertTrue(host.httpCalls.isEmpty())
        assertTrue(snapshots.isNotEmpty())
        assertTrue(snapshots.last().isEmpty())
    }

    @Test
    fun `HTTP request denial does not invoke host or leave ambiguous checkpoint`() = runTest {
        val inFlightSnapshots = mutableListOf<Set<String>>()
        val script = ScriptDefinition(
            id = "http-denied", name = "Denied HTTP",
            steps = listOf(ScriptStep.HttpRequest(method = "DELETE", url = "https://example.com/item/1", id = "http-denied-step"))
        )
        val result = ScriptEngine(
            host,
            confirmationHandler = { _, _ -> false },
            checkpointStateListener = { _, _, _, _, inFlight -> inFlightSnapshots.add(inFlight) }
        ).execute(script)
        assertEquals(ScriptStatus.CANCELLED, result.status)
        assertTrue(host.httpCalls.isEmpty())
        assertTrue(inFlightSnapshots.isNotEmpty())
        assertTrue(inFlightSnapshots.last().isEmpty())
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
        val result = ScriptEngine(host, confirmationHandler = { _, _ -> true }, maxHttpTimeoutMs = 30_000L).execute(script)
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
        val result = ScriptEngine(host, confirmationHandler = { _, _ -> true }, maxHttpTimeoutMs = 60_000L).execute(script)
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
        val result = ScriptEngine(host, confirmationHandler = { _, _ -> true }).execute(retryScript)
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
        ScriptEngine(host, confirmationHandler = { _, _ -> true }).execute(clientErrorScript)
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

        val result = ScriptEngine(host, confirmationHandler = { _, _ -> true }).execute(script)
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
        val result = ScriptEngine(host, confirmationHandler = { _, _ -> true }).execute(script)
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
        val result = ScriptEngine(host, confirmationHandler = { _, _ -> true }).execute(script)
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

        val result = ScriptEngine(host, confirmationHandler = { _, _ -> true }).execute(script)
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

        val result = ScriptEngine(host, confirmationHandler = { _, _ -> true }).execute(script)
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

        val result = ScriptEngine(host, confirmationHandler = { _, _ -> true }).execute(script)
        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertFalse(result.log.any { it.contains("profile-email@example.com") || it.contains("session-token-123") })
        assertTrue(result.log.any { it.contains("page=***") })
    }


    @Test
    fun `browser write actions require explicit approval before host dispatch`() = runTest {
        host.browserResult = BrowserActionResult(true, "Field filled")
        val owner = Any()
        BrowserAutomationCoordinator.register(
            ownerToken = owner,
            currentOrigin = { "https://accounts.example.com" },
            currentUrl = { "https://accounts.example.com/settings" },
            currentPageGeneration = { 7 }
        ) {
            BrowserActionResult(true, "Field filled")
        }
        try {
            val script = ScriptDefinition(
                id = "browser-write-approval",
                name = "Browser write approval",
                steps = listOf(ScriptStep.BrowserAction(
                    operation = BrowserOperation.FILL,
                    selector = "input[name=email]",
                    value = "user@example.com",
                    id = "browser-fill"
                ))
            )
            val result = ScriptEngine(host, confirmationHandler = { _, prompt ->
                assertTrue(prompt.contains("изменить поле ввода"))
                assertFalse(prompt.contains("user@example.com"))
                false
            }).execute(script)

            assertEquals(ScriptStatus.CANCELLED, result.status)
            assertTrue("Rejected writes must never reach the browser host", host.browserCalls.isEmpty())
        } finally {
            BrowserAutomationCoordinator.unregister(owner)
        }
    }

    @Test
    fun `browser read result is secret tainted and host receives typed request`() = runTest {
        host.browserResult = BrowserActionResult(true, "private@example.com session-token-123")
        val script = ScriptDefinition(
            id = "browser-read-e2e",
            name = "Browser read integration",
            steps = listOf(
                ScriptStep.BrowserAction(
                    operation = BrowserOperation.READ_TEXT,
                    selector = "main",
                    storeAs = "page",
                    id = "browser-read"
                ),
                ScriptStep.Log("page={{page}}", id = "browser-log")
            )
        )
        val result = ScriptEngine(host, confirmationHandler = { _, _ -> true }).execute(script)

        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertEquals(1, host.browserCalls.size)
        assertEquals(BrowserOperation.READ_TEXT, host.browserCalls.single().operation)
        assertFalse(host.browserCalls.single().confirmationAlreadyGranted)
        assertFalse(result.log.any { it.contains("private@example.com") || it.contains("session-token-123") })
        assertTrue(result.log.any { it.contains("page=***") })
        assertTrue(result.toolResults.all { tr ->
            !(tr.output.orEmpty().contains("session-token-123") || tr.metadata.values.any { it.toString().contains("session-token-123") })
        })
    }

    @Test
    fun `browser mutating action forwards approval origin and hides submitted value`() = runTest {
        host.browserResult = BrowserActionResult(true, "Field filled")
        val owner = Any()
        BrowserAutomationCoordinator.register(
            ownerToken = owner,
            currentOrigin = { "https://accounts.example.com" },
            currentUrl = { "https://accounts.example.com/settings" },
            currentPageGeneration = { 7 }
        ) {
            BrowserActionResult(true, "Field filled")
        }
        try {
            val script = ScriptDefinition(
                id = "browser-write-e2e",
                name = "Browser write integration",
                steps = listOf(ScriptStep.BrowserAction(
                    operation = BrowserOperation.CLICK,
                    selector = "button#save",
                    value = "private-token-123",
                    id = "browser-click"
                ))
            )
            var approvedPrompt: String? = null
            val result = ScriptEngine(host, confirmationHandler = { _, prompt ->
                approvedPrompt = prompt
                true
            }).execute(script)

            assertEquals(ScriptStatus.COMPLETED, result.status)
            assertTrue(approvedPrompt.orEmpty().contains("https://accounts.example.com"))
            assertFalse(approvedPrompt.orEmpty().contains("private-token-123"))
            assertTrue(host.browserCalls.single().confirmationAlreadyGranted)
            assertEquals("https://accounts.example.com", host.browserCalls.single().confirmedOrigin)
            assertEquals("https://accounts.example.com/settings", host.browserCalls.single().confirmedUrl)
            assertEquals(7, host.browserCalls.single().confirmedPageGeneration)
            assertFalse(result.log.any { it.contains("private-token-123") })
            assertTrue(result.toolResults.all { tr -> !tr.metadata.values.any { it.toString().contains("private-token-123") } })
        } finally {
            BrowserAutomationCoordinator.unregister(owner)
        }
    }


    @Test
    fun `browser writes to sensitive fields are rejected before confirmation or host dispatch`() = runTest {
        val owner = Any()
        BrowserAutomationCoordinator.register(owner, currentOrigin = { "https://accounts.example.com" }) {
            BrowserActionResult(true, "should never execute")
        }
        try {
            val script = ScriptDefinition(
                id = "browser-sensitive-field",
                name = "Sensitive field block",
                steps = listOf(ScriptStep.BrowserAction(
                    operation = BrowserOperation.FILL,
                    selector = "input[name=password]",
                    value = "not-a-real-password",
                    id = "browser-password-fill"
                ))
            )
            val result = ScriptEngine(host, confirmationHandler = { _, _ ->
                throw AssertionError("Sensitive field must be rejected before asking for approval")
            }).execute(script)
            assertEquals(ScriptStatus.FAILED, result.status)
            assertTrue(host.browserCalls.isEmpty())
        } finally {
            BrowserAutomationCoordinator.unregister(owner)
        }
    }

    @Test
    fun `browser fills reject sensitive selectors hidden behind variables`() = runTest {
        val owner = Any()
        BrowserAutomationCoordinator.register(owner, currentOrigin = { "https://accounts.example.com" }) {
            BrowserActionResult(true, "should never execute")
        }
        try {
            val script = ScriptDefinition(
                id = "browser-variable-sensitive-field",
                name = "Sensitive selector substitution",
                steps = listOf(
                    ScriptStep.SetVariable(
                        "targetSelector",
                        ScriptValue.Str("input[name=password]"),
                        id = "selector-source"
                    ),
                    ScriptStep.BrowserAction(
                        operation = BrowserOperation.FILL,
                        selector = "{{targetSelector}}",
                        value = "not-a-real-password",
                        id = "browser-variable-password-fill"
                    )
                )
            )
            val result = ScriptEngine(host, confirmationHandler = { _, _ ->
                throw AssertionError("Resolved sensitive selector must be rejected before approval")
            }).execute(script)
            assertEquals(ScriptStatus.FAILED, result.status)
            assertTrue(host.browserCalls.isEmpty())
        } finally {
            BrowserAutomationCoordinator.unregister(owner)
        }
    }

    @Test
    fun `browser fills reject secret placeholders before host dispatch`() = runTest {
        AppSecrets.put("BROWSER_TEST_SECRET", "secret-value-123")
        val owner = Any()
        BrowserAutomationCoordinator.register(owner, currentOrigin = { "https://accounts.example.com" }) {
            BrowserActionResult(true, "should never execute")
        }
        try {
            val script = ScriptDefinition(
                id = "browser-secret-fill",
                name = "Secret placeholder block",
                steps = listOf(ScriptStep.BrowserAction(
                    operation = BrowserOperation.FILL,
                    selector = "input[name=email]",
                    value = "{{secret:BROWSER_TEST_SECRET}}",
                    id = "browser-secret-fill"
                ))
            )
            val result = ScriptEngine(host, confirmationHandler = { _, _ ->
                throw AssertionError("Secret placeholder must be rejected before asking for approval")
            }).execute(script)
            assertEquals(ScriptStatus.FAILED, result.status)
            assertTrue(host.browserCalls.isEmpty())
            assertFalse(result.log.any { it.contains("secret-value-123") })
        } finally {
            BrowserAutomationCoordinator.unregister(owner)
            AppSecrets.delete("BROWSER_TEST_SECRET")
        }
    }

    @Test
    fun `http failure fails execution`() = runTest {
        host.nextHttpResult = HttpResult(success = false, statusCode = 500, body = "", errorMessage = "Internal error")
        val script = ScriptDefinition(
            id = "s1", name = "HTTP fail",
            steps = listOf(ScriptStep.HttpRequest(method = "GET", url = "https://example.com", id = "h1"))
        )
        val result = ScriptEngine(host, confirmationHandler = { _, _ -> true }).execute(script)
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
        ScriptEngine(host, confirmationHandler = { _, _ -> true }).execute(script)
        assertEquals(3, host.httpCalls.size) // 1 + 2 retries
    }

    @Test
    fun `transient network failures with status zero use bounded retries`() = runTest {
        host.nextHttpResult = HttpResult(
            success = false,
            statusCode = 0,
            body = "",
            errorMessage = "Network error: connection reset",
            retryableNetworkError = true
        )
        val script = ScriptDefinition(
            id = "retry-transient-network", name = "Retry transient network failure",
            steps = listOf(
                ScriptStep.HttpRequest(
                    method = "GET",
                    url = "https://example.com/api",
                    maxRetries = 2,
                    retryDelayMs = 0,
                    id = "network-step"
                )
            )
        )

        val result = ScriptEngine(host, confirmationHandler = { _, _ -> true }).execute(script)

        assertEquals(ScriptStatus.FAILED, result.status)
        assertEquals(3, host.httpCalls.size)
    }

    @Test
    fun `HTTP preflight failures with status zero are not retried`() = runTest {
        host.nextHttpResult = HttpResult(
            success = false,
            statusCode = 0,
            body = "",
            errorMessage = "Cleartext HTTP blocked for credential-bearing request"
        )
        val script = ScriptDefinition(
            id = "no-retry-preflight", name = "Не повторять отказ проверки",
            steps = listOf(
                ScriptStep.HttpRequest(
                    method = "GET",
                    url = "https://example.com/api",
                    maxRetries = 3,
                    retryDelayMs = 0,
                    id = "preflight-step"
                )
            )
        )

        val result = ScriptEngine(host, confirmationHandler = { _, _ -> true }).execute(script)

        assertEquals(ScriptStatus.FAILED, result.status)
        assertEquals(1, host.httpCalls.size)
    }

    @Test
    fun `secret placeholders are resolved from AppSecrets`() = runTest {
        AppSecrets.put("BOT_TOKEN", "12345:secret")
        val script = ScriptDefinition(
            id = "s1", name = "Секрет",
            steps = listOf(ScriptStep.Notification("T", "token={{secret:BOT_TOKEN}}", id = "n1"))
        )
        ScriptEngine(host, confirmationHandler = { _, _ -> true }).execute(script)
        assertEquals("token=12345:secret", host.notifications.first().second)
    }

    @Test
    fun `unknown secret fails closed without sending notification`() = runTest {
        val script = ScriptDefinition(
            id = "s1", name = "Нет секрета",
            steps = listOf(ScriptStep.Notification("T", "token={{secret:MISSING}}", id = "n1"))
        )
        val result = ScriptEngine(host, confirmationHandler = { _, _ -> true }).execute(script)
        assertEquals(ScriptStatus.FAILED, result.status)
        assertTrue(result.error?.contains("не задан") == true)
        assertTrue(host.notifications.isEmpty())
    }

    @Test
    fun `launch app host failure fails execution`() = runTest {
        val script = ScriptDefinition(
            id = "s1", name = "Запуск приложения",
            steps = listOf(ScriptStep.LaunchApp("com.example.app", id = "l1"))
        )
        val result = ScriptEngine(host, confirmationHandler = { _, _ -> true }).execute(script)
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
        val result = ScriptEngine(host, confirmationHandler = { _, _ -> true }).execute(script)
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
        val result = ScriptEngine(host, confirmationHandler = { _, _ -> true }).execute(script)
        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertEquals(3, host.notifications.size)
        assertEquals("=a", host.notifications[0].second)
        assertEquals("=c", host.notifications[2].second)
    }

    @Test
    fun `loop count above safety limit fails explicitly without partial execution`() = runTest {
        val script = ScriptDefinition(
            id = "oversized-loop",
            name = "Oversized loop",
            steps = listOf(
                ScriptStep.Loop(
                    count = MAX_LOOP_ITERATIONS + 1,
                    body = listOf(ScriptStep.Log("iteration-must-not-run", id = "loop-body")),
                    id = "oversized-loop-control"
                )
            )
        )

        val result = ScriptEngine(host, confirmationHandler = { _, _ -> true }).execute(script)

        assertEquals(ScriptStatus.FAILED, result.status)
        assertTrue(result.error?.contains("Количество итераций Loop должно быть") == true)
        assertTrue("An oversized loop must not silently run only a prefix", result.log.none { it == "iteration-must-not-run" })
    }

    @Test
    fun `parent timeout propagates and cancels browser action instead of becoming leaf tool timeout`() = runTest {
        var actionStarted = false
        var actionCancelled = false
        val slowHost = object : ScriptHost by host {
            override suspend fun executeBrowser(request: BrowserActionRequest): BrowserActionResult {
                actionStarted = true
                try {
                    delay(100)
                    return BrowserActionResult(false, "")
                } catch (cancelled: CancellationException) {
                    actionCancelled = true
                    throw cancelled
                }
            }
        }
        val script = ScriptDefinition(
            id = "parent-timeout-browser",
            name = "Parent timeout",
            steps = listOf(
                ScriptStep.BrowserAction(
                    operation = BrowserOperation.READ_TEXT,
                    id = "slow-browser-read"
                )
            )
        )

        try {
            withTimeout(10) {
                ScriptEngine(slowHost, confirmationHandler = { _, _ -> true }).execute(script)
            }
            throw AssertionError("Parent timeout must propagate to its caller")
        } catch (_: TimeoutCancellationException) {
            // Expected: a parent timeout must not be converted into a leaf-tool failure.
        }

        assertTrue("Browser action should have started", actionStarted)
        assertTrue("Parent timeout should cancel the in-flight browser action", actionCancelled)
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
    fun `independent postcondition verifier marks only observed outcomes verified`() = runTest {
        val script = ScriptDefinition(
            id = "independent-verification",
            name = "Independent verification",
            steps = listOf(ScriptStep.Log("write completed", id = "verified-log"))
        )
        val result = ScriptEngine(
            host,
            postconditionVerifier = StepPostconditionVerifier { step, toolResult, _ ->
                step.id == "verified-log" && toolResult.success
            }
        ).execute(script)

        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertEquals(setOf("verified-log"), result.verification.verifiedStepIds)
        assertTrue(result.verification.unverifiedStepIds.isEmpty())
    }

    @Test
    fun `independent postcondition verifier failure fails closed`() = runTest {
        val script = ScriptDefinition(
            id = "failed-independent-verification",
            name = "Failed independent verification",
            steps = listOf(ScriptStep.Log("claimed success", id = "unverified-log"))
        )
        val result = ScriptEngine(
            host,
            postconditionVerifier = StepPostconditionVerifier { _, _, _ -> false }
        ).execute(script)

        assertEquals(ScriptStatus.FAILED, result.status)
        assertEquals("STEP_POSTCONDITION_FAILED", result.error)
        assertTrue(result.toolResults.any {
            !it.success && it.error == "Постусловие не подтверждено независимой проверкой"
        })
    }

    @Test
    fun `verified notification side effect runs once and records independent evidence`() = runTest {
        val script = ScriptDefinition(
            id = "verified-notification-once",
            name = "Verified notification",
            steps = listOf(ScriptStep.Notification("Done", "Task completed", id = "notify-once"))
        )
        val result = ScriptEngine(
            host,
            confirmationHandler = { _, _ -> true },
            postconditionVerifier = StepPostconditionVerifier { step, toolResult, _ ->
                step.id == "notify-once" &&
                    toolResult.success &&
                    host.notifications.count { it == ("Done" to "Task completed") } == 1
            }
        ).execute(script)

        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertEquals(listOf("Done" to "Task completed"), host.notifications)
        assertEquals(setOf("notify-once"), result.verification.verifiedStepIds)
        assertTrue(result.verification.unverifiedStepIds.isEmpty())
    }

    @Test
    fun `denied notification is never executed and creates no side effect`() = runTest {
        val script = ScriptDefinition(
            id = "denied-notification-no-effect",
            name = "Denied notification",
            steps = listOf(ScriptStep.Notification("Must not show", "Denied", id = "notify-denied"))
        )
        val result = ScriptEngine(
            host,
            confirmationHandler = { _, _ -> false }
        ).execute(script)

        assertEquals(ScriptStatus.CANCELLED, result.status)
        assertTrue(host.notifications.isEmpty())
        assertTrue(result.log.any { it.contains("отклон") || it.contains("Отклон") })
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
            completedStepIds = setOf("l1", "l2"),
            workflowFingerprint = executionFingerprint(script)
        )
        val result = ScriptEngine(host, confirmationHandler = { _, _ -> true }).execute(script, resumeFrom = checkpoint)
        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertFalse(result.log.contains("шаг 1"))
        assertFalse(result.log.contains("шаг 2"))
        assertTrue(result.log.contains("шаг 3"))
    }

    @Test
    fun `malformed legacy graph checkpoint fails closed without throwing`() = runTest {
        val script = ScriptDefinition(
            id = "legacy-graph-checkpoint",
            name = "Malformed legacy graph checkpoint",
            steps = listOf(
                ScriptStep.Condition(
                    left = ScriptValue.Num(1.0),
                    operator = "==",
                    right = ScriptValue.Num(1.0),
                    onTrue = emptyList(),
                    onFalse = emptyList(),
                    id = "condition"
                ),
                ScriptStep.Log("must not run", id = "after-condition")
            ),
            connections = mapOf("condition" to listOf("after-condition")),
            connectionPorts = mapOf("condition" to mapOf("true" to emptyList(), "false" to emptyList()))
        )
        val malformedJson = """{"scriptId":"${script.id}","stepIndex":0,"variables":{},"workflowFingerprint":"${executionFingerprint(script)}"}"""
        val checkpoint = ModelGson.gson.fromJson(malformedJson, ExecutionCheckpoint::class.java)

        val result = ScriptEngine(host, confirmationHandler = { _, _ -> true }).execute(script, resumeFrom = checkpoint)

        assertEquals(ScriptStatus.FAILED, result.status)
        assertNotNull(result.error)
        assertFalse(result.log.contains("must not run"))
    }

    @Test
    fun `manual graph with loop fails before any nested side effect`() = runTest {
        val script = ScriptDefinition(
            id = "unsupported-loop-graph",
            name = "Unsupported loop graph",
            steps = listOf(
                ScriptStep.Loop(
                    count = 2,
                    body = listOf(ScriptStep.Notification("must-not-run", "must-not-run", id = "nested-notification")),
                    id = "loop"
                ),
                ScriptStep.Log("also-must-not-run", id = "after-loop")
            ),
            connections = mapOf("loop" to listOf("after-loop"))
        )

        val result = ScriptEngine(host, confirmationHandler = { _, _ -> true }).execute(script)

        assertEquals(ScriptStatus.FAILED, result.status)
        assertEquals("UNSUPPORTED_STRUCTURED_GRAPH", result.error)
        assertTrue(host.notifications.isEmpty())
        assertFalse(result.log.any { it.contains("must-not-run") })
    }

    @Test
    fun `manual graph persists in-flight marker before executing node`() = runTest {
        val script = ScriptDefinition(
            id = "graph-checkpoint", name = "Граф контрольной точки",
            steps = listOf(
                ScriptStep.Log("узел 1", id = "g1"),
                ScriptStep.Log("узел 2", id = "g2")
            ),
            connections = mapOf("g1" to listOf("g2"))
        )
        val snapshots = mutableListOf<Set<String>>()

        val result = ScriptEngine(
            host,
            checkpointStateListener = { _, _, _, _, inFlight -> snapshots.add(inFlight) }
        ).execute(script)

        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertTrue(snapshots.any { "g1" in it })
        assertTrue(snapshots.any { "g2" in it })
        assertTrue(snapshots.any { it.isEmpty() })
    }

    @Test
    fun `resume fails closed when a step outcome is ambiguous`() = runTest {
        val script = ScriptDefinition(
            id = "ambiguous-resume", name = "Неоднозначное восстановление",
            steps = listOf(ScriptStep.Log("не повторять автоматически", id = "side-effect"))
        )
        val checkpoint = ExecutionCheckpoint(
            scriptId = script.id,
            stepIndex = 0,
            completedStepIds = emptySet(),
            workflowFingerprint = executionFingerprint(script),
            inFlightStepIds = setOf("side-effect")
        )

        val result = ScriptEngine(host, confirmationHandler = { _, _ -> true }).execute(script, resumeFrom = checkpoint)

        assertEquals(ScriptStatus.FAILED, result.status)
        assertEquals("AMBIGUOUS_IN_FLIGHT_STEP", result.error)
        assertTrue(result.log.any { it.contains("исход") && it.contains("не подтверждён") })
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
        ScriptEngine(host, confirmationHandler = { _, _ -> true }).execute(script)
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
        ScriptEngine(host, confirmationHandler = { _, _ -> true }).execute(script)
        assertEquals("равно", host.notifications.first().second)
    }

    @Test
    fun `repeated loop checkpoints retain parent ambiguity and never persist body completion`() = runTest {
        val snapshots = mutableListOf<Triple<Set<String>, Set<String>, Int>>()
        val loop = ScriptStep.Loop(
            count = 3,
            body = listOf(
                ScriptStep.Notification("Loop", "effect", id = "repeated-effect")
            ),
            id = "repeated-control"
        )
        val script = ScriptDefinition(
            id = "loop-checkpoint-invariant",
            name = "Loop checkpoint invariant",
            steps = listOf(loop)
        )

        val result = ScriptEngine(
            host,
            confirmationHandler = { _, _ -> true },
            checkpointStateListener = { _, _, completed, _, inFlight ->
                snapshots += Triple(completed, inFlight, host.notifications.size)
            }
        ).execute(script)

        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertEquals(3, host.notifications.size)
        assertTrue("The repeated body must not be persisted as completed work", snapshots.none {
            "repeated-effect" in it.first
        })
        assertTrue("The loop parent must stay in-flight while its repeated effects are executing", snapshots.any {
            "repeated-control" in it.second && it.third in 0..2
        })
        val final = snapshots.last()
        assertTrue(final.second.isEmpty())
        assertTrue("The completed loop parent is the durable unit; the repeated leaf is not", "repeated-control" in final.first)
        assertFalse("The final checkpoint must not retain an ambiguous parent", "repeated-control" in final.second)
    }

    @Test
    fun `resume inside incomplete loop fails closed without replaying body effects`() = runTest {
        val loop = ScriptStep.Loop(
            count = 3,
            body = listOf(ScriptStep.Notification("Loop", "must not replay", id = "loop-effect")),
            id = "loop-control"
        )
        val script = ScriptDefinition(id = "loop-resume-guard", name = "Loop resume guard", steps = listOf(loop))
        val checkpoint = ExecutionCheckpoint(
            scriptId = script.id,
            stepIndex = 0,
            completedStepIds = emptySet(),
            workflowFingerprint = executionFingerprint(script),
            inFlightStepIds = emptySet()
        )

        val result = ScriptEngine(host, confirmationHandler = { _, _ -> true })
            .execute(script, resumeFrom = checkpoint)

        assertEquals(ScriptStatus.FAILED, result.status)
        assertEquals("UNSAFE_CONTROL_FLOW_RESUME", result.error)
        assertTrue("Loop body side effects must not be replayed", host.notifications.isEmpty())
    }

    @Test
    fun `resume inside incomplete foreach fails closed without replaying body effects`() = runTest {
        val initialize = ScriptStep.SetVariable("items", ScriptValue.Str("a,b,c"), id = "items-init")
        val foreach = ScriptStep.Foreach(
            collectionVariable = "items",
            itemVariable = "item",
            body = listOf(ScriptStep.Notification("Foreach", "={{item}}", id = "foreach-effect")),
            id = "foreach-control"
        )
        val script = ScriptDefinition(
            id = "foreach-resume-guard",
            name = "Foreach resume guard",
            steps = listOf(initialize, foreach)
        )
        val checkpoint = ExecutionCheckpoint(
            scriptId = script.id,
            stepIndex = 1,
            variables = mapOf("items" to ScriptValue.Str("a,b,c")),
            completedStepIds = setOf("items-init"),
            workflowFingerprint = executionFingerprint(script),
            inFlightStepIds = emptySet()
        )

        val result = ScriptEngine(host, confirmationHandler = { _, _ -> true })
            .execute(script, resumeFrom = checkpoint)

        assertEquals(ScriptStatus.FAILED, result.status)
        assertEquals("UNSAFE_CONTROL_FLOW_RESUME", result.error)
        assertTrue("Foreach body side effects must not be replayed", host.notifications.isEmpty())
    }

    @Test
    fun `foreach rejects oversized collection instead of silently reporting partial success`() = runTest {
        val script = ScriptDefinition(
            id = "oversized-foreach",
            name = "Oversized foreach",
            steps = listOf(
                ScriptStep.SetVariable(
                    "items",
                    ScriptValue.Str("a".repeat(MAX_COLLECTION_CHARS + 1)),
                    id = "oversized-items"
                ),
                ScriptStep.Foreach(
                    collectionVariable = "items",
                    itemVariable = "item",
                    body = listOf(ScriptStep.Notification("Foreach", "must not run", id = "oversized-effect")),
                    id = "oversized-foreach-control"
                )
            )
        )

        val result = ScriptEngine(host, confirmationHandler = { _, _ -> true }).execute(script)

        assertEquals(ScriptStatus.FAILED, result.status)
        assertTrue(result.error?.contains("Коллекция для Foreach превышает лимит") == true)
        assertTrue("Oversized collection must not produce partial side effects", host.notifications.isEmpty())
    }

    /** Мок-хост без Android (FPC100 интерфейс). */
    private class FakeScriptHost : ScriptHost {
        val notifications = mutableListOf<Pair<String, String>>()
        val httpCalls = mutableListOf<HttpRequestSpec>()
        val browserCalls = mutableListOf<BrowserActionRequest>()
        val launchCalls = mutableListOf<String>()
        val openUrlCalls = mutableListOf<String>()
        var nextHttpResult: HttpResult = HttpResult(success = true, statusCode = 200, body = "mock")
        var launchResult: HostResult = HostResult(false, "not installed")
        var openUrlResult: HostResult = HostResult(false, "no browser")
        var browserResult: BrowserActionResult = BrowserActionResult(false, "browser unavailable")
        val termuxCalls = mutableListOf<com.minis.aiautomationhub.workspace.TermuxCommandRequest>()
        var termuxOutcome: com.minis.aiautomationhub.workspace.TermuxCommandOutcome =
            com.minis.aiautomationhub.workspace.TermuxCommandOutcome.Failed("UNSET", "not configured")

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

        override suspend fun executeBrowser(request: BrowserActionRequest): BrowserActionResult {
            browserCalls.add(request)
            return browserResult
        }

        override suspend fun executeTermux(
            request: com.minis.aiautomationhub.workspace.TermuxCommandRequest,
            approved: Boolean
        ): com.minis.aiautomationhub.workspace.TermuxCommandOutcome {
            if (!approved) return com.minis.aiautomationhub.workspace.TermuxCommandOutcome.Failed("USER_DECLINED", "declined")
            termuxCalls.add(request)
            return termuxOutcome
        }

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
        val result = ScriptEngine(host, confirmationHandler = { _, _ -> true }, isCancelled = { cancelled }).execute(script)
        assertEquals(ScriptStatus.CANCELLED, result.status)
        assertEquals(1, host.httpCalls.size)
    }

}