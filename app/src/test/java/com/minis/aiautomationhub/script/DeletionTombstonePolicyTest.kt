package com.minis.aiautomationhub.script

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DeletionTombstonePolicyTest {

    @Test
    fun `accepts only matching id and positive integral version`() {
        assertEquals(
            4,
            ScriptRepository.parseDeletionTombstoneVersion(
                """{"id":"workflow-1","version":4,"deletedAt":123}""",
                "workflow-1"
            )
        )
    }

    @Test
    fun `rejects tombstone whose payload id differs from storage key`() {
        assertNull(
            ScriptRepository.parseDeletionTombstoneVersion(
                """{"id":"other-workflow","version":99}""",
                "workflow-1"
            )
        )
    }

    @Test
    fun `rejects malformed nonpositive fractional and overflowing versions`() {
        val invalid = listOf(
            """{"id":"workflow-1"}""",
            """{"id":"workflow-1","version":0}""",
            """{"id":"workflow-1","version":-2}""",
            """{"id":"workflow-1","version":1.5}""",
            """{"id":"workflow-1","version":2147483648}""",
            "not-json"
        )
        invalid.forEach { raw ->
            assertNull(raw, ScriptRepository.parseDeletionTombstoneVersion(raw, "workflow-1"))
        }
    }

    @Test
    fun `rejects invalid expected storage ids`() {
        assertNull(
            ScriptRepository.parseDeletionTombstoneVersion(
                """{"id":"../workflow","version":1}""",
                "../workflow"
            )
        )
    }
}
