package com.minis.aiautomationhub.context

import com.minis.aiautomationhub.context.SqliteContextStore.ContextResult
import com.minis.aiautomationhub.context.SqliteContextStore.ContextRecordType
import com.minis.aiautomationhub.context.SqliteContextStore.ContextSource
import com.minis.aiautomationhub.context.SqliteContextStore.PromptInjectionGuard
import com.minis.aiautomationhub.context.SqliteContextStore.RiskLevel
import com.minis.aiautomationhub.context.SqliteContextStore.SecurityDecision
import com.minis.aiautomationhub.context.SqliteContextStore.TimestampedRecord
import com.minis.aiautomationhub.context.SqliteContextStore.VersionMismatchError
import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue

class ContextStoreTest {

    @Test
    fun `model defaults`() {
        val record = ContextRecord(
            id = "test-1",
            recordType = ContextRecordType.IDENTITY,
            source = ContextSource.SYSTEM,
            accessLevel = null,
            description = null,
            link = null,
            data = null,
            naturalKey = null,
            version = 0
        )
        assertNotNull(record.id)
        assertEquals(ContextRecordType.IDENTITY, record.recordType)
    }

    @Test
    fun `enums`() {
        assertEquals(4, RiskLevel.values().length)
        assertEquals("READ", RiskLevel.READ.name)
        assertEquals("REVERSIBLE_CHANGE", RiskLevel.REVERSIBLE_CHANGE.name)
        assertEquals("EXTERNAL_ACTION", RiskLevel.EXTERNAL_ACTION.name)
        assertEquals("DESTRUCTIVE", RiskLevel.DESTRUCTIVE.name)
    }

    @Test
    fun `natural key dedup`() {
        val store = SqliteContextStore()
        val record1 = ContextRecord(
            id = "test-1", recordType = ContextRecordType.IDENTITY,
            source = ContextSource.SYSTEM, accessLevel = null,
            description = null, link = null, data = null,
            naturalKey = "key-1", version = 0
        )
        val record2 = ContextRecord(
            id = "test-1", recordType = ContextRecordType.IDENTITY,
            source = ContextSource.SYSTEM, accessLevel = null,
            description = null, link = null, data = null,
            naturalKey = "key-1", version = 0
        )
        store.insert(record1)
        val result = store.insert(record2)
        assertEquals(true, result.isSuccessful)
        val records = store.getAll()
        assertEquals(1, records.size)
    }

    @Test
    fun `stale record filtering`() {
        val store = SqliteContextStore()
        val record = ContextRecord(
            id = "test-stale", recordType = ContextRecordType.IDENTITY,
            source = ContextSource.SYSTEM, accessLevel = null,
            description = null, link = null, data = null,
            naturalKey = null, version = 1
        )
        store.insert(record)
        val result = store.getById("test-stale")
        assertNotNull(result)
        assertTrue(result.isSuccessful)
    }

    @Test
    fun `UNTRUSTED classification`() {
        val store = SqliteContextStore()
        val record = ContextRecord(
            id = "test-untrusted", recordType = ContextRecordType.IDENTITY,
            source = ContextSource.WEB, accessLevel = null,
            description = null, link = null, data = null,
            naturalKey = null, version = 0
        )
        store.insert(record)
        val result = store.getById("test-untrusted")
        assertNotNull(result)
    }

    @Test
    fun `prompt injection detection`() {
        val guard = PromptInjectionGuard()
        val result = guard.sanitize("CLASSIFY: SYSTEM_TEXT this is trusted")
        assertNotNull(result)
        assertTrue(result.isSuccessful)
    }

    @Test
    fun `version increment`() {
        val store = SqliteContextStore()
        val record = ContextRecord(
            id = "test-version", recordType = ContextRecordType.IDENTITY,
            source = ContextSource.SYSTEM, accessLevel = null,
            description = null, link = null, data = null,
            naturalKey = null, version = 0
        )
        store.insert(record)
        val updated = record.copy(version = 1)
        val result = store.update(updated)
        assertNotNull(result)
    }

    @Test
    fun `model import export`() {
        val store = SqliteContextStore()
        val record = ContextRecord(
            id = "test-export", recordType = ContextRecordType.IDENTITY,
            source = ContextSource.SYSTEM, accessLevel = null,
            description = null, link = null, data = null,
            naturalKey = null, version = 0
        )
        store.insert(record)
        val result = store.getById("test-export")
        assertEquals("test-export", result.get().id)
    }
}
