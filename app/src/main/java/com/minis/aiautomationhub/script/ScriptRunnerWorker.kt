package com.minis.aiautomationhub.script

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf

/**
 * Фоновый исполнитель сценария (WorkManager).
 *
 * Гарантии:
 * - запись результата в историю через [ScriptRunner]
 * - повторная попытка при сетевой ошибке (до 3 раз)
 * - защита от дублирующего выполнения: уникальный workName по scriptId
 *
 * Запускается из [ScheduleManager] при создании расписания
 * или из UI кнопкой «Запустить в фоне».
 */
class ScriptRunnerWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val scriptId = inputData.getString(KEY_SCRIPT_ID)
            ?: return Result.failure(workDataOf(KEY_ERROR to "scriptId отсутствует"))

        val repository = ScriptRepository.getInstance(applicationContext)
        val script = repository.getScriptById(scriptId)
            ?: return Result.failure(workDataOf(KEY_ERROR to "Сценарий $scriptId не найден"))

        val runner = ScriptRunner(applicationContext)
        val result = runner.run(script)

        return when (result.status) {
            ScriptStatus.COMPLETED -> Result.success(
                workDataOf(KEY_DURATION to result.durationMs)
            )
            ScriptStatus.FAILED -> {
                // Сетевые ошибки повторяем, остальные — сразу провал
                val isNetworkError = result.error?.contains("HTTP", ignoreCase = true) == true ||
                    result.error?.contains("Unable to resolve host", ignoreCase = true) == true
                if (isNetworkError && runAttemptCount < MAX_RETRIES) {
                    Result.retry()
                } else {
                    Result.failure(workDataOf(KEY_ERROR to result.error))
                }
            }
            else -> Result.failure(workDataOf(KEY_ERROR to "Неожиданный статус: ${result.status}"))
        }
    }

    companion object {
        const val KEY_SCRIPT_ID = "script_id"
        const val KEY_ERROR = "error"
        const val KEY_DURATION = "duration_ms"
        const val MAX_RETRIES = 3
    }
}