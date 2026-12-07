package com.minis.aiautomationhub.script

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.WorkerParameters
import com.minis.aiautomationhub.android.AndroidScriptHost
import com.minis.aiautomationhub.integration.OAuthAwareSecretStore
import com.minis.aiautomationhub.script.LOCK_HEARTBEAT_INTERVAL_MS
import com.minis.aiautomationhub.script.LOCK_TTL_MS
import java.util.UUID

/**
 * Локальный детерминированный исполнитель JSON-сценариев на базе WorkManager.
 *
 * Входные данные:
 *   - "scriptId" (String) — идентификатор сценария для выполнения.
 *   - "ownerId" (String) — уникальный идентификатор владельца запуска (для блокировки),
 *     передаётся UI при постановке задачи в WorkManager.
 *
 * Результат:
 *   - Result.success() — сценарий выполнен успешно И запись в истории сохранена.
 *   - Result.failure() — сценарий не найден, невалиден, содержит неподдерживаемые
 *     шаги (user-confirmation, launch-app), выполнение завершилось ошибкой,
 *     либо выполнение успешно, но запись в историю сохранить не удалось,
 *     либо блокировка выполнения не получена/потеряна (сценарий уже запущен),
 *     либо не передан ownerId, либо отключены фоновые запуски в настройках.
 *   - Result.retry() — не используется на этом этапе.
 *
 * Координация запусков:
 *   Перед выполнением сценария Worker продлевает существующую блокировку
 *   через ScriptRepository.renewScriptLock() с ownerId из входных данных.
 *   Если блокировка не принадлежит этому ownerId или истекла, Worker
 *   возвращает failure(SCRIPT_ALREADY_RUNNING) и не начинает выполнение.
 *   Во время выполнения запускается heartbeat, который периодически продлевает
 *   блокировку. Если продление не удалось (блокировка перехвачена или истекла),
 *   выполнение останавливается при ближайшей безопасной точке.
 *   Блокировка освобождается в finally после завершения, ошибки или отмены.
 */
class ScriptRunnerWorker internal constructor(
    context: Context,
    workerParams: WorkerParameters,
    private val scriptRepository: ScriptRepository =
        ScriptRepository.getInstance(context.applicationContext)
) : CoroutineWorker(context, workerParams) {

    constructor(context: Context, workerParams: WorkerParameters) : this(
        context,
        workerParams,
        ScriptRepository.getInstance(context.applicationContext)
    ) { }

    override suspend fun doWork(): Result {
        val scriptId = inputData.getString(KEY_SCRIPT_ID)
        if (scriptId.isNullOrBlank()) {
            return failure(REASON_MISSING_SCRIPT_ID)
        }

        val ownerId = inputData.getString(KEY_OWNER_ID)
        if (ownerId.isNullOrBlank()) {
            Log.w("ScriptRunnerWorker", "Owner ID is null or blank. ScriptId: $scriptId")
            return failure(REASON_MISSING_OWNER_ID)
        }

        // Resolve the script before policy checks so rejected requests can still
        // leave a visible FAILED history entry when the script exists.
        val script = scriptRepository.getScript(scriptId)
        if (script == null) {
            // UI may have acquired the lease before Worker started. If the script was
            // deleted before Worker started, release only this request's lease.
            scriptRepository.releaseScriptLock(scriptId, ownerId)
            return failure(REASON_SCRIPT_NOT_FOUND)
        }

        // Respect the user-facing background execution setting. The UI may already
        // have acquired a lease before enqueue, so release only this request's lease
        // when the setting was disabled while the work was waiting in the queue.
        val settings = applicationContext.getSharedPreferences(
            "ai_automation_hub_settings",
            Context.MODE_PRIVATE
        )
        if (!settings.getBoolean("background_runs", true)) {
            scriptRepository.releaseScriptLock(scriptId, ownerId)
            if (!recordRejectedRun(script, REASON_BACKGROUND_RUNS_DISABLED)) {
                return failure(REASON_HISTORY_NOT_PERSISTED)
            }
            return failure(REASON_BACKGROUND_RUNS_DISABLED)
        }

        // UserConfirmation resume currently replays from a top-level checkpoint.
        // Until resume semantics guarantee that only the approved confirmation is
        // consumed (and later confirmations pause again), reject it in background.
        // LaunchApp also requires foreground activity/context.
        val unsupportedStep = findUnsupportedBackgroundStep(script.steps)
        if (unsupportedStep != null) {
            // These steps require foreground UI. Do not strand the lease acquired
            // by the enqueueing UI when rejecting this background request.
            scriptRepository.releaseScriptLock(scriptId, ownerId)
            if (!recordRejectedRun(script, REASON_UNSUPPORTED_STEP)) {
                return failure(REASON_HISTORY_NOT_PERSISTED)
            }
            return failure(REASON_UNSUPPORTED_STEP)
        }

        // Захватываем блокировку (перехватываем истёкшую, если процесс падал).
        // НЕ используем renewScriptLock: он не может создать новую блокировку,
        // только продлить существующую. После краша процесса истекает TTL,
        // и Worker не смог бы запустить сценарий.
        if (!scriptRepository.acquireScriptLock(scriptId, ownerId, LOCK_TTL_MS)) {
            return failure(REASON_SCRIPT_ALREADY_RUNNING)
        }

        // Запускаем heartbeat для продления lease во время выполнения.
        val heartbeat = LockHeartbeat(
            renewLock = { scriptId, ownerId, ttlMs -> scriptRepository.renewScriptLock(scriptId, ownerId, ttlMs) },
            scriptId = scriptId,
            ownerId = ownerId,
            ttlMs = LOCK_TTL_MS,
            intervalMs = LOCK_HEARTBEAT_INTERVAL_MS,
        )
        heartbeat.start()

        try {
            // Проверяем владение перед началом выполнения шагов.
            if (!scriptRepository.isScriptLockOwner(scriptId, ownerId)) {
                return failure(REASON_SCRIPT_ALREADY_RUNNING)
            }

            val startedAt = System.currentTimeMillis()
            val host = AndroidScriptHost(
                applicationContext,
                OAuthAwareSecretStore(applicationContext)
            )
            val checkpointStore = SqliteCheckpointStore(scriptRepository)
            val runId = ownerId // runId == ownerId: стабильный id для resume этого запуска
            val result = ScriptEngine(
                stepExecutor = StepExecutor(ExecutionContext(), host = host, browserHost = com.minis.aiautomationhub.android.WebViewBrowserHost(applicationContext)),
                lockCheck = { heartbeat.isValid },
            ).runSync(
                script = script,
                onConfirmationRequired = { prompt ->
                    // Шаг user-confirmation в фоне: сохраняем ожидающее подтверждение
                    // (оно переживёт перезапуск приложения) и показываем уведомление.
                    // Продолжение — из UI: resume с чекпоинта (runId), без повтора шагов.
                    val pending = PendingConfirmation(
                        id = UUID.randomUUID().toString(),
                        scriptId = script.id,
                        ownerId = ownerId,
                        prompt = prompt,
                        createdAt = System.currentTimeMillis(),
                        runId = runId
                    )
                    scriptRepository.savePendingConfirmation(pending)
                    host.postNotification(
                        "Требуется подтверждение",
                        "${script.name}: $prompt"
                    )
                },
                checkpointStore = checkpointStore,
                runId = runId
            )
            val finishedAt = System.currentTimeMillis()

            // Сохраняем запись о выполнении в историю.
            val historyPersisted = try {
                scriptRepository.saveExecutionRecord(
                    ScriptRepository.ExecutionRecord(
                        id = startedAt,
                        scriptId = script.id,
                        startedAt = startedAt,
                        finishedAt = finishedAt,
                        status = result.status,
                        stepsCompleted = (result.completedStepIndex + 1).coerceAtLeast(0),
                        errorMessage = result.errorMessage,
                        executionLog = result.executionLog
                    )
                )
            } catch (e: Exception) {
                false
            }

            if (!historyPersisted) {
                return failure(REASON_HISTORY_NOT_PERSISTED)
            }

            return when (result.status) {
                ScriptStatus.COMPLETED -> Result.success()
                // Выполнение корректно приостановлено на подтверждении: работа
                // завершена успешно, запись WAITING_CONFIRMATION уже в истории.
                ScriptStatus.WAITING_CONFIRMATION -> Result.success()
                ScriptStatus.CANCELLED -> failure(REASON_CANCELLED)
                ScriptStatus.FAILED -> failure(REASON_SCRIPT_FAILED)
                else -> failure(REASON_SCRIPT_FAILED)
            }
        } finally {
            heartbeat.stop()
            // Освобождаем блокировку только своим ownerId.
            scriptRepository.releaseScriptLock(scriptId, ownerId)
        }
    }

    private fun recordRejectedRun(script: ScriptDefinition, reason: String): Boolean {
        val now = System.currentTimeMillis()
        return try {
            scriptRepository.saveExecutionRecord(
                ScriptRepository.ExecutionRecord(
                    id = now,
                    scriptId = script.id,
                    startedAt = now,
                    finishedAt = now,
                    status = ScriptStatus.FAILED,
                    stepsCompleted = 0,
                    errorMessage = reason,
                    executionLog = listOf("Run rejected before execution: $reason")
                )
            )
        } catch (e: Exception) {
            Log.e("ScriptRunnerWorker", "Failed to persist rejected-run history for scriptId=${script.id}", e)
            false
        }
    }

    private fun failure(reason: String): Result =
        Result.failure(Data.Builder().putString(KEY_FAILURE_REASON, reason).build())

    companion object {
        const val KEY_SCRIPT_ID = "scriptId"
        const val KEY_OWNER_ID = "ownerId"
        const val KEY_FAILURE_REASON = "failureReason"

        const val REASON_MISSING_SCRIPT_ID = "MISSING_SCRIPT_ID"
        const val REASON_MISSING_OWNER_ID = "MISSING_OWNER_ID"
        const val REASON_BACKGROUND_RUNS_DISABLED = "BACKGROUND_RUNS_DISABLED"
        const val REASON_SCRIPT_NOT_FOUND = "SCRIPT_NOT_FOUND"
        const val REASON_UNSUPPORTED_STEP = "UNSUPPORTED_STEP"
        const val REASON_SCRIPT_ALREADY_RUNNING = "SCRIPT_ALREADY_RUNNING"
        const val REASON_SCRIPT_FAILED = "SCRIPT_FAILED"
        const val REASON_CANCELLED = "CANCELLED"
        const val REASON_HISTORY_NOT_PERSISTED = "HISTORY_NOT_PERSISTED"

        /**
         * Создаёт экземпляр Worker с переданным [ScriptRepository].
         * Предназначен для внедрения тестового репозитория через пользовательскую WorkerFactory.
         * В production коде используется конструктор по умолчанию с ScriptRepository.getInstance().
         */
        @JvmStatic
        fun createWithRepository(
            context: Context,
            workerParams: WorkerParameters,
            scriptRepository: ScriptRepository
        ): ScriptRunnerWorker {
            return ScriptRunnerWorker(context, workerParams, scriptRepository)
        }
    }
}

/**
 * Периодически продлевает SQLite-lease блокировки сценария.
 * Запускается в отдельном daemon-потоке, не блокирует главный поток Android.
 * Если продление не удалось (блокировка перехвачена другим владельцем или истекла),
 * isValid возвращает false и выполнение сценария должно остановиться.
 */
class LockHeartbeat(
    private val renewLock: (scriptId: String, ownerId: String, ttlMs: Long) -> Boolean,
    private val scriptId: String,
    private val ownerId: String,
    private val ttlMs: Long,
    private val intervalMs: Long,
) {
    private val _isValid = java.util.concurrent.atomic.AtomicBoolean(true)
    private var _thread: Thread? = null

    val isValid: Boolean
        get() = _isValid.get()

    fun start() {
        _isValid.set(true)
        _thread = Thread {
            var running = true
            while (running && _isValid.get()) {
                try {
                    Thread.sleep(intervalMs)
                } catch (e: InterruptedException) {
                    _isValid.set(false)
                    running = false
                }
                if (running && _isValid.get()) {
                    // Продлеваем lease только если мы всё ещё владелец и блокировка не истекла.
                    running = try {
                        renewLock(scriptId, ownerId, ttlMs)
                    } catch (_: Exception) {
                        false
                    }
                    if (!running) {
                        _isValid.set(false)
                    }
                }
            }
        }
        _thread?.let { t ->
            t.name = "script-lock-heartbeat-$scriptId"
            t.isDaemon = true
            t.start()
        }
    }

    fun stop() {
        _isValid.set(false)
        val t = _thread
        t?.interrupt()
        _thread = null
    }
}