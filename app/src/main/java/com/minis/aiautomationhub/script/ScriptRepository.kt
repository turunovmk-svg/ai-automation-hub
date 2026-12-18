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

        /** A malformed local tombstone must block remote deletion cleanup. */
        internal fun isDeletionTombstoneTrusted(raw: String?, expectedId: String): Boolean =
            raw == null || parseDeletionTombstoneVersion(raw, expectedId) != null

        /** Preserve an existing deletion's version when deleting an already-absent workflow. */
        internal fun nextDeletionTombstoneVersion(
            existingScriptVersion: Int?,
            existingTombstoneVersion: Int?
        ): Int? {
            if (existingScriptVersion != null && existingScriptVersion < 1) return null
            if (existingTombstoneVersion != null && existingTombstoneVersion < 1) return null
            val scriptDeletionVersion = existingScriptVersion?.let {
                if (it == Int.MAX_VALUE) Int.MAX_VALUE else it + 1
            } ?: 1
            return maxOf(scriptDeletionVersion, existingTombstoneVersion ?: 1)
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
                    storedString(key)?.let { json -> parseScriptSafe(json) }
                        ?.takeIf { it.id == keyId && isValidStorageId(it.id) }
                } else null
            }
            .sortedBy { it.name }
    }

    /** Null-safe разбор JSON сценария (см. [ScriptDefinition.fromJsonSafe]). */
    private fun parseScriptSafe(json: String): ScriptDefinition? {
        return ScriptDefinition.fromJsonSafe(gson, json)
    }

    /**
     * SharedPreferences can contain legacy values written with the wrong type.
     * Treat malformed entries as unavailable so one bad key cannot crash all
     * workflow, history, trigger, or sync screens.
     */
    private fun storedString(key: String): String? =
        try {
            prefs.getString(key, null)
        } catch (_: ClassCastException) {
            null
        } catch (_: Exception) {
            null
        }

    /** Bound identifiers before they become persistent preference keys. */
    private fun isValidStorageId(id: String): Boolean = STORAGE_ID_PATTERN.matches(id)

    /** Сохранить сценарий. Возвращает false, если сценарий с таким id уже существует и overwrite=false. */
    @Synchronized
    fun saveScript(script: ScriptDefinition, overwrite: Boolean = true): Boolean {
        // Validate at the persistence boundary, not only when a saved script is later loaded.
        // Gson can bypass Kotlin constructor invariants, so never persist a blank name,
        // non-positive version, or a payload the safe loader would subsequently reject.
        if (!isValidStorageId(script.id) || script.name.isBlank() || script.version < 1) return false
        if (!overwrite && getScriptById(script.id) != null) return false
        val json = try {
            gson.toJson(script)
        } catch (_: Exception) {
            return false
        }
        if (ScriptDefinition.fromJsonSafe(gson, json) == null) return false
        // A restored workflow and its tombstone are one logical state transition.
        // Commit both changes together: separate commits could leave a newer live
        // script beside an obsolete tombstone if the second write failed.
        val tombstoneKey = "deleted_script_${script.id}"
        val tombstoneJson = storedString(tombstoneKey)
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
        if (storedString(markerKey) == plan.scriptId) {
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
        val tombstoneJson = storedString(tombstoneKey)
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
        return storedString("shift_applied_$planId") == scriptId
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
        if (storedString(markerKey) == plan.scriptId) return ShiftUndoOutcome.ALREADY_UNDONE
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
        val tombstoneJson = storedString(tombstoneKey)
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
        return storedString("script_$id")?.let { parseScriptSafe(it) }
            ?.takeIf { it.id == id }
    }

    /** Удалить сценарий по id и сохранить tombstone для последующей синхронизации. */
    @Synchronized
    fun deleteScript(id: String): Boolean {
        if (!isValidStorageId(id)) return false
        val existing = getScriptById(id)
        val tombstoneKey = "deleted_script_$id"
        val rawTombstone = storedString(tombstoneKey)
        // Never replace a malformed tombstone with version 1: that could weaken an
        // existing deletion barrier and let a stale device resurrect an old workflow.
        val existingTombstoneVersion = if (rawTombstone == null) null
            else parseDeletionTombstoneVersion(rawTombstone, id) ?: return false
        val deletionVersion = nextDeletionTombstoneVersion(
            existingScriptVersion = existing?.version,
            existingTombstoneVersion = existingTombstoneVersion
        ) ?: return false
        val tombstone = mapOf(
            "id" to id,
            "version" to deletionVersion,
            "deletedAt" to System.currentTimeMillis()
        )
        val editor = prefs.edit().remove("script_$id")
            .putString(tombstoneKey, gson.toJson(tombstone))
        return editor.commit()
    }

    /** Удалить сценарий без создания нового tombstone (применение удаления с сервера). */
    @Synchronized
    fun applyRemoteDeletion(id: String, version: Int): Boolean {
        if (!isValidStorageId(id) || version < 1) return false
        val local = getScriptById(id)
        if (local != null && local.version > version) return false
        val localTombstoneRaw = storedString("deleted_script_$id")
        val localTombstoneVersion = if (localTombstoneRaw == null) null else
            parseDeletionTombstoneVersion(localTombstoneRaw, id) ?: return false
        // A stale server tombstone must not erase a newer local delete intent.
        if (localTombstoneVersion != null && localTombstoneVersion > version) return false
        return prefs.edit().remove("script_$id").remove("deleted_script_$id").commit()
    }

    /**
     * Apply a server batch of deletion tombstones with one SharedPreferences commit.
     * Validate every entry before building the editor so a conflict or failed commit
     * cannot leave only the first part of the batch deleted. A malformed local tombstone
     * is an unknown deletion barrier, not permission to clear it from a remote response.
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
            val rawTombstone = storedString("deleted_script_$id")
            if (!isDeletionTombstoneTrusted(rawTombstone, id)) return false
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
        val raw = storedString("deleted_script_$id") ?: return false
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
            storedString(key)?.let { raw ->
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

    /** Все execution records (история запусков). Reject incomplete legacy/corrupt JSON before UI reads it. */
    fun getExecutionHistory(): List<ExecutionRecord> {
        val validStatuses = ScriptStatus.values().map { it.name }.toSet()
        return prefs.all.keys
            .mapNotNull { key ->
                if (!key.startsWith("exec_")) return@mapNotNull null
                val json = storedString(key) ?: return@mapNotNull null
                try {
                    // Gson can construct Kotlin data classes with missing non-null fields set to null.
                    // Validate the raw payload first so one damaged preference cannot crash the history screen.
                    val payload = gson.fromJson(json, Map::class.java) ?: return@mapNotNull null
                    val id = payload["id"] as? String ?: return@mapNotNull null
                    val scriptId = payload["scriptId"] as? String ?: return@mapNotNull null
                    val scriptName = payload["scriptName"] as? String ?: return@mapNotNull null
                    val startedAt = payload["startedAt"] as? String ?: return@mapNotNull null
                    val status = payload["status"] as? String ?: return@mapNotNull null
                    val duration = payload["durationMs"] as? Number ?: return@mapNotNull null
                    val log = payload["log"] as? List<*> ?: return@mapNotNull null
                    if (id != key.removePrefix("exec_") ||
                        !isValidStorageId(id) ||
                        !isValidStorageId(scriptId) ||
                        scriptName.isBlank() ||
                        startedAt.isBlank() ||
                        status !in validStatuses ||
                        !duration.toDouble().isFinite() ||
                        duration.toDouble() < 0.0 ||
                        log.any { it !is String }
                    ) return@mapNotNull null
                    gson.fromJson(json, ExecutionRecord::class.java)
                } catch (_: Exception) {
                    null
                }
            }
            .sortedByDescending { it.startedAt }
    }

    /** Сохранить execution record и ограничить историю одним атомарным commit. */
    @Synchronized
    fun saveExecutionRecord(record: ExecutionRecord): Boolean {
        // Serialize first, then validate the JSON representation. Gson can create Kotlin
        // objects with null non-null fields, so dereferencing record.id/status/log before
        // validating the payload can crash history persistence instead of rejecting it.
        val json = try {
            gson.toJson(record)
        } catch (_: Exception) {
            return false
        }
        val payload = try { gson.fromJson(json, Map::class.java) } catch (_: Exception) { null }
            ?: return false
        val id = payload["id"] as? String ?: return false
        val scriptId = payload["scriptId"] as? String ?: return false
        val scriptName = payload["scriptName"] as? String ?: return false
        val startedAt = payload["startedAt"] as? String ?: return false
        val status = payload["status"] as? String ?: return false
        val duration = payload["durationMs"] as? Number ?: return false
        val log = payload["log"] as? List<*> ?: return false
        val durationValue = duration.toDouble()
        if (!isValidStorageId(id) || !isValidStorageId(scriptId) ||
            scriptName.isBlank() || startedAt.isBlank() ||
            status !in ScriptStatus.values().map { it.name }.toSet() ||
            !durationValue.isFinite() || durationValue < 0.0 || durationValue % 1.0 != 0.0 ||
            log.any { it !is String || it.length > 16_384 }
        ) return false
        // Reuse the strict history parser here. It excludes malformed legacy entries
        // before fields are accessed or records are sorted.
        val parsed = getExecutionHistory()
            .map { entry -> entry to "exec_${entry.id}" }
            .filterNot { it.second == "exec_$id" }
            .sortedBy { it.first.startedAt }
        val excess = (parsed.size + 1 - MAX_EXECUTION_HISTORY).coerceAtLeast(0)
        val editor = prefs.edit().putString("exec_$id", json)
        // Remove only valid, oldest records; never delete a script or checkpoint.
        parsed.take(excess).forEach { (_, key) -> editor.remove(key) }
        return editor.commit()
    }
    /** Удалить все execution records. */
    @Synchronized
    fun clearExecutionHistory(): Boolean {
        val editor = prefs.edit()
        prefs.all.keys.filter { it.startsWith("exec_") }.forEach { editor.remove(it) }
        return editor.commit()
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

    /**
     * Выйти из backend. Возвращает false, если защищённое хранилище не подтвердило
     * удаление токена; вызывающий экран не должен показывать успешный выход в этом случае.
     */
    fun logoutFromBackend(): Boolean = backend.clearAuthToken()

    // --- Event triggers ---

    fun listEventTriggers(): List<EventTrigger> {
        return prefs.all.keys
            .mapNotNull { key ->
                if (key.startsWith("trigger_")) {
                    storedString(key)?.let { json ->
                        try {
                            val payload = gson.fromJson(json, Map::class.java) ?: return@let null
                            val id = payload["id"] as? String ?: return@let null
                            val scriptId = payload["scriptId"] as? String ?: return@let null
                            val type = payload["type"] as? String ?: return@let null
                            val packageFilter = payload["packageFilter"]
                            if (id != key.removePrefix("trigger_") ||
                                !isValidStorageId(id) ||
                                !isValidStorageId(scriptId) ||
                                EventTriggerType.values().none { it.name == type } ||
                                (packageFilter != null && packageFilter !is String)
                            ) return@let null
                            gson.fromJson(json, EventTrigger::class.java)
                        } catch (_: Exception) {
                            null
                        }
                    }
                } else null
            }
    }

    fun createEventTrigger(trigger: EventTrigger): Boolean {
        if (!isValidStorageId(trigger.id) || !isValidStorageId(trigger.scriptId)) return false
        val json = try { gson.toJson(trigger) } catch (_: Exception) { return false }
        return prefs.edit().putString("trigger_${trigger.id}", json).commit()
    }

    fun deleteEventTrigger(id: String): Boolean {
        if (!isValidStorageId(id)) return false
        return prefs.edit().remove("trigger_$id").commit()
    }

    // --- Pending confirmations ---

    fun listPendingConfirmations(): List<PendingConfirmation> {
        return prefs.all.keys
            .mapNotNull { key ->
                if (key.startsWith("pending_")) {
                    storedString(key)?.let { json ->
                        try {
                            val payload = gson.fromJson(json, Map::class.java) ?: return@let null
                            val id = payload["id"] as? String ?: return@let null
                            val scriptId = payload["scriptId"] as? String ?: return@let null
                            val prompt = payload["prompt"] as? String ?: return@let null
                            val createdAt = payload["createdAt"] as? String ?: return@let null
                            val confirmed = payload["confirmed"]
                            val stepId = payload["stepId"]
                            if (id != key.removePrefix("pending_") ||
                                !isValidStorageId(id) ||
                                !isValidStorageId(scriptId) ||
                                prompt.isBlank() ||
                                createdAt.isBlank() ||
                                (confirmed != null && confirmed !is Boolean) ||
                                (stepId != null && (stepId !is String || !isValidStorageId(stepId)))
                            ) return@let null
                            gson.fromJson(json, PendingConfirmation::class.java)
                        } catch (_: Exception) {
                            null
                        }
                    }
                } else null
            }
    }

    @Synchronized
    fun savePendingConfirmation(confirmation: PendingConfirmation): Boolean {
        if (!isValidStorageId(confirmation.id) || !isValidStorageId(confirmation.scriptId) ||
            confirmation.prompt.isBlank() || confirmation.createdAt.isBlank() ||
            (confirmation.stepId != null && !isValidStorageId(confirmation.stepId))
        ) return false

        // A workflow has one durable checkpoint at a time. Multiple outstanding
        // approvals for the same script could make the UI approve a stale prompt while
        // the checkpoint points at a different action.
        val conflictingPending = listPendingConfirmations().any {
            it.scriptId == confirmation.scriptId &&
                it.id != confirmation.id &&
                it.confirmed == null
        }
        if (conflictingPending) return false

        val json = try { gson.toJson(confirmation) } catch (_: Exception) { return false }
        val parsed = try {
            gson.fromJson(json, PendingConfirmation::class.java)
        } catch (_: Exception) {
            null
        } ?: return false
        if (parsed.id != confirmation.id ||
            parsed.scriptId != confirmation.scriptId ||
            parsed.stepId != confirmation.stepId ||
            parsed.confirmed != confirmation.confirmed
        ) return false
        return prefs.edit().putString("pending_${confirmation.id}", json).commit()
    }

    /**
     * Atomically consume a still-pending approval. Unlike deleting an arbitrary key,
     * this returns false when another caller has already consumed the one-time approval.
     */
    @Synchronized
    fun consumePendingConfirmation(id: String): Boolean {
        if (!isValidStorageId(id)) return false
        val pending = listPendingConfirmations().firstOrNull {
            it.id == id && it.confirmed == null
        } ?: return false
        // Consuming is also required for safely rejecting legacy approvals that predate
        // step IDs. Approval itself validates stepId in ScriptRunner before calling here;
        // deletion must not be blocked, otherwise the UI cannot dismiss those stale prompts.
        if (!isValidStorageId(pending.scriptId)) return false
        return prefs.edit().remove("pending_$id").commit()
    }

    @Synchronized
    fun deletePendingConfirmation(id: String): Boolean {
        if (!isValidStorageId(id)) return false
        return prefs.edit().remove("pending_$id").commit()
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
