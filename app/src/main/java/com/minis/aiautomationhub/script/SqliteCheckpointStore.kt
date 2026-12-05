package com.minis.aiautomationhub.script

/**
 * Реализация [CheckpointStore] поверх [ScriptRepository] (таблица
 * execution_checkpoints, миграция v6). Чекпоинты переживают перезапуск
 * процесса и приложения.
 */
class SqliteCheckpointStore(
    private val repository: ScriptRepository
) : CheckpointStore {

    override fun save(checkpoint: ExecutionCheckpoint) {
        repository.saveCheckpoint(checkpoint)
    }

    override fun load(runId: String): ExecutionCheckpoint? = repository.loadCheckpoint(runId)

    override fun delete(runId: String) {
        repository.deleteCheckpoint(runId)
    }

    override fun listForScript(scriptId: String): List<ExecutionCheckpoint> =
        repository.listCheckpointsForScript(scriptId)

    override fun deleteForScript(scriptId: String) {
        for (checkpoint in repository.listCheckpointsForScript(scriptId)) {
            repository.deleteCheckpoint(checkpoint.runId)
        }
    }
}
