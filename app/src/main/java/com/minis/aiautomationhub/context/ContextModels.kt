package com.minis.aiautomationhub.context

import java.util.UUID

/**
 * Common context record with fields shared by all subtypes.
 * Follows the same patterns as DataStorageManager schema versioning.
 */
data class ContextRecord(
    val id: UUID = UUID.randomUUID(),
    val type: ContextRecordType = ContextRecordType.IDENTITY,
    val version: Long = 0L,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val expiresAt: Long? = null,
    val confidence: Float = 1.0f,
    val isActive: Boolean = true,
    val source: ContextSource = ContextSource.SYSTEM,
    val accessLevel: ContextAccessLevel = ContextAccessLevel.PRIVATE,
    val links: List<ContextLink> = emptyList(),
    val subtype: String? = null,
    val naturalKey: String? = null,
    val content: String? = null,
    val tags: List<String> = emptyList()
) {
    /** Natural key for deduplication */
    fun getNaturalKey(): String = naturalKey?.takeIf { it.isNotBlank() } ?: subtype?.takeIf { it.isNotBlank() }?.let { "$type:${it.trim().lowercase()}" } ?: "$type:$id"

    /** Check if record is stale (past expiry) */
    fun isStale(): Boolean = expiresAt?.let { it < System.currentTimeMillis() } ?: false

    /** Human-readable type name */
    fun getTypeName(): String = when (type) {
        ContextRecordType.IDENTITY -> "Identity"
        ContextRecordType.KNOWLEDGE -> "Knowledge"
        ContextRecordType.TASK -> "Task"
        ContextRecordType.EVENT -> "Event"
        ContextRecordType.LINK -> "Link"
        ContextRecordType.SKILL -> "Skill"
        else -> "Unknown"
    }
}

/** Source of the context record */
enum class ContextSource {
    SYSTEM, AGENT, USER, EXTERNAL, AGENT_LOOP
}

/** Access level for the context record */
enum class ContextAccessLevel {
    PRIVATE, TEAM, ORGANIZATION
}

/** Context record type */
enum class ContextRecordType {
    IDENTITY, KNOWLEDGE, TASK, EVENT, LINK, SKILL
}

/** Link type between context records */
enum class ContextLinkType {
    DERIVED_FROM, COUNTERARGUES, SUPPORTS, REFERENCES, EVOLVED_FROM
}

/**
 * A link connecting two context records.
 */
data class ContextLink(
    val targetRecordId: UUID,
    val linkType: ContextLinkType = ContextLinkType.DERIVED_FROM,
    val description: String? = null
)

/** Why a record was included/excluded in context compilation */
enum class SelectionReason {
    KEYWORD_MATCH,
    CONFIDENCE_THRESHOLD,
    LAYER_PRIORITY,
    FRESHNESS,
    ACCESS_CONTROL,
    BUDGET_EXCEEDED
}

/** Selection logic item for ContextCompiler output */
data class SelectionLogicItem(
    val recordId: UUID,
    val whyIncluded: List<SelectionReason> = emptyList(),
    val whyExcluded: List<SelectionReason> = emptyList()
)

/** Compiled context result */
data class CompiledContext(
    val records: List<ContextRecord>,
    val totalTokens: Int,
    val exclusionReason: String?,
    val selectionLogic: List<SelectionLogicItem> = emptyList()
)

/** Context query for filtering/searching */
data class ContextQuery(
    val types: List<ContextRecordType>? = null,
    val layers: List<ContextLayer>? = null,
    val confidenceMin: Float? = null,
    val confidenceMax: Float? = null,
    val tags: List<String>? = null,
    val dateFrom: Long? = null,
    val dateTo: Long? = null,
    val isActive: Boolean? = null,
    val linkTarget: UUID? = null,
    val linkType: ContextLinkType? = null
)

/** Token estimate for a record */
data class TokenEstimate(
    val tokenCount: Int,
    val breakdown: Map<ContextRecordType, Int> = emptyMap()
)

/** Context error */
sealed class ContextError(val code: Int, val message: String) {
    object NotFound : ContextError(404, "Context record not found")
    object DuplicateKey : ContextError(409, "Context record with natural key already exists")
    object StaleRecord : ContextError(409, "Record version mismatch - concurrent modification")
    object ValidationFailed : ContextError(400, "Record validation failed")
    object AccessDenied : ContextError(403, "Access denied by security policy")
    object NotInitialized : ContextError(500, "Context store not initialized")
}
