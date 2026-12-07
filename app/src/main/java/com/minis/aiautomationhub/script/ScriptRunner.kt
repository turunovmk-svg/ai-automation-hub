package com.minis.aiautomationhub.script

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID

/**
 * Запуск сценария с записью результата в историю выполнения.
 *
 * Используется из UI (кнопка «Запустить») и из [ScriptRunnerWorker]
 * (фоновое выполнение по расписанию). После завершения создаётся
 * [ExecutionRecord] с полным логом, статусом и длительностью.
 */
class ScriptRunner(private val context: Context) {

    /**
     * Выполнить сценарий и сохранить запись в историю.
     *
     * @param script сценарий для исполнения
     * @return результат исполнения (уже содержащий лог и статус)
     */
    suspend fun run(script: ScriptDefinition): ExecutionResult = withContext(Dispatchers.Default) {
        val host = AndroidScriptHost(context)
        val engine = ScriptEngine(host)
        val result = engine.execute(script)

        val repository = ScriptRepository.getInstance(context)
        repository.saveExecutionRecord(
            ExecutionRecord(
                id = UUID.randomUUID().toString(),
                scriptId = script.id,
                scriptName = script.name,
                status = result.status,
                startedAt = formatTimestamp(host.now() - result.durationMs),
                finishedAt = formatTimestamp(host.now()),
                durationMs = result.durationMs,
                log = result.log
            )
        )
        result
    }

    private fun formatTimestamp(epochMs: Long): String {
        val format = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US)
        return format.format(java.util.Date(epochMs))
    }
}