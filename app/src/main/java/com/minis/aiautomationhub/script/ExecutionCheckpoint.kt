package com.minis.aiautomationhub.script

/**
 * Чекпоинт выполнения сценария: позволяет продолжить выполнение с нужного
 * шага после остановки процесса или после подтверждения пользователя,
 * не повторяя уже выполненные шаги.
 *
 * Гранулярность — шаг верхнего уровня: [nextStepIndex] — индекс следующего
 * шага верхнего уровня; [variables] — снимок переменных на момент чекпоинта.
 */
data class ExecutionCheckpoint(
    val runId: String,
    val scriptId: String,
    val ownerId: String,
    val nextStepIndex: Int,
    val variables: Map<String, ScriptValue>,
    val updatedAt: Long = System.currentTimeMillis()
) {
    init {
        require(runId.isNotBlank()) { "runId must not be blank" }
        require(scriptId.isNotBlank()) { "scriptId must not be blank" }
        require(nextStepIndex >= 0) { "nextStepIndex must be >= 0" }
    }
}

/**
 * Хранилище чекпоинтов. InMemory — для тестов; SQLite-реализация — в приложении.
 */
interface CheckpointStore {
    fun save(checkpoint: ExecutionCheckpoint)
    fun load(runId: String): ExecutionCheckpoint?
    fun delete(runId: String)
    fun listForScript(scriptId: String): List<ExecutionCheckpoint>
    fun deleteForScript(scriptId: String)
}

/**
 * In-memory реализация для JVM-тестов.
 */
class InMemoryCheckpointStore : CheckpointStore {
    private val checkpoints = LinkedHashMap<String, ExecutionCheckpoint>()

    override fun save(checkpoint: ExecutionCheckpoint) {
        checkpoints[checkpoint.runId] = checkpoint
    }

    override fun load(runId: String): ExecutionCheckpoint? = checkpoints[runId]

    override fun delete(runId: String) {
        checkpoints.remove(runId)
    }

    override fun listForScript(scriptId: String): List<ExecutionCheckpoint> {
        return checkpoints.values.filter { it.scriptId == scriptId }
    }

    override fun deleteForScript(scriptId: String) {
        checkpoints.entries.removeAll { it.value.scriptId == scriptId }
    }
}
