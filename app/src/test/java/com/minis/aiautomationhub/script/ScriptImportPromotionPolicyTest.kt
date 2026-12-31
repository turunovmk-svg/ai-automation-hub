package com.minis.aiautomationhub.script

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScriptImportPromotionPolicyTest {
    @Test
    fun `new workflow batch requires no overwrite approvals`() {
        assertTrue(importOverwriteSetMatches(setOf("new-a", "new-b"), emptySet(), emptySet()))
    }

    @Test
    fun `every existing conflict must be explicitly approved`() {
        val incoming = setOf("new", "existing-a", "existing-b")
        val existing = setOf("existing-a", "existing-b")
        assertFalse(importOverwriteSetMatches(incoming, existing, emptySet()))
        assertFalse(importOverwriteSetMatches(incoming, existing, setOf("existing-a")))
        assertTrue(importOverwriteSetMatches(incoming, existing, existing))
    }

    @Test
    fun `extraneous overwrite approval is rejected`() {
        assertFalse(importOverwriteSetMatches(setOf("new"), emptySet(), setOf("new")))
        assertFalse(importOverwriteSetMatches(setOf("new"), emptySet(), setOf("not-in-batch")))
    }
}
