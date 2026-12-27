package com.minis.aiautomationhub.secret

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CredentialMigrationTest {

    @Test
    fun `migrateLegacyToKeystore counts migrated secrets`() {
        val keystore = TestKeystore()
        val context = TestContext(mapOf(
            "legacy_secret_AI_KEY" to "super-secret-value",
            "legacy_secret_BEARER" to "token-123",
            "other_key" to "not-a-secret"
        ))

        val count = CredentialMigration.migrateLegacyToKeystore(context, keystore)

        assertEquals(2, count)
        assertEquals("super-secret-value", keystore.get("AI_KEY"))
        assertEquals("token-123", keystore.get("BEARER"))
        // Legacy key removed after migration
        assertNull(context.getString("legacy_secret_AI_KEY"))
        assertNull(context.getString("legacy_secret_BEARER"))
        // Non-secret key untouched
        assertEquals("not-a-secret", context.getString("other_key"))
    }

    @Test
    fun `migrateLegacyToKeystore skips blank values`() {
        val keystore = TestKeystore()
        val context = TestContext(mapOf(
            "legacy_secret_EMPTY" to "",
            "legacy_secret_BLANK" to "   "
        ))

        val count = CredentialMigration.migrateLegacyToKeystore(context, keystore)
        assertEquals(0, count)
    }

    @Test
    fun `isMigrationComplete returns false initially`() {
        val context = TestContext(emptyMap())
        assertFalse(CredentialMigration.isMigrationComplete(context))
    }

    @Test
    fun `isMigrationComplete returns true after migration`() {
        val context = TestContext(emptyMap())
        CredentialMigration.migrateLegacyToKeystore(context, TestKeystore())
        assertTrue(CredentialMigration.isMigrationComplete(context))
    }

    @Test
    fun `findUnmigratedLegacyKeys returns only secret keys`() {
        val context = TestContext(mapOf(
            "legacy_secret_A" to "v1",
            "legacy_secret_B" to "v2",
            "regular_setting" to "v3"
        ))
        val keys = CredentialMigration.findUnmigratedLegacyKeys(context)
        assertEquals(2, keys.size)
        assertTrue(keys.contains("legacy_secret_A"))
        assertTrue(keys.contains("legacy_secret_B"))
        assertFalse(keys.contains("regular_setting"))
    }

    @Test
    fun `removeConnectionSecrets removes from both stores`() {
        val keystore = TestKeystore(mapOf("TOKEN" to "secret-value"))
        val context = TestContext(mapOf("TOKEN" to "secret-value"))

        val removed = CredentialMigration.removeConnectionSecrets(
            context, keystore, listOf("TOKEN")
        )

        assertEquals(listOf("TOKEN"), removed)
        assertNull(keystore.get("TOKEN"))
        assertNull(context.getString("TOKEN"))
    }

    @Test
    fun `verifyMigration checks availability without exposing values`() {
        val keystore = TestKeystore(mapOf("KEY1" to "v1"))
        val result = CredentialMigration.verifyMigration(keystore, listOf("KEY1", "KEY2"))

        assertEquals(mapOf("KEY1" to true, "KEY2" to false), result)
    }
}

// ==================== TEST DOUBLES ====================

/** In-memory SecretStore for tests (does not expose values in logs). */
class TestKeystore(initial: Map<String, String> = emptyMap()) : com.minis.aiautomationhub.script.SecretStore {
    private val values = java.util.LinkedHashMap<String, String>(initial)
    private val corrupted = java.util.LinkedHashSet<String>()

    override fun get(name: String): String? = values[name]
    override fun put(name: String, value: String) { values[name] = value }
    override fun delete(name: String) { values.remove(name) }
    override fun names(): List<String> = values.keys.toList()
    override fun replaceAll(values: Map<String, String>) { this.values.clear(); this.values.putAll(values) }
    override fun corruptedNames(): Set<String> = corrupted.toSet()
    fun corrupt(name: String) { corrupted.add(name) }
}

/** Minimal Context-like stub for SharedPreferences operations. */
class TestContext(private val prefs: Map<String, String>) {
    private val mutable = java.util.LinkedHashMap<String, String>(prefs)

    fun getString(name: String, default: String?): String? = mutable[name] ?: default

    fun edit(): TestEditor = TestEditor(mutable)

    private class TestEditor(private val map: java.util.Map<String, String>) {
        fun remove(key: String) { map.remove(key) }
        fun putString(key: String, value: String) { map[key] = value }
        fun apply() {}
        fun commit(): Boolean = true
    }
}

// Patch TestContext to provide getSharedPreferences-like access
fun TestContext.getSharedPreferences(name: String, mode: Int): TestContext = this
