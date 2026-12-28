package com.minis.aiautomationhub.context

/**
 * Context Compiler: assembles minimally sufficient context for a specific task
 * within a given token budget.
 *
 * Uses deterministic keyword-based relevance scoring:
 * - Token count estimation per record
 * - Relevance scoring based on keyword match, confidence, layer priority, freshness
 * - Budget enforcement: drop lowest-relevance records if total exceeds budget
 * - Explains every include/exclude decision
 */
object ContextCompiler {

    private const val AVG_TOKENS_PER_CHAR = 0.25  // ~1 token per 4 chars
    private const val MIN_CONFIDENCE_THRESHOLD = 0.3f

    /**
     * Compile context for a specific task within a token budget.
     *
     * @param taskType the type of task for relevance scoring
     * @param maxTokens maximum token budget
     * @param records all candidate records (unfiltered)
     * @param query optional keyword query
     * @param filter optional query filter
     * @return CompiledContext with selected records and selection logic
     */
    fun compileContext(
        taskType: ContextRecordType?,
        maxTokens: Int,
        records: List<ContextRecord>,
        query: String? = null,
        filter: ContextQuery? = null
    ): CompiledContext {

        val normalizedQuery = query?.trim()?.lowercase().orEmpty()
        require(maxTokens >= 0) { "maxTokens must be non-negative" }

        // Step 1: Filter by freshness and access
        val filteredRecords = records.filter { record ->
            !record.isStale() && record.isActive && record.confidence >= MIN_CONFIDENCE_THRESHOLD && passesQueryFilter(record, filter) && passesAccessFilter(record)
        }

        // Step 2: Score each record
        val scoredRecords = filteredRecords.map { record ->
            val relevanceScore = calculateRelevanceScore(record, taskType, normalizedQuery)
            val tokenCount = estimateTokenCount(record)
            ScoredRecord(record, relevanceScore, tokenCount)
        }

        // Step 3: Sort by relevance score (descending), then by recency
        val sortedRecords = scoredRecords.sortedWith(
            compareByDescending<ScoredRecord> { it.relevanceScore }
                .thenByDescending { it.record.updatedAt }
        )

        // Step 4: Build result with budget enforcement
        val includedRecords = mutableListOf<ContextRecord>()
        var runningTokens = 0
        val selectionLogicItems = mutableListOf<SelectionLogicItem>()

        for (scored in sortedRecords) {
            if (runningTokens + scored.tokenCount > maxTokens) {
                // Budget exceeded - exclude this record
                selectionLogicItems.add(SelectionLogicItem(
                    recordId = scored.record.id,
                    whyIncluded = emptyList(),
                    whyExcluded = listOf(SelectionReason.BUDGET_EXCEEDED)
                ))
            } else {
                // Include record
                runningTokens += scored.tokenCount
                includedRecords.add(scored.record)
                selectionLogicItems.add(SelectionLogicItem(
                    recordId = scored.record.id,
                    whyIncluded = scoredSelectionReasons(scored),
                    whyExcluded = emptyList()
                ))
            }
        }

        val exclusionReason = if (includedRecords.size < sortedRecords.size) {
            "Context truncated to ${includedRecords.size} records within ${maxTokens} token budget"
        } else {
            null
        }

        return CompiledContext(
            records = includedRecords,
            totalTokens = runningTokens,
            exclusionReason = exclusionReason,
            selectionLogic = selectionLogicItems
        )
    }

    /** Calculate relevance score for a record (0-1 range) */
    private fun calculateRelevanceScore(
        record: ContextRecord,
        taskType: ContextRecordType?,
        query: String
    ): Float {
        var score = 0.0f

        // Type match (0-0.4)
        if (taskType != null && record.type == taskType) {
            score += 0.4f
        }

        // Confidence weighting (0-0.3)
        score += record.confidence * 0.3f

        // Layer priority (0-0.2)
        val layerScore = when (record.type) {
            ContextRecordType.IDENTITY -> 0.2f   // System rules highest priority
            ContextRecordType.TASK -> 0.15f      // Task state next
            ContextRecordType.KNOWLEDGE -> 0.1f   // Knowledge
            ContextRecordType.EVENT -> 0.1f       // Events
            ContextRecordType.SKILL -> 0.05f
            ContextRecordType.LINK -> 0.05f
        }
        score += layerScore

        // Keyword match (0-0.3)
        if (query.isNotEmpty()) {
            val searchableText = (record.content + " " + record.subtype.orEmpty() + " " + record.tags.joinToString(" ") + " " + record.type.name).lowercase()
            val queryWords = query.split(" ").filter { it.isNotEmpty() }
            val matchedWords = queryWords.count { word -> searchableText.contains(word) }
            val matchScore = if (queryWords.isNotEmpty()) matchedWords.toFloat() / queryWords.size else 0f
            score += matchScore * 0.3f
        }

        // Freshness bonus (recent records get slight boost)
        val ageMs = System.currentTimeMillis() - record.updatedAt
        val ageScore = if (ageMs < 3600_000L) 0.1f else if (ageMs < 86400_000L) 0.05f else 0f
        score += ageScore

        return score.coerceIn(0f, 1f)
    }

    /** Estimate token count for a record */
    private fun estimateTokenCount(record: ContextRecord): Int {
        val text = record.toString()
        return (text.length * AVG_TOKENS_PER_CHAR).toInt().coerceAtLeast(1)
    }

    /** No caller identity is available here, so only private records may enter model context. */
    private fun passesAccessFilter(record: ContextRecord): Boolean =
        record.accessLevel == ContextAccessLevel.PRIVATE

    /** Apply the same supported filters as the repository/store query API. */
    private fun passesQueryFilter(record: ContextRecord, filter: ContextQuery?): Boolean {
        if (filter == null) return true
        if (!filter.types.isNullOrEmpty() && record.type !in filter.types) return false
        if (!filter.layers.isNullOrEmpty() && filter.layers.none { it.name == record.type.name }) return false
        if (filter.confidenceMin != null && record.confidence < filter.confidenceMin) return false
        if (filter.confidenceMax != null && record.confidence > filter.confidenceMax) return false
        if (filter.isActive != null && record.isActive != filter.isActive) return false
        if (filter.dateFrom != null && record.updatedAt < filter.dateFrom) return false
        if (filter.dateTo != null && record.updatedAt > filter.dateTo) return false
        if (!filter.tags.isNullOrEmpty() && !filter.tags.all { wanted -> record.tags.any { it.equals(wanted, true) } }) return false
        if (filter.linkTarget != null && record.links.none { it.targetRecordId == filter.linkTarget }) return false
        if (filter.linkType != null && record.links.none { it.linkType == filter.linkType }) return false
        return true
    }

    /** Build selection reasons for included records */
    private fun scoredSelectionReasons(scored: ScoredRecord): List<SelectionReason> {
        val reasons = mutableListOf<SelectionReason>()
        val record = scored.record
        if (record.type == ContextRecordType.IDENTITY) reasons.add(SelectionReason.LAYER_PRIORITY)
        if (record.confidence > 0.7f) reasons.add(SelectionReason.CONFIDENCE_THRESHOLD)
        if (!record.isStale()) reasons.add(SelectionReason.FRESHNESS)
        if (scored.relevanceScore > 0f) reasons.add(SelectionReason.KEYWORD_MATCH)
        return reasons
    }

    /** Internal class for scored records */
    private data class ScoredRecord(
        val record: ContextRecord,
        val relevanceScore: Float,
        val tokenCount: Int
    )

    /** Estimate total tokens for a list of records */
    fun estimateTokens(records: List<ContextRecord>): Int {
        return records.sumOf { estimateTokenCount(it) }
    }

    /** Get default max tokens for context compilation */
    fun defaultMaxTokens(): Int = 4000  // Conservative default
}
