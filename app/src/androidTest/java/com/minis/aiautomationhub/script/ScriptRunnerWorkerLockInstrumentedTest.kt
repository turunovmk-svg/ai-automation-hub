package com.minis.aiautomationhub.script

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.Data
import androidx.work.testing.TestListenableWorkerBuilder
import com.minis.aiautomationhub.script.ScriptRunnerWorker
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class ScriptRunnerWorkerLockInstrumentedTest {

    private lateinit var context: Context
    private lateinit var testHelper: ScriptDatabaseHelper
    private lateinit var repository: ScriptRepository

    companion object {
        const val LOCK_TTL_MS = 300_000L
        const val SHORT_TTL_MS = 100L
        const val TEST_DB_NAME = "script_lock_test.db"
    }

    @Before
    fun setUp() {
        context = InstrumentationRegistry.getInstrumentation().context
        testHelper = ScriptDatabaseHelper(context, TEST_DB_NAME)
        repository = ScriptRepository(testHelper)
    }

    @After
    fun tearDown() {
        testHelper.close()
        context.deleteDatabase(TEST_DB_NAME)
    }

    private fun newOwnerId(): String = UUID.randomUUID().toString()

    private fun newScript(scriptId: String): ScriptDefinition =
        ScriptDefinition(
            id = scriptId,
            name = "Test script $scriptId",
            version = 1,
            steps = listOf(
                ScriptStep.SetVariable(key = "x", value = ScriptValue.Num(42.0))
            )
        )

    private fun makeWorker(scriptId: String, ownerId: String): ScriptRunnerWorker {
        val workerFactory = TestWorkerFactory(repository)

        return TestListenableWorkerBuilder.from(context, ScriptRunnerWorker::class.java)
            .setInputData(
                Data.Builder()
                    .putString(ScriptRunnerWorker.KEY_SCRIPT_ID, scriptId)
                    .putString(ScriptRunnerWorker.KEY_OWNER_ID, ownerId)
                    .build()
            )
            .setWorkerFactory(workerFactory)
            .build()
    }

    @Test
    fun `ownerA_acquires_lock_ownerB_rejected`() {
        val scriptId = "script-lock-owner-test-1"
        val ownerA = newOwnerId()
        val ownerB = newOwnerId()

        assertTrue("Владелец A должен получить блокировку",
            repository.acquireScriptLock(scriptId, ownerA, LOCK_TTL_MS))
        assertFalse("Владелец B не должен получить блокировку того же сценария",
            repository.acquireScriptLock(scriptId, ownerB, LOCK_TTL_MS))

        repository.releaseScriptLock(scriptId, ownerA)
    }

    @Test
    fun `ownerB_cannot_renew_ownerA_lock`() {
        val scriptId = "script-lock-renew-test"
        val ownerA = newOwnerId()
        val ownerB = newOwnerId()

        val script = newScript(scriptId)
        assertTrue(repository.saveScript(script))

        assertTrue("Владелец A должен получить блокировку",
            repository.acquireScriptLock(scriptId, ownerA, LOCK_TTL_MS))

        val worker = makeWorker(scriptId, ownerB)

        val result = runBlocking { worker.doWork() }

        val failureReason = result.outputData.getString(ScriptRunnerWorker.KEY_FAILURE_REASON)
        assertEquals(
            "Worker с чужим ownerId не должен продлить чужую блокировку",
            ScriptRunnerWorker.REASON_SCRIPT_ALREADY_RUNNING,
            failureReason
        )

        val history = repository.getExecutionHistory(scriptId)
        assertTrue("Шаги сценария не должны выполняться при чужом ownerId, история: $history", history.isEmpty())

        assertTrue("Владелец A всё ещё владеет блокировкой",
            repository.isScriptLockOwner(scriptId, ownerA))

        repository.releaseScriptLock(scriptId, ownerA)
    }

    @Test
    fun `isScriptLockOwner_confirms_owner`() {
        val scriptId = "script-lock-owner-test-2"
        val ownerA = newOwnerId()
        val ownerB = newOwnerId()

        assertFalse("Владелец A не должен быть владельцем до захвата",
            repository.isScriptLockOwner(scriptId, ownerA))
        assertTrue("Владелец A должен стать владельцем после захвата",
            repository.acquireScriptLock(scriptId, ownerA, LOCK_TTL_MS))
        assertTrue("Владелец A должен быть владельцем",
            repository.isScriptLockOwner(scriptId, ownerA))
        assertFalse("Владелец B не должен быть владельцем",
            repository.isScriptLockOwner(scriptId, ownerB))

        repository.releaseScriptLock(scriptId, ownerA)
        assertFalse("Владелец A не должен быть владельцем после освобождения",
            repository.isScriptLockOwner(scriptId, ownerA))
    }

    @Test
    fun `after_release_ownerB_can_acquire`() {
        val scriptId = "script-lock-release-test"
        val ownerA = newOwnerId()
        val ownerB = newOwnerId()

        val script = newScript(scriptId)
        assertTrue(repository.saveScript(script))

        assertTrue("Владелец A должен получить блокировку",
            repository.acquireScriptLock(scriptId, ownerA, LOCK_TTL_MS))

        repository.releaseScriptLock(scriptId, ownerA)

        assertFalse("Владелец A не должен быть владельцем после освобождения",
            repository.isScriptLockOwner(scriptId, ownerA))
        assertTrue("Владелец B должен получить блокировку после освобождения",
            repository.acquireScriptLock(scriptId, ownerB, LOCK_TTL_MS))

        repository.releaseScriptLock(scriptId, ownerB)
    }

    @Test
    fun `different_scriptIds_independent_locks`() {
        val scriptId1 = "script-lock-ind-1"
        val scriptId2 = "script-lock-ind-2"
        val ownerA = newOwnerId()
        val ownerB = newOwnerId()

        val script1 = newScript(scriptId1)
        val script2 = newScript(scriptId2)
        assertTrue(repository.saveScript(script1))
        assertTrue(repository.saveScript(script2))

        assertTrue("Владелец A должен получить блокировку для scriptId1",
            repository.acquireScriptLock(scriptId1, ownerA, LOCK_TTL_MS))
        assertTrue("Владелец B должен получить блокировку для scriptId2",
            repository.acquireScriptLock(scriptId2, ownerB, LOCK_TTL_MS))

        repository.releaseScriptLock(scriptId1, ownerA)
        repository.releaseScriptLock(scriptId2, ownerB)
    }

    @Test
    fun `worker_with_wrong_ownerId_rejected`() {
        val scriptId = "script-worker-wrong-owner"
        val ownerA = newOwnerId()
        val ownerB = newOwnerId()

        val script = newScript(scriptId)
        assertTrue(repository.saveScript(script))

        assertTrue("Владелец A должен получить блокировку",
            repository.acquireScriptLock(scriptId, ownerA, LOCK_TTL_MS))

        val worker = makeWorker(scriptId, ownerB)

        val result = runBlocking { worker.doWork() }

        val failureReason = result.outputData.getString(ScriptRunnerWorker.KEY_FAILURE_REASON)
        assertEquals(
            "Worker с чужим ownerId должен получить SCRIPT_ALREADY_RUNNING",
            ScriptRunnerWorker.REASON_SCRIPT_ALREADY_RUNNING,
            failureReason
        )

        val history = repository.getExecutionHistory(scriptId)
        assertTrue("Шаги сценария не должны выполняться при чужом ownerId, история: $history", history.isEmpty())

        assertTrue("Владелец A всё ещё владеет блокировкой",
            repository.isScriptLockOwner(scriptId, ownerA))

        repository.releaseScriptLock(scriptId, ownerA)
    }

    @Test
    fun `worker_with_correct_ownerId_executes_successfully`() {
        val scriptId = "script-worker-correct-owner"
        val ownerA = newOwnerId()

        val script = newScript(scriptId)
        assertTrue(repository.saveScript(script))

        assertTrue("Владелец A должен получить блокировку",
            repository.acquireScriptLock(scriptId, ownerA, LOCK_TTL_MS))

        val worker = makeWorker(scriptId, ownerA)

        val result = runBlocking { worker.doWork() }

        val failureReason = result.outputData.getString(ScriptRunnerWorker.KEY_FAILURE_REASON)
        assertNull("Успешный Worker не должен возвращать причину отказа, получено: $failureReason", failureReason)

        val history = repository.getExecutionHistory(scriptId)
        assertTrue("История выполнения должна содержать запись", history.isNotEmpty())
        assertEquals("Сценарий должен завершиться успешно", ScriptStatus.COMPLETED, history.first().status)
        assertEquals("Должен быть выполнен 1 шаг", 1, history.first().stepsCompleted)

        assertTrue("Блокировка должна быть освобождена владельцем",
            repository.isScriptLockOwner(scriptId, ownerA))

        repository.releaseScriptLock(scriptId, ownerA)
    }

    @Test
    fun `worker_with_expired_lock_rejected`() {
        val scriptId = "script-lock-expired"
        val ownerA = newOwnerId()

        assertTrue("Владелец A должен получить блокировку с малым TTL",
            repository.acquireScriptLock(scriptId, ownerA, SHORT_TTL_MS))

        assertTrue("Блокировка должна быть действительна до истечения TTL",
            repository.isScriptLockOwner(scriptId, ownerA))

        Thread.sleep(250)

        assertFalse("Блокировка должна истечь по TTL",
            repository.isScriptLockOwner(scriptId, ownerA))

        val worker = makeWorker(scriptId, ownerA)

        val result = runBlocking { worker.doWork() }

        val failureReason = result.outputData.getString(ScriptRunnerWorker.KEY_FAILURE_REASON)
        assertEquals(
            "Worker должен отклонить выполнение из-за истёкшей блокировки",
            ScriptRunnerWorker.REASON_SCRIPT_ALREADY_RUNNING,
            failureReason
        )

        assertFalse("Блокировка должна быть освобождена Worker'ом",
            repository.isScriptLockOwner(scriptId, ownerA))
    }
}

/*
    @Test
    fun `worker_missing_ownerId_rejected`() {
        val scriptId = "script-lock-missing-owner"
        val ownerId = "ANY_OWNER_ID" // Не важен, так как мы его уберем

        val script = newScript(scriptId)
        assertTrue(repository.saveScript(script))

        // Имитируем вызов Worker с пустым ownerId
        val worker = TestListenableWorkerBuilder.from(context, ScriptRunnerWorker::class.java)
            .setInputData(
                Data.Builder()
                    .putString(ScriptRunnerWorker.KEY_SCRIPT_ID, scriptId)
                    .putString(ScriptRunnerWorker.KEY_OWNER_ID, "") // <-- Пустая строка вместо null
                    .build()
            )
            .setWorkerFactory(TestWorkerFactory(repository))
            .build()

        val result = runBlocking { worker.doWork() }

        val failureReason = result.outputData.getString(ScriptRunnerWorker.KEY_FAILURE_REASON)
        assertEquals(
            "Worker должен отклонить выполнение при пустом ownerId",
            ScriptRunnerWorker.REASON_MISSING_OWNER_ID,
            failureReason
        )

        val history = repository.getExecutionHistory(scriptId)
        assertTrue("История не должна создаваться при отказе до начала работы", history.isEmpty())
    }
*/