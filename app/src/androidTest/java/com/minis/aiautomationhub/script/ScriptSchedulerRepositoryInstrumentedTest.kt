package com.minis.aiautomationhub.script

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Инструментальные тесты ScriptSchedulerRepository на реальном SQLite (устройство/эмулятор).
 */
@RunWith(AndroidJUnit4::class)
class ScriptSchedulerRepositoryInstrumentedTest {

    private lateinit var context: Context
    private lateinit var helper: ScriptDatabaseHelper
    private lateinit var repo: ScriptSchedulerRepository
    private lateinit var scriptRepo: ScriptRepository

    @Before
    fun setUp() {
        context = androidx.test.core.app.ApplicationProvider.getApplicationContext()
        // Удаляем тестовую БД для изоляции
        context.deleteDatabase("ai_automation_hub_test.db")
        helper = ScriptDatabaseHelper(context, "ai_automation_hub_test.db")
        repo = ScriptSchedulerRepository(helper)
        scriptRepo = ScriptRepository(helper)
        // Создаём тестовый сценарий, на который ссылается расписание
        scriptRepo.saveScript(sampleScript())
    }

    @After
    fun tearDown() {
        helper.close()
        context.deleteDatabase("ai_automation_hub_test.db")
    }

    private fun sampleScript(id: String = "script-1") = ScriptDefinition(
        id = id,
        name = "Тестовый сценарий",
        version = 1,
        steps = listOf(ScriptStep.Delay(ms = 100))
    )

    private fun sampleIntervalSchedule(id: String = "sch-1", scriptId: String = "script-1") = ScriptSchedule(
        id = id,
        scriptId = scriptId,
        triggerType = ScheduleTriggerType.INTERVAL,
        intervalMs = 900_000L,
        triggerTime = null,
        enabled = true,
        createdAt = 1000L,
        updatedAt = 1000L
    )

    private fun sampleDailySchedule(id: String = "sch-daily", scriptId: String = "script-1") = ScriptSchedule(
        id = id,
        scriptId = scriptId,
        triggerType = ScheduleTriggerType.DAILY,
        intervalMs = null,
        triggerTime = "09:30",
        enabled = true,
        createdAt = 1000L,
        updatedAt = 1000L
    )

    @Test
    fun createAndReadScheduleById() {
        val created = repo.createSchedule(sampleIntervalSchedule())
        assertNotNull(created)
        assertEquals("sch-1", created)

        val loaded = repo.getSchedule("sch-1")
        assertNotNull(loaded)
        assertEquals("script-1", loaded!!.scriptId)
        assertEquals(ScheduleTriggerType.INTERVAL, loaded.triggerType)
        assertEquals(900_000L, loaded.intervalMs)
        assertNull(loaded.triggerTime)
        assertTrue(loaded.enabled)
    }

    @Test
    fun listSchedulesReturnsAll() {
        repo.createSchedule(sampleIntervalSchedule(id = "sch-1"))
        repo.createSchedule(sampleDailySchedule(id = "sch-2"))

        val all = repo.listSchedules()
        assertEquals(2, all.size)
    }

    @Test
    fun listSchedulesForScriptFiltersByScriptId() {
        scriptRepo.saveScript(sampleScript(id = "script-2"))
        repo.createSchedule(sampleIntervalSchedule(id = "sch-1", scriptId = "script-1"))
        repo.createSchedule(sampleIntervalSchedule(id = "sch-2", scriptId = "script-2"))

        val forScript1 = repo.listSchedulesForScript("script-1")
        assertEquals(1, forScript1.size)
        assertEquals("sch-1", forScript1[0].id)
    }

    @Test
    fun updateScheduleChangesFields() {
        repo.createSchedule(sampleIntervalSchedule(id = "sch-1"))
        val updated = sampleIntervalSchedule(id = "sch-1").copy(
            intervalMs = 1_800_000L,
            enabled = false,
            updatedAt = 2000L
        )
        assertTrue(repo.updateSchedule(updated))

        val loaded = repo.getSchedule("sch-1")!!
        assertEquals(1_800_000L, loaded.intervalMs)
        assertFalse(loaded.enabled)
        assertEquals(2000L, loaded.updatedAt)
        assertEquals(1000L, loaded.createdAt) // createdAt не меняется
    }

    @Test
    fun setEnabledTogglesFlag() {
        repo.createSchedule(sampleIntervalSchedule(id = "sch-1"))
        assertTrue(repo.setEnabled("sch-1", false, 3000L))
        assertFalse(repo.getSchedule("sch-1")!!.enabled)
        assertTrue(repo.setEnabled("sch-1", true, 4000L))
        assertTrue(repo.getSchedule("sch-1")!!.enabled)
    }

    @Test
    fun deleteScheduleRemovesIt() {
        repo.createSchedule(sampleIntervalSchedule(id = "sch-1"))
        assertTrue(repo.deleteSchedule("sch-1"))
        assertNull(repo.getSchedule("sch-1"))
        assertFalse(repo.deleteSchedule("sch-1")) // повторное удаление — false
    }

    @Test
    fun invalidScheduleIsRejectedOnCreate() {
        val bad = sampleIntervalSchedule(id = "sch-bad").copy(intervalMs = 1L) // ниже минимума 15 мин
        try {
            repo.createSchedule(bad)
            fail("Expected IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
            // ожидаемо
        }
        assertTrue(repo.listSchedules().isEmpty())
    }

    @Test
    fun scheduleSurvivesDatabaseReopen() {
        repo.createSchedule(sampleIntervalSchedule(id = "sch-1"))
        helper.close()

        // Переоткрываем БД
        val helper2 = ScriptDatabaseHelper(context, "ai_automation_hub_test.db")
        val repo2 = ScriptSchedulerRepository(helper2)
        val loaded = repo2.getSchedule("sch-1")
        assertNotNull(loaded)
        assertEquals("script-1", loaded!!.scriptId)
        helper2.close()
    }

    @Test
    fun migrationFromV1PreservesScriptsAndHistory() {
        // Создаём БД v1 вручную (только scripts + history, без script_schedules)
        context.deleteDatabase("ai_automation_hub_migration_test.db")
        val v1Db = android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(
            context.getDatabasePath("ai_automation_hub_migration_test.db"), null
        )
        v1Db.execSQL("""
            CREATE TABLE IF NOT EXISTS scripts (
                id TEXT PRIMARY KEY,
                name TEXT NOT NULL,
                version INTEGER NOT NULL,
                json TEXT NOT NULL,
                created_at INTEGER NOT NULL
            )
        """)
        v1Db.execSQL("""
            CREATE TABLE execution_history (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                script_id TEXT NOT NULL,
                started_at INTEGER NOT NULL,
                finished_at INTEGER NOT NULL,
                status TEXT NOT NULL,
                steps_completed INTEGER NOT NULL DEFAULT 0,
                error_message TEXT
            )
        """)
        v1Db.execSQL("INSERT INTO scripts VALUES ('old-script', 'Old', 1, '{\"id\":\"old-script\"}', 100)")
        v1Db.execSQL("INSERT INTO execution_history (script_id, started_at, finished_at, status, steps_completed) VALUES ('old-script', 100, 200, 'COMPLETED', 1)")
        // Устанавливаем user_version = 1, чтобы имитировать существующую БД версии 1
        v1Db.execSQL("PRAGMA user_version = 1")
        v1Db.close()

        // Открываем через helper v2 — должен сработать onUpgrade()
        val helper = ScriptDatabaseHelper(context, "ai_automation_hub_migration_test.db")
        val scriptRepo = ScriptRepository(helper)
        val scheduleRepo = ScriptSchedulerRepository(helper)

        // Старые данные на месте
        assertNotNull(scriptRepo.getScript("old-script"))
        assertEquals(1, scriptRepo.getExecutionHistory("old-script").size)

        // Новая таблица работает
        assertNotNull(scheduleRepo.createSchedule(sampleIntervalSchedule(id = "sch-new", scriptId = "old-script")))
        assertEquals(1, scheduleRepo.listSchedulesForScript("old-script").size)

        helper.close()
        context.deleteDatabase("ai_automation_hub_migration_test.db")
    }

    @Test
    fun deletingScriptAlsoDeletesItsSchedules() {
        repo.createSchedule(sampleIntervalSchedule(id = "sch-1", scriptId = "script-1"))
        assertEquals(1, repo.listSchedulesForScript("script-1").size)

        assertTrue(scriptRepo.deleteScript("script-1"))

        // Расписания удалены вместе со сценарием
        assertTrue(repo.listSchedulesForScript("script-1").isEmpty())
        assertNull(repo.getSchedule("sch-1"))
    }

    @Test
    fun corruptedScheduleRowDoesNotCrashList() {
        repo.createSchedule(sampleIntervalSchedule(id = "sch-1"))
        // Вставляем повреждённую запись напрямую
        val db = helper.writableDatabase
        db.execSQL("INSERT INTO script_schedules (id, script_id, trigger_type, interval_ms, trigger_time, enabled, created_at, updated_at) VALUES ('bad-row', 'script-1', 'interval', NULL, 'not-a-time', 1, 0, 0)")
        // trigger_time='not-a-time' для interval — валидатор бы отклонил, но в БД уже лежит

        val all = repo.listSchedules()
        // Повреждённая запись либо пропущена, либо прочитана — главное, что чтение не падает
        assertTrue(all.any { it.id == "sch-1" })
    }

    @Test
    fun createScheduleRejectsNonExistentScriptId() {
        val badSchedule = sampleIntervalSchedule(id = "sch-ghost", scriptId = "non-existent-script")
        try {
            repo.createSchedule(badSchedule)
            fail("Expected IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("non-existent-script"))
        }
        assertNull(repo.getSchedule("sch-ghost"))
    }

    @Test
    fun updateScheduleRejectsNonExistentScriptId() {
        // Сначала создаём валидное расписание
        repo.createSchedule(sampleIntervalSchedule(id = "sch-update", scriptId = "script-1"))
        // Пытаемся обновить, указав несуществующий scriptId
        val badUpdate = sampleIntervalSchedule(id = "sch-update", scriptId = "non-existent-script").copy(intervalMs = 1_800_000L)
        try {
            repo.updateSchedule(badUpdate)
            fail("Expected IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("non-existent-script"))
        }
        // Исходное расписание не изменилось
        val loaded = repo.getSchedule("sch-update")!!
        assertEquals(900_000L, loaded.intervalMs)
        assertEquals("script-1", loaded.scriptId)
    }
}