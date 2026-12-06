package com.minis.aiautomationhub.script

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

/**
 * Инструментальные тесты для блокировки выполнения сценариев (script_locks).
 *
 * Проверяют атомарность получения блокировки, защиту от параллельного запуска,
 * освобождение только владельцем и истечение TTL после просрочки.
 *
 * Запуск на реальном устройстве:
 *     ./gradlew :app:connectedDebugAndroidTest
 */
@RunWith(AndroidJUnit4::class)
class ScriptLockInstrumentedTest {

    private lateinit var context: Context
    private lateinit var repository: ScriptRepository

    companion object {
        // Значение должно совпадать с LOCK_TTL_MS в ScriptRepository.kt (300_000L = 5 минут)
        const val LOCK_TTL_MS = 300_000L
    }

    @Before
    fun setUp() {
        context = InstrumentationRegistry.getInstrumentation().context
        repository = ScriptRepository.getInstance(context)
        repository.clearAll()
    }

    private fun newOwnerId(): String = UUID.randomUUID().toString()

    @Test
    fun testAcquireScriptLockSuccessForUnlockedScript() {
        val scriptId = "script-lock-1"
        val ownerId = newOwnerId()

        val result = repository.acquireScriptLock(scriptId, ownerId, LOCK_TTL_MS)

        assertTrue("Блокировка должна быть получена для неблокированного сценария", result)
        repository.releaseScriptLock(scriptId, ownerId)
    }

    @Test
    fun testAcquireScriptLockRejectsWhenAlreadyLockedByAnotherOwner() {
        val scriptId = "script-lock-2"
        val ownerA = newOwnerId()
        val ownerB = newOwnerId()

        assertTrue("Первый владелец должен получить блокировку",
            repository.acquireScriptLock(scriptId, ownerA, LOCK_TTL_MS))
        assertFalse("Второй владелец не должен получить блокировку того же сценария",
            repository.acquireScriptLock(scriptId, ownerB, LOCK_TTL_MS))

        repository.releaseScriptLock(scriptId, ownerA)
    }

    @Test
    fun testDifferentScriptIdsCanBeLockedIndependently() {
        val ownerId = newOwnerId()

        assertTrue("Сценарий A должен быть заблокирован",
            repository.acquireScriptLock("script-lock-A", ownerId, LOCK_TTL_MS))
        assertTrue("Сценарий B должен быть заблокирован независимо",
            repository.acquireScriptLock("script-lock-B", ownerId, LOCK_TTL_MS))

        repository.releaseScriptLock("script-lock-A", ownerId)
        repository.releaseScriptLock("script-lock-B", ownerId)
    }

    @Test
    fun testReleaseScriptLockOnlyByOwner() {
        val scriptId = "script-lock-4"
        val ownerA = newOwnerId()
        val ownerB = newOwnerId()

        assertTrue("Владелец A получает блокировку",
            repository.acquireScriptLock(scriptId, ownerA, LOCK_TTL_MS))
        assertFalse("Владелец B не может освободить блокировку владельца A",
            repository.releaseScriptLock(scriptId, ownerB))
        assertTrue("Владелец A может освободить свою блокировку",
            repository.releaseScriptLock(scriptId, ownerA))
    }

    @Test
    fun testReleaseScriptLockAfterAcquireThenCanAcquireAgain() {
        val scriptId = "script-lock-5"
        val ownerId = newOwnerId()

        assertTrue("Первое получение блокировки", repository.acquireScriptLock(scriptId, ownerId, LOCK_TTL_MS))
        assertTrue("Освобождение блокировки", repository.releaseScriptLock(scriptId, ownerId))
        assertTrue("Повторное получение после освобождения", repository.acquireScriptLock(scriptId, ownerId, LOCK_TTL_MS))

        repository.releaseScriptLock(scriptId, ownerId)
    }

    @Test
    fun testExpiredLockCanBeReacquired() {
        val scriptId = "script-lock-6"
        val ownerA = newOwnerId()
        val ownerB = newOwnerId()

        // Захватываем блокировку с очень маленьким TTL (1 мс — сразу истекает)
        assertTrue("Владелец A получает блокировку с малым TTL",
            repository.acquireScriptLock(scriptId, ownerA, 1))

        // Ждём истечения TTL
        Thread.sleep(10)

        // Владелец B может перехватить просроченную блокировку
        assertTrue("Владелец B перехватывает просроченную блокировку",
            repository.acquireScriptLock(scriptId, ownerB, LOCK_TTL_MS))

        repository.releaseScriptLock(scriptId, ownerB)
    }

    @Test
    fun testAcquireScriptLockRejectsInvalidLeaseArguments() {
        assertFalse(repository.acquireScriptLock("", newOwnerId(), LOCK_TTL_MS))
        assertFalse(repository.acquireScriptLock("script-invalid-ttl", "", LOCK_TTL_MS))
        assertFalse(repository.acquireScriptLock("script-invalid-ttl", newOwnerId(), 0L))
        assertFalse(repository.acquireScriptLock("script-invalid-ttl", newOwnerId(), -1L))
        assertFalse(repository.acquireScriptLock("script-invalid-ttl", newOwnerId(), Long.MAX_VALUE))
        assertFalse(repository.isScriptLockOwner("script-invalid-ttl", newOwnerId()))
    }

    @Test
    fun testRenewScriptLockRequiresValidLeaseAndMatchingOwner() {
        val scriptId = "script-renew-lock"
        val ownerId = newOwnerId()
        val otherOwner = newOwnerId()
        assertTrue(repository.acquireScriptLock(scriptId, ownerId, LOCK_TTL_MS))
        try {
            assertTrue(repository.renewScriptLock(scriptId, ownerId, LOCK_TTL_MS))
            assertFalse(repository.renewScriptLock(scriptId, otherOwner, LOCK_TTL_MS))
            assertFalse(repository.renewScriptLock(scriptId, ownerId, 0L))
            assertFalse(repository.renewScriptLock(scriptId, ownerId, Long.MAX_VALUE))
            assertTrue(repository.isScriptLockOwner(scriptId, ownerId))
        } finally {
            repository.releaseScriptLock(scriptId, ownerId)
        }
    }

    @Test
    fun testWorkerConstantsExist() {
        // Проверяем, что константы определены (компиляционная проверка)
        assertEquals("scriptId", ScriptRunnerWorker.KEY_SCRIPT_ID)
        assertEquals("ownerId", ScriptRunnerWorker.KEY_OWNER_ID)
        assertEquals("failureReason", ScriptRunnerWorker.KEY_FAILURE_REASON)
        assertEquals("SCRIPT_ALREADY_RUNNING", ScriptRunnerWorker.REASON_SCRIPT_ALREADY_RUNNING)
        assertEquals("MISSING_OWNER_ID", ScriptRunnerWorker.REASON_MISSING_OWNER_ID)
    }
}
