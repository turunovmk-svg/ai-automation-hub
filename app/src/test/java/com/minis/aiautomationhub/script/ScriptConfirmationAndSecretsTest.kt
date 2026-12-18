package com.minis.aiautomationhub.script

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Тесты шага user-confirmation (foreground/background) и AppSecrets.
 */
class ScriptConfirmationAndSecretsTest {

    @Before
    fun setup() {
        AppSecrets.names().forEach { AppSecrets.delete(it) }
    }

    @Test
    fun `background without handler pauses with WAITING_CONFIRMATION`() = runTest {
        val script = ScriptDefinition(
            id = "s1", name = "Фон",
            steps = listOf(
                ScriptStep.Log("шаг 1", id = "l1"),
                ScriptStep.UserConfirmation(
                    prompt = "Удалить файл?",
                    onConfirm = listOf(ScriptStep.Log("удалено", id = "l2")),
                    onCancel = emptyList(),
                    id = "u1"
                ),
                ScriptStep.Log("шаг 3", id = "l3")
            )
        )
        val result = ScriptEngine(FakeHost()).execute(script)
        assertEquals(ScriptStatus.WAITING_CONFIRMATION, result.status)
        assertEquals("Удалить файл?", result.error)
        // Шаг 3 не выполняется — сценарий приостановлен, а не провален
        assertFalse(result.log.contains("шаг 3"))
    }

    @Test
    fun `background pause saves checkpoint before confirmation step`() = runTest {
        val checkpoints = mutableListOf<Pair<Int, Map<String, ScriptValue>>>()
        val script = ScriptDefinition(
            id = "s1", name = "Фон чекпоинт",
            steps = listOf(
                ScriptStep.Log("1", id = "l1"),
                ScriptStep.UserConfirmation("?", emptyList(), emptyList(), id = "u1")
            )
        )
        ScriptEngine(
            FakeHost(),
            checkpointListener = { idx, vars, _ -> checkpoints.add(idx to vars) }
        ).execute(script)
        // Чекпоинт сохранён на индексе 1 (сам шаг подтверждения)
        assertTrue(checkpoints.any { it.first == 1 })
    }

    @Test
    fun `resume with approved handler does not re-ask and executes confirm branch`() = runTest {
        val script = ScriptDefinition(
            id = "s1", name = "Resume approve",
            steps = listOf(
                ScriptStep.Log("1", id = "l1"),
                ScriptStep.UserConfirmation(
                    prompt = "Удалить?",
                    onConfirm = listOf(ScriptStep.Log("удалено", id = "l2")),
                    onCancel = emptyList(),
                    id = "u1"
                ),
                ScriptStep.Log("3", id = "l3")
            )
        )
        // Resume с чекпоинта на индексе 1 — шаг 1 не повторяется
        val checkpoint = ExecutionCheckpoint("s1", stepIndex = 1, variables = emptyMap(), workflowFingerprint = workflowFingerprint(script))
        val result = ScriptEngine(FakeHost(), confirmationHandler = { _, _ -> true })
            .execute(script, resumeFrom = checkpoint)
        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertFalse(result.log.contains("1")) // шаг 1 пропущен
        assertTrue(result.log.contains("удалено")) // onConfirm выполнен
        assertTrue(result.log.contains("3")) // продолжение после подтверждения
    }

    @Test
    fun `resume with rejected handler executes cancel branch`() = runTest {
        val script = ScriptDefinition(
            id = "s1", name = "Resume reject",
            steps = listOf(
                ScriptStep.UserConfirmation(
                    prompt = "Удалить?",
                    onConfirm = listOf(ScriptStep.Log("удалено", id = "l2")),
                    onCancel = listOf(ScriptStep.Log("отменено", id = "l3")),
                    id = "u1"
                )
            )
        )
        val result = ScriptEngine(FakeHost(), confirmationHandler = { _, _ -> false }).execute(script)
        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertTrue(result.log.contains("отменено"))
        assertFalse(result.log.contains("удалено"))
    }

    @Test
    fun `pending confirmation model is idempotent by null decision`() {
        val pending = PendingConfirmation(
            id = "p1",
            scriptId = "s1",
            prompt = "ok?",
            createdAt = "2026-12-07 10:00:00",
            confirmed = null
        )
        assertNull(pending.confirmed)
        val decided = pending.copy(confirmed = true)
        assertTrue(decided.confirmed == true)
        // Повторное решение другого подтверждения не затрагивает это
        assertFalse(decided.id == "p2")
    }

    // --- AppSecrets контракт ---

    @Test
    fun `app secrets put get delete`() {
        AppSecrets.put("TOKEN", "abc")
        assertTrue(AppSecrets.has("TOKEN"))
        assertEquals("abc", AppSecrets.get("TOKEN"))
        assertTrue(AppSecrets.names().contains("TOKEN"))
        AppSecrets.delete("TOKEN")
        assertFalse(AppSecrets.has("TOKEN"))
        assertNull(AppSecrets.get("TOKEN"))
    }

    @Test
    fun `app secrets can be replaced by persistent store`() {
        AppSecrets.put("K", "old")
        val persistent = InMemorySecretStore(mapOf("K" to "new"))
        AppSecrets.init(persistent)
        assertEquals("new", AppSecrets.get("K"))
        AppSecrets.init(InMemorySecretStore()) // сброс для остальных тестов
    }

    @Test
    fun `corrupted secret fails step instead of silent empty substitution`() = runTest {
        val script = ScriptDefinition(
            id = "s1", name = "Повреждённый секрет",
            steps = listOf(ScriptStep.HttpRequest(
                method = "GET",
                url = "https://x.com/{{secret:BROKEN}}",
                id = "h1"
            ))
        )
        val result = ScriptEngine(FakeHost(corrupted = setOf("BROKEN"))).execute(script)
        assertEquals(ScriptStatus.FAILED, result.status)
        assertTrue(result.error?.contains("повреждён", ignoreCase = true) == true)
    }

    @Test
    fun `missing secret still substitutes empty (not corrupted)`() = runTest {
        val script = ScriptDefinition(
            id = "s1", name = "Нет секрета",
            steps = listOf(ScriptStep.HttpRequest(
                method = "GET",
                url = "https://x.com/{{secret:NOT_SET}}",
                id = "h1"
            ))
        )
        val host = FakeHost()
        val result = ScriptEngine(host).execute(script)
        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertEquals("https://x.com/", host.httpCalls.first().url)
    }

    @Test
    fun `X publishing requires confirmation before host side effect`() = runTest {
        val host = FakeHost()
        val script = ScriptDefinition(
            id = "x-confirm",
            name = "Confirm X post",
            steps = listOf(ScriptStep.XPublishText("Hello from workflow", id = "x-post"))
        )
        val waiting = ScriptEngine(host).execute(script)
        assertEquals(ScriptStatus.WAITING_CONFIRMATION, waiting.status)
        assertTrue(host.publishedXPosts.isEmpty())

        val approved = ScriptEngine(host, confirmationHandler = { _, _ -> true }).execute(script)
        assertEquals(ScriptStatus.COMPLETED, approved.status)
        assertEquals(listOf("Hello from workflow"), host.publishedXPosts)
    }

    @Test
    fun `HTTP POST requires approval before sending and hides request content`() = runTest {
        val host = FakeHost()
        val script = ScriptDefinition(
            id = "http-post-confirm",
            name = "Confirm HTTP write",
            steps = listOf(
                ScriptStep.HttpRequest(
                    method = "POST",
                    url = "https://example.com/api",
                    body = "PRIVATE_REQUEST_BODY",
                    headers = mapOf("X-Private" to "PRIVATE_HEADER_VALUE"),
                    id = "http-post"
                )
            )
        )

        val waiting = ScriptEngine(host).execute(script)
        assertEquals(ScriptStatus.WAITING_CONFIRMATION, waiting.status)
        assertTrue(host.httpCalls.isEmpty())
        assertTrue(waiting.error.orEmpty().contains("POST"))
        assertTrue(waiting.error.orEmpty().contains("https://example.com"))
        assertFalse(waiting.error.orEmpty().contains("/api"))
        assertFalse(waiting.error.orEmpty().contains("PRIVATE_REQUEST_BODY"))
        assertFalse(waiting.error.orEmpty().contains("PRIVATE_HEADER_VALUE"))

        val approved = ScriptEngine(host, confirmationHandler = { _, prompt ->
            assertTrue(prompt.contains("POST"))
            assertFalse(prompt.contains("PRIVATE_REQUEST_BODY"))
            assertFalse(prompt.contains("PRIVATE_HEADER_VALUE"))
            true
        }).execute(script)
        assertEquals(ScriptStatus.COMPLETED, approved.status)
        assertEquals(1, host.httpCalls.size)
    }

    @Test
    fun `external URL navigation pauses and shows origin only`() = runTest {
        val host = FakeHost()
        val script = ScriptDefinition(
            id = "open-url-confirm",
            name = "Confirm external navigation",
            steps = listOf(
                ScriptStep.OpenUrl(
                    "https://example.com/private/path?token=PRIVATE_TOKEN",
                    id = "open-url"
                )
            )
        )

        val waiting = ScriptEngine(host).execute(script)

        assertEquals(ScriptStatus.WAITING_CONFIRMATION, waiting.status)
        assertTrue(host.openUrlCalls.isEmpty())
        assertTrue(waiting.error.orEmpty().contains("https://example.com"))
        assertFalse(waiting.error.orEmpty().contains("private/path"))
        assertFalse(waiting.error.orEmpty().contains("PRIVATE_TOKEN"))
    }

    @Test
    fun `mutating Android action cannot bypass approval with false flag`() = runTest {
        val script = ScriptDefinition(
            id = "android-no-bypass",
            name = "Android approval",
            steps = listOf(
                ScriptStep.AndroidAppAction(
                    operation = AndroidActionOperation.SET_TEXT_BY_VIEW_ID,
                    targetPackage = "com.example.app",
                    selector = "message",
                    value = "PRIVATE_INPUT_VALUE",
                    requireConfirmation = false,
                    id = "android-input"
                )
            )
        )

        val waiting = ScriptEngine(FakeHost()).execute(script)

        assertEquals(ScriptStatus.WAITING_CONFIRMATION, waiting.status)
        assertTrue(waiting.error.orEmpty().contains("set-text-by-view-id"))
        assertFalse(waiting.error.orEmpty().contains("PRIVATE_INPUT_VALUE"))
    }

    @Test
    fun `X publishing rejects secret-derived variables before confirmation`() = runTest {
        AppSecrets.put("API_KEY", "secret123")
        val script = ScriptDefinition(
            id = "x-secret-post",
            name = "Secret must not be published",
            steps = listOf(
                ScriptStep.SetVariable("api", ScriptValue.Str("{{secret:API_KEY}}"), id = "set-secret"),
                ScriptStep.XPublishText("Value: {{api}}", id = "x-post")
            )
        )
        val result = ScriptEngine(FakeHost(), confirmationHandler = { _, _ -> true }).execute(script)
        assertEquals(ScriptStatus.FAILED, result.status)
        assertTrue(result.error.orEmpty().contains("secret-derived"))
    }


    @Test
    fun `resuming approval does not auto approve a later confirmation`() = runTest {
        val host = FakeHost()
        val script = ScriptDefinition(
            id = "two-confirmations",
            name = "Two independent approvals",
            steps = listOf(
                ScriptStep.UserConfirmation(
                    prompt = "Approve first action",
                    onConfirm = listOf(ScriptStep.Log("first approved", id = "first-effect")),
                    onCancel = emptyList(),
                    id = "first-confirmation"
                ),
                ScriptStep.UserConfirmation(
                    prompt = "Approve second action",
                    onConfirm = listOf(ScriptStep.Log("second approved", id = "second-effect")),
                    onCancel = emptyList(),
                    id = "second-confirmation"
                )
            )
        )

        val paused = ScriptEngine(host).execute(script)
        assertEquals(ScriptStatus.WAITING_CONFIRMATION, paused.status)
        assertEquals("first-confirmation", paused.confirmationStepId)

        // Simulate approving only the pending first confirmation. The second one must
        // pause again rather than inheriting the first approval.
        val checkpoint = ExecutionCheckpoint(
            scriptId = script.id,
            stepIndex = 0,
            variables = emptyMap(),
            completedStepIds = emptySet(),
            workflowFingerprint = workflowFingerprint(script)
        )
        val resumed = ScriptEngine(
            host,
            confirmationHandler = { stepId, prompt ->
                if (stepId == "first-confirmation") true
                else throw ConfirmationRequiredException(prompt, stepId)
            }
        ).execute(script, resumeFrom = checkpoint)

        assertEquals(ScriptStatus.WAITING_CONFIRMATION, resumed.status)
        assertEquals("second-confirmation", resumed.confirmationStepId)
        assertEquals("Approve second action", resumed.error)
    }

    @Test
    fun `engine rejects checkpoints for another workflow or invalid position`() = runTest {
        val script = ScriptDefinition(
            id = "checkpoint-target",
            name = "Checkpoint target",
            steps = listOf(ScriptStep.Log("must not be skipped", id = "first"))
        )
        val foreign = ExecutionCheckpoint(
            scriptId = "different-workflow",
            stepIndex = 0,
            variables = emptyMap(),
            completedStepIds = emptySet(),
            workflowFingerprint = workflowFingerprint(script)
        )
        val foreignResult = ScriptEngine(FakeHost()).execute(script, resumeFrom = foreign)
        assertEquals(ScriptStatus.FAILED, foreignResult.status)
        assertEquals("INVALID_RESUME_CHECKPOINT", foreignResult.error)

        val invalidPosition = ExecutionCheckpoint(
            scriptId = script.id,
            stepIndex = 99,
            variables = emptyMap(),
            completedStepIds = emptySet(),
            workflowFingerprint = workflowFingerprint(script)
        )
        val positionResult = ScriptEngine(FakeHost()).execute(script, resumeFrom = invalidPosition)
        assertEquals(ScriptStatus.FAILED, positionResult.status)
        assertEquals("INVALID_RESUME_CHECKPOINT", positionResult.error)

        val unknownCompletedStep = ExecutionCheckpoint(
            scriptId = script.id,
            stepIndex = 0,
            variables = emptyMap(),
            completedStepIds = setOf("not-a-step-in-this-workflow"),
            workflowFingerprint = workflowFingerprint(script)
        )
        val unknownStepResult = ScriptEngine(FakeHost()).execute(script, resumeFrom = unknownCompletedStep)
        assertEquals(ScriptStatus.FAILED, unknownStepResult.status)
        assertEquals("INVALID_RESUME_CHECKPOINT", unknownStepResult.error)

        val incomplete = ModelGson.gson.fromJson(
            """{"scriptId":"${script.id}","stepIndex":0,"workflowFingerprint":"${workflowFingerprint(script)}"}""",
            ExecutionCheckpoint::class.java
        )
        // Чекпоинт без поля variables — валидное состояние (пустые переменные).
        // Десериализация не должна вызывать NPE, и выполнение должно продолжиться.
        val incompleteResult = ScriptEngine(FakeHost()).execute(script, resumeFrom = incomplete)
        assertEquals(ScriptStatus.COMPLETED, incompleteResult.status)
    }

    @Test
    fun `engine resolves secrets through host not directly`() = runTest {
        AppSecrets.put("API_KEY", "secret123")
        val host = FakeHost()
        val script = ScriptDefinition(
            id = "s1", name = "Секрет",
            steps = listOf(ScriptStep.HttpRequest(
                method = "GET",
                url = "https://x.com/{{secret:API_KEY}}",
                id = "h1"
            ))
        )
        ScriptEngine(host).execute(script)
        assertEquals("https://x.com/secret123", host.httpCalls.first().url)
    }

    @Test
    fun `engine handles incomplete checkpoint missing variables without NPE`() = runTest {
        val script = ScriptDefinition(
            id = "s1", name = "Тест",
            steps = listOf(ScriptStep.Log("шаг", id = "l1"))
        )
        // Чекпоинт без поля variables — должен десериализоваться без NPE.
        // Пустые переменные — валидное состояние (сценарий начинается без переменных).
        val incomplete = ModelGson.gson.fromJson(
            """{"scriptId":"${script.id}","stepIndex":0,"workflowFingerprint":"${workflowFingerprint(script)}"}""",
            ExecutionCheckpoint::class.java
        )
        assertNotNull(incomplete)
        assertTrue(incomplete.variables.isEmpty())
        assertTrue(incomplete.completedStepIds.isEmpty())
        val result = ScriptEngine(FakeHost()).execute(script, resumeFrom = incomplete)
        assertEquals(ScriptStatus.COMPLETED, result.status)
    }

    @Test
    fun `mutating browser action in background pauses for confirmation`() = runTest {
        // Мутирующее действие без confirmationHandler не выполняется скрытно — сценарий приостанавливается.
        // Координатор браузера зарегистрирован (есть origin), но обработчика подтверждения нет.
        val owner = Any()
        BrowserAutomationCoordinator.register(
            ownerToken = owner,
            currentOrigin = { "https://example.com" }
        ) { _ -> BrowserActionResult(true, "ok") }
        try {
            val script = ScriptDefinition(
                id = "s1", name = "Браузерный мутатор",
                steps = listOf(
                    ScriptStep.Log("до", id = "l1"),
                    ScriptStep.BrowserAction(
                        operation = BrowserOperation.FILL,
                        selector = "input[name=login]",
                        value = "user",
                        id = "b1"
                    ),
                    ScriptStep.Log("после", id = "l2")
                )
            )
            val result = ScriptEngine(FakeHost()).execute(script)
            assertEquals(ScriptStatus.WAITING_CONFIRMATION, result.status)
            assertTrue(result.confirmationStepId == "b1")
            // Шаг после действия не выполнен — приостановка, а не провал
            assertFalse(result.log.contains("после"))
        } finally {
            BrowserAutomationCoordinator.unregister(owner)
        }
    }

    @Test
    fun `read-text browser action in background does not require confirmation`() = runTest {
        // Не-мутирующее чтение страницы выполняется без явного подтверждения пользователя.
        val script = ScriptDefinition(
            id = "s2", name = "Чтение страницы",
            steps = listOf(
                ScriptStep.BrowserAction(
                    operation = BrowserOperation.READ_TEXT,
                    selector = "body",
                    storeAs = "pageText",
                    id = "b2"
                ),
                ScriptStep.Log("прочитано", id = "l3")
            )
        )
        val result = ScriptEngine(FakeHost()).execute(script)
        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertTrue(result.log.contains("прочитано"))
    }

    private class FakeHost(
        val corrupted: Set<String> = emptySet()
    ) : ScriptHost {
        val httpCalls = mutableListOf<HttpRequestSpec>()
        val openUrlCalls = mutableListOf<String>()
        val publishedXPosts = mutableListOf<String>()
        override fun postNotification(title: String, message: String) = HostResult(true, "ok")
        override fun launchApp(packageName: String) = HostResult(true, "ok")
        override fun openUrl(url: String) = HostResult(true, "ok").also { openUrlCalls.add(url) }
        override fun executeHttp(request: HttpRequestSpec) =
            HttpResult(true, 200, "{}").also { httpCalls.add(request) }
        override suspend fun publishXText(text: String) = HostResult(true, "published").also { publishedXPosts.add(text) }
        override fun resolveSecret(name: String) = AppSecrets.get(name)
        override fun isSecretCorrupted(name: String) = name in corrupted
        override suspend fun executeBrowser(request: BrowserActionRequest): BrowserActionResult =
            BrowserActionResult(true, "browser-ok")
    }
}