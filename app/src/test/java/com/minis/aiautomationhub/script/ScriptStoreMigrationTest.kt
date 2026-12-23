package com.minis.aiautomationhub.script

import android.content.Context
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

        val repository = ScriptRepository(context)
        assertEquals("Flow", repository.getScriptById("flow")?.name)
        assertTrue(repository.saveScript(ScriptDefinition(id = "new-flow", name = "New flow")))
        assertEquals("New flow", repository.getScriptById("new-flow")?.name)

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
