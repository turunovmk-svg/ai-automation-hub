package com.minis.aiautomationhub.script

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SecretInventoryTest {
    @Test
    fun `inventory exposes only names and separates missing unused and corrupted references`() {
        val store = object : SecretStore {
            private val values = mapOf("API_KEY" to "never-return-this-value", "UNUSED" to "another-secret")
            override fun get(name: String): String? = values[name]
            override fun put(name: String, value: String) = Unit
            override fun delete(name: String) = Unit
            override fun names(): List<String> = values.keys.toList()
            override fun replaceAll(values: Map<String, String>) = Unit
            override fun corruptedNames(): Set<String> = setOf("BROKEN")
        }

        val inventory = SecretInventory.inspect(setOf("API_KEY", "MISSING", "BROKEN"), store)

        assertEquals(setOf("API_KEY", "BROKEN", "MISSING"), inventory.requiredNames)
        assertEquals(setOf("API_KEY", "UNUSED"), inventory.availableNames)
        assertEquals(setOf("MISSING"), inventory.missingNames)
        assertEquals(setOf("UNUSED"), inventory.unusedNames)
        assertEquals(setOf("BROKEN"), inventory.corruptedNames)
        assertTrue(inventory.hasBlockingIssues)
        assertFalse(inventory.toString().contains("never-return-this-value"))
        assertFalse(inventory.toString().contains("another-secret"))
    }

    @Test
    fun `complete inventory has no blocking issues`() {
        val store = InMemorySecretStore(mapOf("TOKEN" to "value"))
        val inventory = SecretInventory.inspect(setOf("TOKEN"), store)
        assertTrue(inventory.missingNames.isEmpty())
        assertTrue(inventory.unusedNames.isEmpty())
        assertFalse(inventory.hasBlockingIssues)
    }
}
