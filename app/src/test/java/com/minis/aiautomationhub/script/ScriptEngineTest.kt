package com.minis.aiautomationhub.script

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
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
    fun `checkpoint persistence failure is explicit and never reported as generic error`() = runTest {
        val script = ScriptDefinition(
            id = "checkpoint-failure",
            name = "Checkpoint failure",
            steps = listOf(ScriptStep.Log("must not run", id = "log"))
        )
        val result = ScriptEngine(
            host = host,
            checkpointStateListener = { _, _, _, _ ->
                throw CheckpointPersistenceException()
            }
        ).execute(script)

        assertEquals(ScriptStatus.FAILED, result.status)
        assertEquals("CHECKPOINT_PERSISTENCE_FAILED", result.error)
        assertTrue(result.log.any { it.contains("контрольная точка не сохранена") })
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
    fun `conditional graph checkpoint resumes from selected successor without replaying prior effects`() = runTest {
        val script = ScriptDefinition(
            id = "conditional-resume-path",
            name = "Conditional resume path",
            steps = listOf(
                ScriptStep.Notification("Before", "already sent", id = "before"),
                ScriptStep.Condition(
                    left = ScriptValue.Num(1.0),
                    operator = "==",
                    right = ScriptValue.Num(1.0),
                    onTrue = emptyList(),
                    onFalse = emptyList(),
                    id = "condition"
                ),
                ScriptStep.Notification("Branch", "true path", id = "true-notify"),
                ScriptStep.Notification("Branch", "false path", id = "false-notify")
            ),
            connectionPorts = mapOf(
                "before" to mapOf("out" to listOf("condition")),
                "condition" to mapOf("true" to listOf("true-notify"), "false" to listOf("false-notify"))
            )
        )
        var branchCheckpoint: ExecutionCheckpoint? = null
        var terminalCheckpoint: ExecutionCheckpoint? = null
        val first = ScriptEngine(
            host,
            checkpointStateListener = { index, variables, completed, secretDerived ->
                val saved = ExecutionCheckpoint(
                    scriptId = script.id,
                    stepIndex = index,
                    variables = variables,
                    completedStepIds = completed,
                    secretDerivedVariables = secretDerived,
                    workflowFingerprint = executionFingerprint(script)
                )
                if ("condition" in completed && "true-notify" !in completed && "false-notify" !in completed) {
                    branchCheckpoint = saved
                }
                if (index == script.steps.size) terminalCheckpoint = saved
            }
        ).execute(script)

        assertEquals(ScriptStatus.COMPLETED, first.status)
        val checkpoint = requireNotNull(branchCheckpoint)
        assertEquals(2, checkpoint.stepIndex)
        assertTrue("before" in checkpoint.completedStepIds)
        assertTrue("condition" in checkpoint.completedStepIds)

        val resumedHost = FakeScriptHost()
        val resumed = ScriptEngine(resumedHost).execute(script, resumeFrom = checkpoint)
        assertEquals(ScriptStatus.COMPLETED, resumed.status)
        assertEquals(listOf("true path"), resumedHost.notifications.map { it.second })

        val terminal = requireNotNull(terminalCheckpoint)
        assertEquals(script.steps.size, terminal.stepIndex)
        val afterTerminal = FakeScriptHost()
        val terminalResume = ScriptEngine(afterTerminal).execute(script, resumeFrom = terminal)
        assertEquals(ScriptStatus.COMPLETED, terminalResume.status)
        assertTrue("A terminal checkpoint must not replay any node", afterTerminal.notifications.isEmpty())
    }

    @Test
    fun `manual conditional resume follows the persisted false successor`() = runTest {
        val script = ScriptDefinition(
            id = "conditional-resume-false",
            name = "Conditional false resume",
            steps = listOf(
                ScriptStep.Condition(
                    left = ScriptValue.Num(1.0), operator = "==", right = ScriptValue.Num(2.0),
                    onTrue = emptyList(), onFalse = emptyList(), id = "condition"
                ),
                ScriptStep.Notification("Branch", "true path", id = "true-notify"),
                ScriptStep.Notification("Branch", "false path", id = "false-notify")
            ),
            connectionPorts = mapOf(
                "condition" to mapOf("true" to listOf("true-notify"), "false" to listOf("false-notify"))
            )
        )
        var checkpoint: ExecutionCheckpoint? = null
        val first = ScriptEngine(
            host,
            checkpointStateListener = { index, variables, completed, secretDerived ->
                if ("condition" in completed && "true-notify" !in completed && "false-notify" !in completed) {
                    checkpoint = ExecutionCheckpoint(
                        scriptId = script.id,
                        stepIndex = index,
                        variables = variables,
                        completedStepIds = completed,
                        secretDerivedVariables = secretDerived,
                        workflowFingerprint = executionFingerprint(script)
                    )
                }
            }
        ).execute(script)
        assertEquals(ScriptStatus.COMPLETED, first.status)
        assertEquals(2, requireNotNull(checkpoint).stepIndex)

        val resumedHost = FakeScriptHost()
        val resumed = ScriptEngine(resumedHost).execute(script, resumeFrom = checkpoint)
        assertEquals(ScriptStatus.COMPLETED, resumed.status)
        assertEquals(listOf("false path"), resumedHost.notifications.map { it.second })
    }

    @Test
    fun `empty conditional terminal branch cannot be resumed from an ambiguous checkpoint`() = runTest {
        val script = ScriptDefinition(
            id = "conditional-empty-terminal",
            name = "Empty terminal branch",
            steps = listOf(
                ScriptStep.Condition(
                    left = ScriptValue.Num(1.0), operator = "==", right = ScriptValue.Num(1.0),
                    onTrue = emptyList(), onFalse = emptyList(), id = "condition"
                ),
                ScriptStep.Notification("Branch", "must not run", id = "notify")
            ),
            connectionPorts = mapOf(
                "condition" to mapOf("true" to emptyList(), "false" to listOf("notify"))
            )
        )
        var checkpoint: ExecutionCheckpoint? = null
        val first = ScriptEngine(
            host,
            checkpointStateListener = { index, variables, completed, secretDerived ->
                checkpoint = ExecutionCheckpoint(
                    scriptId = script.id,
                    stepIndex = index,
                    variables = variables,
                    completedStepIds = completed,
                    secretDerivedVariables = secretDerived,
                    workflowFingerprint = executionFingerprint(script)
                )
            }
        ).execute(script)
        assertEquals(ScriptStatus.COMPLETED, first.status)
        val saved = requireNotNull(checkpoint)
        assertEquals(0, saved.stepIndex)
        val resumedHost = FakeScriptHost()
        val resumed = ScriptEngine(resumedHost).execute(script, resumeFrom = saved)
        assertEquals(ScriptStatus.FAILED, resumed.status)
        assertEquals("UNSAFE_CONDITIONAL_GRAPH_RESUME", resumed.error)
        assertTrue(resumedHost.notifications.isEmpty())
    }

    @Test
    fun `legacy conditional graph checkpoint fails closed when its program counter is ambiguous`() = runTest {
        val script = ScriptDefinition(
            id = "conditional-resume-legacy",
            name = "Legacy conditional resume",
            steps = listOf(
                ScriptStep.Condition(
                    left = ScriptValue.Num(1.0),
                    operator = "==",
                    right = ScriptValue.Num(1.0),
                    onTrue = emptyList(),
                    onFalse = emptyList(),
                    id = "condition"
                ),
                ScriptStep.Notification("Resume", "must not replay", id = "notify")
            ),
            connectionPorts = mapOf(
                "condition" to mapOf("true" to listOf("notify"), "false" to emptyList())
            )
        )
        val legacyCheckpoint = ExecutionCheckpoint(
            scriptId = script.id,
            stepIndex = 0,
            completedStepIds = setOf("condition"),
            workflowFingerprint = executionFingerprint(script)
        )
        val result = ScriptEngine(host).execute(script, resumeFrom = legacyCheckpoint)
        assertEquals(ScriptStatus.FAILED, result.status)
        assertEquals("UNSAFE_CONDITIONAL_GRAPH_RESUME", result.error)
        assertTrue(host.notifications.isEmpty())
    }

    @Test
    fun `manual condition graph follows true port only`() = runTest {
        val script = ScriptDefinition(
            id = "manual-condition-true",
            name = "Manual condition true route",
            steps = listOf(
                ScriptStep.SetVariable("score", ScriptValue.Num(50.0), id = "score"),
                ScriptStep.Condition(
                    left = ScriptValue.Str("{{score}}"),
                    operator = ">=",
                    right = ScriptValue.Num(30.0),
                    onTrue = emptyList(),
                    onFalse = emptyList(),
                    id = "condition"
                ),
                ScriptStep.Notification("Route", "true branch", id = "true-notify"),
                ScriptStep.Notification("Route", "false branch", id = "false-notify")
            ),
            connectionPorts = mapOf(
                "score" to mapOf("out" to listOf("condition")),
                "condition" to mapOf("true" to listOf("true-notify"), "false" to listOf("false-notify")),
                "true-notify" to mapOf("out" to emptyList()),
                "false-notify" to mapOf("out" to emptyList())
            ),
        )
        val result = ScriptEngine(host).execute(script)
        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertEquals(listOf("true branch"), host.notifications.map { it.second })
    }

    @Test
    fun `manual condition graph follows false port only`() = runTest {
        val script = ScriptDefinition(
            id = "manual-condition-false",
            name = "Manual condition false route",
            steps = listOf(
                ScriptStep.Condition(
                    left = ScriptValue.Num(1.0),
                    operator = "==",
                    right = ScriptValue.Num(2.0),
                    onTrue = emptyList(),
                    onFalse = emptyList(),
                    id = "condition"
                ),
                ScriptStep.Notification("Route", "true branch", id = "true-notify"),
                ScriptStep.Notification("Route", "false branch", id = "false-notify")
            ),
            connectionPorts = mapOf(
                "condition" to mapOf("true" to listOf("true-notify"), "false" to listOf("false-notify"))
            )
        )
        val result = ScriptEngine(host).execute(script)
        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertEquals(listOf("false branch"), host.notifications.map { it.second })
    }

    @Test
    fun `manual condition graph rejects unreachable nodes before side effects`() = runTest {
        val script = ScriptDefinition(
            id = "manual-condition-orphan",
            name = "Manual graph with orphan",
            steps = listOf(
                ScriptStep.Condition(
                    left = ScriptValue.Num(1.0), operator = "==", right = ScriptValue.Num(1.0),
                    onTrue = emptyList(), onFalse = emptyList(), id = "condition"
                ),
                ScriptStep.Notification("Route", "reachable", id = "reachable"),
                ScriptStep.Notification("Route", "orphan must not run", id = "orphan")
            ),
            connectionPorts = mapOf(
                "condition" to mapOf("true" to listOf("reachable"), "false" to emptyList())
            )
        )
        val result = ScriptEngine(host).execute(script)
        assertEquals(ScriptStatus.FAILED, result.status)
        assertTrue("Unreachable graph nodes must fail preflight before side effects", host.notifications.isEmpty())
    }

    @Test
    fun `manual condition graph rejects cycles before side effects`() = runTest {
        val script = ScriptDefinition(
            id = "manual-condition-cycle",
            name = "Manual condition cycle",
            steps = listOf(
                ScriptStep.Condition(
                    left = ScriptValue.Num(1.0), operator = "==", right = ScriptValue.Num(1.0),
                    onTrue = emptyList(), onFalse = emptyList(), id = "condition"
                ),
                ScriptStep.Notification("Route", "must not run", id = "notify")
            ),
            connectionPorts = mapOf(
                "condition" to mapOf("true" to listOf("notify"), "false" to emptyList()),
                "notify" to mapOf("out" to listOf("condition"))
            )
        )
        val result = ScriptEngine(host).execute(script)
        assertEquals(ScriptStatus.FAILED, result.status)
        assertTrue(host.notifications.isEmpty())
    }

    @Test
    fun `manual condition graph rejects multiple targets before side effects`() = runTest {
        val script = ScriptDefinition(
            id = "manual-condition-fanout",
            name = "Manual condition fanout",
            steps = listOf(
                ScriptStep.Condition(
                    left = ScriptValue.Num(1.0), operator = "==", right = ScriptValue.Num(1.0),
                    onTrue = emptyList(), onFalse = emptyList(), id = "condition"
                ),
                ScriptStep.Notification("Route", "first", id = "first"),
                ScriptStep.Notification("Route", "second", id = "second"),
                ScriptStep.Notification("Route", "false", id = "false")
            ),
            connectionPorts = mapOf(
                "condition" to mapOf(
                    "true" to listOf("first", "second"),
                    "false" to listOf("false")
                )
            )
        )
        val result = ScriptEngine(host).execute(script)
        assertEquals(ScriptStatus.FAILED, result.status)
        assertTrue("Malformed graph must be rejected before notifications", host.notifications.isEmpty())
    }

    @Test
    fun `manual condition graph rejects branch joins before side effects`() = runTest {
        val script = ScriptDefinition(
            id = "manual-condition-join",
            name = "Manual condition join",
            steps = listOf(
                ScriptStep.Condition(
                    left = ScriptValue.Num(1.0), operator = "==", right = ScriptValue.Num(1.0),
                    onTrue = emptyList(), onFalse = emptyList(), id = "condition"
                ),
                ScriptStep.Notification("Route", "shared node", id = "shared")
            ),
            connectionPorts = mapOf(
                "condition" to mapOf("true" to listOf("shared"), "false" to listOf("shared"))
            )
        )
        val result = ScriptEngine(host).execute(script)
        assertEquals(ScriptStatus.FAILED, result.status)
        assertTrue("Ambiguous join must be rejected before notifications", host.notifications.isEmpty())
    }

    @Test
    fun `manual graph with structured control fails before any side effect`() = runTest {
        val script = ScriptDefinition(
            id = "manual-structured-guard",
            name = "Manual graph with condition",
            steps = listOf(
                ScriptStep.Notification("Test", "must not run", id = "notify-before-guard"),
                ScriptStep.Condition(
                    left = ScriptValue.Num(1.0),
                    operator = "==",
                    right = ScriptValue.Num(1.0),
                    onTrue = emptyList(),
                    onFalse = emptyList(),
                    id = "structured-condition"
                )
            ),
            connections = mapOf("notify-before-guard" to listOf("structured-condition"))
        )

        val result = ScriptEngine(host).execute(script)

        assertEquals(ScriptStatus.FAILED, result.status)
        assertEquals("UNSUPPORTED_STRUCTURED_GRAPH", result.error)
        assertTrue("A rejected graph must fail closed before host side effects", host.notifications.isEmpty())
    }

    @Test
    fun `string condition operators compare text without numeric coercion`() {
        assertTrue(compareScriptValues(ScriptValue.Str("order-12345-ready"), "contains", ScriptValue.Str("123")))
        assertTrue(compareScriptValues(ScriptValue.Str("order-12345-ready"), "!contains", ScriptValue.Str("blocked")))
        assertTrue(compareScriptValues(ScriptValue.Str("order-12345-ready"), "startsWith", ScriptValue.Str("order-")))
        assertTrue(compareScriptValues(ScriptValue.Str("order-12345-ready"), "endsWith", ScriptValue.Str("-ready")))
        assertFalse(compareScriptValues(ScriptValue.Str("12345"), "contains", ScriptValue.Str("9")))
        assertTrue(compareScriptValues(ScriptValue.Str("12345"), "contains", ScriptValue.Str("23")))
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
    fun `http rejects unsafe sensitive headers before sending request`() = runTest {
        val script = ScriptDefinition(
            id = "unsafe-header",
            name = "Unsafe header",
            steps = listOf(
                ScriptStep.HttpRequest(
                    method = "GET",
                    url = "https://example.com/api",
                    headers = mapOf("Authorization" to "Bearer hardcoded-token"),
                    id = "unsafe-header-step"
                )
            )
        )

        val result = ScriptEngine(host).execute(script)

        assertEquals(ScriptStatus.FAILED, result.status)
        assertTrue(host.httpCalls.isEmpty())
        assertTrue(result.error.orEmpty().contains("Unsafe sensitive HTTP header"))
    }

    @Test
    fun `missing secret in sensitive HTTP header fails before network request`() = runTest {
        val script = ScriptDefinition(
            id = "missing-auth-secret",
            name = "Missing auth secret",
            steps = listOf(ScriptStep.HttpRequest(
                method = "GET",
                url = "https://example.com/api",
                headers = mapOf("Authorization" to "Bearer {{secret:MISSING_API_TOKEN}}"),
                id = "missing-auth-secret-step"
            ))
        )

        val result = ScriptEngine(host).execute(script)

        assertEquals(ScriptStatus.FAILED, result.status)
        assertTrue(result.error.orEmpty().contains("MISSING_API_TOKEN"))
        assertTrue(host.httpCalls.isEmpty())
    }

    @Test
    fun `sensitive headers require secret or secret-derived variable placeholders`() = runTest {
        val literalCustomKey = ScriptDefinition(
            id = "literal-custom-key",
            name = "Literal custom key",
            steps = listOf(ScriptStep.HttpRequest(
                method = "GET",
                url = "https://example.com/api",
                headers = mapOf("X-Account-Key" to "hardcoded-token"),
                id = "literal-custom-key-step"
            ))
        )
        val blocked = ScriptEngine(host).execute(literalCustomKey)
        assertEquals(ScriptStatus.FAILED, blocked.status)
        assertTrue(host.httpCalls.isEmpty())

        val variableButUntrusted = literalCustomKey.copy(
            id = "variable-custom-key",
            steps = listOf(
                ScriptStep.SetVariable("credential", ScriptValue.Str("hardcoded-token"), id = "set-credential"),
                ScriptStep.HttpRequest(
                    method = "GET",
                    url = "https://example.com/api",
                    headers = mapOf("X-Account-Key" to "{{credential}}"),
                    id = "variable-custom-key-step"
                )
            )
        )
        val variableBlocked = ScriptEngine(host).execute(variableButUntrusted)
        assertEquals(ScriptStatus.FAILED, variableBlocked.status)
        assertTrue(host.httpCalls.isEmpty())

        AppSecrets.put("TEST_API_KEY", "encrypted-secret-value")
        val protected = ScriptDefinition(
            id = "secret-custom-key",
            name = "Secret custom key",
            steps = listOf(ScriptStep.HttpRequest(
                method = "GET",
                url = "https://example.com/api",
                headers = mapOf("X-Account-Key" to "{{secret:TEST_API_KEY}}"),
                id = "secret-custom-key-step"
            ))
        )
        val allowed = ScriptEngine(host).execute(protected)
        assertEquals(ScriptStatus.COMPLETED, allowed.status)
        assertEquals("encrypted-secret-value", host.httpCalls.single().headers["X-Account-Key"])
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
    fun `unknown secret fails closed without sending a notification`() = runTest {
        val script = ScriptDefinition(
            id = "s1", name = "Нет секрета",
            steps = listOf(ScriptStep.Notification("T", "token={{secret:MISSING}}", id = "n1"))
        )

        val result = ScriptEngine(host).execute(script)

        assertEquals(ScriptStatus.FAILED, result.status)
        assertTrue(result.error.orEmpty().contains("MISSING"))
        assertTrue(result.error.orEmpty().contains("не задан"))
        assertTrue(host.notifications.isEmpty())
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
    fun `repeated loop executes nested condition body on every iteration`() = runTest {
        val script = ScriptDefinition(
            id = "loop-nested-condition",
            name = "Loop with nested condition",
            steps = listOf(
                ScriptStep.Loop(
                    count = 3,
                    body = listOf(
                        ScriptStep.Condition(
                            left = ScriptValue.Num(1.0),
                            operator = "==",
                            right = ScriptValue.Num(1.0),
                            onTrue = listOf(
                                ScriptStep.Notification("iteration", "still runs", id = "repeated-notification")
                            ),
                            onFalse = emptyList(),
                            id = "repeated-condition"
                        )
                    ),
                    id = "repeated-loop"
                )
            )
        )

        val result = ScriptEngine(host).execute(script)

        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertEquals("Nested branch steps inside repeated loop bodies must run every iteration", 3, host.notifications.size)
    }

    @Test
    fun `resume inside unfinished loop fails closed before repeating side effects`() = runTest {
        val script = ScriptDefinition(
            id = "unsafe-loop-resume",
            name = "Unsafe loop resume",
            steps = listOf(
                ScriptStep.Loop(
                    count = 3,
                    body = listOf(
                        ScriptStep.Notification("iteration", "publish", id = "loop-side-effect")
                    ),
                    id = "loop-to-resume"
                )
            )
        )
        val checkpoint = ExecutionCheckpoint(
            scriptId = script.id,
            stepIndex = 0,
            variables = emptyMap(),
            completedStepIds = emptySet(),
            secretDerivedVariables = emptySet(),
            workflowFingerprint = executionFingerprint(script)
        )

        val result = ScriptEngine(host).execute(script, resumeFrom = checkpoint)

        assertEquals(ScriptStatus.FAILED, result.status)
        assertEquals("UNSAFE_CONTROL_FLOW_RESUME", result.error)
        assertTrue(host.notifications.isEmpty(), "An ambiguous loop checkpoint must never replay external side effects")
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
    fun `nested side effect is checkpointed before cancellation is observed`() = runTest {
        val script = ScriptDefinition(
            id = "nested-cancel-resume",
            name = "Nested cancel resume",
            steps = listOf(
                ScriptStep.Condition(
                    left = ScriptValue.Num(1.0),
                    operator = "==",
                    right = ScriptValue.Num(1.0),
                    onTrue = listOf(ScriptStep.Notification("Test", "send once", id = "nested-notification")),
                    onFalse = emptyList(),
                    id = "condition"
                )
            )
        )
        var checkpoint: ExecutionCheckpoint? = null
        val first = ScriptEngine(
            host,
            isCancelled = { host.notifications.isNotEmpty() },
            checkpointStateListener = { index, variables, completed, secretDerived ->
                checkpoint = ExecutionCheckpoint(
                    scriptId = script.id,
                    stepIndex = index,
                    variables = variables,
                    completedStepIds = completed,
                    secretDerivedVariables = secretDerived,
                    workflowFingerprint = executionFingerprint(script)
                )
            }
        ).execute(script)

        assertEquals(ScriptStatus.CANCELLED, first.status)
        assertEquals(1, host.notifications.size)
        assertTrue(checkpoint?.completedStepIds?.contains("nested-notification") == true)

        val resumed = ScriptEngine(host).execute(script, resumeFrom = checkpoint)
        assertEquals(ScriptStatus.COMPLETED, resumed.status)
        assertEquals("A successfully returned nested side effect must not replay after resume", 1, host.notifications.size)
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
            workflowFingerprint = executionFingerprint(script)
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


    @Test
    fun `concurrent calls on one engine keep execution state isolated`() = runTest {
        val engine = ScriptEngine(host)
        val firstScript = ScriptDefinition(
            id = "concurrent-first",
            name = "First concurrent workflow",
            steps = listOf(
                ScriptStep.Log("first-start", id = "first-start"),
                ScriptStep.Delay(25L, id = "first-wait"),
                ScriptStep.Log("first-end", id = "first-end")
            )
        )
        val secondScript = ScriptDefinition(
            id = "concurrent-second",
            name = "Second concurrent workflow",
            steps = listOf(ScriptStep.Log("second-only", id = "second-only"))
        )

        val results = listOf(
            async { engine.execute(firstScript) },
            async { engine.execute(secondScript) }
        ).awaitAll()

        assertTrue(results.all { it.status == ScriptStatus.COMPLETED })
        assertTrue("First run must retain its own start log", results[0].log.any { it.contains("first-start") })
        assertTrue("First run must retain its own completion log", results[0].log.any { it.contains("first-end") })
        assertTrue("Second run must retain its own log", results[1].log.any { it.contains("second-only") })
        assertFalse("First result must not contain the second run's state", results[0].log.any { it.contains("second-only") })
    }

}