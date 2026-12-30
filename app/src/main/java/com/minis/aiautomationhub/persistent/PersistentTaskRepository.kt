package com.minis.aiautomationhub.persistent

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.minis.aiautomationhub.backend.SecurePreferences

internal data class PersistentDocumentRead(val readable: Boolean, val value: String?)

enum class PersistentStoreFailure {
    STORAGE_UNAVAILABLE,
    CORRUPT_DOCUMENT,
    INVALID_SNAPSHOT,
    ALREADY_EXISTS,
    NOT_FOUND,
    REVISION_CONFLICT,
    TASK_LIMIT_REACHED,
    WRITE_FAILED
}

sealed class PersistentTaskStoreResult {
    data class Success(val tasks: List<PersistentTaskSnapshot>) : PersistentTaskStoreResult()
    data class Failure(val reason: PersistentStoreFailure) : PersistentTaskStoreResult()
}

sealed class PersistentTaskWriteResult {
    data class Saved(val snapshot: PersistentTaskSnapshot) : PersistentTaskWriteResult()
    data class Failure(val reason: PersistentStoreFailure) : PersistentTaskWriteResult()
}

private data class PersistentTaskDocument(
    val schemaVersion: Int = 1,
    val tasks: Map<String, PersistentTaskSnapshot> = emptyMap()
)

/**
 * Encrypted, revision-checked storage for Persistent Mode metadata.
 *
 * The entire bounded document is written as one encrypted preference value, so task metadata
 * cannot be half-updated across separate keys. It deliberately stores no prompt, credentials,
 * browser content, or workflow variables. The runner must persist a verified execution checkpoint
 * separately before transitioning a task to a resumable state.
 */
class PersistentTaskRepository internal constructor(
    private val readDocument: () -> PersistentDocumentRead,
    private val writeDocument: (String) -> Boolean
) {
    companion object {
        private const val STORAGE_KEY = "persistent_tasks_v1"
        private const val MAX_TASKS = 100
        private const val MAX_DOCUMENT_CHARS = 512_000
        private val gson = Gson()
        private val documentType = object : TypeToken<PersistentTaskDocument>() {}.type

        fun from(context: Context): PersistentTaskRepository {
            val secure = SecurePreferences.getInstance(context.applicationContext)
            return PersistentTaskRepository(
                readDocument = {
                    val result = secure.readStringResult(STORAGE_KEY)
                    PersistentDocumentRead(result.readable, result.value)
                },
                writeDocument = secure::putStringSync
            )
        }
    }

    private val lock = Any()

    fun list(): PersistentTaskStoreResult = synchronized(lock) {
        when (val document = readCurrent()) {
            is DocumentResult.Failure -> PersistentTaskStoreResult.Failure(document.reason)
            is DocumentResult.Success -> PersistentTaskStoreResult.Success(
                document.document.tasks.values.sortedWith(
                    compareByDescending<PersistentTaskSnapshot> { it.updatedAtEpochMs }
                        .thenBy { it.taskId }
                )
            )
        }
    }

    fun get(taskId: String): PersistentTaskWriteResult = synchronized(lock) {
        if (taskId.isBlank()) return@synchronized PersistentTaskWriteResult.Failure(PersistentStoreFailure.INVALID_SNAPSHOT)
        when (val document = readCurrent()) {
            is DocumentResult.Failure -> PersistentTaskWriteResult.Failure(document.reason)
            is DocumentResult.Success -> {
                val snapshot = document.document.tasks[taskId]
                    ?: return@synchronized PersistentTaskWriteResult.Failure(PersistentStoreFailure.NOT_FOUND)
                PersistentTaskWriteResult.Saved(snapshot)
            }
        }
    }

    /** Create with expectedRevision=null; update only when the persisted revision matches. */
    fun save(snapshot: PersistentTaskSnapshot, expectedRevision: Long? = null): PersistentTaskWriteResult =
        synchronized(lock) {
            if (!snapshot.isStructurallyValid() ||
                !snapshot.limits.isValid(snapshot.updatedAtEpochMs) ||
                snapshot.pendingApprovalId != null
            ) {
                return@synchronized PersistentTaskWriteResult.Failure(PersistentStoreFailure.INVALID_SNAPSHOT)
            }
            when (val current = readCurrent()) {
                is DocumentResult.Failure -> return@synchronized PersistentTaskWriteResult.Failure(current.reason)
                is DocumentResult.Success -> {
                    val tasks = current.document.tasks.toMutableMap()
                    val existing = tasks[snapshot.taskId]
                    if (expectedRevision == null) {
                        if (existing != null) return@synchronized PersistentTaskWriteResult.Failure(PersistentStoreFailure.ALREADY_EXISTS)
                        if (snapshot.revision != 0L || snapshot.state != PersistentTaskState.IDLE) {
                            return@synchronized PersistentTaskWriteResult.Failure(PersistentStoreFailure.INVALID_SNAPSHOT)
                        }
                        if (tasks.size >= MAX_TASKS) return@synchronized PersistentTaskWriteResult.Failure(PersistentStoreFailure.TASK_LIMIT_REACHED)
                    } else {
                        if (existing == null) return@synchronized PersistentTaskWriteResult.Failure(PersistentStoreFailure.NOT_FOUND)
                        if (existing.revision != expectedRevision) return@synchronized PersistentTaskWriteResult.Failure(PersistentStoreFailure.REVISION_CONFLICT)
                        if (expectedRevision == Long.MAX_VALUE || snapshot.revision != expectedRevision + 1L) {
                            return@synchronized PersistentTaskWriteResult.Failure(PersistentStoreFailure.INVALID_SNAPSHOT)
                        }
                    }
                    tasks[snapshot.taskId] = snapshot
                    val encoded = gson.toJson(PersistentTaskDocument(tasks = tasks))
                    if (encoded.length > MAX_DOCUMENT_CHARS) {
                        return@synchronized PersistentTaskWriteResult.Failure(PersistentStoreFailure.TASK_LIMIT_REACHED)
                    }
                    if (!writeDocument(encoded)) return@synchronized PersistentTaskWriteResult.Failure(PersistentStoreFailure.WRITE_FAILED)
                    val verification = readDocument()
                    if (!verification.readable) return@synchronized PersistentTaskWriteResult.Failure(PersistentStoreFailure.STORAGE_UNAVAILABLE)
                    if (verification.value != encoded) return@synchronized PersistentTaskWriteResult.Failure(PersistentStoreFailure.WRITE_FAILED)
                    PersistentTaskWriteResult.Saved(snapshot)
                }
            }
        }

    /** Deletion is only allowed for terminal tasks and uses compare-and-set revision semantics. */
    fun delete(taskId: String, expectedRevision: Long): PersistentTaskWriteResult = synchronized(lock) {
        when (val current = readCurrent()) {
            is DocumentResult.Failure -> PersistentTaskWriteResult.Failure(current.reason)
            is DocumentResult.Success -> {
                val tasks = current.document.tasks.toMutableMap()
                val existing = tasks[taskId]
                    ?: return@synchronized PersistentTaskWriteResult.Failure(PersistentStoreFailure.NOT_FOUND)
                if (existing.revision != expectedRevision) {
                    return@synchronized PersistentTaskWriteResult.Failure(PersistentStoreFailure.REVISION_CONFLICT)
                }
                if (existing.state !in setOf(PersistentTaskState.COMPLETED, PersistentTaskState.FAILED, PersistentTaskState.STOPPED) ||
                    existing.pendingApprovalId != null
                ) {
                    return@synchronized PersistentTaskWriteResult.Failure(PersistentStoreFailure.INVALID_SNAPSHOT)
                }
                tasks.remove(taskId)
                val encoded = gson.toJson(PersistentTaskDocument(tasks = tasks))
                if (!writeDocument(encoded)) return@synchronized PersistentTaskWriteResult.Failure(PersistentStoreFailure.WRITE_FAILED)
                val verification = readDocument()
                if (!verification.readable) return@synchronized PersistentTaskWriteResult.Failure(PersistentStoreFailure.STORAGE_UNAVAILABLE)
                if (verification.value != encoded) return@synchronized PersistentTaskWriteResult.Failure(PersistentStoreFailure.WRITE_FAILED)
                PersistentTaskWriteResult.Saved(existing)
            }
        }
    }

    private fun readCurrent(): DocumentResult {
        val raw = readDocument()
        if (!raw.readable) return DocumentResult.Failure(PersistentStoreFailure.STORAGE_UNAVAILABLE)
        if (raw.value == null) return DocumentResult.Success(PersistentTaskDocument())
        if (raw.value.length > MAX_DOCUMENT_CHARS) return DocumentResult.Failure(PersistentStoreFailure.CORRUPT_DOCUMENT)
        return try {
            val parsed = gson.fromJson<PersistentTaskDocument>(raw.value, documentType)
                ?: return DocumentResult.Failure(PersistentStoreFailure.CORRUPT_DOCUMENT)
            if (parsed.schemaVersion != 1 || parsed.tasks == null || parsed.tasks.size > MAX_TASKS ||
                parsed.tasks.any { (id, snapshot) ->
                    snapshot == null || id.isBlank() || id != snapshot.taskId ||
                        !snapshot.isStructurallyValid() ||
                        !snapshot.limits.isValid(snapshot.updatedAtEpochMs)
                }
            ) {
                DocumentResult.Failure(PersistentStoreFailure.CORRUPT_DOCUMENT)
            } else {
                DocumentResult.Success(parsed)
            }
        } catch (_: Exception) {
            DocumentResult.Failure(PersistentStoreFailure.CORRUPT_DOCUMENT)
        }
    }

    private sealed class DocumentResult {
        data class Success(val document: PersistentTaskDocument) : DocumentResult()
        data class Failure(val reason: PersistentStoreFailure) : DocumentResult()
    }
}
