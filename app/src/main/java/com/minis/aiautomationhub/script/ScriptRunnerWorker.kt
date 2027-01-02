package com.minis.aiautomationhub.script

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.minis.aiautomationhub.android.AndroidSecretStore

/** A fresh WorkManager retry must not ignore a checkpoint and replay earlier side effects. */
internal fun shouldRequireExplicitResume(hasCheckpoint: Boolean, resumeRequested: Boolean): Boolean =
    hasCheckpoint && !resumeRequested

/**
 * Фоновый исполнитель сценария (WorkManager).
 *
 * Гарантии:
 * - запись результата в историю через [ScriptRunner]
 * - отсутствие скрытого повтора всего сценария после сетевой ошибки:
 *   повтор HTTP контролируется настройкой maxRetries конкретного шага, иначе
 *   автоматический retry может повторить уже выполненный внешний эффект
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
        // WorkManager may start the process after reboot without MainActivity ever
        // being created. Install the persistent Keystore-backed store before any
        // workflow can resolve secrets; otherwise AppSecrets would still be in-memory.
        AppSecrets.init(AndroidSecretStore(applicationContext))

        val scriptId = inputData.getString(KEY_SCRIPT_ID)
            ?: return Result.failure(workDataOf(KEY_ERROR to "scriptId отсутствует"))

        val resume = inputData.getBoolean(KEY_RESUME, false)
        val settings = applicationContext.getSharedPreferences("ai_automation_hub_settings", Context.MODE_PRIVATE)
        if (!settings.getBoolean("background_enabled", false)) {
            return Result.failure(workDataOf(KEY_ERROR to "Фоновое выполнение отключено в настройках"))
        }

        val repository = ScriptRepository.getInstance(applicationContext)
        val script = repository.getScriptById(scriptId)
            ?: return Result.failure(workDataOf(KEY_ERROR to "Сценарий $scriptId не найден"))

        val runner = ScriptRunner(applicationContext)
        // WorkManager can rerun a Worker after process death. Never interpret that retry
        // as a fresh run when an earlier checkpoint exists: require explicit resume so
        // invalid/in-flight checkpoints fail closed instead of repeating remote effects.
        if (shouldRequireExplicitResume(runner.hasCheckpoint(scriptId), resume)) {
            return Result.failure(
                workDataOf(
                    KEY_ERROR to "CHECKPOINT_REQUIRES_EXPLICIT_RESUME",
                    KEY_STATUS to "resume_required"
                )
            )
        }

        // PC-04: update the visible schedule state only after this worker passed
        // the recovery gate and is actually about to execute the workflow.
        ScheduleManager(applicationContext).markExecutionStarted(scriptId)
        val result = try {
            runner.run(script, resume = resume, confirmationHandler = null)
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            // CoroutineWorker.onStopped() is final in the current WorkManager API.
            // Propagate cancellation into the engine before rethrowing cancellation.
            runner.cancel(scriptId)
            throw cancelled
        }

        return when (result.status) {
            ScriptStatus.COMPLETED -> Result.success(
                workDataOf(KEY_DURATION to result.durationMs)
            )
            ScriptStatus.WAITING_CONFIRMATION -> {
                notifyConfirmationRequired()
                Result.success(
                    workDataOf(KEY_STATUS to "waiting_confirmation", KEY_DURATION to result.durationMs)
                )
            }
            ScriptStatus.CANCELLED -> Result.success(
                workDataOf(KEY_DURATION to result.durationMs, KEY_STATUS to "cancelled")
            )
            ScriptStatus.FAILED -> {
                // Do not retry the entire workflow automatically. A remote server may
                // have committed a side effect even if the response was lost. The
                // HTTP step has its own explicit, bounded retry policy.
                Result.failure(workDataOf(KEY_ERROR to result.error))
            }
            else -> Result.failure(workDataOf(KEY_ERROR to "Неожиданный статус: ${result.status}"))
        }
    }

    /** Уведомление «Требуется подтверждение» с переходом в приложение. */
    private fun notifyConfirmationRequired() {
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
            .setContentText("Откройте приложение, чтобы проверить запрос.")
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