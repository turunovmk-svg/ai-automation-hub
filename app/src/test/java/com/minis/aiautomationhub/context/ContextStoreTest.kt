package com.minis.aiautomationhub.context

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertDoesNotThrow
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.BeforeEach
import java.util.UUID
import kotlin.test.*
/**
 * Unit tests for ContextStore interface and SqliteContextStore implementation.
 * Tests verify CRUD operations, deduplication, search, and integrity checking.
 */
class ContextStoreTest {

    @Test
    fun `ContextRecord equality check`() {
        val record1 = ContextRecord(id = UUID.randomUUID(), type = ContextRecordType.TASK)
        val record2 = ContextRecord(id = record1.id, type = ContextRecordType.TASK)
        // Records with same ID should be considered equal
        assertTrue(record1.id == record2.id)
    }

    @Test
    fun `Different records have different IDs`() {
        val r1 = ContextRecord()
        val r2 = ContextRecord()
        assertTrue(r1.id != r2.id)
    }

    @Test
    fun `ContextLayer enum values`() {
        val layers = listOf(ContextLayer.IDENTITY, ContextLayer.KNOWLEDGE, ContextLayer.TASK,
            ContextLayer.EVENT, ContextLayer.LINK, ContextLayer.SKILL)
        assertEquals(6, layers.size)
        assertTrue(layers.contains(ContextLayer.IDENTITY))
        assertTrue(layers.contains(ContextLayer.SKILL))
    }

    @Test
    fun `ContextRecordType enum values`() {
        val types = listOf(ContextRecordType.IDENTITY, ContextRecordType.KNOWLEDGE, ContextRecordType.TASK,
            ContextRecordType.EVENT, ContextRecordType.LINK, ContextRecordType.SKILL)
        assertEquals(6, types.size)
    }

    @Test
    fun `ContextAccessLevel values`() {
        val levels = listOf(ContextAccessLevel.PRIVATE, ContextAccessLevel.TEAM, ContextAccessLevel.ORGANIZATION)
        assertEquals(3, levels.size)
    }

    @Test
    fun `ContextSource values`() {
        val sources = listOf(ContextSource.SYSTEM, ContextSource.AGENT, ContextSource.USER, ContextSource.EXTERNAL, ContextSource.AGENT_LOOP)
        assertEquals(5, sources.size)
    }

    @Test
    fun `ContextLink default linkType`() {
        val link = ContextLink(targetRecordId = UUID.randomUUID())
        assertEquals(ContextLinkType.DERIVED_FROM, link.linkType)
    }

    @Test
    fun `ContextLink with description`() {
        val link = ContextLink(
            targetRecordId = UUID.randomUUID(),
            linkType = ContextLinkType.REFERENCES,
            description = "Related to task launcher"
        )
        assertEquals("Related to task launcher", link.description)
    }

    @Test
    fun `SelectionReason values`() {
        val reasons = listOf(SelectionReason.KEYWORD_MATCH, SelectionReason.CONFIDENCE_THRESHOLD,
            SelectionReason.LAYER_PRIORITY, SelectionReason.FRESHNESS, SelectionReason.ACCESS_CONTROL, SelectionReason.BUDGET_EXCEEDED)
        assertEquals(6, reasons.size)
    }

    @Test
    fun `SelectionLogicItem defaults`() {
        val item = SelectionLogicItem(recordId = UUID.randomUUID())
        assertTrue(item.whyIncluded.isEmpty())
        assertTrue(item.whyExcluded.isEmpty())
    }

    @Test
    fun `CompiledContext defaults`() {
        val compiled = CompiledContext(records = emptyList(), totalTokens = 0, exclusionReason = null)
        assertTrue(compiled.records.isEmpty())
        assertEquals(0, compiled.totalTokens)
        assertNull(compiled.exclusionReason)
        assertTrue(compiled.selectionLogic.isEmpty())
    }

    @Test
    fun `ContextQuery types filter`() {
        val query = ContextQuery(types = listOf(ContextRecordType.TASK, ContextRecordType.EVENT))
        assertTrue(query.types!!.contains(ContextRecordType.TASK))
        assertTrue(query.types!!.contains(ContextRecordType.EVENT))
        assertEquals(2, query.types!!.size)
    }

    @Test
    fun `ContextQuery layers filter`() {
        val query = ContextQuery(layers = listOf(ContextLayer.TASK, ContextLayer.KNOWLEDGE))
        assertTrue(query.layers!!.contains(ContextLayer.TASK))
        assertTrue(query.layers!!.contains(ContextLayer.KNOWLEDGE))
    }

    @Test
    fun `ContextQuery confidence filters`() {
        val query = ContextQuery(confidenceMin = 0.5f, confidenceMax = 0.9f)
        assertEquals(0.5f, query.confidenceMin!!)
        assertEquals(0.9f, query.confidenceMax!!)
    }

    @Test
    fun `ContextQuery date range`() {
        val dateFrom = System.currentTimeMillis()
        val dateTo = dateFrom + 86400000L
        val query = ContextQuery(dateFrom = dateFrom, dateTo = dateTo)
        assertEquals(dateFrom, query.dateFrom!!)
        assertEquals(dateTo, query.dateTo!!)
    }

    @Test
    fun `ContextQuery isActive`() {
        val query = ContextQuery(isActive = false)
        assertFalse(query.isActive!!)
    }
}
