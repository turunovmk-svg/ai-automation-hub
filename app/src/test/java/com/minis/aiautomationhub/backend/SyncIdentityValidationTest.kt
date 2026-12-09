package com.minis.aiautomationhub.backend

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncIdentityValidationTest {
    @Test
    fun `accepts distinct live workflows and deletion tombstones`() {
        assertTrue(hasUniqueSyncIdentities(listOf("one", "two"), listOf("three")))
    }

    @Test
    fun `rejects duplicate live workflow IDs`() {
        assertFalse(hasUniqueSyncIdentities(listOf("one", "one"), emptyList()))
    }

    @Test
    fun `rejects duplicate deletion IDs`() {
        assertFalse(hasUniqueSyncIdentities(emptyList(), listOf("gone", "gone")))
    }

    @Test
    fun `rejects workflow listed as both live and deleted`() {
        assertFalse(hasUniqueSyncIdentities(listOf("one"), listOf("one")))
    }
}
