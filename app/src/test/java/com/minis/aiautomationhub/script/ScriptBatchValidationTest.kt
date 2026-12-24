package com.minis.aiautomationhub.script

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScriptBatchValidationTest {
    @Test
    fun `rejects empty batch`() {
        assertFalse(isValidScriptBatch(emptyList(), emptySet(), overwrite = true))
    }

    @Test
    fun `rejects duplicate IDs before persistence`() {
        val batch = listOf(
            ScriptDefinition(id = "same-id", name = "First"),
            ScriptDefinition(id = "same-id", name = "Second")
        )
        assertFalse(isValidScriptBatch(batch, emptySet(), overwrite = true))
    }

    @Test
    fun `rejects invalid IDs and blank names`() {
        assertFalse(
            isValidScriptBatch(
                listOf(ScriptDefinition(id = "bad id", name = "Valid name")),
                emptySet(),
                overwrite = true
            )
        )
        assertFalse(
            isValidScriptBatch(
                listOf(ScriptDefinition(id = "valid-id", name = "  ")),
                emptySet(),
                overwrite = true
            )
        )
    }

    @Test
    fun `rejects existing ID when overwrite is disabled`() {
        val batch = listOf(ScriptDefinition(id = "existing-id", name = "Imported"))
        assertFalse(isValidScriptBatch(batch, setOf("existing-id"), overwrite = false))
    }

    @Test
    fun `allows existing ID when overwrite is enabled`() {
        val batch = listOf(ScriptDefinition(id = "existing-id", name = "Imported"))
        assertTrue(isValidScriptBatch(batch, setOf("existing-id"), overwrite = true))
    }

    @Test
    fun `accepts a valid unique batch`() {
        val batch = listOf(
            ScriptDefinition(id = "flow-1", name = "First"),
            ScriptDefinition(id = "flow_2", name = "Second"),
            ScriptDefinition(id = "flow:3", name = "Third")
        )
        assertTrue(isValidScriptBatch(batch, emptySet(), overwrite = false))
    }

    @Test
    fun `accepts maximum length ID and rejects IDs longer than the limit`() {
        val maxLengthId = "a".repeat(128)
        assertTrue(
            isValidScriptBatch(
                listOf(ScriptDefinition(id = maxLengthId, name = "At limit")),
                emptySet(),
                overwrite = false
            )
        )
        assertFalse(
            isValidScriptBatch(
                listOf(ScriptDefinition(id = maxLengthId + "a", name = "Too long")),
                emptySet(),
                overwrite = false
            )
        )
        assertFalse(
            isValidScriptBatch(
                listOf(ScriptDefinition(id = "   ", name = "Whitespace ID")),
                emptySet(),
                overwrite = false
            )
        )
    }

    @Test
    fun `does not clear tombstone when no tombstone exists`() {
        assertFalse(shouldClearDeletionTombstone(scriptVersion = 5, tombstoneVersion = null))
    }

    @Test
    fun `does not clear tombstone when restored script is not newer`() {
        assertFalse(shouldClearDeletionTombstone(scriptVersion = 3, tombstoneVersion = 3))
        assertFalse(shouldClearDeletionTombstone(scriptVersion = 2, tombstoneVersion = 3))
    }

    @Test
    fun `clears tombstone only when restored script is newer`() {
        assertTrue(shouldClearDeletionTombstone(scriptVersion = 4, tombstoneVersion = 3))
    }
}
