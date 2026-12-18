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
    fun `allows missing local tombstone but rejects malformed deletion barrier`() {
        assertEquals(true, ScriptRepository.isDeletionTombstoneTrusted(null, "workflow-1"))
        assertEquals(
            true,
            ScriptRepository.isDeletionTombstoneTrusted(
                """{"id":"workflow-1","version":3}""",
                "workflow-1"
            )
        )
        assertEquals(false, ScriptRepository.isDeletionTombstoneTrusted("not-json", "workflow-1"))
        assertEquals(
            false,
            ScriptRepository.isDeletionTombstoneTrusted(
                """{"id":"other-workflow","version":3}""",
                "workflow-1"
            )
        )
    }

    @Test
    fun `repeated delete preserves a newer existing tombstone`() {
        assertEquals(9, ScriptRepository.nextDeletionTombstoneVersion(null, 9))
    }

    @Test
    fun `delete advances beyond a live workflow without lowering an existing tombstone`() {
        assertEquals(10, ScriptRepository.nextDeletionTombstoneVersion(4, 10))
        assertEquals(5, ScriptRepository.nextDeletionTombstoneVersion(4, 2))
    }

    @Test
    fun `delete version saturates safely at integer maximum`() {
        assertEquals(
            Int.MAX_VALUE,
            ScriptRepository.nextDeletionTombstoneVersion(Int.MAX_VALUE, null)
        )
    }

    @Test
    fun `rejects invalid versions when computing a deletion tombstone`() {
        assertNull(ScriptRepository.nextDeletionTombstoneVersion(0, null))
        assertNull(ScriptRepository.nextDeletionTombstoneVersion(null, 0))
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
