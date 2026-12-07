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

    private val workManager = WorkManager.getInstance(context)

    /** Запланировать периодическое выполнение сценария. */
    fun schedulePeriodic(scriptId: String, intervalMinutes: Long, requiresNetwork: Boolean = false) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(if (requiresNetwork) NetworkType.CONNECTED else NetworkType.NOT_REQUIRED)
            .build()

        val request = PeriodicWorkRequestBuilder<ScriptRunnerWorker>(
            intervalMinutes, TimeUnit.MINUTES,
            5, TimeUnit.MINUTES // flex
        )
            .setConstraints(constraints)
            .setInputData(androidx.work.workDataOf(ScriptRunnerWorker.KEY_SCRIPT_ID to scriptId))
            .build()

        workManager.enqueueUniquePeriodicWork(
            periodicWorkName(scriptId),
            ExistingPeriodicWorkPolicy.UPDATE,
            request
        )
    }

    /** Отменить периодическую задачу сценария. */
    fun cancelPeriodic(scriptId: String) {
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
            .build()

        workManager.enqueueUniqueWork(
            onceWorkName(scriptId),
            ExistingWorkPolicy.KEEP,
            request
        )
    }

    /** Отменить все задачи приложения (очистка/выход). */
    fun cancelAll() {
        workManager.cancelAllWork()
    }

    private fun periodicWorkName(scriptId: String) = "script_${scriptId}_periodic"
    private fun onceWorkName(scriptId: String) = "script_${scriptId}_once"
}