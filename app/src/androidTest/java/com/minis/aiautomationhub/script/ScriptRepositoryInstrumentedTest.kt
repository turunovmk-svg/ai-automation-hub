package com.minis.aiautomationhub.script

import android.content.ContentValues
import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Инструментальные тесты ScriptRepository — проверяют НАСТОЯЩИЙ android.database.sqlite
 * (SQLiteOpenHelper) на устройстве/эмуляторе.
 *
 * Запуск: ./gradlew :app:connectedDebugAndroidTest
 * (требуется подключённое устройство или запущенный эмулятор)
 */
@RunWith(AndroidJUnit4::class)
class ScriptRepositoryInstrumentedTest {

    private lateinit var context: Context
    private lateinit var helper: ScriptDatabaseHelper
    private lateinit var repository: ScriptRepository

    @Before
    fun setUp() {
        context = InstrumentationRegistry.getInstrumentation().targetContext
        helper = ScriptDatabaseHelper(context)
        repository = ScriptRepository(helper)
        repository.clearAll()
    }

    @After
    fun tearDown() {
        try {
            repository.clearAll()
        } finally {
            helper.close()
        }
    }

    private fun sampleScript(id: String = "script-1", name: String = "Тестовый сценарий") = ScriptDefinition(
        id = id,
        name = name,
        version = 1,
        steps = listOf(
            ScriptStep.SetVariable(key = "a", value = ScriptValue.Num(1.0)),
            ScriptStep.Delay(ms = 10)
        )
    )

    @Test
    fun savesScriptAndReadsItById() {
        assertTrue(repository.saveScript(sampleScript()))
        val loaded = repository.getScript("script-1")
        assertNotNull(loaded)
        assertEquals("script-1", loaded!!.id)
        assertEquals("Тестовый сценарий", loaded.name)
        assertEquals(2, loaded.steps.size)
    }

    @Test
    fun updatesExistingScript() {
        assertTrue(repository.saveScript(sampleScript(name = "Имя v1")))
        assertTrue(repository.saveScript(sampleScript(name = "Имя v2")))
        val loaded = repository.getScript("script-1")
        assertNotNull(loaded)
        assertEquals("Имя v2", loaded!!.name)
        assertEquals(1, repository.listScripts().size)
    }

    @Test
    fun listsSavedScripts() {
        repository.saveScript(sampleScript(id = "a", name = "A"))
        repository.saveScript(sampleScript(id = "b", name = "B"))
        val list = repository.listScripts()
        assertEquals(2, list.size)
        assertTrue(list.any { it.id == "a" && it.name == "A" })
        assertTrue(list.any { it.id == "b" && it.name == "B" })
    }

    @Test
    fun savesCompletedHistoryRecord() {
        repository.saveScript(sampleScript())
        val saved = repository.saveExecutionRecord(
            ScriptRepository.ExecutionRecord(
                id = 1L,
                scriptId = "script-1",
                startedAt = 1000L,
                finishedAt = 2000L,
                status = ScriptStatus.COMPLETED,
                stepsCompleted = 2,
                errorMessage = null
            )
        )
        assertTrue(saved)
        val history = repository.getExecutionHistory("script-1")
        assertEquals(1, history.size)
        assertEquals(ScriptStatus.COMPLETED, history[0].status)
        assertEquals(2, history[0].stepsCompleted)
        assertEquals(1000L, history[0].startedAt)
        assertEquals(2000L, history[0].finishedAt)
        assertNull(history[0].errorMessage)
    }

    @Test
    fun savesFailedAndCancelledHistoryRecords() {
        repository.saveScript(sampleScript())
        repository.saveExecutionRecord(
            ScriptRepository.ExecutionRecord(1L, "script-1", 1L, 2L, ScriptStatus.FAILED, 1, "boom")
        )
        repository.saveExecutionRecord(
            ScriptRepository.ExecutionRecord(2L, "script-1", 3L, 4L, ScriptStatus.CANCELLED, 0, null)
        )
        val history = repository.getExecutionHistory("script-1")
        assertEquals(2, history.size)
        val failed = history.first { it.status == ScriptStatus.FAILED }
        assertEquals("boom", failed.errorMessage)
        val cancelled = history.first { it.status == ScriptStatus.CANCELLED }
        assertEquals(0, cancelled.stepsCompleted)
    }

    @Test
    fun historySurvivesDatabaseReopen() {
        repository.saveScript(sampleScript())
        repository.saveExecutionRecord(
            ScriptRepository.ExecutionRecord(1L, "script-1", 10L, 20L, ScriptStatus.COMPLETED, 2, null)
        )
        // Закрываем БД и открываем заново — данные должны сохраниться
        helper.close()

        val reopenedHelper = ScriptDatabaseHelper(context)
        val reopened = ScriptRepository(reopenedHelper)
        val history = reopened.getExecutionHistory("script-1")
        assertEquals(1, history.size)
        assertEquals(ScriptStatus.COMPLETED, history[0].status)
        assertNotNull(reopened.getScript("script-1"))
        reopenedHelper.close()
    }

    @Test
    fun historyIsLimitedToThousandRecords() {
        repository.saveScript(sampleScript())
        for (i in 1..1005) {
            repository.saveExecutionRecord(
                ScriptRepository.ExecutionRecord(
                    id = i.toLong(),
                    scriptId = "script-1",
                    startedAt = i.toLong(),
                    finishedAt = i.toLong(),
                    status = ScriptStatus.COMPLETED,
                    stepsCompleted = 1,
                    errorMessage = null
                )
            )
        }
        val total = repository.getExecutionHistory("script-1", limit = 5000).size
        assertTrue("Ожидалось не более 1000 записей, получено $total", total <= 1000)
        assertTrue("Ожидалось сохранение части записей, получено $total", total > 0)
    }

    @Test
    fun corruptedDataDoesNotCrashReads() {
        repository.saveScript(sampleScript())
        // Повреждённый JSON сценария
        val db = helper.writableDatabase
        val values = ContentValues().apply {
            put("id", "broken-script")
            put("name", "Broken")
            put("version", 1)
            put("json", "{ this is not json")
            put("created_at", 1L)
        }
        db.insert("scripts", null, values)

        // Неизвестный статус в истории
        val historyValues = ContentValues().apply {
            put("script_id", "script-1")
            put("started_at", 5L)
            put("finished_at", 6L)
            put("status", "WEIRD_STATUS")
            put("steps_completed", 1)
            put("error_message", null as String?)
        }
        db.insert("execution_history", null, historyValues)

        assertNull(repository.getScript("broken-script"))
        val history = repository.getExecutionHistory("script-1")
        assertTrue(history.any { it.status == ScriptStatus.FAILED })
    }

    @Test
    fun deletingScriptRemovesItsHistory() {
        repository.saveScript(sampleScript())
        repository.saveExecutionRecord(
            ScriptRepository.ExecutionRecord(1L, "script-1", 1L, 2L, ScriptStatus.COMPLETED, 1, null)
        )
        assertTrue(repository.deleteScript("script-1"))
        assertNull(repository.getScript("script-1"))
        assertTrue(repository.getExecutionHistory("script-1").isEmpty())
        assertFalse(repository.listScripts().any { it.id == "script-1" })
    }
}
