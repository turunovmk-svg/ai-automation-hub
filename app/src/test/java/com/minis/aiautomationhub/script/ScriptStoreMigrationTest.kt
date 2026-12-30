package com.minis.aiautomationhub.script

import android.content.Context
import com.minis.aiautomationhub.backend.SecureStringReadResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ScriptStoreMigrationTest {
    private lateinit var context: Context
    private lateinit var legacy: android.content.SharedPreferences

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication() as Context
        context.deleteDatabase("ai_automation_hub_store.db")
        legacy = context.getSharedPreferences("ai_automation_hub_scripts", Context.MODE_PRIVATE)
        assertTrue(legacy.edit().clear().commit())
    }

    @Test
    fun `legacy repository records migrate together and remain available for recovery`() {
        val entries = mapOf(
            "script_flow" to """{"id":"flow","name":"Flow"}""",
            "exec_run-1" to """{"id":"run-1","scriptId":"flow"}""",
            "deleted_script_old" to """{"id":"old","version":3,"deletedAt":100}""",
            "trigger_boot" to """{"id":"boot","scriptId":"flow"}""",
            "pending_confirm" to """{"id":"confirm","scriptId":"flow"}"""
        )
        val editor = legacy.edit()
        entries.forEach { (key, value) -> editor.putString(key, value) }
        assertTrue(editor.commit())

        val store = SqliteScriptStore(context)
        try {
            entries.forEach { (key, value) ->
                assertEquals("Migrated entry $key", value, store.getString(key))
            }
            // The source preferences are deliberately not deleted during migration.
            entries.forEach { (key, value) -> assertEquals(value, legacy.getString(key, null)) }

            assertTrue(
                store.edit()
                    .putString("script_flow", """{"id":"flow","name":"Updated"}""")
                    .remove("pending_confirm")
                    .commit()
            )
            assertEquals("""{"id":"flow","name":"Updated"}""", store.getString("script_flow"))
            assertEquals(null, store.getString("pending_confirm"))
            // Subsequent writes are database-backed; the legacy recovery copy is unchanged.
            assertEquals(entries.getValue("script_flow"), legacy.getString("script_flow", null))
        } finally {
            store.close()
        }
    }

    @Test
    fun `legacy checkpoint remains when encrypted copy cannot be committed`() {
        var legacyPresent = true
        val result = migrateLegacyCheckpointEntry(
            legacyValue = "legacy-checkpoint",
            readEncrypted = { SecureStringReadResult(true, null) },
            writeEncrypted = { false },
            removeLegacy = { legacyPresent = false; true }
        )

        assertEquals(LegacyCheckpointMigrationResult.ENCRYPTED_COPY_WRITE_FAILED, result)
        assertTrue("plaintext recovery source must remain after failed encrypted write", legacyPresent)
    }

    @Test
    fun `failed plaintext deletion is reported and retried without rewriting encrypted copy`() {
        var encryptedValue: String? = null
        var legacyPresent = true
        var writes = 0

        val firstAttempt = migrateLegacyCheckpointEntry(
            legacyValue = "legacy-checkpoint",
            readEncrypted = { SecureStringReadResult(true, encryptedValue) },
            writeEncrypted = { value -> writes++; encryptedValue = value; true },
            removeLegacy = { false }
        )
        assertEquals(LegacyCheckpointMigrationResult.LEGACY_DELETE_FAILED, firstAttempt)
        assertTrue("plaintext source remains recoverable after delete failure", legacyPresent)
        assertEquals("legacy-checkpoint", encryptedValue)

        val retry = migrateLegacyCheckpointEntry(
            legacyValue = "legacy-checkpoint",
            readEncrypted = { SecureStringReadResult(true, encryptedValue) },
            writeEncrypted = { value -> writes++; encryptedValue = value; true },
            removeLegacy = { legacyPresent = false; true }
        )
        assertEquals(
            LegacyCheckpointMigrationResult.LEGACY_REMOVED_AFTER_EXISTING_ENCRYPTED_COPY,
            retry
        )
        assertEquals("existing encrypted copy must not be rewritten", 1, writes)
        assertTrue("successful retry removes plaintext source", !legacyPresent)
    }

    @Test
    fun `legacy entry is removed only after existing encrypted copy is readable and matches`() {
        var legacyPresent = true
        val result = migrateLegacyCheckpointEntry(
            legacyValue = "old-checkpoint",
            readEncrypted = { SecureStringReadResult(true, "old-checkpoint") },
            writeEncrypted = { throw AssertionError("existing encrypted copy must not be overwritten") },
            removeLegacy = { legacyPresent = false; true }
        )

        assertEquals(
            LegacyCheckpointMigrationResult.LEGACY_REMOVED_AFTER_EXISTING_ENCRYPTED_COPY,
            result
        )
        assertTrue("legacy entry should be removed after verified encrypted copy", !legacyPresent)
    }

    @Test
    fun `encrypted read failure leaves legacy source untouched and does not overwrite`() {
        var legacyPresent = true
        var writes = 0
        val result = migrateLegacyCheckpointEntry(
            legacyValue = "legacy-checkpoint",
            readEncrypted = { SecureStringReadResult(false, null) },
            writeEncrypted = { writes++; true },
            removeLegacy = { legacyPresent = false; true }
        )
        assertEquals(LegacyCheckpointMigrationResult.ENCRYPTED_COPY_READ_FAILED, result)
        assertEquals(0, writes)
        assertTrue("plaintext recovery source must remain", legacyPresent)
    }

    @Test
    fun `different encrypted checkpoint preserves both copies for recovery`() {
        var legacyPresent = true
        var writes = 0
        val result = migrateLegacyCheckpointEntry(
            legacyValue = "legacy-checkpoint",
            readEncrypted = { SecureStringReadResult(true, "newer-encrypted-checkpoint") },
            writeEncrypted = { writes++; true },
            removeLegacy = { legacyPresent = false; true }
        )
        assertEquals(LegacyCheckpointMigrationResult.ENCRYPTED_COPY_CONFLICT, result)
        assertEquals(0, writes)
        assertTrue("legacy source must not be deleted on conflict", legacyPresent)
    }

    @Test
    fun `checkpoint presence fails closed when storage read is unavailable`() {
        assertTrue(checkpointExistsOrStorageUnavailable(storageAvailable = false, checkpointPresent = false))
        assertTrue(checkpointExistsOrStorageUnavailable(storageAvailable = true, checkpointPresent = true))
    }


    @Test
    fun `unresolved approval survives store recreation and remains available after process death`() {
        val pending = PendingConfirmation(
            id = "pending-after-restart",
            scriptId = "workflow-after-restart",
            prompt = "Approve the external action?",
            createdAt = "2026-12-30 12:00:00",
            confirmed = null,
            stepId = "step-after-restart"
        )
        val first = SqliteScriptStore(context)
        try {
            assertTrue(first.edit().putString("pending_${pending.id}", ModelGson.gson.toJson(pending)).commit())
        } finally {
            first.close()
        }

        // Reopening the database models a fresh repository/process reading durable state.
        val reopened = SqliteScriptStore(context)
        try {
            val restored = ModelGson.gson.fromJson(
                reopened.getString("pending_${pending.id}"),
                PendingConfirmation::class.java
            )
            assertEquals(pending, restored)
            assertEquals(
                restored,
                findPendingConfirmationForDecision(
                    listOf(restored),
                    scriptId = pending.scriptId,
                    confirmationId = pending.id
                )
            )
            assertEquals(null, restored.confirmed)
        } finally {
            reopened.close()
        }
    }

    @Test
    fun `database recreation preserves committed rows independently of repository instance`() {
        val first = SqliteScriptStore(context)
        assertTrue(first.edit().putString("script_saved", "committed").commit())
        first.close()

        val reopened = SqliteScriptStore(context)
        try {
            assertEquals("committed", reopened.getString("script_saved"))
        } finally {
            reopened.close()
        }
    }
}
