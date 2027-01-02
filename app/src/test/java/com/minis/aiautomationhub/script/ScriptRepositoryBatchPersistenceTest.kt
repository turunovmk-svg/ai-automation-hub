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
    fun `invalid script IDs are rejected consistently by save and lookup`() {
        assertFalse(repository.saveScript(ScriptDefinition(id = "bad id", name = "Invalid")))
        assertFalse(preferences.contains("script_bad id"))
        assertNull(repository.getScriptById("bad id"))
        assertTrue(repository.getScripts().isEmpty())
    }

    @Test
    fun `single remote deletion rejects invalid identity and version before mutation`() {
        assertTrue(repository.saveScript(ScriptDefinition(id = "keep", name = "Keep", version = 4)))

        assertFalse(repository.applyRemoteDeletion("bad id", 4))
        assertFalse(repository.applyRemoteDeletion("keep", 0))

        assertEquals("Keep", repository.getScriptById("keep")?.name)
        assertEquals(setOf("keep"), repository.getScripts().map { it.id }.toSet())
    }

    @Test
    fun `local deletion rejects malformed ID without changing stored scripts`() {
        assertTrue(repository.saveScript(ScriptDefinition(id = "keep", name = "Keep", version = 4)))

        assertFalse(repository.deleteScript("keep "))

        assertEquals("Keep", repository.getScriptById("keep")?.name)
        assertEquals(setOf("keep"), repository.getScripts().map { it.id }.toSet())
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
    fun `overwrite false rejects mixed batch before writing any new script`() {
        assertTrue(repository.saveScript(ScriptDefinition(id = "existing", name = "Original", version = 5)))

        val saved = repository.saveScriptsBatch(
            listOf(
                ScriptDefinition(id = "new-script", name = "Should not be written", version = 1),
                ScriptDefinition(id = "existing", name = "Should not overwrite", version = 6)
            ),
            overwrite = false
        )

        assertFalse(saved)
        assertNull(repository.getScriptById("new-script"))
        assertEquals("Original", repository.getScriptById("existing")?.name)
        assertEquals(5, repository.getScriptById("existing")?.version)
        assertEquals(setOf("existing"), repository.getScripts().map { it.id }.toSet())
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
    fun `failed editor commit preserves existing scripts and tombstones`() {
        val context = RuntimeEnvironment.getApplication() as Context
        assertTrue(repository.saveScript(ScriptDefinition(id = "stable", name = "Original", version = 7)))
        preferences.edit().putString(
            "deleted_script_restore",
            Gson().toJson(mapOf("id" to "restore", "version" to 9, "deletedAt" to 1L))
        ).commit()

        val failingRepository = ScriptRepository(
            context,
            CommitFailingSharedPreferences(preferences)
        )

        assertFalse(
            failingRepository.saveScriptsBatch(
                listOf(
                    ScriptDefinition(id = "stable", name = "Overwritten", version = 8),
                    ScriptDefinition(id = "not-written", name = "Not written", version = 1),
                    ScriptDefinition(id = "restore", name = "Restored", version = 10)
                ),
                overwrite = true
            )
        )

        assertEquals("Original", repository.getScriptById("stable")?.name)
        assertEquals(7, repository.getScriptById("stable")?.version)
        assertNull(preferences.getString("script_not-written", null))
        assertNull(repository.getScriptById("restore"))
        assertTrue("Failed commit must not clear the tombstone", preferences.contains("deleted_script_restore"))
        assertEquals(setOf("stable"), repository.getScripts().map { it.id }.toSet())
    }

    @Test
    fun `remote deletion batch rejects invalid identity before mutating anything`() {
        assertTrue(repository.saveScript(ScriptDefinition(id = "keep-a", name = "Keep A", version = 2)))
        assertTrue(repository.saveScript(ScriptDefinition(id = "keep-b", name = "Keep B", version = 3)))

        val applied = repository.applyRemoteDeletionsAtomically(
            listOf("keep-a" to 2, "invalid id" to 3)
        )

        assertFalse(applied)
        assertEquals("Keep A", repository.getScriptById("keep-a")?.name)
        assertEquals("Keep B", repository.getScriptById("keep-b")?.name)
        assertEquals(setOf("keep-a", "keep-b"), repository.getScripts().map { it.id }.toSet())
    }

    @Test
    fun `remote deletion conflict rejects the whole batch before deleting earlier entries`() {
        assertTrue(repository.saveScript(ScriptDefinition(id = "remove-me", name = "Keep until batch commits", version = 2)))
        assertTrue(repository.saveScript(ScriptDefinition(id = "newer-local", name = "Newer", version = 8)))

        val applied = repository.applyRemoteDeletionsAtomically(
            listOf("remove-me" to 2, "newer-local" to 7)
        )

        assertFalse(applied)
        assertEquals("Keep until batch commits", repository.getScriptById("remove-me")?.name)
        assertEquals(8, repository.getScriptById("newer-local")?.version)
        assertEquals(setOf("remove-me", "newer-local"), repository.getScripts().map { it.id }.toSet())
    }

    @Test
    fun `stale remote deletion preserves a newer local tombstone`() {
        preferences.edit().putString(
            "deleted_script_pending",
            Gson().toJson(mapOf("id" to "pending", "version" to 8, "deletedAt" to 100L))
        ).commit()

        assertTrue(repository.applyRemoteDeletionsAtomically(listOf("pending" to 7)))

        val tombstone = Gson().fromJson(
            preferences.getString("deleted_script_pending", null),
            Map::class.java
        )
        assertEquals(8, (tombstone["version"] as Number).toInt())
        assertNull(repository.getScriptById("pending"))
    }

    @Test
    fun `successful remote deletion batch removes scripts and corresponding tombstones together`() {
        assertTrue(repository.saveScript(ScriptDefinition(id = "delete-a", name = "A", version = 2)))
        assertTrue(repository.saveScript(ScriptDefinition(id = "delete-b", name = "B", version = 3)))
        preferences.edit().putString(
            "deleted_script_delete-a",
            Gson().toJson(mapOf("id" to "delete-a", "version" to 1, "deletedAt" to 100L))
        ).commit()

        assertTrue(repository.applyRemoteDeletionsAtomically(listOf("delete-a" to 2, "delete-b" to 3)))

        assertNull(repository.getScriptById("delete-a"))
        assertNull(repository.getScriptById("delete-b"))
        assertNull(preferences.getString("deleted_script_delete-a", null))
        assertTrue(repository.getScripts().isEmpty())
    }


    @Test
    fun `invalid remote deletion version rejects the batch without mutation`() {
        assertTrue(repository.saveScript(ScriptDefinition(id = "keep", name = "Keep", version = 2)))

        val applied = repository.applyRemoteDeletionsAtomically(
            listOf("keep" to 2, "other" to 0)
        )

        assertFalse(applied)
        assertEquals("Keep", repository.getScriptById("keep")?.name)
        assertEquals(setOf("keep"), repository.getScripts().map { it.id }.toSet())
    }

    @Test
    fun `failed remote deletion commit preserves scripts and tombstones`() {
        assertTrue(repository.saveScript(ScriptDefinition(id = "keep", name = "Keep", version = 4)))
        preferences.edit().putString(
            "deleted_script_pending",
            Gson().toJson(mapOf("id" to "pending", "version" to 9, "deletedAt" to 100L))
        ).commit()

        val context = RuntimeEnvironment.getApplication() as Context
        val failingRepository = ScriptRepository(
            context,
            CommitFailingSharedPreferences(preferences)
        )

        assertFalse(
            failingRepository.applyRemoteDeletionsAtomically(
                listOf("keep" to 4, "pending" to 9)
            )
        )

        assertEquals("Keep", repository.getScriptById("keep")?.name)
        assertTrue(preferences.contains("deleted_script_pending"))
        assertEquals(setOf("keep"), repository.getScripts().map { it.id }.toSet())
    }


    @Test
    fun `dragged graph positions survive repository reload`() {
        val initial = ScriptDefinition(
            id = "graph-layout",
            name = "Graph layout",
            version = 1,
            steps = listOf(
                ScriptStep.Log("Move me", id = "node-a"),
                ScriptStep.Log("Keep me", id = "node-b")
            ),
            layout = mapOf(
                "node-a" to NodePosition(24f, 40f),
                "node-b" to NodePosition(260f, 180f)
            )
        )
        assertTrue(repository.saveScript(initial))
        val initialLayout = requireNotNull(initial.layout)

        val movedPosition = graphNodePositionAfterDrag(
            start = initialLayout.getValue("node-a"),
            deltaPxX = 48f,
            deltaPxY = 24f,
            scale = 1.5f,
            density = 2f
        )
        assertEquals(NodePosition(40f, 48f), movedPosition)

        assertTrue(
            repository.saveScript(
                initial.copy(
                    version = 2,
                    layout = initialLayout + ("node-a" to movedPosition)
                )
            )
        )

        // Recreate the repository against the same persistent preferences, as after
        // leaving and reopening the editor. The saved layout—not a transient drag
        // offset—must be the source of truth.
        val reopenedRepository = ScriptRepository(
            RuntimeEnvironment.getApplication() as Context,
            preferences
        )
        val reopened = reopenedRepository.getScriptById("graph-layout")

        assertEquals(movedPosition, reopened?.layout?.get("node-a"))
        assertEquals(NodePosition(260f, 180f), reopened?.layout?.get("node-b"))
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
