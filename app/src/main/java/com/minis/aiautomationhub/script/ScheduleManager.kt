package com.minis.aiautomationhub.script

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

internal const val MIN_SCHEDULE_INTERVAL_MINUTES = 15L
internal const val MAX_SCHEDULE_INTERVAL_MINUTES = 10_080L // 7 days

/** Clamp persisted/imported intervals to the bounds accepted by WorkManager. */
internal fun normalizeScheduleIntervalMinutes(value: Long): Long =
    value.coerceIn(MIN_SCHEDULE_INTERVAL_MINUTES, MAX_SCHEDULE_INTERVAL_MINUTES)

/** Recursively identify steps that need an available network before background execution. */
internal fun stepsRequireNetwork(steps: List<ScriptStep>): Boolean = steps.any { step ->
    when (step) {
        is ScriptStep.HttpRequest, is ScriptStep.OpenUrl, is ScriptStep.BrowserAction, is ScriptStep.XPublishText -> true
        is ScriptStep.Condition -> stepsRequireNetwork(step.onTrue) || stepsRequireNetwork(step.onFalse)
        is ScriptStep.UserConfirmation -> stepsRequireNetwork(step.onConfirm) || stepsRequireNetwork(step.onCancel)
        is ScriptStep.Loop -> stepsRequireNetwork(step.body)
        is ScriptStep.Foreach -> stepsRequireNetwork(step.body)
        else -> false
    }
}

internal fun stepsRequireForegroundBrowser(steps: List<ScriptStep>): Boolean = steps.any { step ->
    when (step) {
        is ScriptStep.BrowserAction -> true
        is ScriptStep.Condition -> stepsRequireForegroundBrowser(step.onTrue) || stepsRequireForegroundBrowser(step.onFalse)
        is ScriptStep.UserConfirmation -> stepsRequireForegroundBrowser(step.onConfirm) || stepsRequireForegroundBrowser(step.onCancel)
        is ScriptStep.Loop -> stepsRequireForegroundBrowser(step.body)
        is ScriptStep.Foreach -> stepsRequireForegroundBrowser(step.body)
        else -> false
    }
}

/**
 * Управление расписанием фонового выполнения сценариев.
 *
 * - [schedulePeriodic] — уникальная периодическая задача по scriptId
 * - [cancel] — отмена по имени задачи
 * - [runOnce] — разовый запуск (кнопка «Запустить в фоне»)
 * - [cancelAll] — отмена всех задач (при выходе/очистке)
 *
 * Именование задач: "script_<id>_periodic" / "script_<id>_once" —
 * гарантирует отсутствие дублей: ExistingPeriodicWorkPolicy.UPDATE
 * заменяет старую задачу вместо создания второй.
 */
class ScheduleManager(private val context: Context) {

    companion object {
        private const val WORK_TAG = "ai_automation_hub_script_work"
    }

    /** PC-04:持久ный статус расписания для UI (PENDING_NETWORK/SCHEDULED/NOT_SCHEDULED). */
    private val statusPrefs = context.getSharedPreferences("ai_automation_hub_schedule_status", Context.MODE_PRIVATE)

    /** Записать фактическое состояние ожидающего/активного запуска. */
    fun setStatus(scriptId: String, status: ScheduleStatus) {
        statusPrefs.edit().putString("status_$scriptId", status.name).apply()
    }

    /**
     * PC-04: отметить, что воркер фактически стартовал (ожидание сети завершилось).
     * Вызывается из [ScriptRunnerWorker.doWork] после успешного запуска.
     */
    fun markExecutionStarted(scriptId: String) {
        if (statusOf(scriptId) == ScheduleStatus.PENDING_NETWORK) {
            setStatus(scriptId, ScheduleStatus.SCHEDULED)
        }
    }

    /** Текущее состояние запуска для пользователя. */
    fun statusOf(scriptId: String): ScheduleStatus {
        val raw = try {
            statusPrefs.getString("status_$scriptId", ScheduleStatus.NOT_SCHEDULED.name)
        } catch (_: ClassCastException) {
            null
        }
        return ScheduleStatus.values().firstOrNull { it.name == raw } ?: ScheduleStatus.NOT_SCHEDULED
    }

    private val workManager = WorkManager.getInstance(context)

    private fun backgroundExecutionEnabled(): Boolean = try {
        context.getSharedPreferences("ai_automation_hub_settings", Context.MODE_PRIVATE)
            .getBoolean("background_enabled", false)
    } catch (_: ClassCastException) {
        // Fail closed if a legacy/corrupt preference is not actually a Boolean.
        false
    }

    /** Запланировать периодическое выполнение сценария. */
    fun schedulePeriodic(scriptId: String, intervalMinutes: Long, requiresNetwork: Boolean = false) {
        require(scriptId.isNotBlank()) { "scriptId не может быть пустым" }
        val script = ScriptRepository.getInstance(context).getScriptById(scriptId)
            ?: run {
                cancelPeriodic(scriptId)
                throw IllegalArgumentException("Сценарий не найден: $scriptId")
            }
        if (stepsRequireForegroundBrowser(script.steps)) {
            setStatus(scriptId, ScheduleStatus.PAUSED)
            workManager.cancelUniqueWork(periodicWorkName(scriptId))
            workManager.cancelUniqueWork(onceWorkName(scriptId))
            return
        }
        if (!backgroundExecutionEnabled()) {
            setStatus(scriptId, ScheduleStatus.PAUSED)
            workManager.cancelUniqueWork(periodicWorkName(scriptId))
            workManager.cancelUniqueWork(onceWorkName(scriptId))
            throw IllegalStateException("Фоновое выполнение отключено в настройках приложения")
        }
        val networkRequired = requiresNetwork || script?.let { stepsRequireNetwork(it.steps) } == true
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(if (networkRequired) NetworkType.CONNECTED else NetworkType.NOT_REQUIRED)
            .build()

        val safeIntervalMinutes = normalizeScheduleIntervalMinutes(intervalMinutes)
        val request = PeriodicWorkRequestBuilder<ScriptRunnerWorker>(
            safeIntervalMinutes, TimeUnit.MINUTES,
            minOf(5L, safeIntervalMinutes), TimeUnit.MINUTES // flex must not exceed the interval
        )
            .setConstraints(constraints)
            .setInputData(androidx.work.workDataOf(ScriptRunnerWorker.KEY_SCRIPT_ID to scriptId))
            .addTag(WORK_TAG)
            .build()

        workManager.enqueueUniquePeriodicWork(
            periodicWorkName(scriptId),
            ExistingPeriodicWorkPolicy.UPDATE,
            request
        )
        // WorkManager returns an asynchronous Operation. This status means the enqueue
        // request was submitted, not that the scheduler has already run the work.
        // Synchronous enqueue errors still propagate so the UI can restore its preference.
        setStatus(scriptId, if (networkRequired) ScheduleStatus.PENDING_NETWORK else ScheduleStatus.SCHEDULED)
    }

    /** Отменить периодическую задачу сценария. */
    fun cancelPeriodic(scriptId: String) {
        require(scriptId.isNotBlank()) { "scriptId не может быть пустым" }
        workManager.cancelUniqueWork(periodicWorkName(scriptId))
        setStatus(scriptId, ScheduleStatus.NOT_SCHEDULED)
    }

    /** Отменить отложенный/выполняющийся разовый запуск сценария. */
    fun cancelOnce(scriptId: String) {
        require(scriptId.isNotBlank()) { "scriptId не может быть пустым" }
        workManager.cancelUniqueWork(onceWorkName(scriptId))
    }

    /** Разовый фоновый запуск сценария. */
    fun runOnce(scriptId: String) {
        enqueueOnce(scriptId, resume = false)
    }

    /** Разовый фоновый запуск с восстановлением из чекпоинта. */
    fun runResume(scriptId: String) {
        enqueueOnce(scriptId, resume = true)
    }

    private fun enqueueOnce(scriptId: String, resume: Boolean) {
        require(scriptId.isNotBlank()) { "scriptId не может быть пустым" }
        val script = ScriptRepository.getInstance(context).getScriptById(scriptId)
            ?: throw IllegalArgumentException("Сценарий не найден: $scriptId")
        if (stepsRequireForegroundBrowser(script.steps)) {
            setStatus(scriptId, ScheduleStatus.PAUSED)
            workManager.cancelUniqueWork(onceWorkName(scriptId))
            return
        }
        if (!backgroundExecutionEnabled()) {
            setStatus(scriptId, ScheduleStatus.PAUSED)
            // Do not leave an older one-time request queued after background execution
            // has been disabled; the worker would later wake only to fail its guard.
            workManager.cancelUniqueWork(onceWorkName(scriptId))
            throw IllegalStateException("Фоновое выполнение отключено в настройках приложения")
        }
        val requiresNetwork = stepsRequireNetwork(script.steps)
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(if (requiresNetwork) NetworkType.CONNECTED else NetworkType.NOT_REQUIRED)
            .build()
        val request = OneTimeWorkRequestBuilder<ScriptRunnerWorker>()
            .setConstraints(constraints)
            .setInputData(
                androidx.work.workDataOf(
                    ScriptRunnerWorker.KEY_SCRIPT_ID to scriptId,
                    ScriptRunnerWorker.KEY_RESUME to resume
                )
            )
            .addTag(WORK_TAG)
            .build()

        workManager.enqueueUniqueWork(
            onceWorkName(scriptId),
            ExistingWorkPolicy.KEEP,
            request
        )
    }

    /** Pause all workflow jobs while preserving each schedule's enabled preference. */
    fun pauseAll() {
        val statusEditor = statusPrefs.edit()
        statusPrefs.all.keys
            .filter { it.startsWith("status_") }
            .forEach { key -> statusEditor.putString(key, ScheduleStatus.PAUSED.name) }
        statusEditor.commit()

        // Also cancel unique names from earlier app versions that predate WORK_TAG.
        ScriptRepository.getInstance(context).getScripts().forEach { script ->
            workManager.cancelUniqueWork(periodicWorkName(script.id))
            workManager.cancelUniqueWork(onceWorkName(script.id))
        }
        workManager.cancelAllWorkByTag(WORK_TAG)
    }

    /** Re-create enabled periodic jobs after global background execution is re-enabled. */
    fun resumeEnabledSchedules() {
        if (!backgroundExecutionEnabled()) return
        val repository = ScriptRepository.getInstance(context)
        val prefs = context.getSharedPreferences("ai_automation_hub_schedules", Context.MODE_PRIVATE)
        val scripts = repository.getScripts().associateBy { it.id }

        // Restore entries independently: one malformed legacy preference must not prevent
        // every other schedule from being restored after background execution is enabled.
        prefs.all.keys.filter { it.startsWith("enabled_") }.forEach { key ->
            val enabled = try {
                prefs.getBoolean(key, false)
            } catch (_: ClassCastException) {
                // A wrong-typed preference cannot safely be interpreted as enabled.
                prefs.edit().putBoolean(key, false).commit()
                false
            }
            if (!enabled) return@forEach

            val scriptId = key.removePrefix("enabled_")
            if (scriptId.isBlank()) {
                prefs.edit().putBoolean(key, false).commit()
                return@forEach
            }
            val script = scripts[scriptId]
            if (script == null) {
                // The scenario was deleted but its old schedule flag survived. Remove both
                // current and legacy work names and repair the persisted visible state.
                workManager.cancelUniqueWork(periodicWorkName(scriptId))
                workManager.cancelUniqueWork(onceWorkName(scriptId))
                prefs.edit().putBoolean(key, false).commit()
                setStatus(scriptId, ScheduleStatus.NOT_SCHEDULED)
                return@forEach
            }

            try {
                val rawInterval = try {
                    prefs.getLong("interval_$scriptId", 60L)
                } catch (_: ClassCastException) {
                    60L
                }
                schedulePeriodic(
                    scriptId,
                    normalizeScheduleIntervalMinutes(rawInterval),
                    requiresNetwork = stepsRequireNetwork(script.steps)
                )
            } catch (_: Exception) {
                // Keep the user's enabled preference so a later retry can restore it,
                // but don't claim that a WorkManager request was scheduled successfully.
                setStatus(scriptId, ScheduleStatus.PAUSED)
            }
        }
    }

    /** Cancel only this app's script jobs; preserve unrelated WorkManager work. */
    fun cancelAll() {
        val statusEditor = statusPrefs.edit()
        statusPrefs.all.keys
            .filter { it.startsWith("status_") }
            .forEach { key -> statusEditor.putString(key, ScheduleStatus.NOT_SCHEDULED.name) }
        statusEditor.commit()

        // Keep the visible per-script switches consistent with the cancelled jobs.
        val schedulePrefs = context.getSharedPreferences("ai_automation_hub_schedules", Context.MODE_PRIVATE)
        val scheduleEditor = schedulePrefs.edit()
        schedulePrefs.all.keys
            .filter { it.startsWith("enabled_") }
            .forEach { key -> scheduleEditor.putBoolean(key, false) }
        scheduleEditor.commit()

        // Older app versions may have queued unique work before WORK_TAG was added.
        // Cancel names for both current scripts and IDs retained in schedule preferences,
        // including deleted scripts whose old work must not execute after "cancel all".
        val knownScriptIds = ScriptRepository.getInstance(context).getScripts().map { it.id } +
            schedulePrefs.all.keys
                .filter { it.startsWith("enabled_") || it.startsWith("interval_") }
                .map { key ->
                    when {
                        key.startsWith("enabled_") -> key.removePrefix("enabled_")
                        else -> key.removePrefix("interval_")
                    }
                }
        knownScriptIds.asSequence()
            .filter { it.isNotBlank() }
            .distinct()
            .forEach { scriptId ->
                workManager.cancelUniqueWork(periodicWorkName(scriptId))
                workManager.cancelUniqueWork(onceWorkName(scriptId))
            }
        workManager.cancelAllWorkByTag(WORK_TAG)
    }

    private fun periodicWorkName(scriptId: String) = "script_${scriptId}_periodic"
    private fun onceWorkName(scriptId: String) = "script_${scriptId}_once"
}