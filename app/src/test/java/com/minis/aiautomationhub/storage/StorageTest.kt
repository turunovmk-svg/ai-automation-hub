package com.minis.aiautomationhub.storage

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * JVM tests for storage schema, import/export validation and backup/restore.
 * Use Robolectric's Android context rather than hand-written fake Android framework classes.
 */
@RunWith(RobolectricTestRunner::class)
class StorageTest {
    private lateinit var context: Context
    private lateinit var schema: StorageSchemaManager
    private lateinit var data: DataStorageManager

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences("ai_automation_hub_schema", Context.MODE_PRIVATE)
            .edit().clear().commit()
        listOf("scripts", "schedules", "settings", "ai", "ai_settings", "checkpoints", "app", "app_state", "backups")
            .forEach { name ->
                context.getSharedPreferences("ai_automation_hub_$name", Context.MODE_PRIVATE)
                    .edit().clear().commit()
            }
        schema = StorageSchemaManager.getInstance(context)
        data = DataStorageManager.getInstance(context)
    }

    @Test
    fun schemaVersionsAreDefinedForEveryStore() {
        assertEquals(setOf("scripts", "schedules", "settings", "ai_settings", "checkpoints", "app_state"),
            SchemaVersion.CURRENT.keys)
        assertTrue(SchemaVersion.CURRENT.values.all { it.version > 0 })
    }

    @Test
    fun migrationUpdatesVersionAndIsIdempotent() {
        assertEquals(0, schema.getStorageStatus("settings").currentVersion)
        assertTrue(schema.migrateStore("settings") is MigrationResult.Success)
        assertEquals(1, schema.getStorageStatus("settings").currentVersion)
        assertTrue(schema.migrateStore("settings") is MigrationResult.NotNeeded)
    }

    @Test
    fun failedMigrationRollsBackOriginalValuesAndVersion() {
        context.getSharedPreferences("ai_automation_hub_scripts", Context.MODE_PRIVATE)
            .edit().putBoolean("script_corrupt", true).commit()

        val result = schema.migrateStore("scripts")

        assertTrue(result is MigrationResult.Failed)
        assertEquals(0, schema.getStorageStatus("scripts").currentVersion)
        assertEquals(
            true,
            context.getSharedPreferences("ai_automation_hub_scripts", Context.MODE_PRIVATE)
                .all["script_corrupt"]
        )
    }

    @Test
    fun migrateAllCoversEveryKnownStore() {
        val results = schema.migrateAll()
        assertEquals(SchemaVersion.CURRENT.keys, results.keys)
        assertTrue(results.values.none { it is MigrationResult.Failed })
    }

    @Test
    fun plainExportIncludesConfigurationButMarksSecretsExcluded() {
        schema.migrateStore("settings")
        context.getSharedPreferences("ai_automation_hub_settings", Context.MODE_PRIVATE)
            .edit()
            .putString("theme_mode", "\"dark\"")
            .putString("api_token", "\"secret-value-123\"")
            .commit()

        val result = data.exportConfiguration(includeSecrets = false)
        assertTrue(result.success)
        assertTrue(result.secretsExcluded)
        assertNotNull(result.exportJson)
        assertTrue(result.exportJson!!.contains("theme_mode"))
        assertFalse(result.exportJson!!.contains("api_token"))
        assertFalse(result.exportJson!!.contains("secret-value-123"))

        val encrypted = schema.exportAll(format = ExportFormat.JSON_ENCRYPTED, includeSecrets = true, passphrase = "test")
        assertFalse(encrypted.success)
        assertTrue(encrypted.secretsExcluded)
    }

    @Test
    fun importRejectsMalformedJsonAndUnsupportedFormatVersion() {
        assertFalse(data.importConfiguration("not valid json").success)
        val unsupported = data.importConfiguration("""{"formatVersion":99,"data":{}}""")
        assertFalse(unsupported.success)
        assertTrue((unsupported.error ?: unsupported.errors.joinToString()).contains("версию формата"))

        val unknownStore = data.importConfiguration("""{"formatVersion":1,"data":{"attacker_store":{"x":"{}"}}}""")
        assertFalse(unknownStore.success)
        assertTrue(unknownStore.errors.any { it.contains("Неизвестное хранилище") })
    }

    @Test
    fun invalidReplaceAllImportDoesNotClearExistingData() {
        schema.migrateStore("settings")
        val prefs = context.getSharedPreferences("ai_automation_hub_settings", Context.MODE_PRIVATE)
        prefs.edit().putString("theme_mode", "\"dark\"").commit()

        val aiPrefs = context.getSharedPreferences("ai_automation_hub_ai", Context.MODE_PRIVATE)
        aiPrefs.edit().putString("provider", "\"openai\"").commit()

        // A valid first store must not be cleared/replaced when a later store is invalid.
        val imported = data.importConfiguration(
            """{"formatVersion":1,"data":{"settings":{"theme_mode":"\"light\""},"ai_settings":{"broken":"not-json"}}}""",
            mode = ImportMode.REPLACE_ALL
        )

        assertFalse(imported.success)
        assertEquals("\"dark\"", prefs.getString("theme_mode", null))
        assertEquals("\"openai\"", aiPrefs.getString("provider", null))
    }

    @Test
    fun importSkipsSecretLikeKeysAndRejectsNonObjectRecords() {
        val secretImport = data.importConfiguration(
            """{"formatVersion":1,"data":{"settings":{"api_token":"\"do-not-store\"","theme_mode":"\"dark\""}}}"""
        )
        assertTrue(secretImport.success)
        assertTrue(secretImport.skippedRecords > 0)
        val settings = context.getSharedPreferences("ai_automation_hub_settings", Context.MODE_PRIVATE)
        assertFalse(settings.contains("api_token"))
        assertTrue(settings.contains("theme_mode"))

        val nullRecord = data.importConfiguration(
            """{"formatVersion":1,"data":{"settings":{"null_record":"null"}}}"""
        )
        assertFalse(nullRecord.success)
        assertTrue(nullRecord.errors.any { it.contains("ожидался JSON-объект") })
    }

    @Test
    fun purgeStoreRejectsUnknownStoreWithoutTouchingIt() {
        val unrelated = context.getSharedPreferences("attacker_store", Context.MODE_PRIVATE)
        unrelated.edit().putString("keep", "value").commit()

        assertFalse(schema.purgeStore("attacker_store"))
        assertEquals("value", unrelated.getString("keep", null))
    }

    @Test
    fun importAndBackupRestoreConfiguration() {
        schema.migrateStore("settings")
        val json = """{"formatVersion":1,"data":{"settings":{"theme_mode":"\"dark\""}}}"""
        val imported = data.importConfiguration(json, mode = ImportMode.REPLACE_ALL)
        assertTrue(imported.success)
        assertTrue(data.exportConfiguration().exportJson!!.contains("theme_mode"))

        val backup = data.createBackup(includeSecrets = false)
        assertTrue(backup.success)
        assertNotNull(backup.backupJson)
        context.getSharedPreferences("ai_automation_hub_settings", Context.MODE_PRIVATE)
            .edit().clear().commit()
        val restored = data.restoreFromBackup(backup.backupJson!!)
        assertTrue(restored.success)
        assertTrue(data.exportConfiguration().exportJson!!.contains("theme_mode"))
    }

    @Test
    fun integrityCheckDetectsMalformedJsonRecords() {
        schema.migrateStore("settings")
        context.getSharedPreferences("ai_automation_hub_settings", Context.MODE_PRIVATE)
            .edit().putString("theme_mode", "not-json{").commit()
        val result = schema.checkIntegrity("settings")
        assertFalse(result.isValid)
        assertTrue(result.corruptRecords.contains("theme_mode"))
    }
}
