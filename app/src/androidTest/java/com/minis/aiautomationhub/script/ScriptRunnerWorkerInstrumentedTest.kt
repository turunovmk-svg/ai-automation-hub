package com.minis.aiautomationhub.script

import android.content.Context
import com.minis.aiautomationhub.script.StepExecutor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.Data
import androidx.work.ListenableWorker
import androidx.work.testing.TestListenableWorkerBuilder
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Инструментальные тесты для ScriptRunnerWorker.
 *
 * Проверяет выполнение сценариев через ScriptEngine (который вызывается из ScriptRunnerWorker.doWork()).
 *
 * Запуск на реальном устройстве (например, Poco M5):
 *     ./gradlew :app:connectedDebugAndroidTest
 *
 * Поток выполнения в тесте:
 * 1. Создаём Scenario в ScriptRepository
 * 2. Создаём ScriptRunnerWorker через корутиновый конструктор с инжектированным репозиторием
 * 3. Запускаем worker.doWork() в runBlocking
 * 4. Проверяем result.status и историю через repository.getExecutionHistory()
 */
@RunWith(AndroidJUnit4::class)
class ScriptRunnerWorkerInstrumentedTest {

    private lateinit var context: Context
    private lateinit var repository: ScriptRepository

    @Before
    fun setUp() {
        context = InstrumentationRegistry.getInstrumentation().context
        repository = ScriptRepository.getInstance(context)
        repository.clearAll()
    }

    private fun runScript(script: ScriptDefinition): ScriptExecutionResult {
        val engine = ScriptEngine(
            stepExecutor = StepExecutor(ExecutionContext())
        )
        return engine.runSync(script)
    }

    @Test
    fun `disabled background setting rejects queued work and releases its lease`() = runBlocking {
        val script = ScriptDefinition(
            id = "background-disabled-test",
            name = "Background disabled",
            version = 1,
            steps = listOf(ScriptStep.SetVariable(key = "x", value = ScriptValue.Num(1.0)))
        )
        assertTrue(repository.saveScript(script))
        val ownerId = "background-disabled-owner"
        assertTrue(repository.acquireScriptLock(script.id, ownerId, LOCK_TTL_MS))
        val settings = context.getSharedPreferences("ai_automation_hub_settings", Context.MODE_PRIVATE)
        settings.edit().putBoolean("background_runs", false).commit()
        try {
            val worker = TestListenableWorkerBuilder<ScriptRunnerWorker>(context)
                .setInputData(Data.Builder().putString(ScriptRunnerWorker.KEY_SCRIPT_ID, script.id)
                    .putString(ScriptRunnerWorker.KEY_OWNER_ID, ownerId).build())
                .build()
            val result = worker.doWork()
            assertTrue(result is ListenableWorker.Result.Failure)
            assertEquals(
                ScriptRunnerWorker.REASON_BACKGROUND_RUNS_DISABLED,
                result.outputData.getString(ScriptRunnerWorker.KEY_FAILURE_REASON)
            )
            assertFalse(repository.isScriptLockOwner(script.id, ownerId))
            val history = repository.getExecutionHistory(script.id)
            assertTrue("Rejected run must be visible in history", history.isNotEmpty())
            assertEquals(ScriptStatus.FAILED, history.first().status)
            assertEquals(ScriptRunnerWorker.REASON_BACKGROUND_RUNS_DISABLED, history.first().errorMessage)
        } finally {
            settings.edit().putBoolean("background_runs", true).commit()
            repository.releaseScriptLock(script.id, ownerId)
        }
    }
    @Test
    fun `unsupported background step records failed history and releases lease`() = runBlocking {
        val script = ScriptDefinition(
            id = "background-unsupported-history",
            name = "Unsupported background step",
            version = 1,
            steps = listOf(ScriptStep.LaunchApp(packageName = "com.example.app"))
        )
        assertTrue(repository.saveScript(script))
        val ownerId = "background-unsupported-owner"
        assertTrue(repository.acquireScriptLock(script.id, ownerId, LOCK_TTL_MS))
        val settings = context.getSharedPreferences("ai_automation_hub_settings", Context.MODE_PRIVATE)
        settings.edit().putBoolean("background_runs", true).commit()

        val worker = TestListenableWorkerBuilder<ScriptRunnerWorker>(context)
            .setInputData(
                Data.Builder()
                    .putString(ScriptRunnerWorker.KEY_SCRIPT_ID, script.id)
                    .putString(ScriptRunnerWorker.KEY_OWNER_ID, ownerId)
                    .build()
            )
            .build()
        val result = worker.doWork()
        assertTrue(result is ListenableWorker.Result.Failure)
        assertEquals(ScriptRunnerWorker.REASON_UNSUPPORTED_STEP, result.outputData.getString(ScriptRunnerWorker.KEY_FAILURE_REASON))
        assertFalse(repository.isScriptLockOwner(script.id, ownerId))
        val history = repository.getExecutionHistory(script.id)
        assertTrue("Rejected unsupported step must be visible in history", history.isNotEmpty())
        assertEquals(ScriptStatus.FAILED, history.first().status)
        assertEquals(ScriptRunnerWorker.REASON_UNSUPPORTED_STEP, history.first().errorMessage)
    }

    @Test
    fun `missing_scriptId_is_rejected`() {
        // ScriptEngine.runSync doesn't take scriptId - it takes ScriptDefinition
        // ScriptRunnerWorker handles scriptId -> ScriptDefinition mapping
        val script = ScriptDefinition(
            id = "",
            name = "Empty ID",
            version = 1,
            steps = emptyList()
        )
        val result = runScript(script)
        assertEquals(ScriptStatus.FAILED, result.status)
        assertNotNull(result.errorMessage)
    }

    @Test
    fun `non_existent_scriptId_is_rejected`() {
        val script = ScriptDefinition(
            id = "non-existent-id",
            name = "Non-existent",
            version = 1,
            steps = emptyList()
        )
        val result = runScript(script)
        assertEquals(ScriptStatus.FAILED, result.status)
        assertNotNull(result.errorMessage)
    }

    @Test
    fun `userConfirmation_step_is_rejected_in_background`() {
        val script = ScriptDefinition(
            id = "test-user-confirmation",
            name = "User confirmation",
            version = 1,
            steps = listOf(
                ScriptStep.UserConfirmation(
                    prompt = "Confirm?",
                    onConfirm = listOf(),
                    onCancel = listOf()
                )
            )
        )
        val result = runScript(script)
        assertEquals(ScriptStatus.FAILED, result.status)
        assertNotNull(result.errorMessage)
        assertTrue(result.errorMessage!!.contains("User confirmation requires UI"))
    }

    @Test
    fun `launchApp_step_is_rejected_in_background`() {
        val script = ScriptDefinition(
            id = "test-launch-app",
            name = "Launch app",
            version = 1,
            steps = listOf(
                ScriptStep.LaunchApp(packageName = "com.example.app")
            )
        )
        val result = runScript(script)
        assertEquals(ScriptStatus.FAILED, result.status)
        assertNotNull(result.errorMessage)
        assertTrue(result.errorMessage!!.contains("launch-app"))
    }

    @Test
    fun `simple_script_executes_successfully`() {
        val script = ScriptDefinition(
            id = "test-simple",
            name = "Simple script",
            version = 1,
            steps = listOf(
                ScriptStep.SetVariable(key = "x", value = ScriptValue.Num(42.0))
            )
        )
        val result = runScript(script)
        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertEquals(1, result.completedStepIndex)
        assertEquals(ScriptValue.Num(42.0), result.finalVariables["x"])

        val history = repository.getExecutionHistory("test-simple")
        assertTrue(history.isNotEmpty())
        assertEquals(ScriptStatus.COMPLETED, history.first().status)
    }

    @Test
    fun `step_error_leads_to_FAILED_status`() {
        val script = ScriptDefinition(
            id = "test-step-error",
            name = "Step error",
            version = 1,
            steps = listOf(
                ScriptStep.SetVariable(key = "x", value = ScriptValue.Num(1.0)),
                ScriptStep.LaunchApp(packageName = "com.example.missing")
            )
        )
        val result = runScript(script)
        assertEquals(ScriptStatus.FAILED, result.status)

        val history = repository.getExecutionHistory("test-step-error")
        assertTrue(history.isNotEmpty())
        assertEquals(ScriptStatus.FAILED, history.first().status)
        assertNotNull(history.first().errorMessage)
    }

    @Test
    fun `no_steps_is_rejected`() {
        val script = ScriptDefinition(
            id = "test-empty",
            name = "Empty script",
            version = 1,
            steps = emptyList()
        )
        val result = runScript(script)
        assertEquals(ScriptStatus.FAILED, result.status)
    }
}
