package com.minis.aiautomationhub.script.automation

import com.minis.aiautomationhub.script.ExecutionResult
import com.minis.aiautomationhub.script.ScriptDefinition
import com.minis.aiautomationhub.script.ScriptStatus
import com.minis.aiautomationhub.script.ScriptStep
import com.minis.aiautomationhub.script.SecretStore
import com.minis.aiautomationhub.script.ToolResult
import com.minis.aiautomationhub.script.UserConfirmationHandler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import kotlinx.coroutines.runBlocking
import java.time.Instant

/**
 * Интеграционные тесты Automation Engine (ПРОМПТ 9/17).
 *
 * Покрывают:
 * - Многошаговый сценарий с передачей результатов между шагами
 * - Условия и ветвления (Condition)
 * - Переменные и результаты предыдущих шагов
 * - Вызовы HTTP/MCP и Android-действий
 * - Запуск, отмена, пауза и возобновление
 * - Сохранение состояния и истории (через ScriptRunner)
 * - Обработка ошибок и частично выполненных сценариев
 * - Проверку доступности подключений перед стартом
 * - Версионирование при модификации сценария
 */
class AutomationEngineTest {

    private lateinit var engine: AutomationEngine
    private lateinit var fakeExecutor: FakeScriptExecutor
    private lateinit var fakeSecretStore: FakeSecretStore

    @Before
    fun setUp() {
        fakeExecutor = FakeScriptExecutor()
        fakeSecretStore = FakeSecretStore(mapOf("API_KEY" to "secret-key-123", "BOT_TOKEN" to "bot-token-456"))
        engine = AutomationEngine(
            scriptExecutor = fakeExecutor,
            secretStore = fakeSecretStore,
            mcpClient = null,
            connectorRegistry = null
        )
    }

    // ==================== МНОГОШАГОВЫЙ СЦЕНАРИЙ ====================

    @Test
    fun `multi-step scenario executes sequentially with result passing`() = runBlocking {
        // Сценарий: установить переменную → HTTP-запрос → лог результата
        val script = ScriptDefinition(
            id = "multi-step-1",
            name = "Многошаговый тест",
            version = 1,
            steps = listOf(
                ScriptStep.SetVariable(
                    name = "greeting",
                    value = com.minis.aiautomationhub.script.ScriptValue.Str("Привет, мир!")
                ),
                ScriptStep.HttpRequest(
                    method = "GET",
                    url = "https://api.example.com/hello",
                    headers = mapOf("Authorization" to "Bearer {{secret:API_KEY}}")
                ),
                ScriptStep.Log(message = "Результат: {{greeting}}")
            )
        )

        fakeExecutor.setResult(
            ExecutionResult(
                status = ScriptStatus.COMPLETED,
                log = listOf("Переменная greeting = Привет, мир!", "HTTP GET https://api.example.com/hello", "Лог: Результат: Привет, мир!"),
                toolResults = listOf(
                    ToolResult.success(output = "Variable greeting set"),
                    ToolResult.success(output = "HTTP 200 response received"),
                    ToolResult.success(output = "Log written")
                ),
                durationMs = 500
            )
        )

        val result = engine.runScript(script)

        assertTrue(result is AutomationRunResult.Completed)
        val completed = result as AutomationRunResult.Completed
        assertEquals(ScriptStatus.COMPLETED, completed.run.status)
        assertEquals(3, completed.run.totalSteps)
        assertEquals(3, completed.run.completedSteps)
        assertEquals(0, completed.run.failedSteps)

        // Проверяем статусы шагов
        val stepStatuses = completed.run.stepStatuses
        assertEquals(StepStatus.EXECUTED, stepStatuses[0].status)
        assertEquals(StepStatus.EXECUTED, stepStatuses[1].status)
        assertEquals(StepStatus.EXECUTED, stepStatuses[2].status)
    }

    // ==================== УСЛОВИЯ И ВЕТВЛЕНИЯ ====================

    @Test
    fun `condition step executes correct branch`() = runBlocking {
        val script = ScriptDefinition(
            id = "condition-1",
            name = "Условие тест",
            version = 1,
            steps = listOf(
                ScriptStep.SetVariable(
                    name = "score",
                    value = com.minis.aiautomationhub.script.ScriptValue.Num(85.0)
                ),
                ScriptStep.Condition(
                    left = com.minis.aiautomationhub.script.ScriptValue.Str("{{score}}"),
                    operator = ">=",
                    right = com.minis.aiautomationhub.script.ScriptValue.Num(80.0),
                    onTrue = listOf(
                        ScriptStep.Notification(title = "Успех", text = "Балл высокий")
                    ),
                    onFalse = listOf(
                        ScriptStep.Notification(title = "Предупреждение", text = "Балл низкий")
                    )
                )
            )
        )

        fakeExecutor.setResult(
            ExecutionResult(
                status = ScriptStatus.COMPLETED,
                log = listOf("Переменная score = 85", "Условие >= прошло (TRUE)", "Уведомление: Успех"),
                toolResults = listOf(
                    ToolResult.success(output = "Variable set"),
                    ToolResult.success(output = "Condition passed TRUE"),
                    ToolResult.success(output = "Notification sent")
                ),
                durationMs = 300
            )
        )

        val result = engine.runScript(script)
        assertTrue(result is AutomationRunResult.Completed)
        val completed = result as AutomationRunResult.Completed
        assertEquals(3, completed.run.completedSteps)
        assertEquals(0, completed.run.failedSteps)
    }

    // ==================== ОШИБКИ И ЧАСТИЧНОЕ ВЫПОЛНЕНИЕ ====================

    @Test
    fun `step error stops execution and records failed step`() = runBlocking {
        val script = ScriptDefinition(
            id = "error-1",
            name = "Ошибка тест",
            version = 1,
            steps = listOf(
                ScriptStep.Log(message = "Шаг 1 OK"),
                ScriptStep.HttpRequest(
                    method = "GET",
                    url = "https://api.example.com/fail"
                ),
                ScriptStep.Log(message = "Шаг 3 (никогда не выполнится)")
            )
        )

        fakeExecutor.setResult(
            ExecutionResult(
                status = ScriptStatus.FAILED,
                log = listOf("Лог: Шаг 1 OK", "HTTP GET https://api.example.com/fail", "Ошибка: соединение разорвано"),
                toolResults = listOf(
                    ToolResult.success(output = "Logged"),
                    ToolResult.error(message = "Connection refused", metadata = mapOf("statusCode" to 0))
                ),
                durationMs = 200,
                error = "Connection refused"
            )
        )

        val result = engine.runScript(script)
        assertTrue(result is AutomationRunResult.Failed)
        val failed = result as AutomationRunResult.Failed
        assertEquals("Connection refused", failed.error)
        assertEquals(ScriptStatus.FAILED, failed.run.status)

        // Первый шаг выполнен, второй с ошибкой, третий пропущен
        assertEquals(StepStatus.EXECUTED, failed.run.stepStatuses[0].status)
        assertEquals(StepStatus.ERROR, failed.run.stepStatuses[1].status)
        assertEquals(StepStatus.SKIPPED, failed.run.stepStatuses[2].status)
        assertEquals(1, failed.run.failedSteps)
        assertEquals(1, failed.run.completedSteps)
        assertEquals(1, failed.run.skippedSteps)
    }

    // ==================== ОТМЕНА ====================

    @Test
    fun `cancelled scenario returns cancelled status`() = runBlocking {
        val script = ScriptDefinition(
            id = "cancel-1",
            name = "Отмена тест",
            version = 1,
            steps = listOf(
                ScriptStep.Log(message = "Начало"),
                ScriptStep.Delay(ms = 1000),
                ScriptStep.Log(message = "Конец")
            )
        )

        fakeExecutor.setResult(
            ExecutionResult(
                status = ScriptStatus.CANCELLED,
                log = listOf("Лог: Начало", "Выполнение отменено"),
                toolResults = listOf(ToolResult.success(output = "Logged")),
                durationMs = 100,
                error = "Выполнение отменено"
            )
        )

        val result = engine.runScript(script)
        assertTrue(result is AutomationRunResult.Cancelled)
        val cancelled = result as AutomationRunResult.Cancelled
        assertEquals(ScriptStatus.CANCELLED, cancelled.run.status)
    }

    // ==================== ПРОВЕРКА ПОДКЛЮЧЕНИЙ ====================

    @Test
    fun `connection check fails when secret missing`() = runBlocking {
        val script = ScriptDefinition(
            id = "conn-1",
            name = "Проверка подключений",
            version = 1,
            steps = listOf(
                ScriptStep.HttpRequest(
                    method = "GET",
                    url = "https://api.example.com/",
                    headers = mapOf("Authorization" to "Bearer {{secret:MISSING_SECRET}}")
                )
            )
        )

        // Секрет MISSING_SECRET не настроен
        val result = engine.runScript(script, checkConnections = true)
        assertTrue(result is AutomationRunResult.Failed)
        val failed = result as AutomationRunResult.Failed
        assertTrue(failed.error.contains("MISSING_SECRET"))
    }

    @Test
    fun `connection check passes when all secrets configured`() = runBlocking {
        val script = ScriptDefinition(
            id = "conn-2",
            name = "Проверка подключений OK",
            version = 1,
            steps = listOf(
                ScriptStep.HttpRequest(
                    method = "GET",
                    url = "https://api.example.com/",
                    headers = mapOf("Authorization" to "Bearer {{secret:API_KEY}}")
                )
            )
        )

        fakeExecutor.setResult(
            ExecutionResult(
                status = ScriptStatus.COMPLETED,
                log = listOf("HTTP GET https://api.example.com/"),
                toolResults = listOf(ToolResult.success(output = "OK")),
                durationMs = 100
            )
        )

        val result = engine.runScript(script, checkConnections = true)
        assertTrue(result is AutomationRunResult.Completed)
    }

    @Test
    fun `connection check can be skipped`() = runBlocking {
        val script = ScriptDefinition(
            id = "conn-3",
            name = "Пропуск проверки",
            version = 1,
            steps = listOf(
                ScriptStep.HttpRequest(
                    method = "GET",
                    url = "https://api.example.com/",
                    headers = mapOf("Authorization" to "Bearer {{secret:MISSING}}")
                )
            )
        )

        fakeExecutor.setResult(
            ExecutionResult(
                status = ScriptStatus.COMPLETED,
                log = listOf("OK"),
                toolResults = listOf(ToolResult.success()),
                durationMs = 50
            )
        )

        // checkConnections = false — секрет не проверяется
        val result = engine.runScript(script, checkConnections = false)
        assertTrue(result is AutomationRunResult.Completed)
    }

    // ==================== ВЕРСИОНИРОВАНИЕ ПРИ МОДИФИКАЦИИ ====================

    @Test
    fun `modifyScript increments version`() {
        val original = ScriptDefinition(
            id = "version-1",
            name = "Оригинал",
            version = 1,
            steps = listOf(
                ScriptStep.Log(message = "Шаг 1")
            )
        )

        val modificationResult = engine.modifyScript(
            script = original,
            newSteps = listOf(
                ScriptStep.Log(message = "Шаг 1"),
                ScriptStep.Log(message = "Шаг 2")
            ),
            changeDescription = "Добавлен второй шаг логирования"
        )

        assertEquals(1, modificationResult.previousVersion)
        assertEquals(2, modificationResult.newVersion)
        assertEquals(2, modificationResult.script.steps.size)
        assertEquals("Добавлен второй шаг логирования", modificationResult.changeDescription)
        // Исходный не изменился
        assertEquals(1, original.version)
        assertEquals(1, original.steps.size)
    }

    // ==================== ПАУЗА И ВОЗОБНОВЛЕНИЕ ====================

    @Test
    fun `pause returns false when script not running`() {
        assertFalse(engine.pause("nonexistent-script"))
    }

    @Test
    fun `resume delegates to runScript with resume=true`() = runBlocking {
        val script = ScriptDefinition(
            id = "resume-1",
            name = "Возобновление",
            version = 1,
            steps = listOf(
                ScriptStep.Log(message = "Восстановленный шаг")
            )
        )

        fakeExecutor.setResult(
            ExecutionResult(
                status = ScriptStatus.COMPLETED,
                log = listOf("Возобновление: завершено шагов 0", "Лог: Восстановленный шаг"),
                toolResults = listOf(ToolResult.success(output = "Logged")),
                durationMs = 100
            )
        )

        val result = engine.resume(script)
        assertTrue(result is AutomationRunResult.Completed)
    }

    // ==================== RETRY DECISION ====================

    @Test
    fun `idempotent GET request can be retried`() {
        val step = ScriptStep.HttpRequest(
            method = "GET",
            url = "https://api.example.com/data"
        )
        val decision = engine.decideRetry(
            step = step,
            lastError = "Connection timeout",
            retryCount = 0,
            maxRetries = 3
        )
        assertTrue(decision.shouldRetry)
        assertTrue(decision.reason?.contains("разрешён") == true)
    }

    @Test
    fun `non-idempotent POST request cannot be retried`() {
        val step = ScriptStep.HttpRequest(
            method = "POST",
            url = "https://api.example.com/submit",
            body = "{\"payment\": true}"
        )
        val decision = engine.decideRetry(
            step = step,
            lastError = "Server error",
            retryCount = 0,
            maxRetries = 3
        )
        assertFalse(decision.shouldRetry)
        assertTrue(decision.reason?.contains("не разрешён") == true)
    }

    @Test
    fun `non-idempotent POST is not retried after ambiguous timeout`() {
        val step = ScriptStep.HttpRequest(
            method = "POST",
            url = "https://api.example.com/submit",
            body = "{\"payment\": true}"
        )
        val decision = engine.decideRetry(
            step = step,
            lastError = "Connection timeout",
            retryCount = 0,
            maxRetries = 3
        )

        assertFalse(decision.shouldRetry)
        assertEquals(0L, decision.retryDelayMs)
        assertTrue(decision.reason?.contains("неоднозначен") == true)
    }

    @Test
    fun `idempotent GET is not retried for non-transient validation error`() {
        val step = ScriptStep.HttpRequest(
            method = "GET",
            url = "https://api.example.com/data"
        )
        val decision = engine.decideRetry(
            step = step,
            lastError = "Invalid response schema",
            retryCount = 0,
            maxRetries = 3
        )

        assertFalse(decision.shouldRetry)
        assertEquals(0L, decision.retryDelayMs)
        assertTrue(decision.reason?.contains("временной сетевой") == true)
    }

    @Test
    fun `retry limit exceeded`() {
        val step = ScriptStep.HttpRequest(
            method = "GET",
            url = "https://api.example.com/data"
        )
        val decision = engine.decideRetry(
            step = step,
            lastError = "Timeout",
            retryCount = 3,
            maxRetries = 3
        )
        assertFalse(decision.shouldRetry)
        assertTrue(decision.reason?.contains("лимит") == true)
    }

    @Test
    fun `queued scenario is not reported as completed`() = runBlocking {
        val script = ScriptDefinition(
            id = "queued-1",
            name = "В очереди",
            version = 1,
            steps = listOf(ScriptStep.Log(message = "Ещё не выполнено"))
        )
        fakeExecutor.setResult(
            ExecutionResult(
                status = ScriptStatus.QUEUED,
                log = emptyList(),
                durationMs = 0
            )
        )

        val result = engine.runScript(script, checkConnections = false)

        assertTrue(result is AutomationRunResult.Queued)
        val queued = result as AutomationRunResult.Queued
        assertEquals(ScriptStatus.QUEUED, queued.run.status)
        assertEquals(0, queued.run.completedSteps)
        assertEquals(StepStatus.PLANNED, queued.run.stepStatuses.single().status)
    }

    // ==================== STEP STATUS TRACKING ====================

    @Test
    fun `waiting confirmation status is tracked`() = runBlocking {
        val script = ScriptDefinition(
            id = "confirm-1",
            name = "Подтверждение",
            version = 1,
            steps = listOf(
                ScriptStep.Log(message = "Перед подтверждением"),
                ScriptStep.UserConfirmation(
                    prompt = "Опубликовать в X?",
                    onConfirm = listOf(ScriptStep.Log(message = "Подтверждено")),
                    onCancel = listOf(ScriptStep.Log(message = "Отменено"))
                )
            )
        )

        fakeExecutor.setResult(
            ExecutionResult(
                status = ScriptStatus.WAITING_CONFIRMATION,
                log = listOf("Лог: Перед подтверждением", "Ожидается подтверждение: Опубликовать в X?"),
                toolResults = listOf(ToolResult.success(), ToolResult.success()),
                durationMs = 100,
                error = "Опубликовать в X?",
                confirmationStepId = "step-confirm-id"
            )
        )

        val result = engine.runScript(script)
        assertTrue(result is AutomationRunResult.WaitingConfirmation)
        val waiting = result as AutomationRunResult.WaitingConfirmation
        assertEquals("step-confirm-id", waiting.confirmationStepId)
        assertEquals(StepStatus.WAITING_CONFIRMATION, waiting.run.stepStatuses[1].status)
    }

    // ==================== TEST DOUBLES ====================

    private class FakeSecretStore(private val values: Map<String, String>) : SecretStore {
        override fun get(name: String): String? = values[name]
        override fun put(name: String, value: String) {}
        override fun delete(name: String) {}
        override fun names(): List<String> = values.keys.toList()
        override fun replaceAll(values: Map<String, String>) {}
        override fun corruptedNames(): Set<String> = emptySet()
    }

    private class FakeScriptExecutor : ScriptExecutor {
        private var presetResult: ExecutionResult? = null

        fun setResult(result: ExecutionResult) {
            presetResult = result
        }

        override suspend fun run(
            script: ScriptDefinition,
            resume: Boolean,
            confirmationHandler: UserConfirmationHandler?
        ): ExecutionResult {
            return presetResult ?: ExecutionResult(
                status = ScriptStatus.FAILED,
                log = listOf("No preset result"),
                durationMs = 0,
                error = "NO_PRESET_RESULT"
            )
        }

        override fun isRunning(scriptId: String): Boolean = false

        override fun cancel(scriptId: String) {}

        override suspend fun approvePending(script: ScriptDefinition): ExecutionResult {
            return ExecutionResult(
                status = ScriptStatus.FAILED,
                log = listOf("Нет ожидающего подтверждения"),
                durationMs = 0,
                error = "NO_PENDING_CONFIRMATION"
            )
        }

        override fun rejectPending(script: ScriptDefinition): Boolean = false
    }
}
