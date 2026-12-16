package com.minis.aiautomationhub.script

import android.content.Context
import android.content.SharedPreferences
import com.google.gson.Gson
import com.minis.aiautomationhub.backend.BackendClient

internal sealed class ShiftPersistenceResult {
    data class Applied(val script: ScriptDefinition) : ShiftPersistenceResult()
    object AlreadyApplied : ShiftPersistenceResult()
    data class Conflict(val code: String) : ShiftPersistenceResult()
    object PersistenceFailure : ShiftPersistenceResult()
}

internal enum class ShiftUndoOutcome { UNDONE, ALREADY_UNDONE, CONFLICT, PERSISTENCE_FAILURE }

/**
 * Репозиторий сценариев (P0: пункт 5, 6 OVERHAUL-108).
 *
 * Обеспечивает хранение, загрузку, удаление и поиск сценариев.
 * В прототипе данные хранятся в SharedPreferences (JSON).
 * В продакшене — Room database или DataStore Proto.
 *
 * Все операции потокобезопасны. Секреты не сохраняются в репозитории —
 * они хранятся в AndroidSecretStore (Keystore).
 */
class ScriptRepository private constructor(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("ai_automation_hub_scripts", Context.MODE_PRIVATE)

    companion object {
        /** Разумный лимит истории выполнения (TASK G). */
        const val MAX_EXECUTION_HISTORY = 1000
        private val STORAGE_ID_PATTERN = Regex("^[A-Za-z0-9_.:-]{1,128}$")

        /**
         * A tombstone is trusted only when its payload matches the storage key and
         * its version is a positive integer. Malformed data must not act as version 1.
         */
        internal fun parseDeletionTombstoneVersion(raw: String?, expectedId: String): Int? {
            if (raw == null || !STORAGE_ID_PATTERN.matches(expectedId)) return null
            return try {
                val item = ModelGson.gson.fromJson(raw, Map::class.java) ?: return null
                if (item["id"] != expectedId) return null
                val number = item["version"] as? Number ?: return null
                val value = number.toDouble()
                if (!value.isFinite() || value < 1.0 || value > Int.MAX_VALUE.toDouble() ||
                    value % 1.0 != 0.0) return null
                value.toInt()
            } catch (_: Exception) {
                null
            }
        }

        @Volatile private var instance: ScriptRepository? = null

        fun getInstance(context: Context): ScriptRepository {
            return instance ?: synchronized(this) {
                instance ?: ScriptRepository(context.applicationContext).also { instance = it }
            }
        }
    }

    private val gson = ModelGson.gson
    private val backend = BackendClient.getInstance(context.applicationContext)

    /** Все сохранённые сценарии. */
    fun getScripts(): List<ScriptDefinition> {
        return prefs.all.keys
            .mapNotNull { key ->
                if (key.startsWith("script_")) {
                    val keyId = key.removePrefix("script_")
                    prefs.getString(key, null)?.let { json -> parseScriptSafe(json) }
                        ?.takeIf { it.id == keyId && isValidStorageId(it.id) }
                } else null
            }
            .sortedBy { it.name }
    }

    /** Null-safe разбор JSON сценария (см. [ScriptDefinition.fromJsonSafe]). */
    private fun parseScriptSafe(json: String): ScriptDefinition? {
        return ScriptDefinition.fromJsonSafe(gson, json)
    }

    /** Bound identifiers before they become persistent preference keys. */
    private fun isValidStorageId(id: String): Boolean = STORAGE_ID_PATTERN.matches(id)

    /** Сохранить сценарий. Возвращает false, если сценарий с таким id уже существует и overwrite=false. */
    @Synchronized
    fun saveScript(script: ScriptDefinition, overwrite: Boolean = true): Boolean {
        if (!isValidStorageId(script.id) || script.name.isBlank() || script.version < 1) return false
        // An invalid existing value is still user data: do not treat failed parsing as absence.
        if (!overwrite && prefs.contains("script_${script.id}")) return false
        val json = gson.toJson(script)
        // A restored workflow and its tombstone are one logical state transition.
        // Commit both changes together: separate commits could leave a newer live
        // script beside an obsolete tombstone if the second write failed.
        val tombstoneKey = "deleted_script_${script.id}"
        val tombstoneJson = prefs.getString(tombstoneKey, null)
        val tombstoneVersion = if (tombstoneJson == null) null else
            parseDeletionTombstoneVersion(tombstoneJson, script.id) ?: return false
        // Do not create a live script at or below its deletion version. That split
        // state can resurrect stale data on the next cross-device sync.
        if (tombstoneVersion != null && script.version <= tombstoneVersion) return false
        val editor = prefs.edit().putString("script_${script.id}", json)
        if (tombstoneVersion != null) editor.remove(tombstoneKey)
        // commit() is synchronous, so callers know whether the whole state change
        // was persisted before returning. Network writes remain explicit/offline-first.
        return editor.commit()
    }

    /**
     * Save an imported workflow batch as one storage transaction.
     * All conflicts are checked before writing; a failed validation or commit
     * never leaves only part of a backup restored.
     */
    @Synchronized
    fun saveScriptsAtomically(scripts: List<ScriptDefinition>, overwrite: Boolean = false): Boolean {
        if (scripts.isEmpty() || scripts.map { it.id }.toSet().size != scripts.size) return false
        for (script in scripts) {
            if (!isValidStorageId(script.id) || script.name.isBlank() || script.version < 1) return false
            // Treat even an unreadable existing value as a conflict. Otherwise an import
            // could replace a corrupted local backup merely because parsing returned null.
            if (!overwrite && prefs.contains("script_${script.id}")) return false
            val tombstoneKey = "deleted_script_${script.id}"
            val rawTombstone = prefs.getString(tombstoneKey, null)
            val tombstoneVersion = if (rawTombstone == null) null else
                parseDeletionTombstoneVersion(rawTombstone, script.id) ?: return false
            if (tombstoneVersion != null && script.version <= tombstoneVersion) return false
        }
        val editor = prefs.edit()
        for (script in scripts) {
            editor.putString("script_${script.id}", gson.toJson(script))
            editor.remove("deleted_script_${script.id}")
        }
        return editor.commit()
    }

    /**
     * Persist a scheduled single-step edit and its idempotency marker in one
     * SharedPreferences commit. A worker retry after process death can distinguish
     * "script saved, plan status not yet updated" from a real workflow conflict.
     * This method never starts or resumes workflow execution.
     */
    @Synchronized
    internal fun applyShiftPlan(plan: ShiftPlan): ShiftPersistenceResult {
        if (plan.status != ShiftStatus.APPLYING || plan.validate() != null) {
            return ShiftPersistenceResult.Conflict("INVALID_PLAN")
        }
        if (!isValidStorageId(plan.id) || !isValidStorageId(plan.scriptId)) {
            return ShiftPersistenceResult.Conflict("INVALID_ID")
        }
        val markerKey = "shift_applied_${plan.id}"
        if (prefs.getString(markerKey, null) == plan.scriptId) {
            return ShiftPersistenceResult.AlreadyApplied
        }
        val current = getScriptById(plan.scriptId)
            ?: return ShiftPersistenceResult.Conflict("SCRIPT_MISSING")
        val replacement = try {
            gson.fromJson(plan.replacementStepJson, ScriptStep::class.java)
        } catch (_: Exception) {
            null
        } ?: return ShiftPersistenceResult.Conflict("INVALID_REPLACEMENT")
        val result = ShiftStepEditor.apply(
            current = current,
            expectedScriptId = plan.scriptId,
            expectedVersion = plan.expectedScriptVersion,
            expectedFingerprint = plan.expectedWorkflowFingerprint,
            targetStepId = plan.targetStepId,
            replacement = replacement
        )
        if (result is ShiftStepEditor.Result.Conflict) {
            return ShiftPersistenceResult.Conflict(result.reason.name)
        }
        val updated = (result as ShiftStepEditor.Result.Applied).script
        val tombstoneKey = "deleted_script_${updated.id}"
        val tombstoneJson = prefs.getString(tombstoneKey, null)
        val tombstoneVersion = if (tombstoneJson == null) null else
            parseDeletionTombstoneVersion(tombstoneJson, updated.id)
                ?: return ShiftPersistenceResult.Conflict("INVALID_TOMBSTONE")
        if (tombstoneVersion != null && updated.version <= tombstoneVersion) {
            return ShiftPersistenceResult.Conflict("SCRIPT_DELETED")
        }
        val editor = prefs.edit()
            .putString("script_${updated.id}", gson.toJson(updated))
            .putString(markerKey, updated.id)
        if (tombstoneVersion != null) editor.remove(tombstoneKey)
        if (!editor.commit()) return ShiftPersistenceResult.PersistenceFailure
        return ShiftPersistenceResult.Applied(updated)
    }

    internal fun wasShiftApplied(planId: String, scriptId: String): Boolean {
        if (!isValidStorageId(planId) || !isValidStorageId(scriptId)) return false
        return prefs.getString("shift_applied_$planId", null) == scriptId
    }

    /**
     * Undo only if the saved workflow is still exactly the state produced by this
     * shift. The restored step and an idempotency marker are committed together.
     */
    @Synchronized
    internal fun undoShiftPlan(plan: ShiftPlan): ShiftUndoOutcome {
        if (plan.status != ShiftStatus.APPLIED || plan.validate() != null ||
            !isValidStorageId(plan.id) || !isValidStorageId(plan.scriptId)
        ) return ShiftUndoOutcome.CONFLICT
        val markerKey = "shift_undone_${plan.id}"
        if (prefs.getString(markerKey, null) == plan.scriptId) return ShiftUndoOutcome.ALREADY_UNDONE
        val appliedFingerprint = plan.appliedWorkflowFingerprint ?: return ShiftUndoOutcome.CONFLICT
        if (plan.expectedScriptVersion == Int.MAX_VALUE) return ShiftUndoOutcome.CONFLICT
        val current = getScriptById(plan.scriptId) ?: return ShiftUndoOutcome.CONFLICT
        if (current.version != plan.expectedScriptVersion + 1 ||
            workflowFingerprint(current) != appliedFingerprint
        ) return ShiftUndoOutcome.CONFLICT
        val currentTarget = ShiftStepEditor.findUniqueStep(current.steps, plan.targetStepId)
            ?: return ShiftUndoOutcome.CONFLICT
        val replacement = try {
            gson.fromJson(plan.replacementStepJson, ScriptStep::class.java)
        } catch (_: Exception) { null } ?: return ShiftUndoOutcome.CONFLICT
        val original = try {
            gson.fromJson(plan.originalStepJson, ScriptStep::class.java)
        } catch (_: Exception) { null } ?: return ShiftUndoOutcome.CONFLICT
        if (currentTarget != replacement || original.id != plan.targetStepId ||
            original.javaClass != replacement.javaClass
        ) return ShiftUndoOutcome.CONFLICT

        val result = ShiftStepEditor.apply(
            current = current,
            expectedScriptId = current.id,
            expectedVersion = current.version,
            expectedFingerprint = appliedFingerprint,
            targetStepId = plan.targetStepId,
            replacement = original
        )
        if (result !is ShiftStepEditor.Result.Applied) return ShiftUndoOutcome.CONFLICT
        val updated = result.script
        val tombstoneKey = "deleted_script_${updated.id}"
        val tombstoneJson = prefs.getString(tombstoneKey, null)
        val tombstoneVersion = if (tombstoneJson == null) null else
            parseDeletionTombstoneVersion(tombstoneJson, updated.id) ?: return ShiftUndoOutcome.CONFLICT
        if (tombstoneVersion != null && updated.version <= tombstoneVersion) return ShiftUndoOutcome.CONFLICT
        val editor = prefs.edit()
            .putString("script_${updated.id}", gson.toJson(updated))
            .putString(markerKey, updated.id)
        if (tombstoneVersion != null) editor.remove(tombstoneKey)
        if (!editor.commit()) return ShiftUndoOutcome.PERSISTENCE_FAILURE
        return ShiftUndoOutcome.UNDONE
    }

    /** Получить сценарий по id. */
    fun getScriptById(id: String): ScriptDefinition? {
        if (!isValidStorageId(id)) return null
        return prefs.getString("script_$id", null)?.let { parseScriptSafe(it) }
            ?.takeIf { it.id == id }
    }

    /** Удалить сценарий по id и сохранить tombstone для последующей синхронизации. */
    @Synchronized
    fun deleteScript(id: String): Boolean {
        if (!isValidStorageId(id)) return false
        val existing = getScriptById(id)
        val tombstone = mapOf(
            "id" to id,
            "version" to (existing?.version?.let { if (it == Int.MAX_VALUE) Int.MAX_VALUE else it + 1 } ?: 1),
            "deletedAt" to System.currentTimeMillis()
        )
        val editor = prefs.edit().remove("script_$id")
            .putString("deleted_script_$id", gson.toJson(tombstone))
        return editor.commit()
    }

    /** Удалить сценарий без создания нового tombstone (применение удаления с сервера). */
    @Synchronized
    fun applyRemoteDeletion(id: String, version: Int): Boolean {
        if (!isValidStorageId(id) || version < 1) return false
        val local = getScriptById(id)
        if (local != null && local.version > version) return false
        val localTombstoneRaw = prefs.getString("deleted_script_$id", null)
        val localTombstoneVersion = if (localTombstoneRaw == null) null else
            parseDeletionTombstoneVersion(localTombstoneRaw, id) ?: return false
        // A stale server tombstone must not erase a newer local delete intent.
        if (localTombstoneVersion != null && localTombstoneVersion > version) return false
        return prefs.edit().remove("script_$id").remove("deleted_script_$id").commit()
    }

    /**
     * Apply a server batch of deletion tombstones with one SharedPreferences commit.
     * Validate every entry before building the editor so a conflict or failed commit
     * cannot leave only the first part of the batch deleted.
     */
    @Synchronized
    fun applyRemoteDeletionsAtomically(deletions: List<Pair<String, Int>>): Boolean {
        val tombstoneVersions = getDeletionTombstones().mapNotNull { item ->
            val id = item["id"] as? String ?: return@mapNotNull null
            val version = (item["version"] as? Number)?.toInt() ?: return@mapNotNull null
            id to version
        }.toMap()

        for ((id, version) in deletions) {
            if (!isValidStorageId(id) || version < 1) return false
            val localTombstoneVersion = tombstoneVersions[id]
            if (localTombstoneVersion != null && localTombstoneVersion > version) continue
            val local = getScriptById(id)
            if (local != null && local.version > version) return false
        }

        val editor = prefs.edit()
        for ((id, version) in deletions) {
            val localTombstoneVersion = tombstoneVersions[id]
            if (localTombstoneVersion != null && localTombstoneVersion > version) continue
            editor.remove("script_$id").remove("deleted_script_$id")
        }
        return editor.commit()
    }

    /** Raise a pending deletion above a newer server copy; used after a confirmed local delete. */
    @Synchronized
    fun advanceDeletionTombstone(id: String, minimumVersion: Int): Boolean {
        if (!isValidStorageId(id) || minimumVersion < 1) return false
        val raw = prefs.getString("deleted_script_$id", null) ?: return false
        val current = try {
            gson.fromJson(raw, Map::class.java)
        } catch (_: Exception) { null } ?: return false
        if (current["id"] != id) return false
        val currentVersion = parseDeletionTombstoneVersion(raw, id) ?: return false
        if (currentVersion >= minimumVersion) return true
        return prefs.edit().putString(
            "deleted_script_$id",
            gson.toJson(mapOf(
                "id" to id,
                "version" to minimumVersion.coerceAtLeast(1),
                "deletedAt" to System.currentTimeMillis()
            ))
        ).commit()
    }

    /** Список локальных tombstones, передаваемых при sync. */
    fun getDeletionTombstones(): List<Map<String, Any>> =
        prefs.all.keys.filter { it.startsWith("deleted_script_") }.mapNotNull { key ->
            prefs.getString(key, null)?.let { raw ->
                try {
                    @Suppress("UNCHECKED_CAST")
                    val item = gson.fromJson(raw, Map::class.java) as? Map<String, Any>
                        ?: return@mapNotNull null
                    val id = item["id"] as? String ?: return@mapNotNull null
                    val expectedId = key.removePrefix("deleted_script_")
                    if (id == expectedId && isValidStorageId(id) &&
                        parseDeletionTombstoneVersion(raw, expectedId) != null) item else null
                } catch (_: Exception) { null }
            }
        }

    /** Удалить локальный tombstone, когда сервер подтвердил восстановление более новой версии. */
    @Synchronized
    fun clearDeletionTombstone(id: String): Boolean {
        if (!isValidStorageId(id)) return false
        return prefs.edit().remove("deleted_script_$id").commit()
    }

    /** Удалить сценарий по объекту. */
    fun deleteScript(script: ScriptDefinition): Boolean = deleteScript(script.id)

    /** Все execution records (история запусков). */
    @Synchronized
    fun getExecutionHistory(): List<ExecutionRecord> {
        return try {
            prefs.all.keys
                .filter { it.startsWith("exec_") }
                .mapNotNull { key ->
                    // A malformed/wrongly typed entry must not hide the rest of the
                    // history or crash the screen that displays execution records.
                    try {
                        val json = prefs.getString(key, null) ?: return@mapNotNull null
                        gson.fromJson(json, ExecutionRecord::class.java)
                            ?.takeIf {
                                it.id == key.removePrefix("exec_") &&
                                    isValidStorageId(it.id) &&
                                    isValidStorageId(it.scriptId)
                            }
                            ?.let(ExecutionLogPolicy::boundRecord)
                    } catch (_: Exception) {
                        null
                    }
                }
                .sortedByDescending { it.startedAt }
        } catch (_: Exception) {
            emptyList()
        }
    }

    /** Сохранить execution record и ограничить историю одним атомарным commit. */
    @Synchronized
    fun saveExecutionRecord(record: ExecutionRecord): Boolean {
        if (!isValidStorageId(record.id) || !isValidStorageId(record.scriptId)) return false
        return try {
            val boundedRecord = ExecutionLogPolicy.boundRecord(record)
            val json = gson.toJson(boundedRecord)
            val current = prefs.all.keys.filter { it.startsWith("exec_") }
            val parsed = current.mapNotNull { key ->
                try {
                    val raw = prefs.getString(key, null) ?: return@mapNotNull null
                    val entry = gson.fromJson(raw, ExecutionRecord::class.java) ?: return@mapNotNull null
                    if (entry.id != key.removePrefix("exec_") ||
                        !isValidStorageId(entry.id) ||
                        !isValidStorageId(entry.scriptId)
                    ) null else entry to key
                } catch (_: Exception) {
                    // Ignore malformed entries for retention calculations; don't let a
                    // single corrupt history item prevent new history from being saved.
                    null
                }
            }.filterNot { it.second == "exec_${record.id}" }
                .sortedBy { it.first.startedAt }
            val excess = (parsed.size + 1 - MAX_EXECUTION_HISTORY).coerceAtLeast(0)
            val editor = prefs.edit().putString("exec_${record.id}", json)
            // Remove only valid, oldest records; never delete a script or checkpoint.
            parsed.take(excess).forEach { (_, key) -> editor.remove(key) }
            editor.commit()
        } catch (_: Exception) {
            // Storage APIs may throw as well as return false. Callers must receive
            // a failed persistence result rather than an uncaught exception after
            // workflow side effects may already have happened.
            false
        }
    }

    /** Удалить все execution records. */
    @Synchronized
    fun clearExecutionHistory(): Boolean {
        return try {
            val editor = prefs.edit()
            prefs.all.keys.filter { it.startsWith("exec_") }.forEach { editor.remove(it) }
            editor.commit()
        } catch (_: Exception) {
            false
        }
    }

    // --- Backend sync ---

    /** Синхронизироваться с backend: отправить локальные сценарии, получить удалённые. */
    fun syncWithBackend(): com.minis.aiautomationhub.backend.BackendResponse {
        return backend.sync()
    }

    /** Получить сценарии с backend. */
    fun fetchScriptsFromBackend(): com.minis.aiautomationhub.backend.BackendResponse {
        return backend.fetchScripts()
    }

    /** Войти в backend. */
    fun loginToBackend(username: String, password: String): com.minis.aiautomationhub.backend.BackendResponse {
        return backend.login(username, password)
    }

    /** Зарегистрировать пользователя в backend. */
    fun registerWithBackend(username: String, password: String): com.minis.aiautomationhub.backend.BackendResponse =
        backend.register(username, password)

    /** Проверить, авторизован ли пользователь в backend. */
    fun isBackendAuthenticated(): Boolean = backend.isAuthenticated()

    /** Проверить, настроен ли HTTPS endpoint синхронизации. */
    fun isBackendConfigured(): Boolean = backend.isConfigured()

    /** Выйти из backend. */
    fun logoutFromBackend() {
        backend.clearAuthToken()
    }

    // --- Event triggers ---

    fun listEventTriggers(): List<EventTrigger> {
        return prefs.all.keys
            .mapNotNull { key ->
                if (key.startsWith("trigger_")) {
                    prefs.getString(key, null)?.let { json ->
                        try {
                            gson.fromJson(json, EventTrigger::class.java)
                                ?.takeIf { it.id == key.removePrefix("trigger_") && isValidStorageId(it.id) && isValidStorageId(it.scriptId) }
                        } catch (e: Exception) {
                            null
                        }
                    }
                } else null
            }
    }

    fun createEventTrigger(trigger: EventTrigger): Boolean {
        if (!isValidStorageId(trigger.id) || !isValidStorageId(trigger.scriptId)) return false
        val json = gson.toJson(trigger)
        return prefs.edit().putString("trigger_${trigger.id}", json).commit()
    }

    fun deleteEventTrigger(id: String): Boolean {
        if (!isValidStorageId(id)) return false
        return prefs.edit().remove("trigger_$id").commit()
    }

    // --- Pending confirmations ---

    @Synchronized
    fun listPendingConfirmations(): List<PendingConfirmation> {
        return try {
            prefs.all.keys
                .filter { it.startsWith("pending_") }
                .mapNotNull { key ->
                    try {
                        val json = prefs.getString(key, null) ?: return@mapNotNull null
                        gson.fromJson(json, PendingConfirmation::class.java)
                            ?.takeIf {
                                it.id == key.removePrefix("pending_") &&
                                    isValidStorageId(it.id) &&
                                    isValidStorageId(it.scriptId)
                            }
                    } catch (_: Exception) {
                        null
                    }
                }
        } catch (_: Exception) {
            emptyList()
        }
    }

    @Synchronized
    fun savePendingConfirmation(confirmation: PendingConfirmation): Boolean {
        if (!isValidStorageId(confirmation.id) || !isValidStorageId(confirmation.scriptId)) return false
        return try {
            val json = gson.toJson(confirmation)
            prefs.edit().putString("pending_${confirmation.id}", json).commit()
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Restore a confirmation consumed by a resume attempt, without overwriting a
     * different record that may have appeared under the same key. Repeated restore of
     * the exact same serialized record is idempotent.
     */
    @Synchronized
    fun restorePendingConfirmation(confirmation: PendingConfirmation): Boolean {
        // Restore only unresolved records with safe storage identifiers. A legacy record
        // may have no step ID: it remains non-actionable because approvePending rejects it
        // before claiming, but it must still be recoverable if rejection rollback fails.
        if (!isValidStorageId(confirmation.id) ||
            !isValidStorageId(confirmation.scriptId) ||
            confirmation.confirmed != null ||
            (confirmation.stepId != null && !isValidStorageId(confirmation.stepId))
        ) return false
        return try {
            val key = "pending_${confirmation.id}"
            val expected = gson.toJson(confirmation)
            val existing = prefs.getString(key, null)
            if (existing != null) {
                existing == expected
            } else {
                prefs.edit().putString(key, expected).commit()
            }
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Atomically claim one unresolved confirmation. The record is re-read and removed
     * under the repository monitor, so concurrent approve/reject calls cannot both win.
     * The returned value is usable only when the synchronous removal commit succeeds.
     */
    @Synchronized
    fun consumePendingConfirmation(id: String, expectedScriptId: String, expectedStepId: String? = null): PendingConfirmation? {
        if (!isValidStorageId(id) || !isValidStorageId(expectedScriptId)) return null
        return try {
            val key = "pending_$id"
            val raw = prefs.getString(key, null) ?: return null
            val pending = try {
                gson.fromJson(raw, PendingConfirmation::class.java)
            } catch (_: Exception) {
                null
            } ?: return null
            if (pending.id != id || pending.scriptId != expectedScriptId ||
                (expectedStepId != null && pending.stepId != expectedStepId) ||
                !isValidStorageId(pending.id) || pending.confirmed != null
            ) return null
            if (prefs.edit().remove(key).commit()) pending else null
        } catch (_: Exception) {
            // A failed read/removal must never grant approval or execute the action.
            null
        }
    }

    @Synchronized
    fun deletePendingConfirmation(id: String): Boolean {
        if (!isValidStorageId(id)) return false
        return try {
            prefs.edit().remove("pending_$id").commit()
        } catch (_: Exception) {
            false
        }
    }
}

/** Запись истории выполнения сценария. */
data class ExecutionRecord(
    val id: String,
    val scriptId: String,
    val scriptName: String,
    val status: ScriptStatus,
    val startedAt: String,
    val finishedAt: String?,
    val durationMs: Long,
    val log: List<String>
)

/** Событийный триггер. */
data class EventTrigger(
    val id: String,
    val scriptId: String,
    val type: EventTriggerType,
    val packageFilter: String?
)

enum class EventTriggerType {
    BOOT_COMPLETED,
    PACKAGE_ADDED,
    PACKAGE_REMOVED
}

/** Ожидающее подтверждение. */
data class PendingConfirmation(
    val id: String,
    val scriptId: String,
    val prompt: String,
    val createdAt: String,
    val confirmed: Boolean? = null,
    /** Null only for legacy records created before per-step confirmation tracking. */
    val stepId: String? = null
)

/** Статус выполнения шага/сценария. */
/**
 * PC-04: состояние запланированного запуска (диагностика ожидания сети).
 */
enum class ScheduleStatus {
    PENDING_NETWORK,
    SCHEDULED,
    PAUSED,
    NOT_SCHEDULED
}

enum class ScriptStatus {
    QUEUED, RUNNING, COMPLETED, FAILED, CANCELLED, WAITING_CONFIRMATION
}
