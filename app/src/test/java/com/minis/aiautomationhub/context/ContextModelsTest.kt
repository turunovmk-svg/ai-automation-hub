package com.minis.aiautomationhub.context

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertDoesNotThrow
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.BeforeEach
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Unit tests for ContextRecord models and utilities.
 * These tests verify the data model, token estimation, selection logic, and basic operations.
 */
class ContextModelsTest {

    @Test
    fun `ContextRecord default values are set correctly`() {
        val record = ContextRecord()
        assertTrue(record.isActive)
        assertEquals(1.0f, record.confidence)
        assertEquals(ContextSource.SYSTEM, record.source)
        assertEquals(ContextAccessLevel.PRIVATE, record.accessLevel)
        assertTrue(record.links.isEmpty())
        assertEquals(ContextRecordType.IDENTITY, record.type)
        assertTrue(record.version == 0L)
        assertTrue(record.createdAt > 0)
        assertTrue(record.updatedAt > 0)
    }

    @Test
    fun `ContextRecord natural key is computed`() {
        val record = ContextRecord(type = ContextRecordType.TASK, version = 5L)
        val naturalKey = record.getNaturalKey()
        assertTrue(naturalKey.contains("TASK"))
        assertTrue(naturalKey.contains("5"))
    }

    @Test
    fun `ContextRecord isStale when expiresAt is in the past`() {
        val record = ContextRecord(expiresAt = System.currentTimeMillis() - 1000)
        assertTrue(record.isStale())
    }

    @Test
    fun `ContextRecord isNotStale when expiresAt is in the future`() {
        val record = ContextRecord(expiresAt = System.currentTimeMillis() + 86400000L)
        assertFalse(record.isStale())
    }

    @Test
    fun `ContextRecord isNotStale when expiresAt is null`() {
        val record = ContextRecord()
        assertFalse(record.isStale())
    }

    @Test
    fun `ContextRecord typeName returns correct string`() {
        val identity = ContextRecord(type = ContextRecordType.IDENTITY).getTypeName()
        assertEquals("Identity", identity)

        val knowledge = ContextRecord(type = ContextRecordType.KNOWLEDGE).getTypeName()
        assertEquals("Knowledge", knowledge)

        val task = ContextRecord(type = ContextRecordType.TASK).getTypeName()
        assertEquals("Task", task)
    }

    @Test
    fun `ContextLayer values are defined`() {
        val layers = listOf(ContextLayer.IDENTITY, ContextLayer.KNOWLEDGE, ContextLayer.TASK,
            ContextLayer.EVENT, ContextLayer.LINK, ContextLayer.SKILL)
        assertEquals(6, layers.size)
    }

    @Test
    fun `ContextRecordType values are defined`() {
        val types = listOf(ContextRecordType.IDENTITY, ContextRecordType.KNOWLEDGE, ContextRecordType.TASK,
            ContextRecordType.EVENT, ContextRecordType.LINK, ContextRecordType.SKILL)
        assertEquals(6, types.size)
    }

    @Test
    fun `ContextResult.Success works`() {
        val result: ContextResult<String> = ContextResult.Success("test")
        assertEquals("test", result.data)
    }

    @Test
    fun `ContextResult.Error has correct code`() {
        val result: ContextResult<Nothing> = ContextResult.Error(ContextError.NotFound)
        assertEquals(404, result.code)
        assertTrue(result.message.contains("not found"))
    }

    @Test
    fun `ContextError codes are correct`() {
        assertEquals(404, ContextError.NotFound.code)
        assertEquals(409, ContextError.StaleRecord.code)
        assertEquals(400, ContextError.ValidationFailed.code)
        assertEquals(403, ContextError.AccessDenied.code)
        assertEquals(500, ContextError.NotInitialized.code)
    }

    @Test
    fun `TokenEstimate calculation`() {
        val estimate = TokenEstimate(tokenCount = 100, breakdown = emptyMap())
        assertEquals(100, estimate.tokenCount)
    }

    @Test
    fun `ContextQuery defaults`() {
        val query = ContextQuery()
        assertNull(query.types)
        assertNull(query.layers)
        assertNull(query.confidenceMin)
        assertNull(query.confidenceMax)
        assertNull(query.tags)
        assertNull(query.dateFrom)
        assertNull(query.dateTo)
        assertTrue(query.isActive == true)  // default true
    }

    @Test
    fun `ContextCompiler compiles with budget enforcement`() {
        val compiler = ContextCompiler()

        val records = listOf(
            ContextRecord(type = ContextRecordType.IDENTITY, confidence = 1.0f, source = ContextSource.SYSTEM),
            ContextRecord(type = ContextRecordType.KNOWLEDGE, confidence = 0.9f, source = ContextSource.USER),
            ContextRecord(type = ContextRecordType.TASK, confidence = 0.5f, source = ContextSource.AGENT)
        )

        val compiled = compiler.compileContext(
            taskType = ContextRecordType.TASK,
            maxTokens = 100,
            records = records
        )

        assertNotNull(compiled.records)
        assertTrue(compiled.totalTokens <= 100)
        // Should have included records with higher relevance first
        assertTrue(compiled.records.size <= records.size)
    }

    @Test
    fun `ContextCompiler includes selection logic`() {
        val compiler = ContextCompiler()

        val records = listOf(
            ContextRecord(type = ContextRecordType.TASK, confidence = 1.0f),
            ContextRecord(type = ContextRecordType.KNOWLEDGE, confidence = 0.3f)  // low confidence
        )

        val compiled = compiler.compileContext(
            taskType = ContextRecordType.TASK,
            maxTokens = 50,
            records = records
        )

        assertNotNull(compiled.selectionLogic)
        assertTrue(compiled.selectionLogic.size > 0)
    }

    @Test
    fun `ContextCompiler defaults to 4000 max tokens`() {
        val compiler = ContextCompiler()
        assertEquals(4000, compiler.defaultMaxTokens())
    }

    @Test
    fun `ContextCompiler estimates tokens`() {
        val compiler = ContextCompiler()

        val records = listOf(
            ContextRecord(type = ContextRecordType.IDENTITY),
            ContextRecord(type = ContextRecordType.KNOWLEDGE)
        )

        val total = compiler.estimateTokens(records)
        assertTrue(total > 0)
    }

    @Test
    fun `CompiledContext exclusionReason when budget exceeded`() {
        val compiler = ContextCompiler()

        // Create many records to exceed budget
        val manyRecords = List(10) { ContextRecord(type = ContextRecordType.IDENTITY, confidence = 1.0f) }
        val compiled = compiler.compileContext(
            taskType = ContextRecordType.IDENTITY,
            maxTokens = 50,  // Low budget
            records = manyRecords
        )

        assertNotNull(compiled.exclusionReason)
        assertTrue(compiled.exclusionReason!!.contains("budget"))
    }

    @Test
    fun `ContextCompiler has records when within budget`() {
        val compiler = ContextCompiler()

        val records = listOf(
            ContextRecord(type = ContextRecordType.IDENTITY, confidence = 1.0f)
        )

        val compiled = compiler.compileContext(
            taskType = ContextRecordType.IDENTITY,
            maxTokens = 1000,
            records = records
        )

        assertTrue(compiled.exclusionReason == null || compiled.exclusionReason.isEmpty())
    }
}
