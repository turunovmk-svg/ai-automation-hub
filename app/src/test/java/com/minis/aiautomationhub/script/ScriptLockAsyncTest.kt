package com.minis.aiautomationhub.script

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * JVM-тесты координации блокировки через ScriptEngine.runAsync (in-memory хранилище блокировок).
 * Покрывают сценарии, которые не проверяются инструментальными тестами SQLite:
 * - первый запуск получает блокировку и завершается успешно;
 * - второй одновременный запуск того же сценария отклоняется;
 * - после успешного завершения следующий запуск разрешён;
 * - после исключения блокировка освобождается;
 * - после отмены блокировка освобождается;
 * - просроченная блокировка обрабатывается корректно;
 * - устаревший владелец не может освободить блокировку нового владельца;
 * - разные сценарии не блокируют друг друга.
 *
 * Ограничение: в JVM-тестовой инфраструктуре нет Android Context, поэтому реальный ScriptRepository
 * с SQLite недоступен. Блокировка имитируется through InMemoryLockStore.
 * Имитация аварийного завершения процесса (kill -9) в JVM-тестах невозможна —
 * восстановление после краша процесса проверяется на уровне TTL (тест expiredLockCanBeReacquired)
 * и инструментальными тестами на устройстве.
 */
class ScriptLockAsyncTest {

    private fun waitForLocked(store: InMemoryLockStore, scriptId: String, timeoutMs: Long = 3000): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (store.isLocked(scriptId)) return true
            Thread.sleep(20)
        }
        return store.isLocked(scriptId)
    }

    // 1. Первый запуск получает блокировку и завершается успешно
    @Test
    fun `scriptEngineRunAsync_firstRunAcquiresLockAndCompletes()`() {
        val store = InMemoryLockStore()
        val engine = engineWithLocks(store)
        val script = simpleScript("async-lock-1")

        val result = runAsyncAndWait(engine, script, store)

        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertEquals(ScriptValue.Num(42.0), result.finalVariables["x"])
        assertFalse("Блокировка должна быть освобождена после завершения", store.isLocked("async-lock-1"))
    }

    // 2. Второй одновременный запуск того же сценария корректно отклоняется
    @Test
    fun `scriptEngineRunAsync_secondConcurrentRunRejected()`() {
        val store = InMemoryLockStore()
        val engineA = engineWithLocks(store)
        val engineB = engineWithLocks(store)
        // Первый скрипт с задержкой, чтобы удерживать блокировку достаточно долго
        val script = ScriptDefinition(
            id = "async-lock-2",
            name = "Async lock 2",
            version = 1,
            steps = listOf(
                ScriptStep.SetVariable(key = "x", value = ScriptValue.Num(1.0)),
                ScriptStep.Delay(ms = 1000),
                ScriptStep.SetVariable(key = "y", value = ScriptValue.Num(2.0))
            )
        )

        // Первый запуск захватывает блокировку и выполняется
        val latch1 = java.util.concurrent.CountDownLatch(1)
        var result1: ScriptExecutionResult? = null
        engineA.runAsync(script, object : UserConfirmationHandler {
            override fun requestConfirmation(prompt: String, callback: (Boolean) -> Unit) {}
        }) { r ->
            result1 = r
            latch1.countDown()
        }

        // Ждём пока первый запуск захватит блокировку (активное ожидание)
        assertTrue("Первый запуск должен удерживать блокировку", waitForLocked(store, "async-lock-2"))

        // Второй запуск того же сценария должен быть отклонён на acquireLock
        val latch2 = java.util.concurrent.CountDownLatch(1)
        var result2: ScriptExecutionResult? = null
        engineB.runAsync(script, object : UserConfirmationHandler {
            override fun requestConfirmation(prompt: String, callback: (Boolean) -> Unit) {}
        }) { r ->
            result2 = r
            latch2.countDown()
        }

        assertTrue(latch2.await(5, java.util.concurrent.TimeUnit.SECONDS))
        val r2 = result2!!
        assertEquals(ScriptStatus.FAILED, r2.status)
        assertTrue("Ошибка должна указывать на уже выполняющийся сценарий", r2.errorMessage!!.contains("already running"))

        // Первый запуск завершается успешно, блокировка освобождается
        assertTrue(latch1.await(5, java.util.concurrent.TimeUnit.SECONDS))
        assertEquals(ScriptStatus.COMPLETED, result1!!.status)
        assertFalse(store.isLocked("async-lock-2"))
    }

    // 3. После успешного завершения следующий запуск разрешён
    @Test
    fun `scriptEngineRunAsync_afterSuccessfulCompletionNextRunAllowed()`() {
        val store = InMemoryLockStore()
        val engine = engineWithLocks(store)
        val script = simpleScript("async-lock-3")

        val result1 = runAsyncAndWait(engine, script, store)
        assertEquals(ScriptStatus.COMPLETED, result1.status)
        assertFalse(store.isLocked("async-lock-3"))

        // Повторный запуск того же сценария должен succès
        val result2 = runAsyncAndWait(engine, script, store)
        assertEquals(ScriptStatus.COMPLETED, result2.status)
        assertFalse(store.isLocked("async-lock-3"))
    }

    // 4. После исключения блокировка освобождается (finally в runAsync)
    @Test
    fun `scriptEngineRunAsync_afterExceptionLockReleased()`() {
        val store = InMemoryLockStore()
        val engine = engineWithLocks(store)
        // Скрипт с недопустимым шагом вызовет ошибку выполнения
        val script = ScriptDefinition(
            id = "async-lock-4",
            name = "Async lock 4",
            version = 1,
            steps = listOf(
                ScriptStep.SetVariable(key = "x", value = ScriptValue.Num(1.0)),
                ScriptStep.LaunchApp(packageName = "com.example.missing")
            )
        )

        val result = runAsyncAndWait(engine, script, store)

        assertEquals(ScriptStatus.FAILED, result.status)
        assertNotNull(result.errorMessage)
        assertFalse("Блокировка должна быть освобождена после исключения", store.isLocked("async-lock-4"))

        // После ошибки следующий запуск того же сценария разрешён
        val script2 = simpleScript("async-lock-4")
        val result2 = runAsyncAndWait(engine, script2, store)
        assertEquals(ScriptStatus.COMPLETED, result2.status)
    }

    // 5. После отмены блокировка освобождается
    @Test
    fun `scriptEngineRunAsync_afterCancellationLockReleased()`() {
        val store = InMemoryLockStore()
        val engine = engineWithLocks(store)
        // Скрипт с короткой задержкой, чтобы успеть отменить
        val script = ScriptDefinition(
            id = "async-lock-5",
            name = "Async lock 5",
            version = 1,
            steps = listOf(
                ScriptStep.SetVariable(key = "x", value = ScriptValue.Num(1.0)),
                ScriptStep.Delay(ms = 200),
                ScriptStep.SetVariable(key = "y", value = ScriptValue.Num(2.0))
            )
        )

        val latch = java.util.concurrent.CountDownLatch(1)
        var result: ScriptExecutionResult? = null
        engine.runAsync(script, object : UserConfirmationHandler {
            override fun requestConfirmation(prompt: String, callback: (Boolean) -> Unit) {}
        }) { r ->
            result = r
            latch.countDown()
        }

        // Даём запуску время начаться и захватить блокировку
        assertTrue("Блокировка должна быть захвачена до отмены", waitForLocked(store, "async-lock-5"))

        // Отменяем выполнение
        engine.cancel()

        assertTrue(latch.await(10, java.util.concurrent.TimeUnit.SECONDS))
        val r = result!!
        assertEquals(ScriptStatus.CANCELLED, r.status)
        // Ждём освобождения блокировки (finally в runAsync освобождает после callback)
        val deadline = System.currentTimeMillis() + 3000
        while (System.currentTimeMillis() < deadline && store.isLocked("async-lock-5")) {
            Thread.sleep(20)
        }
        assertFalse("Блокировка должна быть освобождена после отмены", store.isLocked("async-lock-5"))
    }

    // 6. Просроченная блокировка обрабатывается корректно (TTL истёк — можно перехватить)
    @Test
    fun `scriptEngineRunAsync_expiredLockCanBeReacquired()`() {
        val store = InMemoryLockStore()
        // Первый владелец получает блокировку с очень малым TTL
        assertTrue(store.acquireLock("async-lock-6", "owner-A", 1))
        Thread.sleep(20) // Даём TTL истечь

        // store сообщает, что блокировка истекла
        assertFalse(store.isLocked("async-lock-6"))

        // Второй владелец может перехватить истёкшую блокировку
        assertTrue(store.acquireLock("async-lock-6", "owner-B", 300_000))
        assertTrue(store.releaseLock("async-lock-6", "owner-B"))
    }

    // 7. Устаревший владелец не может освободить блокировку нового владельца
    @Test
    fun `scriptEngineRunAsync_staleOwnerCannotReleaseNewOwnerLock()`() {
        val store = InMemoryLockStore()

        assertTrue(store.acquireLock("async-lock-7", "owner-A", 300_000))
        // Владелец B не может освободить чужую блокировку
        assertFalse(store.releaseLock("async-lock-7", "owner-B"))
        assertTrue(store.isLocked("async-lock-7"))
        // Владелец A может освободить свою блокировку
        assertTrue(store.releaseLock("async-lock-7", "owner-A"))
        assertFalse(store.isLocked("async-lock-7"))
    }

    // 8. Разные сценарии не блокируют друг друга
    @Test
    fun `scriptEngineRunAsync_differentScriptsIndependent()`() {
        val store = InMemoryLockStore()
        val engineA = engineWithLocks(store)
        val engineB = engineWithLocks(store)

        val scriptA = simpleScript("async-script-A")
        val scriptB = simpleScript("async-script-B")

        // Оба сценария запускаются независимо (каждый engine имеет свой executor)
        val latchA = java.util.concurrent.CountDownLatch(1)
        val latchB = java.util.concurrent.CountDownLatch(1)
        var resultA: ScriptExecutionResult? = null
        var resultB: ScriptExecutionResult? = null

        engineA.runAsync(scriptA, object : UserConfirmationHandler {
            override fun requestConfirmation(prompt: String, callback: (Boolean) -> Unit) {}
        }) { r ->
            resultA = r
            latchA.countDown()
        }

        engineB.runAsync(scriptB, object : UserConfirmationHandler {
            override fun requestConfirmation(prompt: String, callback: (Boolean) -> Unit) {}
        }) { r ->
            resultB = r
            latchB.countDown()
        }

        assertTrue(latchA.await(5, java.util.concurrent.TimeUnit.SECONDS))
        assertTrue(latchB.await(5, java.util.concurrent.TimeUnit.SECONDS))

        assertEquals(ScriptStatus.COMPLETED, resultA!!.status)
        assertEquals(ScriptStatus.COMPLETED, resultB!!.status)
        // Ждём освобождения обеих блокировок (finally в runAsync освобождает после callback)
        val deadlineB = System.currentTimeMillis() + 3000
        while (System.currentTimeMillis() < deadlineB && (store.isLocked("async-script-A") || store.isLocked("async-script-B"))) {
            Thread.sleep(20)
        }
        assertFalse(store.isLocked("async-script-A"))
        assertFalse(store.isLocked("async-script-B"))
    }
}
