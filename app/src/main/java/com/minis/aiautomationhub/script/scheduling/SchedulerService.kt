package com.minis.aiautomationhub.script.scheduling

import android.content.Context
import android.content.SharedPreferences
import com.minis.aiautomationhub.script.ScheduleManager
import com.minis.aiautomationhub.script.ScriptRepository
import com.minis.aiautomationhub.script.ScriptStep
import com.minis.aiautomationhub.script.ScheduleStatus
import com.minis.aiautomationhub.script.automation.AutomationEngine
import com.minis.aiautomationhub.script.automation.ScriptExecutor
import java.time.Instant
import java.util.UUID

/**
 * Высокоуровневый сервис планирования фоновых заданий AI Automation Hub.
 *
 * Обёртка над [ScheduleManager] (WorkManager), добавляющая:
 * 1. Персистентную конфигурацию расписаний (включено/выключено, интервал, требование сети)
 * 2. Историю выполнений (запланированное vs фактическое время, статус, причина задержки)
 * 3. Интеграцию с [AutomationEngine] для проверки подключений перед запуском
 * 4. Честное документирование ограничений Android (WorkManager clamping, Battery Saver, задержки)
 *
 * Разделение ответственности:
 * - [ScheduleManager] — прямая работа с WorkManager (PeriodicWorkRequest, OneTimeWorkRequest)
 * - [SchedulerService] — бизнес-логика, история, конфигурация, UI-модель
 * - [AutomationEngine] — проверка подключений, выполнение сценария
 *
 * Ограничения Android (документируются в [AndroidBackgroundLimitations]):
 * - Минимальный интервал: 15 минут (WorkManager не поддерживает более частые периодические задачи)
 * - Максимальный интервал: 7 дней
 * - Точное время запуска не гарантируется (Android может отложить из-за Battery Saver, Doze, сети)
 * - Фоновое выполнение может быть полностью заблокировано настройками устройства
 */
internal fun clampScheduleIntervalMinutes(intervalMinutes: Long): Long =
    intervalMinutes.coerceIn(15L, 10_080L)

/** Stack-safe scan for browser actions, including arbitrarily nested control-flow branches. */
internal fun containsForegroundBrowserAction(steps: List<ScriptStep>): Boolean {
    val pending = java.util.ArrayDeque<ScriptStep>()
    steps.asReversed().forEach(pending::addLast)
    while (pending.isNotEmpty()) {
        val step = pending.removeLast()
        if (step is ScriptStep.BrowserAction) return true
        when (step) {
            is ScriptStep.Condition -> {
                step.onTrue.asReversed().forEach(pending::addLast)
                step.onFalse.asReversed().forEach(pending::addLast)
            }
            is ScriptStep.Loop -> step.body.asReversed().forEach(pending::addLast)
            is ScriptStep.Foreach -> step.body.asReversed().forEach(pending::addLast)
            is ScriptStep.UserConfirmation -> {
                step.onConfirm.asReversed().forEach(pending::addLast)
                step.onCancel.asReversed().forEach(pending::addLast)
            }
            else -> Unit
        }
    }
    return false
}

class SchedulerService private constructor(
    private val context: Context,
    private val scheduleManager: ScheduleManager,
    private val automationEngine: AutomationEngine,
    private val prefs: SharedPreferences
) {

    companion object {
        private const val PREFS_NAME = "ai_automation_hub_schedules"
        private const val SCHEDULE_PREFIX = "schedule_"
        private const val JOB_HISTORY_PREFIX = "job_"
        private const val MAX_JOB_HISTORY = 100

        @Volatile private var instance: SchedulerService? = null

        fun getInstance(context: Context): SchedulerService {
            return instance ?: synchronized(this) {
                instance ?: SchedulerService(
                    context = context.applicationContext,
                    scheduleManager = ScheduleManager(context.applicationContext),
                    automationEngine = AutomationEngine(
                        scriptExecutor = com.minis.aiautomationhub.script.ScriptRunner(context.applicationContext),
                        secretStore = com.minis.aiautomationhub.script.AppSecrets,
                        mcpClient = null,
                        connectorRegistry = null
                    ),
                    prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                ).also { instance = it }
            }
        }
    }

    // ==================== Создание / изменение / удаление расписаний ====================

    /**
     * Создаёт или обновляет расписание для сценария.
     *
     * @param scriptId идентификатор сценария
     * @param intervalMinutes интервал в минутах (15–10080, clamp через WorkManager)
     * @param requiresNetwork требуется ли сеть
     * @param enabled включить ли расписание сразу
     * @return результат операции
     */
    suspend fun createOrUpdateSchedule(
        scriptId: String,
        intervalMinutes: Long,
        requiresNetwork: Boolean,
        enabled: Boolean
    ): SchedulerResult {
        val script = ScriptRepository.getInstance(context).getScriptById(scriptId)
        if (script == null) {
            return SchedulerResult.Failed("Сценарий не найден: $scriptId", "SCRIPT_NOT_FOUND")
        }

        // Browser actions require the visible Browser Manager. Inspect every nested
        // branch iteratively; a shallow scan could schedule browser work in the background.
        val requiresForegroundBrowser = containsForegroundBrowserAction(script.steps)
        if (requiresForegroundBrowser) {
            return SchedulerResult.Failed(
                "Сценарий содержит действия браузера, которые требуют foreground и не могут выполняться в фоне.",
                "FOREGROUND_REQUIRED"
            )
        }

        val now = Instant.now()
        val safeInterval = clampScheduleIntervalMinutes(intervalMinutes)

        val config = ScheduleConfig(
            id = "schedule_$scriptId",
            scriptId = scriptId,
            intervalMinutes = safeInterval,
            requiresNetwork = requiresNetwork,
            enabled = enabled,
            createdAt = now,
            updatedAt = now
        )

        // Сохраняем конфигурацию
        val editor = prefs.edit()
        editor.putString("${SCHEDULE_PREFIX}${scriptId}", toJson(config))
        editor.putBoolean("enabled_$scriptId", enabled)
        editor.putLong("interval_$scriptId", safeInterval)
        editor.apply()

        // Если включено — регистрируем в ScheduleManager (WorkManager)
        if (enabled) {
            scheduleManager.schedulePeriodic(scriptId, safeInterval, requiresNetwork)
        } else {
            scheduleManager.cancelPeriodic(scriptId)
        }

        return SchedulerResult.Success(data = config)
    }

    /**
     * Удаляет расписание сценария.
     */
    suspend fun deleteSchedule(scriptId: String): SchedulerResult {
        val editor = prefs.edit()
        editor.remove("${SCHEDULE_PREFIX}${scriptId}")
        editor.remove("enabled_$scriptId")
        editor.remove("interval_$scriptId")
        editor.apply()

        scheduleManager.cancelPeriodic(scriptId)
        return SchedulerResult.Success(data = null)
    }

    /**
     * Включает или выключает расписание.
     */
    suspend fun setScheduleEnabled(scriptId: String, enabled: Boolean): SchedulerResult {
        val config = getScheduleConfig(scriptId) ?: return SchedulerResult.Failed("Расписание не найдено: $scriptId")
        val updated = config.copy(enabled = enabled, updatedAt = Instant.now())

        val editor = prefs.edit()
        editor.putString("${SCHEDULE_PREFIX}${scriptId}", toJson(updated))
        editor.putBoolean("enabled_$scriptId", enabled)
        editor.apply()

        if (enabled) {
            scheduleManager.schedulePeriodic(scriptId, updated.intervalMinutes, updated.requiresNetwork)
        } else {
            scheduleManager.cancelPeriodic(scriptId)
        }

        return SchedulerResult.Success(data = updated)
    }

    /**
     * Возвращает конфигурацию расписания по ID сценария.
     */
    fun getScheduleConfig(scriptId: String): ScheduleConfig? {
        val json = prefs.getString("${SCHEDULE_PREFIX}${scriptId}", null)
        return json?.let { fromJson(it) }
    }

    /**
     * Возвращает все расписания.
     */
    fun getAllSchedules(): List<ScheduleConfig> {
        val configs = mutableListOf<ScheduleConfig>()
        for (key in prefs.all.keys) {
            if (key.startsWith(SCHEDULE_PREFIX)) {
                prefs.getString(key, null)?.let { fromJson(it) }?.let { configs.add(it) }
            }
        }
        return configs.sortedBy { it.updatedAt.toEpochMilli() }
    }

    /**
     * Возвращает информацию для UI по сценарию (включая статус, следующее время, последнее выполнение).
     */
    fun getScheduleInfo(scriptId: String): ScheduleInfo? {
        val config = getScheduleConfig(scriptId) ?: return null
        val status = scheduleManager.statusOf(scriptId)
        val history = getJobHistory(scriptId)
        val lastRun = history.firstOrNull { it.status == JobExecutionStatus.COMPLETED || it.status == JobExecutionStatus.FAILED }

        val nextRun = if (config.enabled && status == ScheduleStatus.SCHEDULED) {
            Instant.now().plusSeconds(config.intervalMinutes * 60)
        } else null

        val limitations = AndroidBackgroundLimitations.getLimitationsDescription(config.requiresNetwork)

        return ScheduleInfo(
            config = config,
            status = status,
            nextRun = nextRun,
            lastRun = lastRun,
            requiresNetwork = config.requiresNetwork,
            canRunInBackground = status != ScheduleStatus.PAUSED && config.enabled,
            limitationsDescription = limitations
        )
    }

    // ==================== Разовый запуск ====================

    /**
     * Разовый запуск сценария в фоне.
     */
    suspend fun runOnce(scriptId: String): SchedulerResult {
        val script = ScriptRepository.getInstance(context).getScriptById(scriptId)
        if (script == null) {
            return SchedulerResult.Failed("Сценарий не найден: $scriptId", "SCRIPT_NOT_FOUND")
        }
        if (containsForegroundBrowserAction(script.steps)) {
            return SchedulerResult.Failed(
                "Сценарий содержит действия браузера, которые требуют foreground и не могут выполняться в фоне.",
                "FOREGROUND_REQUIRED"
            )
        }

        // Записываем planned execution
        val plannedTime = Instant.now()
        recordJobExecution(
            scheduleId = "once_$scriptId",
            scriptId = scriptId,
            plannedTime = plannedTime,
            status = JobExecutionStatus.PLANNED
        )

        scheduleManager.runOnce(scriptId)
        return SchedulerResult.Success(data = "Запуск запланирован")
    }

    /**
     * Разовый запуск с восстановлением из чекпоинта.
     */
    suspend fun runResume(scriptId: String): SchedulerResult {
        val script = ScriptRepository.getInstance(context).getScriptById(scriptId)
        if (script == null) {
            return SchedulerResult.Failed("Сценарий не найден: $scriptId", "SCRIPT_NOT_FOUND")
        }
        if (containsForegroundBrowserAction(script.steps)) {
            return SchedulerResult.Failed(
                "Сценарий содержит действия браузера, которые требуют foreground и не могут выполняться в фоне.",
                "FOREGROUND_REQUIRED"
            )
        }

        val plannedTime = Instant.now()
        recordJobExecution(
            scheduleId = "resume_$scriptId",
            scriptId = scriptId,
            plannedTime = plannedTime,
            status = JobExecutionStatus.PLANNED
        )

        scheduleManager.runResume(scriptId)
        return SchedulerResult.Success(data = "Возобновление запланировано")
    }

    // ==================== История выполнений ====================

    /**
     * Возвращает историю выполнений для сценария (последние N записей).
     */
    fun getJobHistory(scriptId: String, limit: Int = 50): List<JobExecutionRecord> {
        val records = mutableListOf<JobExecutionRecord>()
        for (key in prefs.all.keys) {
            if (key.startsWith("$JOB_HISTORY_PREFIX$scriptId-")) {
                prefs.getString(key, null)?.let { fromJobJson(it) }?.let { records.add(it) }
            }
        }
        return records.sortedByDescending { it.plannedTime.toEpochMilli() }.take(limit)
    }

    /**
     * Возвращает состояние планировщика для UI.
     */
    fun getSchedulerState(): SchedulerState {
        val allSchedules = getAllSchedules()
        if (allSchedules.isEmpty()) return SchedulerState.IDLE

        val anyEnabled = allSchedules.any { it.enabled }
        if (!anyEnabled) return SchedulerState.DISABLED

        val anyRunning = allSchedules.any { s ->
            scheduleManager.statusOf(s.scriptId) == ScheduleStatus.SCHEDULED
        }
        return if (anyRunning) SchedulerState.RUNNING else SchedulerState.SCHEDULED
    }

    // ==================== Приватные методы ====================

    private fun recordJobExecution(
        scheduleId: String,
        scriptId: String,
        plannedTime: Instant,
        status: JobExecutionStatus,
        delayReason: String? = null,
        error: String? = null,
        durationMs: Long? = null
    ) {
        val record = JobExecutionRecord(
            id = UUID.randomUUID().toString(),
            scheduleId = scheduleId,
            scriptId = scriptId,
            plannedTime = plannedTime,
            actualTime = null,
            status = status,
            delayReason = delayReason,
            error = error,
            durationMs = durationMs
        )
        val editor = prefs.edit()
        editor.putString("${JOB_HISTORY_PREFIX}${scriptId}-${record.id}", toJobJson(record))
        // Ограничиваем историю
        val history = getJobHistory(scriptId, limit = Int.MAX_VALUE)
        if (history.size > MAX_JOB_HISTORY) {
            history.takeLast(history.size - MAX_JOB_HISTORY).forEach { old ->
                editor.remove("${JOB_HISTORY_PREFIX}${scriptId}-${old.id}")
            }
        }
        editor.apply()
    }

    private fun toJson(config: ScheduleConfig): String {
        return buildString {
            append("{")
            append("\"id\":\"${config.id}\",")
            append("\"scriptId\":\"${config.scriptId}\",")
            append("\"intervalMinutes\":${config.intervalMinutes},")
            append("\"requiresNetwork\":${config.requiresNetwork},")
            append("\"enabled\":${config.enabled},")
            append("\"createdAt\":\"${config.createdAt.toString()}\",")
            append("\"updatedAt\":\"${config.updatedAt.toString()}\"")
            append("}")
        }
    }

    private fun fromJson(json: String): ScheduleConfig? {
        return try {
            val obj = org.json.JSONObject(json)
            ScheduleConfig(
                id = obj.getString("id"),
                scriptId = obj.getString("scriptId"),
                intervalMinutes = obj.getLong("intervalMinutes"),
                requiresNetwork = obj.getBoolean("requiresNetwork"),
                enabled = obj.getBoolean("enabled"),
                createdAt = Instant.parse(obj.getString("createdAt")),
                updatedAt = Instant.parse(obj.getString("updatedAt"))
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun toJobJson(record: JobExecutionRecord): String {
        return buildString {
            append("{")
            append("\"id\":\"${record.id}\",")
            append("\"scheduleId\":\"${record.scheduleId}\",")
            append("\"scriptId\":\"${record.scriptId}\",")
            append("\"plannedTime\":\"${record.plannedTime.toString()}\",")
            append("\"actualTime\":${if (record.actualTime == null) "null" else "\"${record.actualTime.toString()}\""},")
            append("\"status\":\"${record.status.name}\",")
            append("\"delayReason\":${if (record.delayReason == null) "null" else "\"${record.delayReason}\""},")
            append("\"error\":${if (record.error == null) "null" else "\"${record.error}\""},")
            append("\"durationMs\":${record.durationMs ?: "null"}")
            append("}")
        }
    }

    private fun fromJobJson(json: String): JobExecutionRecord? {
        return try {
            val obj = org.json.JSONObject(json)
            JobExecutionRecord(
                id = obj.getString("id"),
                scheduleId = obj.getString("scheduleId"),
                scriptId = obj.getString("scriptId"),
                plannedTime = Instant.parse(obj.getString("plannedTime")),
                actualTime = if (obj.isNull("actualTime")) null else Instant.parse(obj.getString("actualTime")),
                status = JobExecutionStatus.valueOf(obj.getString("status")),
                delayReason = if (obj.isNull("delayReason")) null else obj.getString("delayReason"),
                error = if (obj.isNull("error")) null else obj.getString("error"),
                durationMs = if (obj.isNull("durationMs")) null else obj.getLong("durationMs")
            )
        } catch (_: Exception) {
            null
        }
    }
}
