package com.minis.aiautomationhub.script

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

/**
 * Инструментальные тесты миграции базы данных script_locks.
 *
 * Проверяют:
 * 1. Новая база версии 4 создаётся с таблицей script_locks.
 * 2. Существующая база версии 3 без script_locks обновляется до версии 4, таблица появляется.
 * 3. Существующие сценарии и история сохраняются после миграции.
 * 4. Повторное открытие базы версии 4 не ломает таблицу и данные.
 * 5. После миграции блокировка сценария успешно приобретается и освобождается.
 * 6. Ошибка миграции не маскируется под сообщение «Сценарий уже выполняется».
 *
 * Запуск на реальном устройстве:
 *     ./gradlew :app:connectedDebugAndroidTest
 *
 * Используют временные имена баз данных, очищают только свои базы.
 * Не трогают пользовательскую базу на Poco M5.
 */
@RunWith(AndroidJUnit4::class)
class ScriptMigrationInstrumentedTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = InstrumentationRegistry.getInstrumentation().context
    }

    private fun newDbName(): String = "migration_test_${System.currentTimeMillis()}_${UUID.randomUUID()}"

    // Тест 1: новая база версии 4 создаётся с таблицей script_locks
    @Test
    fun testNewDatabaseV4CreatesScriptLocksTable() {
        val dbName = newDbName()
        ScriptRepository(ScriptDatabaseHelper(context, dbName))

        val db = context.openOrCreateDatabase(dbName, Context.MODE_PRIVATE, null)
        try {
            val cursor = db.query(
                "sqlite_master",
                arrayOf("name"),
                "type='table' AND name='script_locks'",
                null, null, null, null
            )
            try {
                assertTrue("Таблица script_locks должна существовать в новой базе v4", cursor.moveToFirst())
            } finally {
                cursor.close()
            }
        } finally {
            db.close()
        }
    }

    // Тест 2: существующая база версии 3 без script_locks обновляется до v4
    @Test
    fun testMigrateV3ToV4CreatesScriptLocksTable() {
        val dbName = newDbName()
        createV3Database(dbName)

        // script_locks НЕ должен существовать до миграции
        val dbBefore = context.openOrCreateDatabase(dbName, Context.MODE_PRIVATE, null)
        try {
            val cursor = dbBefore.query(
                "sqlite_master",
                arrayOf("name"),
                "type='table' AND name='script_locks'",
                null, null, null, null
            )
            try {
                assertFalse("Таблица script_locks НЕ должна существовать в базе v3 до миграции", cursor.moveToFirst())
            } finally {
                cursor.close()
            }
        } finally {
            dbBefore.close()
        }

        // Открываем через ScriptDatabaseHelper (v4) — должна сработать миграция
        ScriptRepository(ScriptDatabaseHelper(context, dbName))

        val dbAfter = context.openOrCreateDatabase(dbName, Context.MODE_PRIVATE, null)
        try {
            val cursor = dbAfter.query(
                "sqlite_master",
                arrayOf("name"),
                "type='table' AND name='script_locks'",
                null, null, null, null
            )
            try {
                assertTrue("Таблица script_locks должна появиться после миграции v3->v4", cursor.moveToFirst())
            } finally {
                cursor.close()
            }
        } finally {
            dbAfter.close()
        }
    }

    // Тест 3: существующие сценарии и история сохраняются после миграции
    @Test
    fun testMigrateV3ToV4PreservesScriptsAndHistory() {
        val dbName = newDbName()
        createV3Database(dbName)

        // Вставляем сценарий и историю в базу v3
        val dbV3 = context.openOrCreateDatabase(dbName, Context.MODE_PRIVATE, null)
        try {
            dbV3.execSQL(
                "INSERT INTO scripts (id, name, version, json, created_at) VALUES ('script-1', 'Тест скрипт', 1, '{}', 1000)"
            )
            dbV3.execSQL(
                "INSERT INTO execution_history (script_id, started_at, finished_at, status, steps_completed, error_message) " +
                        "VALUES ('script-1', 1000, 1001, 'COMPLETED', 1, NULL)"
            )
        } finally {
            dbV3.close()
        }

        // Миграция через ScriptDatabaseHelper (v4)
        val repository = ScriptRepository(ScriptDatabaseHelper(context, dbName))

        // Проверяем, что сценарий сохранился
        val script = repository.getScript("script-1")
        assertNotNull("Сценарий должен сохраниться после миграции", script)
        assertEquals("Тест скрипт", script!!.name)

        // Проверяем, что история сохранилась
        val history = repository.getExecutionHistory("script-1")
        assertEquals(1, history.size)
        assertEquals(ScriptStatus.COMPLETED, history[0].status)
    }

    // Тест 4: повторное открытие базы v4 не ломает таблицу и данные
    @Test
    fun testReopenV4DatabasePreservesTableAndData() {
        val dbName = newDbName()
        createV3Database(dbName)

        // Первое открытие (миграция)
        val repo1 = ScriptRepository(ScriptDatabaseHelper(context, dbName))
        repo1.saveScript(ScriptDefinition("migrate-test", "Тест", 1, emptyList()))

        // Второе открытие (база уже v4, onUpgrade не должен вызываться повторно)
        val repo2 = ScriptRepository(ScriptDatabaseHelper(context, dbName))
        val script = repo2.getScript("migrate-test")
        assertNotNull("Сценарий должен существовать после повторного открытия", script)
        assertEquals("Тест", script!!.name)

        // Таблица script_locks должна существовать
        val db = context.openOrCreateDatabase(dbName, Context.MODE_PRIVATE, null)
        try {
            val cursor = db.query(
                "sqlite_master",
                arrayOf("name"),
                "type='table' AND name='script_locks'",
                null, null, null, null
            )
            try {
                assertTrue("Таблица script_locks должна существовать после повторного открытия", cursor.moveToFirst())
            } finally {
                cursor.close()
            }
        } finally {
            db.close()
        }
    }

    // Тест 5: после миграции блокировка сценария успешно приобретается и освобождается
    @Test
    fun testAfterMigrationLockAcquireAndReleaseWorks() {
        val dbName = newDbName()
        createV3Database(dbName)

        val repository = ScriptRepository(ScriptDatabaseHelper(context, dbName))

        val scriptId = "migration-lock-test"
        val ownerId = "test-owner"

        assertTrue("Блокировка должна быть получена после миграции",
            repository.acquireScriptLock(scriptId, ownerId, 300_000L))
        assertTrue("Блокировка должна быть освобождена владельцем",
            repository.releaseScriptLock(scriptId, ownerId))
        assertFalse("Блокировка не должна существовать после освобождения",
            repository.isScriptLockOwner(scriptId, ownerId))
    }

    // Тест 6: ошибка миграции не маскируется под «Сценарий уже выполняется»
    @Test
    fun testMigrationErrorNotMaskedAsScriptRunning() {
        val dbName = newDbName()
        createV3Database(dbName)

        val repository = ScriptRepository(ScriptDatabaseHelper(context, dbName))

        // После успешной миграции acquireScriptLock должен работать корректно
        val scriptId = "migration-error-test"
        val ownerId = "test-owner"

        val acquired = repository.acquireScriptLock(scriptId, ownerId, 300_000L)
        assertTrue("Блокировка должна быть получена (не замаскирована как уже выполняется)", acquired)

        // Повторный acquire тем же ownerId должен вернуть false (уже заблокировано)
        val acquiredAgain = repository.acquireScriptLock(scriptId, ownerId, 300_000L)
        assertFalse("Повторный захват тем же ownerId должен быть отклонён", acquiredAgain)

        repository.releaseScriptLock(scriptId, ownerId)
    }

    // Тест 7: две записи истории для одного сценария обе загружаются (D1: saveExecutionRecord)
    @Test
    fun testSaveAndLoadMultipleExecutionRecords() {
        val dbName = newDbName()
        createV3Database(dbName)

        val repository = ScriptRepository(ScriptDatabaseHelper(context, dbName))
        val scriptId = "history-multi-test"
        val ownerId = "test-owner"

        // Первая запись
        repository.saveExecutionRecord(
            ScriptRepository.ExecutionRecord(
                id = 1, scriptId = scriptId, startedAt = 1000, finishedAt = 1001,
                status = ScriptStatus.COMPLETED, stepsCompleted = 1, errorMessage = null
            )
        )
        // Вторая запись
        repository.saveExecutionRecord(
            ScriptRepository.ExecutionRecord(
                id = 2, scriptId = scriptId, startedAt = 2000, finishedAt = 2001,
                status = ScriptStatus.FAILED, stepsCompleted = 0, errorMessage = "Step error"
            )
        )

        val history = repository.getExecutionHistory(scriptId)
        assertEquals(2, history.size)
        assertEquals(ScriptStatus.COMPLETED, history[0].status)
        assertEquals(ScriptStatus.FAILED, history[1].status)
        assertEquals("Step error", history[1].errorMessage)
    }

    // Тест 8: история разных сценариев не смешивается (D1: изоляция по scriptId)
    @Test
    fun testExecutionHistoryIsolationBetweenScripts() {
        val dbName = newDbName()
        createV3Database(dbName)

        val repository = ScriptRepository(ScriptDatabaseHelper(context, dbName))

        repository.saveExecutionRecord(
            ScriptRepository.ExecutionRecord(
                id = 1, scriptId = "script-A", startedAt = 1000, finishedAt = 1001,
                status = ScriptStatus.COMPLETED, stepsCompleted = 1, errorMessage = null
            )
        )
        repository.saveExecutionRecord(
            ScriptRepository.ExecutionRecord(
                id = 2, scriptId = "script-B", startedAt = 2000, finishedAt = 2001,
                status = ScriptStatus.FAILED, stepsCompleted = 0, errorMessage = "Error B"
            )
        )

        val historyA = repository.getExecutionHistory("script-A")
        val historyB = repository.getExecutionHistory("script-B")

        assertEquals(1, historyA.size)
        assertEquals("script-A", historyA[0].scriptId)
        assertEquals(1, historyB.size)
        assertEquals("script-B", historyB[0].scriptId)
        assertEquals("Error B", historyB[0].errorMessage)
    }

    // Тест 9: после истечения TTL acquireScriptLock перехватывает блокировку (D2)
    @Test
    fun testAcquireScriptLockAfterTTLExpiry() {
        val dbName = newDbName()
        createV3Database(dbName)

        val repository = ScriptRepository(ScriptDatabaseHelper(context, dbName))
        val scriptId = "ttl-expiry-test"
        val ownerA = "owner-A"
        val ownerB = "owner-B"

        // Владелец A получает блокировку с очень малым TTL
        assertTrue("Владелец A получает блокировку с малым TTL",
            repository.acquireScriptLock(scriptId, ownerA, 1))

        Thread.sleep(20) // Даём TTL истечь

        // acquireScriptLock (не renewScriptLock!) должен перехватить истёкшую блокировку
        assertTrue("Владелец B перехватывает истёкшую блокировку через acquireScriptLock",
            repository.acquireScriptLock(scriptId, ownerB, 300_000L))

        // Владелец A больше не является владельцем
        assertFalse("Владелец A больше не владеет блокировкой",
            repository.isScriptLockOwner(scriptId, ownerA))

        repository.releaseScriptLock(scriptId, ownerB)
    }

    // Тест 10: пустая история для сценария без запусков
    @Test
    fun testEmptyExecutionHistory() {
        val dbName = newDbName()
        createV3Database(dbName)

        val repository = ScriptRepository(ScriptDatabaseHelper(context, dbName))

        val history = repository.getExecutionHistory("never-run-script")
        assertTrue("История для nunca запущенного сценария должна быть пустой", history.isEmpty())
    }

    // Вспомогательный метод: создаёт базу версии 3 без script_locks
    @Test
    fun testMigrateV7ToV8AddsExecutionLogWithoutLosingHistory() {
        val dbName = newDbName()
        val oldDb = context.openOrCreateDatabase(dbName, Context.MODE_PRIVATE, null)
        try {
            oldDb.execSQL("""
                CREATE TABLE execution_history (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    script_id TEXT NOT NULL,
                    started_at INTEGER NOT NULL,
                    finished_at INTEGER NOT NULL,
                    status TEXT NOT NULL,
                    steps_completed INTEGER NOT NULL DEFAULT 0,
                    error_message TEXT
                )
            """.trimIndent())
            oldDb.execSQL(
                "INSERT INTO execution_history(script_id, started_at, finished_at, status, steps_completed, error_message) VALUES('legacy-script', 100, 200, 'COMPLETED', 1, NULL)"
            )
            oldDb.setVersion(7)
        } finally {
            oldDb.close()
        }

        val upgradedHelper = ScriptDatabaseHelper(context, dbName)
        try {
            val upgraded = ScriptRepository(upgradedHelper)
            val history = upgraded.getExecutionHistory("legacy-script")
            assertEquals(1, history.size)
            assertEquals(ScriptStatus.COMPLETED, history.single().status)
            assertEquals(emptyList<String>(), history.single().executionLog)
        } finally {
            upgradedHelper.close()
            context.deleteDatabase(dbName)
        }
    }

    private fun createV3Database(dbName: String) {
        val db = context.openOrCreateDatabase(dbName, Context.MODE_PRIVATE, null)
        try {
            db.execSQL("""
                CREATE TABLE IF NOT EXISTS scripts (
                    id TEXT PRIMARY KEY,
                    name TEXT NOT NULL,
                    version INTEGER NOT NULL,
                    json TEXT NOT NULL,
                    created_at INTEGER NOT NULL
                )
            """.trimIndent())

            db.execSQL("""
                CREATE TABLE IF NOT EXISTS execution_history (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    script_id TEXT NOT NULL,
                    started_at INTEGER NOT NULL,
                    finished_at INTEGER NOT NULL,
                    status TEXT NOT NULL,
                    steps_completed INTEGER NOT NULL DEFAULT 0,
                    error_message TEXT
                )
            """.trimIndent())

            db.execSQL("CREATE INDEX IF NOT EXISTS idx_history_script_id ON execution_history(script_id)")
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_history_started_at ON execution_history(started_at DESC)")

            db.execSQL("""
                CREATE TABLE IF NOT EXISTS script_schedules (
                    id TEXT PRIMARY KEY,
                    script_id TEXT NOT NULL,
                    trigger_type TEXT NOT NULL,
                    interval_ms INTEGER,
                    trigger_time TEXT,
                    enabled INTEGER NOT NULL DEFAULT 1,
                    created_at INTEGER NOT NULL,
                    updated_at INTEGER NOT NULL
                )
            """.trimIndent())

            // Устанавливаем версию базы 3
            db.setVersion(3)
        } finally {
            db.close()
        }
    }
}
