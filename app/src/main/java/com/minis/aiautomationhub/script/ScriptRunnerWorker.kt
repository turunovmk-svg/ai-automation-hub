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
 * - защита от дублирующего выполнения (isRunning в ScriptRunner)
 * - отмена через [ScriptRunner.cancel] при остановке воркера
 * - подтверждения пользователя в фоне: шаг user-confirmation завершается
 *   явной ошибкой (handler == null), выполнение НЕ продолжается скрыто
 */
class ScriptRunnerWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val scriptId = inputData.getString(KEY_SCRIPT_ID)
            ?: return Result.failure(workDataOf(KEY_ERROR to "scriptId отсутствует"))

        val resume = inputData.getBoolean(KEY_RESUME, false)

        val repository = ScriptRepository.getInstance(applicationContext)
        val script = repository.getScriptById(scriptId)
            ?: return Result.failure(workDataOf(KEY_ERROR to "Сценарий $scriptId не найден"))

        val runner = ScriptRunner(applicationContext)
        val result = runner.run(script, resume = resume, confirmationHandler = null)

        return when (result.status) {
            ScriptStatus.COMPLETED -> Result.success(
                workDataOf(KEY_DURATION to result.durationMs)
            )
            ScriptStatus.CANCELLED -> Result.success(
                workDataOf(KEY_DURATION to result.durationMs, KEY_STATUS to "cancelled")
            )
            ScriptStatus.FAILED -> {
                val isNetworkError = result.error?.let { error ->
                    error.contains("HTTP", ignoreCase = true) ||
                        error.contains("DNS", ignoreCase = true) ||
                        error.contains("Unable to resolve host", ignoreCase = true) ||
                        error.contains("timeout", ignoreCase = true)
                } ?: false
                if (isNetworkError && runAttemptCount < MAX_RETRIES) {
                    Result.retry()
                } else {
                    Result.failure(workDataOf(KEY_ERROR to result.error))
                }
            }
            else -> Result.failure(workDataOf(KEY_ERROR to "Неожиданный статус: ${result.status}"))
        }
    }

    override fun onStopped() {
        // Отменяем выполнение сценария через CancellationException короутины
        inputData.getString(KEY_SCRIPT_ID)?.let { scriptId ->
            ScriptRunner(applicationContext).cancel(scriptId)
        }
        super.onStopped()
    }

    companion object {
        const val KEY_SCRIPT_ID = "script_id"
        const val KEY_RESUME = "resume"
        const val KEY_ERROR = "error"
        const val KEY_DURATION = "duration_ms"
        const val KEY_STATUS = "status"
        const val MAX_RETRIES = 3
    }
}