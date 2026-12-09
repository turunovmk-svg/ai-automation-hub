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

        // PC-04: после фактического старта ожидание сети завершено
        ScheduleManager(applicationContext).markExecutionStarted(scriptId)

        val runner = ScriptRunner(applicationContext)
        val result = runner.run(script, resume = resume, confirmationHandler = null)

        return when (result.status) {
            ScriptStatus.COMPLETED -> Result.success(
                workDataOf(KEY_DURATION to result.durationMs)
            )
            ScriptStatus.WAITING_CONFIRMATION -> {
                notifyConfirmationRequired(script.name, result.error ?: "Требуется подтверждение")
                Result.success(
                    workDataOf(KEY_STATUS to "waiting_confirmation", KEY_DURATION to result.durationMs)
                )
            }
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

    /** Уведомление «Требуется подтверждение» с переходом в приложение. */
    private fun notifyConfirmationRequired(scriptName: String, prompt: String) {
        val nm = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE)
            as android.app.NotificationManager
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            val channel = android.app.NotificationChannel(
                "script_confirmation",
                "Подтверждения сценариев",
                android.app.NotificationManager.IMPORTANCE_HIGH
            )
            nm.createNotificationChannel(channel)
        }
        // Секреты не раскрываем: prompt — пользовательский текст шага
        val safePrompt = prompt.take(120)
        val intent = android.content.Intent(
            applicationContext,
            com.minis.aiautomationhub.MainActivity::class.java
        ).apply {
            flags = android.content.Intent.FLAG_ACTIVITY_NEW_TASK or
                android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("route", "confirmations")
        }
        val pi = android.app.PendingIntent.getActivity(
            applicationContext,
            0,
            intent,
            android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
        )
        val notification = androidx.core.app.NotificationCompat.Builder(applicationContext, "script_confirmation")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Требуется подтверждение")
            .setContentText("Сценарий «$scriptName»: $safePrompt")
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        nm.notify(NOTIFICATION_ID_CONFIRMATION, notification)
    }

    companion object {
        const val KEY_SCRIPT_ID = "script_id"
        private const val NOTIFICATION_ID_CONFIRMATION = 4201
        const val KEY_RESUME = "resume"
        const val KEY_ERROR = "error"
        const val KEY_DURATION = "duration_ms"
        const val KEY_STATUS = "status"
        const val MAX_RETRIES = 3
    }
}