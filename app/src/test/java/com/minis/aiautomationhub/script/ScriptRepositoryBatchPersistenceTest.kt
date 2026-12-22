package com.minis.aiautomationhub.script

import android.content.Context
import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ScriptRepositoryBatchPersistenceTest {
    private lateinit var repository: ScriptRepository
    private lateinit var preferences: android.content.SharedPreferences

    @Before
    fun setUp() {
        val context = RuntimeEnvironment.getApplication() as Context
        preferences = context.getSharedPreferences(
            "ai_automation_hub_scripts",
            Context.MODE_PRIVATE
        )
        assertTrue("Test preferences must be cleared", preferences.edit().clear().commit())
        // Avoid the process-wide singleton retaining preferences from another Robolectric test.
        repository = ScriptRepository(context, preferences)
    }

    @Test
    fun `overwrite false rejects existing ID without changing persisted script`() {
        assertTrue(repository.saveScript(ScriptDefinition(id = "existing", name = "Original")))

        val saved = repository.saveScriptsBatch(
            listOf(ScriptDefinition(id = "existing", name = "Imported")),
            overwrite = false
        )

        assertFalse(saved)
        assertEquals("Original", repository.getScriptById("existing")?.name)
    }

    @Test
    fun `duplicate batch IDs are rejected without partial writes`() {
        val batch = listOf(
            ScriptDefinition(id = "first", name = "First"),
            ScriptDefinition(id = "first", name = "Duplicate")
        )

        assertFalse(repository.saveScriptsBatch(batch, overwrite = true))
        assertNull(repository.getScriptById("first"))
        assertTrue(repository.getScripts().isEmpty())
    }

    @Test
    fun `newer imported script clears its deletion tombstone`() {
        preferences.edit().putString(
            "deleted_script_restore",
            Gson().toJson(mapOf("id" to "restore", "version" to 3, "deletedAt" to 1L))
        ).commit()

        assertTrue(
            repository.saveScriptsBatch(
                listOf(ScriptDefinition(id = "restore", name = "Restored", version = 4)),
                overwrite = true
            )
        )

        assertEquals("Restored", repository.getScriptById("restore")?.name)
        assertNull(preferences.getString("deleted_script_restore", null))
    }

    @Test
    fun `imported script at tombstone version does not clear deletion tombstone`() {
        preferences.edit().putString(
            "deleted_script_restore",
            Gson().toJson(mapOf("id" to "restore", "version" to 4, "deletedAt" to 1L))
        ).commit()

        assertTrue(
            repository.saveScriptsBatch(
                listOf(ScriptDefinition(id = "restore", name = "Same version", version = 4)),
                overwrite = true
            )
        )

        assertEquals("Same version", repository.getScriptById("restore")?.name)
        assertTrue(preferences.contains("deleted_script_restore"))
    }

    @Test
    fun `failed editor commit reports failure and leaves stored batch unchanged`() {
        val context = RuntimeEnvironment.getApplication() as Context
        val failingRepository = ScriptRepository(
            context,
            CommitFailingSharedPreferences(preferences)
        )

        assertFalse(
            failingRepository.saveScriptsBatch(
                listOf(ScriptDefinition(id = "not-written", name = "Not written")),
                overwrite = true
            )
        )
        assertNull(preferences.getString("script_not-written", null))
        assertTrue(failingRepository.getScripts().isEmpty())
    }
}

private class CommitFailingSharedPreferences(
    private val delegate: android.content.SharedPreferences
) : android.content.SharedPreferences by delegate {
    override fun edit(): android.content.SharedPreferences.Editor {
        val editor = delegate.edit()
        return object : android.content.SharedPreferences.Editor by editor {
            override fun commit(): Boolean = false
            override fun apply() = Unit
        }
    }
}
