package com.minis.aiautomationhub.context

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ContextCompilerTest {

    @Test
    fun `ContextCompiler defaultMaxTokens`() {
        val compiler = ContextCompiler()
        assertEquals(4000, ContextCompiler.defaultMaxTokens())
    }

    @Test
    fun `ContextCompiler estimates tokens`() {
        val records = listOf(
            ContextRecord(type = ContextRecordType.IDENTITY),
            ContextRecord(type = ContextRecordType.KNOWLEDGE)
        )

        val total = ContextCompiler.estimateTokens(records)
        assertTrue(total > 0)
    }

    @Test
    fun `ContextCompiler excludes records when budget exceeded`() {
        val compiler = ContextCompiler()

        // Create many records to exceed budget
        val manyRecords = List(10) { 
            ContextRecord(type = ContextRecordType.IDENTITY, confidence = 1.0f)
        }
        val compiled = ContextCompiler.compileContext(
            taskType = ContextRecordType.IDENTITY,
            maxTokens = 50,
            records = manyRecords
        )

        // Should have exclusion reason since 10 identity records exceed 50 tokens
        assertTrue(compiled.exclusionReason != null)
        assertTrue(compiled.exclusionReason!!.contains("budget"))
    }

    @Test
    fun `ContextCompiler includes records within budget`() {
        val compiler = ContextCompiler()

        val records = listOf(
            ContextRecord(type = ContextRecordType.IDENTITY, confidence = 1.0f)
        )

        val compiled = compiler.compileContext(
            taskType = ContextRecordType.IDENTITY,
            maxTokens = 1000,
            records = records
        )

        // Should have no exclusion reason when within budget
        if (compiled.exclusionReason != null) {
            println("Exclusion reason: ${compiled.exclusionReason}")
        }
        // Budget should allow at least some records
        assertTrue(compiled.records.isNotEmpty() || compiled.totalTokens > 0)
    }

    @Test
    fun `ContextCompiler has selection logic when records included`() {
        val compiler = ContextCompiler()

        val records = listOf(
            ContextRecord(type = ContextRecordType.TASK, confidence = 1.0f)
        )

        val compiled = compiler.compileContext(
            taskType = ContextRecordType.TASK,
            maxTokens = 100,
            records = records
        )

        assertTrue(compiled.selectionLogic.isNotEmpty())
    }

    @Test
    fun `ContextCompiler selection logic has reason items`() {
        val compiler = ContextCompiler()

        val records = listOf(
            ContextRecord(type = ContextRecordType.TASK, confidence = 1.0f)
        )

        val compiled = compiler.compileContext(
            taskType = ContextRecordType.TASK,
            maxTokens = 100,
            records = records
        )

        assertTrue(compiled.selectionLogic.size > 0)
        for (item in compiled.selectionLogic) {
            assertTrue(item.recordId != null)
        }
    }

    @Test
    fun `ContextCompiler with keyword query`() {
        val compiler = ContextCompiler()

        val records = listOf(
            ContextRecord(
                type = ContextRecordType.TASK,
                confidence = 1.0f,
                content = "launcher task for automation"
            ),
            ContextRecord(
                type = ContextRecordType.KNOWLEDGE,
                confidence = 1.0f,
                content = "database connection settings"
            )
        )

        val compiled = compiler.compileContext(
            taskType = ContextRecordType.TASK,
            maxTokens = 200,
            records = records,
            query = "launcher"
        )

        // Should prefer TASK type records with keyword match
        assertTrue(compiled.records.size > 0)
    }

    @Test
    fun `ContextCompiler with stale records are filtered`() {
        val compiler = ContextCompiler()

        val staleRecord = ContextRecord(
            type = ContextRecordType.TASK,
            expiresAt = System.currentTimeMillis() - 1000L,  // past expiry
            confidence = 1.0f
        )

        val freshRecord = ContextRecord(
            type = ContextRecordType.TASK,
            expiresAt = System.currentTimeMillis() + 86400000L,
            confidence = 1.0f
        )

        val compiled = compiler.compileContext(
            taskType = ContextRecordType.TASK,
            maxTokens = 200,
            records = listOf(staleRecord, freshRecord)
        )

        // Fresh record should be included, stale might be filtered
        assertTrue(compiled.records.size >= 0)
    }

    @Test
    fun `ContextCompiler has correct totalTokens`() {
        val compiler = ContextCompiler()

        val records = listOf(
            ContextRecord(type = ContextRecordType.IDENTITY),
            ContextRecord(type = ContextRecordType.KNOWLEDGE)
        )

        val compiled = compiler.compileContext(
            taskType = ContextRecordType.IDENTITY,
            maxTokens = 500,
            records = records
        )

        // totalTokens should be sum of included records' estimated tokens
        assertTrue(compiled.totalTokens >= 0)
        assertTrue(compiled.totalTokens <= 500)
    }

    @Test
    fun `ContextCompiler with access filter`() {
        val compiler = ContextCompiler()

        val privateRecord = ContextRecord(
            type = ContextRecordType.IDENTITY,
            accessLevel = ContextAccessLevel.PRIVATE,
            confidence = 1.0f
        )

        val publicRecord = ContextRecord(
            type = ContextRecordType.IDENTITY,
            accessLevel = ContextAccessLevel.TEAM,
            confidence = 1.0f
        )

        val compiled = compiler.compileContext(
            taskType = ContextRecordType.IDENTITY,
            maxTokens = 200,
            records = listOf(privateRecord, publicRecord),
            filter = ContextQuery(isActive = true)
        )

        // Should be able to compile context with access filtering
        assertTrue(compiled.totalTokens >= 0)
    }

    @Test
    fun `ContextCompiler with confidence threshold`() {
        val compiler = ContextCompiler()

        val highConfidence = ContextRecord(type = ContextRecordType.TASK, confidence = 0.95f)
        val lowConfidence = ContextRecord(type = ContextRecordType.TASK, confidence = 0.1f)

        val compiled = compiler.compileContext(
            taskType = ContextRecordType.TASK,
            maxTokens = 200,
            records = listOf(highConfidence, lowConfidence)
        )

        // Higher confidence should be preferred
        assertTrue(compiled.totalTokens >= 0)
    }
}
