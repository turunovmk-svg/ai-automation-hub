package com.minis.aiautomationhub.script

internal const val MIN_SCHEDULE_INTERVAL_MINUTES = 15L
internal const val MAX_SCHEDULE_INTERVAL_MINUTES = 10_080L // 7 days

/** Clamp persisted/imported intervals to the bounds accepted by WorkManager. */
internal fun normalizeScheduleIntervalMinutes(value: Long): Long =
    value.coerceIn(MIN_SCHEDULE_INTERVAL_MINUTES, MAX_SCHEDULE_INTERVAL_MINUTES)

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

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
        val raw = statusPrefs.getString("status_$scriptId", ScheduleStatus.NOT_SCHEDULED.name)
        return ScheduleStatus.values().firstOrNull { it.name == raw } ?: ScheduleStatus.NOT_SCHEDULED
    }

    private val workManager = WorkManager.getInstance(context)

    /** Запланировать периодическое выполнение сценария. */
    fun schedulePeriodic(scriptId: String, intervalMinutes: Long, requiresNetwork: Boolean = false) {
        // PC-04: пользователь видит состояние ДО фактического запуска воркера
        setStatus(scriptId, if (requiresNetwork) ScheduleStatus.PENDING_NETWORK else ScheduleStatus.SCHEDULED)
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(if (requiresNetwork) NetworkType.CONNECTED else NetworkType.NOT_REQUIRED)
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
    }

    /** Отменить периодическую задачу сценария. */
    fun cancelPeriodic(scriptId: String) {
        setStatus(scriptId, ScheduleStatus.NOT_SCHEDULED)
        workManager.cancelUniqueWork(periodicWorkName(scriptId))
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
        val request = OneTimeWorkRequestBuilder<ScriptRunnerWorker>()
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

        workManager.cancelAllWorkByTag(WORK_TAG)
    }

    private fun periodicWorkName(scriptId: String) = "script_${scriptId}_periodic"
    private fun onceWorkName(scriptId: String) = "script_${scriptId}_once"
}