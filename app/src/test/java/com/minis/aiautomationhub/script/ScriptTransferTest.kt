package com.minis.aiautomationhub.script

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import java.io.StringReader
import org.junit.Assert.fail
import org.junit.Test

/**
 * Тесты формата обмена сценариями (экспорт/импорт).
 */
class ScriptTransferTest {

    private fun script(id: String, name: String = "Scenario") = ScriptDefinition(
        id = id,
        name = name,
        version = 1,
        steps = listOf(
            ScriptStep.SetVariable("x", ScriptValue.Num(1.0)),
            ScriptStep.HttpRequest(method = "GET", url = "https://api.example.com/", storeResponseAs = "response")
        )
    )

    @Test
    fun `export produces documented format`() {
        val json = ScriptTransfer.export(listOf(script("s1"), script("s2")), exportedAt = 1700000000000L)
        val root = org.json.JSONObject(json)
        assertEquals("ai-automation-hub", root.getString("app"))
        assertEquals(1, root.getInt("version"))
        assertEquals(1700000000000L, root.getLong("exportedAt"))
        assertEquals(2, root.getJSONArray("scripts").length())
    }

    @Test
    fun `export and import round trip preserves scenarios`() {
        val original = listOf(script("s1"), script("s2", "Второй"))
        val parsed = ScriptTransfer.parse(ScriptTransfer.export(original))
        assertEquals(2, parsed.size)
        assertEquals(original[0].id, parsed[0].id)
        assertEquals(original[1].name, parsed[1].name)
        assertEquals(original[0].steps.size, parsed[0].steps.size)
        assertTrue(parsed[0].steps[1] is ScriptStep.HttpRequest)
    }

    @Test
    fun `import accepts single scenario without wrapper`() {
        val single = ScriptJsonParser.serialize(script("solo"))
        val parsed = ScriptTransfer.parse(single)
        assertEquals(1, parsed.size)
        assertEquals("solo", parsed[0].id)
    }

    @Test
    fun `import rejects malformed json`() {
        try {
            ScriptTransfer.parse("{not json")
            fail("Expected IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("Некорректный JSON"))
        }
    }

    @Test
    fun `import rejects empty document`() {
        try {
            ScriptTransfer.parse("   ")
            fail("Expected IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("пуст"))
        }
    }

    @Test
    fun `import rejects document without scenarios`() {
        try {
            ScriptTransfer.parse("""{"app":"ai-automation-hub","version":1,"scripts":[]}""")
            fail("Expected IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("ни одного сценария"))
        }
    }

    @Test
    fun `conflicting ids get new ids on import`() {
        val imported = ScriptTransfer.prepareForImport(listOf(script("s1"), script("new")), setOf("s1"))
        assertNotEquals("s1", imported[0].id)
        assertTrue(imported[0].id.startsWith("imp-"))
        assertEquals("new", imported[1].id)
    }

    @Test
    fun exportRejectsTooManyScenarios() {
        val scripts = (1..(ScriptTransfer.MAX_IMPORTED_SCRIPTS + 1)).map { script("s$it") }
        assertThrows(IllegalArgumentException::class.java) {
            ScriptTransfer.export(scripts)
        }
    }

    @Test
    fun exportRejectsScriptsThatCannotBeImportedAgain() {
        assertThrows(IllegalArgumentException::class.java) {
            ScriptTransfer.export(listOf(script("invalid").copy(steps = emptyList())))
        }
    }

    @Test
    fun boundedReaderRejectsOversizedInput() {
        assertThrows(IllegalArgumentException::class.java) {
            ScriptTransfer.readDocument(StringReader("12345"), maxChars = 4)
        }
    }

    @Test
    fun importRejectsDocumentsAboveCharacterLimit() {
        assertThrows(IllegalArgumentException::class.java) {
            ScriptTransfer.parse(" ".repeat(ScriptTransfer.MAX_DOCUMENT_CHARS + 1))
        }
    }

    @Test
    fun duplicateIdsInsideOneImportAreMadeUnique() {
        val imported = ScriptTransfer.prepareForImport(
            listOf(script("duplicate", "First"), script("duplicate", "Second")),
            emptySet()
        )
        assertEquals(2, imported.map { it.id }.distinct().size)
        assertEquals("duplicate", imported.first().id)
        assertTrue(imported.last().id.startsWith("imp-"))
    }

    @Test
    fun `copy keeps steps and changes id`() {
        val source = script("src")
        val copy = source.copy(id = "copy-123", name = "${source.name} (копия)")
        assertEquals("copy-123", copy.id)
        assertEquals(source.steps, copy.steps)
        assertEquals("Scenario (копия)", copy.name)
    }
}
