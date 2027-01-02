package com.minis.aiautomationhub.script

import android.content.Context
import android.content.SharedPreferences
import com.google.gson.Gson
import com.minis.aiautomationhub.backend.BackendClient

/**
 * Pure preflight validation for imported script batches.
 * Kept independent of Android storage so validation rules can be unit-tested.
 */
internal fun shouldClearDeletionTombstone(scriptVersion: Int, tombstoneVersion: Int?): Boolean =
    tombstoneVersion != null && scriptVersion > tombstoneVersion

/**
 * Canonical persisted/synced script identity rule. Keep single-item operations and
 * batch preflight aligned so malformed IDs cannot bypass import validation.
 */
internal fun isValidScriptId(id: String): Boolean =
    id.matches(Regex("^[A-Za-z0-9_.:-]{1,128}$"))

internal fun isValidScriptBatch(
    scripts: List<ScriptDefinition>,
    existingScriptIds: Set<String>,
    overwrite: Boolean
): Boolean {
    if (scripts.isEmpty()) return false
    val ids = HashSet<String>()
    for (script in scripts) {
        if (!isValidScriptId(script.id) ||
            script.name.isBlank() ||
            !ids.add(script.id)
        ) return false
        if (!overwrite && script.id in existingScriptIds) return false
    }
    return true
}

/**
 * A batch can be promoted only when the caller's explicit overwrite set matches the
 * conflicts observed at commit time. This closes the preview-to-write race and avoids
 * silently overwriting a workflow changed after the user reviewed the preview.
 */
internal fun importOverwriteSnapshotMatches(
    approvedOverwriteIds: Set<String>,
    expectedExistingScripts: List<ScriptDefinition>,
    currentExistingScripts: List<ScriptDefinition>,
    gson: Gson = ModelGson.gson
): Boolean {
    val expectedById = expectedExistingScripts.associateBy { it.id }
    val currentById = currentExistingScripts.associateBy { it.id }
    if (expectedById.size != expectedExistingScripts.size ||
        currentById.size != currentExistingScripts.size ||
        expectedById.keys != approvedOverwriteIds ||
        currentById.keys != approvedOverwriteIds
    ) return false
    return approvedOverwriteIds.all { id ->
        gson.toJson(expectedById[id]) == gson.toJson(currentById[id])
    }
}

internal fun importOverwriteSetMatches(
    incomingIds: Set<String>,
    existingIds: Set<String>,
    explicitlyApprovedOverwriteIds: Set<String>
): Boolean {
    val conflicts = incomingIds intersect existingIds
    return conflicts == explicitlyApprovedOverwriteIds &&
        explicitlyApprovedOverwriteIds.all { it in incomingIds }
}

/**
 * Репозиторий сценариев (P0: пункт 5, 6 OVERHAUL-108).
 *
 * Обеспечивает хранение, загрузку, удаление и поиск сценариев.
 * Production uses SQLite-backed transactional writes. Legacy SharedPreferences
 * entries are migrated once and retained as a recovery source.
 *
 * Все операции потокобезопасны. Секреты не сохраняются в репозитории —
 * они хранятся в AndroidSecretStore (Keystore).
 */
class ScriptRepository internal constructor(
    context: Context,
    preferencesOverride: SharedPreferences? = null
) {

    private val store: ScriptStore = preferencesOverride
        ?.let(::SharedPreferencesScriptStore)
        ?: SqliteScriptStore(context.applicationContext)

    companion object {
        /** Разумный лимит истории выполнения (TASK G). */
        const val MAX_EXECUTION_HISTORY = 1000

        @Volatile private var instance: ScriptRepository? = null

        fun getInstance(context: Context): ScriptRepository {
            return instance ?: synchronized(this) {
                instance ?: ScriptRepository(context.applicationContext).also { instance = it }
            }
        }
    }

    private val gson = ModelGson.gson
    // Storage-only repository operations and tests must not initialize auth/vault state.
    private val backend by lazy { BackendClient.getInstance(context.applicationContext) }

    /** Все сохранённые сценарии. */
    fun getScripts(): List<ScriptDefinition> {
        return store.all.keys
            .mapNotNull { key ->
                if (key.startsWith("script_")) {
                    store.getString(key, null)?.let { json -> parseScriptSafe(json) }
                } else null
            }
            .sortedBy { it.name }
    }

    /** Null-safe разбор JSON сценария (см. [ScriptDefinition.fromJsonSafe]). */
    private fun parseScriptSafe(json: String): ScriptDefinition? {
        return ScriptDefinition.fromJsonSafe(gson, json)
    }

    /** Сохранить сценарий. Возвращает false, если сценарий с таким id уже существует и overwrite=false. */
    @Synchronized
    fun saveScript(script: ScriptDefinition, overwrite: Boolean = true): Boolean {
        if (!isValidScriptId(script.id)) return false
        if (!overwrite && getScriptById(script.id) != null) return false
        val json = gson.toJson(script)
        // Keep the live script and tombstone update in one SQLite transaction.
        val tombstoneJson = store.getString("deleted_script_${script.id}", null)
        val tombstoneVersion = tombstoneJson?.let { raw ->
            try {
                val data = gson.fromJson(raw, Map::class.java)
                (data?.get("version") as? Number)?.toInt()
            } catch (_: Exception) { null }
        }
        val editor = store.edit().putString("script_${script.id}", json)
        if (shouldClearDeletionTombstone(script.version, tombstoneVersion)) {
            editor.remove("deleted_script_${script.id}")
        }
        // commit() is synchronous and reports whether the atomic SQLite write succeeded.
        return editor.commit()
    }

    /**
     * Save an imported batch in one SQLite transaction. Reject malformed/duplicate
     * IDs before mutating data; overwrite remains explicit.
     */
    @Synchronized
    fun saveScriptsBatch(scripts: List<ScriptDefinition>, overwrite: Boolean = true): Boolean {
        val existingIds = if (overwrite) {
            emptySet()
        } else {
            scripts.mapNotNull { getScriptById(it.id)?.id }.toSet()
        }
        if (!isValidScriptBatch(scripts, existingIds, overwrite)) return false

        val editor = store.edit()
        for (script in scripts) {
            editor.putString("script_${script.id}", gson.toJson(script))
            val tombstoneVersion = store.getString("deleted_script_${script.id}", null)?.let { raw ->
                try {
                    val data = gson.fromJson(raw, Map::class.java)
                    (data?.get("version") as? Number)?.toInt()
                } catch (_: Exception) { null }
            }
            if (shouldClearDeletionTombstone(script.version, tombstoneVersion)) {
                editor.remove("deleted_script_${script.id}")
            }
        }
        return editor.commit()
    }

    /**
     * Import a complete batch after the user has reviewed a metadata-only preview.
     * Existing conflicts must be explicitly named in [approvedOverwriteIds]. Re-read
     * conflicts while holding the repository monitor so stale previews cannot silently
     * replace workflows changed after review.
     */
    @Synchronized
    fun importScriptsAtomically(
        scripts: List<ScriptDefinition>,
        approvedOverwriteIds: Set<String> = emptySet(),
        expectedExistingScripts: List<ScriptDefinition> = emptyList()
    ): Boolean {
        if (scripts.isEmpty()) return false
        val ids = scripts.map { it.id }
        if (ids.toSet().size != ids.size) return false
        val incomingIds = ids.toSet()
        if (scripts.any { !isValidScriptId(it.id) || it.name.isBlank() }) return false
        val existingScripts = incomingIds.mapNotNull(::getScriptById)
        val existingIds = existingScripts.mapTo(mutableSetOf()) { it.id }
        if (!importOverwriteSetMatches(incomingIds, existingIds, approvedOverwriteIds)) return false
        if (!importOverwriteSnapshotMatches(approvedOverwriteIds, expectedExistingScripts, existingScripts, gson)) return false

        val editor = store.edit()
        for (script in scripts) {
            editor.putString("script_${script.id}", gson.toJson(script))
            val tombstoneVersion = store.getString("deleted_script_${script.id}", null)?.let { raw ->
                try {
                    (gson.fromJson(raw, Map::class.java)?.get("version") as? Number)?.toInt()
                } catch (_: Exception) { null }
            }
            if (shouldClearDeletionTombstone(script.version, tombstoneVersion)) {
                editor.remove("deleted_script_${script.id}")
            }
        }
        return editor.commit()
    }

    /** Получить сценарий по id. */
    fun getScriptById(id: String): ScriptDefinition? {
        if (!isValidScriptId(id)) return null
        return store.getString("script_$id", null)?.let { parseScriptSafe(it) }
    }

    /** Удалить сценарий по id и сохранить tombstone для последующей синхронизации. */
    @Synchronized
    fun deleteScript(id: String): Boolean {
        if (!isValidScriptId(id)) return false
        val existing = getScriptById(id)
        val tombstone = mapOf(
            "id" to id,
            "version" to (existing?.version?.let { if (it == Int.MAX_VALUE) Int.MAX_VALUE else it + 1 } ?: 1),
            "deletedAt" to System.currentTimeMillis()
        )
        val editor = store.edit().remove("script_$id")
            .putString("deleted_script_$id", gson.toJson(tombstone))
        return editor.commit()
    }

    /** Удалить сценарий без создания нового tombstone (применение удаления с сервера). */
    @Synchronized
    fun applyRemoteDeletion(id: String, version: Int): Boolean {
        if (!isValidScriptId(id) || version < 1) return false
        val local = getScriptById(id)
        if (local != null && local.version > version) return false
        val localTombstoneVersion = store.getString("deleted_script_$id", null)?.let { raw ->
            try {
                (gson.fromJson(raw, Map::class.java)?.get("version") as? Number)?.toInt()
            } catch (_: Exception) { null }
        }
        // A stale server tombstone must not erase a newer local delete intent.
        if (localTombstoneVersion != null && localTombstoneVersion > version) return false
        return store.edit().remove("script_$id").remove("deleted_script_$id").commit()
    }

    /**
     * Apply a validated server batch of deletion tombstones in one SQLite transaction.
     */
    @Synchronized
    fun applyRemoteDeletionsAtomically(deletions: List<Pair<String, Int>>): Boolean {
        val tombstoneVersions = getDeletionTombstones().mapNotNull { item ->
            val id = item["id"] as? String ?: return@mapNotNull null
            val version = (item["version"] as? Number)?.toInt() ?: return@mapNotNull null
            id to version
        }.toMap()

        for ((id, version) in deletions) {
            if (!isValidScriptId(id) || version < 1) return false
            val localTombstoneVersion = tombstoneVersions[id]
            if (localTombstoneVersion != null && localTombstoneVersion > version) continue
            val local = getScriptById(id)
            if (local != null && local.version > version) return false
        }

        val editor = store.edit()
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
        if (!isValidScriptId(id)) return false
        val raw = store.getString("deleted_script_$id", null) ?: return false
        val current = try {
            gson.fromJson(raw, Map::class.java)
        } catch (_: Exception) { null } ?: return false
        val currentVersion = (current["version"] as? Number)?.toInt() ?: 1
        if (currentVersion >= minimumVersion) return true
        return store.edit().putString(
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
        store.all.keys.filter { it.startsWith("deleted_script_") }.mapNotNull { key ->
            store.getString(key, null)?.let { raw ->
                try {
                    @Suppress("UNCHECKED_CAST")
                    gson.fromJson(raw, Map::class.java) as? Map<String, Any>
                } catch (_: Exception) { null }
            }
        }

    /** Удалить локальный tombstone, когда сервер подтвердил восстановление более новой версии. */
    @Synchronized
    fun clearDeletionTombstone(id: String): Boolean {
        if (!isValidScriptId(id)) return false
        return store.edit().remove("deleted_script_$id").commit()
    }

    /** Удалить сценарий по объекту. */
    fun deleteScript(script: ScriptDefinition): Boolean = deleteScript(script.id)

    /** Все execution records (история запусков). */
    fun getExecutionHistory(): List<ExecutionRecord> {
        return store.all.keys
            .mapNotNull { key ->
                if (key.startsWith("exec_")) {
                    store.getString(key, null)?.let { json ->
                        try {
                            gson.fromJson(json, ExecutionRecord::class.java)
                        } catch (e: Exception) {
                            null
                        }
                    }
                } else null
            }
            .sortedByDescending { it.startedAt }
    }

    /** Сохранить execution record. */
    fun saveExecutionRecord(record: ExecutionRecord): Boolean {
        val json = gson.toJson(record)
        val saved = store.edit().putString("exec_${record.id}", json).commit()
        if (!saved) return false
        trimExecutionHistoryIfNeeded()
        return true
    }

    /**
     * TASK G: контролируемо ограничить историю выполнения.
     * Удаляются только самые старые exec-записи; сценарии и чекпоинты не трогаются.
     */
    private fun trimExecutionHistoryIfNeeded() {
        val keys = store.all.keys.filter { it.startsWith("exec_") }
        if (keys.size <= MAX_EXECUTION_HISTORY) return
        val entries = keys.mapNotNull { key ->
            store.getString(key, null)?.let { json ->
                try {
                    gson.fromJson(json, ExecutionRecord::class.java) to key
                } catch (e: Exception) {
                    null
                }
            }
        }.sortedBy { it.first.startedAt }
        val excess = keys.size - MAX_EXECUTION_HISTORY
        if (excess <= 0) return
        // Remove the whole overflow in one commit so a crash cannot leave a partially
        // trimmed history and each record does not trigger a separate disk transaction.
        val editor = store.edit()
        entries.take(excess).forEach { entry -> editor.remove(entry.second) }
        editor.commit()
    }

    /** Удалить все execution records. */
    fun clearExecutionHistory(): Boolean {
        val editor = store.edit()
        store.all.keys.filter { it.startsWith("exec_") }.forEach { editor.remove(it) }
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

    /** Выйти из backend. */
    fun logoutFromBackend() {
        backend.clearAuthToken()
    }

    // --- Event triggers ---

    fun listEventTriggers(): List<EventTrigger> {
        return store.all.keys
            .mapNotNull { key ->
                if (key.startsWith("trigger_")) {
                    store.getString(key, null)?.let { json ->
                        try {
                            gson.fromJson(json, EventTrigger::class.java)
                        } catch (e: Exception) {
                            null
                        }
                    }
                } else null
            }
    }

    fun createEventTrigger(trigger: EventTrigger): Boolean {
        val json = gson.toJson(trigger)
        return store.edit().putString("trigger_${trigger.id}", json).commit()
    }

    fun deleteEventTrigger(id: String): Boolean {
        return store.edit().remove("trigger_$id").commit()
    }

    // --- Pending confirmations ---

    fun listPendingConfirmations(): List<PendingConfirmation> {
        return store.all.keys
            .mapNotNull { key ->
                if (key.startsWith("pending_")) {
                    store.getString(key, null)?.let { json ->
                        try {
                            gson.fromJson(json, PendingConfirmation::class.java)
                        } catch (e: Exception) {
                            null
                        }
                    }
                } else null
            }
    }

    fun savePendingConfirmation(confirmation: PendingConfirmation): Boolean {
        val json = gson.toJson(confirmation)
        return store.edit().putString("pending_${confirmation.id}", json).commit()
    }

    fun deletePendingConfirmation(id: String): Boolean {
        return store.edit().remove("pending_$id").commit()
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

/** Select only an unresolved confirmation belonging to the requested script and row. */
internal fun findPendingConfirmationForDecision(
    pending: List<PendingConfirmation>,
    scriptId: String,
    confirmationId: String? = null
): PendingConfirmation? = pending.firstOrNull { item ->
    item.scriptId == scriptId &&
        item.confirmed == null &&
        (confirmationId == null || item.id == confirmationId)
}

/** A stale confirmation can be discarded only when its workflow is gone and the exact row is unresolved. */
internal fun isOrphanedConfirmationDiscardable(
    scriptExists: Boolean,
    item: PendingConfirmation?,
    confirmationId: String,
    scriptId: String
): Boolean = !scriptExists &&
    item != null &&
    item.id == confirmationId &&
    item.scriptId == scriptId &&
    item.confirmed == null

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
