package com.minis.aiautomationhub.script.scheduling

import com.minis.aiautomationhub.script.ScheduleManager
import com.minis.aiautomationhub.script.ScriptDefinition
import com.minis.aiautomationhub.script.ScriptRepository
import com.minis.aiautomationhub.script.ScriptStep
import com.minis.aiautomationhub.script.ScheduleStatus
import com.minis.aiautomationhub.script.SecretStore
import com.minis.aiautomationhub.script.ToolResult
import com.minis.aiautomationhub.script.UserConfirmationHandler
import com.minis.aiautomationhub.script.automation.AutomationEngine
import com.minis.aiautomationhub.script.automation.ScriptExecutor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import kotlinx.coroutines.runBlocking
import android.content.Context
import android.content.SharedPreferences
import java.time.Instant

/**
 * Тесты SchedulerService (ПРОМПТ 10/17).
 *
 * Покрывают:
 * - Создание и обновление расписаний
 * - Получение расписаний и информации для UI
 * - Включение/выключение расписаний
 * - Удаление расписаний
 * - Разовый запуск и возобновление
 * - Запись и получение истории выполнений
 * - Состояние планировщика
 */
class SchedulerServiceTest {

    private lateinit var service: SchedulerService
    private lateinit var fakePrefs: FakeSharedPreferences
    private lateinit var fakeScheduleManager: FakeScheduleManager
    private lateinit var fakeAutomationEngine: FakeAutomationEngine

    @Before
    fun setUp() {
        fakePrefs = FakeSharedPreferences()
        fakeScheduleManager = FakeScheduleManager()
        fakeAutomationEngine = FakeAutomationEngine()
        service = SchedulerService(
            context = FakeContext(),
            scheduleManager = fakeScheduleManager,
            automationEngine = fakeAutomationEngine,
            prefs = fakePrefs
        )
    }

    // ==================== СОЗДАНИЕ / ОБНОВЛЕНИЕ ====================

    @Test
    fun `create schedule stores config and registers in WorkManager`() = runBlocking {
        // Подготавливаем сценарий в репозитории
        FakeScriptRepository.scripts["script-1"] = ScriptDefinition(
            id = "script-1",
            name = "Тестовый сценарий",
            version = 1,
            steps = listOf(ScriptStep.Log(message = "Привет"))
        )

        val result = service.createOrUpdateSchedule(
            scriptId = "script-1",
            intervalMinutes = 60,
            requiresNetwork = true,
            enabled = true
        )

        assertTrue(result is SchedulerResult.Success)
        val config = service.getScheduleConfig("script-1")
        assertNotNull(config)
        assertEquals("script-1", config!!.scriptId)
        assertEquals(60, config.intervalMinutes)
        assertTrue(config.requiresNetwork)
        assertTrue(config.enabled)

        // Проверяем, что ScheduleManager был вызван
        assertTrue(fakeScheduleManager.schedulePeriodicCalled)
        assertEquals("script-1", fakeScheduleManager.lastScriptId)
        assertEquals(60L, fakeScheduleManager.lastIntervalMinutes)
        assertTrue(fakeScheduleManager.lastRequiresNetwork)
    }

    @Test
    fun `create schedule clamps interval to WorkManager bounds`() = runBlocking {
        FakeScriptRepository.scripts["script-2"] = ScriptDefinition(
            id = "script-2",
            name = "Тест 2",
            version = 1,
            steps = emptyList()
        )

        val result = service.createOrUpdateSchedule(
            scriptId = "script-2",
            intervalMinutes = 5, // ниже минимума 15
            requiresNetwork = false,
            enabled = true
        )

        assertTrue(result is SchedulerResult.Success)
        val config = service.getScheduleConfig("script-2")
        assertEquals(15L, config!!.intervalMinutes) // зажато до минимума
    }

    @Test
    fun `create schedule for nonexistent script fails`() = runBlocking {
        val result = service.createOrUpdateSchedule(
            scriptId = "nonexistent",
            intervalMinutes = 60,
            requiresNetwork = false,
            enabled = true
        )
        assertTrue(result is SchedulerResult.Failed)
        assertEquals("SCRIPT_NOT_FOUND", (result as SchedulerResult.Failed).code)
    }

    @Test
    fun `create schedule with foreground browser step fails`() = runBlocking {
        FakeScriptRepository.scripts["script-3"] = ScriptDefinition(
            id = "script-3",
            name = "Браузер",
            version = 1,
            steps = listOf(
                ScriptStep.BrowserAction(
                    operation = com.minis.aiautomationhub.script.BrowserOperation.READ_TEXT,
                    selector = "body"
                )
            )
        )

        val result = service.createOrUpdateSchedule(
            scriptId = "script-3",
            intervalMinutes = 60,
            requiresNetwork = false,
            enabled = true
        )
        assertTrue(result is SchedulerResult.Failed)
        assertEquals("FOREGROUND_REQUIRED", (result as SchedulerResult.Failed).code)
    }

    // ==================== ПОЛУЧЕНИЕ ====================

    @Test
    fun `get all schedules`() = runBlocking {
        FakeScriptRepository.scripts["s1"] = ScriptDefinition(
            id = "s1", name = "S1", version = 1,
            steps = listOf(ScriptStep.Log(message = "test"))
        )
        FakeScriptRepository.scripts["s2"] = ScriptDefinition(
            id = "s2", name = "S2", version = 1,
            steps = listOf(ScriptStep.Log(message = "test"))
        )

        service.createOrUpdateSchedule("s1", 60, false, true)
        service.createOrUpdateSchedule("s2", 120, true, false)

        val all = service.getAllSchedules()
        assertEquals(2, all.size)
        assertTrue(all.any { it.scriptId == "s1" })
        assertTrue(all.any { it.scriptId == "s2" })
    }

    @Test
    fun `get schedule info`() = runBlocking {
        FakeScriptRepository.scripts["s-info"] = ScriptDefinition(
            id = "s-info", name = "Info", version = 1,
            steps = listOf(ScriptStep.Log(message = "test"))
        )

        service.createOrUpdateSchedule("s-info", 60, true, true)

        val info = service.getScheduleInfo("s-info")
        assertNotNull(info)
        assertEquals("s-info", info!!.config.scriptId)
        assertTrue(info.requiresNetwork)
        assertNotNull(info.limitationsDescription)
        assertTrue(info.limitationsDescription.contains("15 минут"))
    }

    @Test
    fun `get schedule info returns null for missing`() {
        assertNull(service.getScheduleInfo("nonexistent"))
    }

    // ==================== ВКЛЮЧЕНИЕ / ВЫКЛЮЧЕНИЕ ====================

    @Test
    fun `disable schedule`() = runBlocking {
        FakeScriptRepository.scripts["s-dis"] = ScriptDefinition(
            id = "s-dis", name = "Disable", version = 1,
            steps = listOf(ScriptStep.Log(message = "test"))
        )

        service.createOrUpdateSchedule("s-dis", 60, false, true)
        assertTrue(service.getScheduleConfig("s-dis")!!.enabled)

        val result = service.setScheduleEnabled("s-dis", false)
        assertTrue(result is SchedulerResult.Success)

        val config = service.getScheduleConfig("s-dis")
        assertFalse(config!!.enabled)
        // Проверяем, что ScheduleManager.cancelPeriodic был вызван
        assertTrue(fakeScheduleManager.cancelCalled)
        assertEquals("s-dis", fakeScheduleManager.lastCancelledScriptId)
    }

    @Test
    fun `enable schedule`() = runBlocking {
        FakeScriptRepository.scripts["s-en"] = ScriptDefinition(
            id = "s-en", name = "Enable", version = 1,
            steps = listOf(ScriptStep.Log(message = "test"))
        )

        service.createOrUpdateSchedule("s-en", 60, false, false)
        assertFalse(service.getScheduleConfig("s-en")!!.enabled)

        val result = service.setScheduleEnabled("s-en", true)
        assertTrue(result is SchedulerResult.Success)

        val config = service.getScheduleConfig("s-en")
        assertTrue(config!!.enabled)
        assertTrue(fakeScheduleManager.schedulePeriodicCalled)
    }

    // ==================== УДАЛЕНИЕ ====================

    @Test
    fun `delete schedule removes config and cancels WorkManager`() = runBlocking {
        FakeScriptRepository.scripts["s-del"] = ScriptDefinition(
            id = "s-del", name = "Delete", version = 1,
            steps = listOf(ScriptStep.Log(message = "test"))
        )

        service.createOrUpdateSchedule("s-del", 60, false, true)
        assertNotNull(service.getScheduleConfig("s-del"))

        val result = service.deleteSchedule("s-del")
        assertTrue(result is SchedulerResult.Success)

        assertNull(service.getScheduleConfig("s-del"))
        assertTrue(fakeScheduleManager.cancelCalled)
        assertEquals("s-del", fakeScheduleManager.lastCancelledScriptId)
    }

    @Test
    fun `delete nonexistent schedule succeeds`() = runBlocking {
        val result = service.deleteSchedule("nonexistent")
        assertTrue(result is SchedulerResult.Success)
    }

    // ==================== РАЗОВЫЙ ЗАПУСК ====================

    @Test
    fun `run once schedules execution`() = runBlocking {
        FakeScriptRepository.scripts["s-once"] = ScriptDefinition(
            id = "s-once", name = "Once", version = 1,
            steps = listOf(ScriptStep.Log(message = "test"))
        )

        val result = service.runOnce("s-once")
        assertTrue(result is SchedulerResult.Success)

        // Проверяем, что запись в истории создана
        val history = service.getJobHistory("s-once")
        assertTrue(history.isNotEmpty())
        assertEquals(JobExecutionStatus.PLANNED, history.first().status)
        assertEquals("once_s-once", history.first().scheduleId)
    }

    @Test
    fun `run resume schedules resumption`() = runBlocking {
        FakeScriptRepository.scripts["s-resume"] = ScriptDefinition(
            id = "s-resume", name = "Resume", version = 1,
            steps = listOf(ScriptStep.Log(message = "test"))
        )

        val result = service.runResume("s-resume")
        assertTrue(result is SchedulerResult.Success)

        val history = service.getJobHistory("s-resume")
        assertTrue(history.isNotEmpty())
        assertEquals("resume_s-resume", history.first().scheduleId)
    }

    // ==================// ИСТОРИЯ ====================

    @Test
    fun `job history is limited`() = runBlocking {
        FakeScriptRepository.scripts["s-hist"] = ScriptDefinition(
            id = "s-hist", name = "History", version = 1,
            steps = listOf(ScriptStep.Log(message = "test"))
        )

        // Создаём много записей через runOnce
        repeat(150) {
            service.runOnce("s-hist")
        }

        val history = service.getJobHistory("s-hist", limit = 10)
        assertEquals(10, history.size)
    }

    // ==================// СОСТОЯНИЕ ПЛАНИРОВЩИКА ====================

    @Test
    fun `scheduler state idle when no schedules`() {
        assertEquals(SchedulerState.IDLE, service.getSchedulerState())
    }

    @Test
    fun `scheduler state scheduled when enabled schedules exist`() = runBlocking {
        FakeScriptRepository.scripts["s-state"] = ScriptDefinition(
            id = "s-state", name = "State", version = 1,
            steps = listOf(ScriptStep.Log(message = "test"))
        )

        service.createOrUpdateSchedule("s-state", 60, false, true)
        assertEquals(SchedulerState.SCHEDULED, service.getSchedulerState())
    }

    @Test
    fun `scheduler state disabled when all schedules disabled`() = runBlocking {
        FakeScriptRepository.scripts["s-dis2"] = ScriptDefinition(
            id = "s-dis2", name = "Disabled", version = 1,
            steps = listOf(ScriptStep.Log(message = "test"))
        )

        service.createOrUpdateSchedule("s-dis2", 60, false, false)
        assertEquals(SchedulerState.DISABLED, service.getSchedulerState())
    }

    // ==================== ТЕСТОВЫЕ ДВОЙНИКИ ====================

    private class FakeContext : Context() {
        override fun getSystemService(name: String): Any? = null
        override fun getSharedPreferences(name: String, mode: Int): SharedPreferences = fakePrefs
        override fun getPackageName(): String = "com.minis.aiautomationhub.test"
        override fun getContentResolver(): android.content.ContentResolver = FakeContentResolver()
    }

    private class FakeContentResolver : android.content.ContentResolver() {
        override fun query(uri: android.net.Uri?, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): android.database.Cursor? = null
        override fun getType(uri: android.net.Uri?): String? = null
        override fun insert(uri: android.net.Uri?, values: android.content.ContentValues?): android.net.Uri? = null
        override fun bulkInsert(uri: android.net.Uri?, values: Array<out android.content.ContentValues>?): Int = 0
        override fun delete(uri: android.net.Uri?, selection: String?, selectionArgs: Array<out String>?): Int = 0
        override fun update(uri: android.net.Uri?, values: android.content.ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
        override fun openFileDescriptor(uri: android.net.Uri?, mode: String?, signalHandler: android.os.CancellationSignal?): android.os.ParcelFileDescriptor? = null
        override fun openAssetFileDescriptor(uri: android.net.Uri?, mode: String?, signalHandler: android.os.CancellationSignal?): android.content.res.AssetFileDescriptor? = null
        override fun openTypedAssetFileDescriptor(uri: android.net.Uri?, mimeType: String?, opts: Bundle?, signalHandler: android.os.CancellationSignal?): android.content.res.AssetFileDescriptor? = null
    }

    private class FakeSharedPreferences : SharedPreferences {
        private val map = mutableMapOf<String, Any>()

        override fun getAll(): Map<String, Any> = map.toMap()
        override fun getString(key: String, defValue: String?): String? = map[key] as? String ?: defValue
        override fun getStringSet(key: String, defValue: Set<String>?): Set<String>? = null
        override fun getInt(key: String, defValue: Int): Int = map[key] as? Int ?: defValue
        override fun getLong(key: String, defValue: Long): Long = map[key] as? Long ?: defValue
        override fun getFloat(key: String, defValue: Float): Float = map[key] as? Float ?: defValue
        override fun getBoolean(key: String, defValue: Boolean): Boolean = map[key] as? Boolean ?: defValue
        override fun contains(key: String): Boolean = map.containsKey(key)
        override fun edit(): Editor = FakeEditor(map)
        override fun registerOnSharedPreferenceChangeListener(listener: OnSharedPreferenceChangeListener) {}
        override fun unregisterOnSharedPreferenceChangeListener(listener: OnSharedPreferenceChangeListener) {}
    }

    private class FakeEditor(private val map: MutableMap<String, Any>) : SharedPreferences.Editor {
        override fun putString(key: String, value: String): Editor { map[key] = value; return this }
        override fun putStringSet(key: String, values: Set<String>?): Editor { map[key] = values; return this }
        override fun putInt(key: String, value: Int): Editor { map[key] = value; return this }
        override fun putLong(key: String, value: Long): Editor { map[key] = value; return this }
        override fun putFloat(key: String, value: Float): Editor { map[key] = value; return this }
        override fun putBoolean(key: String, value: Boolean): Editor { map[key] = value; return this }
        override fun remove(key: String): Editor { map.remove(key); return this }
        override fun clear(): Editor { map.clear(); return this }
        override fun commit(): Boolean = true
        override fun apply() {}
    }

    private class FakeScheduleManager : ScheduleManager(FakeContext()) {
        var schedulePeriodicCalled = false
        var cancelCalled = false
        var lastScriptId: String? = null
        var lastIntervalMinutes: Long? = null
        var lastRequiresNetwork: Boolean? = null
        var lastCancelledScriptId: String? = null

        override fun schedulePeriodic(scriptId: String, intervalMinutes: Long, requiresNetwork: Boolean = false) {
            schedulePeriodicCalled = true
            lastScriptId = scriptId
            lastIntervalMinutes = intervalMinutes
            lastRequiresNetwork = requiresNetwork
        }

        override fun cancelPeriodic(scriptId: String) {
            cancelCalled = true
            lastCancelledScriptId = scriptId
        }
    }

    private class FakeAutomationEngine : AutomationEngine(
        scriptExecutor = FakeScriptExecutor(),
        secretStore = FakeSecretStore(),
        mcpClient = null,
        connectorRegistry = null
    )

    private class FakeScriptExecutor : ScriptExecutor {
        override suspend fun run(script: ScriptDefinition, resume: Boolean = false, confirmationHandler: UserConfirmationHandler? = null): com.minis.aiautomationhub.script.ExecutionResult {
            return com.minis.aiautomationhub.script.ExecutionResult(
                status = com.minis.aiautomationhub.script.ScriptStatus.COMPLETED,
                log = listOf("Test execution"),
                durationMs = 100
            )
        }
        override fun isRunning(scriptId: String): Boolean = false
        override fun cancel(scriptId: String) {}
        override suspend fun approvePending(script: ScriptDefinition): com.minis.aiautomationhub.script.ExecutionResult {
            return com.minis.aiautomationhub.script.ExecutionResult(
                status = com.minis.aiautomationhub.script.ScriptStatus.FAILED,
                log = listOf("No pending"),
                durationMs = 0,
                error = "NO_PENDING"
            )
        }
        override fun rejectPending(script: ScriptDefinition): Boolean = false
    }

    private class FakeSecretStore : SecretStore {
        override fun get(name: String): String? = null
        override fun put(name: String, value: String) {}
        override fun delete(name: String) {}
        override fun names(): List<String> = emptyList()
        override fun replaceAll(values: Map<String, String>) {}
        override fun corruptedNames(): Set<String> = emptySet()
    }
}

// Вспомогательное хранилище сценариев для тестов
object FakeScriptRepository {
    val scripts = mutableMapOf<String, ScriptDefinition>()
}
