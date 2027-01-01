package com.minis.aiautomationhub.script

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Тесты формата импорта/экспорта сценариев.
 */
class ScriptTransferTest {

    @Test
    fun `round trip export and parse`() {
        // Both steps exist: export validates the workflow graph before serializing it.
        val script = ScriptDefinition(
            id = "script-1",
            name = "Тестовый",
            version = 1,
            steps = listOf(
                ScriptStep.Delay(1000L, id = "d1"),
                ScriptStep.Delay(1000L, id = "d2")
            ),
            connections = mapOf("d1" to listOf("d2"))
        )
        val json = ScriptTransfer.export(listOf(script))
        val parsed = ScriptTransfer.parse(json)
        assertEquals(1, parsed.size)
        assertEquals("script-1", parsed.first().id)
        assertEquals("Тестовый", parsed.first().name)
    }

    @Test
    fun `parse single script without wrapper`() {
        val script = ScriptDefinition(id = "s2", name = "Одиночный", version = 1)
        val json = com.google.gson.Gson().toJson(script)
        val parsed = ScriptTransfer.parse(json)
        assertEquals(1, parsed.size)
        assertEquals("s2", parsed.first().id)
    }

    @Test
    fun `parse app id mismatch throws`() {
        val json = """{"app":"other-app","version":1,"scripts":[]}"""
        assertThrows(IllegalArgumentException::class.java) {
            ScriptTransfer.parse(json)
        }
    }

    @Test
    fun `parse unsupported format version throws`() {
        val json = """{"app":"ai-automation-hub","version":99,"scripts":[]}"""
        assertThrows(IllegalArgumentException::class.java) {
            ScriptTransfer.parse(json)
        }
    }

    @Test
    fun `parse rejects mismatched JSON delimiters before building document`() {
        val malformed = """{"app":"ai-automation-hub","version":1,"scripts":[}]}"""
        assertThrows(IllegalArgumentException::class.java) {
            ScriptTransfer.parse(malformed)
        }
    }

    @Test
    fun `parse empty document throws`() {
        assertThrows(IllegalArgumentException::class.java) {
            ScriptTransfer.parse("")
        }
    }

    @Test
    fun `parse rejects document containing broken script`() {
        // Import is intentionally all-or-nothing to avoid silent partial data loss.
        val json = """{"app":"ai-automation-hub","version":1,"scripts":[{"name":"без id"},{"id":"ok","name":"Валидный","version":1}]}"""
        assertThrows(IllegalArgumentException::class.java) {
            ScriptTransfer.parse(json)
        }
    }

    @Test
    fun invalidJsonErrorDoesNotEchoPayload() {
        val sensitive = "not-json-private-api-token"
        val error = assertThrows(JsonPath.PathException::class.java) {
            JsonPath.extract(sensitive, "token")
        }
        assertTrue(!error.message.orEmpty().contains("private-api-token"))
    }

    @Test
    fun invalidImportErrorDoesNotEchoPayload() {
        val sensitive = "not-json-private-api-token"
        val error = assertThrows(IllegalArgumentException::class.java) {
            ScriptTransfer.parse(sensitive)
        }
        assertTrue(!error.message.orEmpty().contains("private-api-token"))
    }

    @Test
    fun `import preview classifies additions replacements and unchanged without mutation`() {
        val existingSame = ScriptDefinition(id = "same", name = "Same", version = 1)
        val existingChanged = ScriptDefinition(
            id = "changed",
            name = "Old name",
            version = 1,
            steps = listOf(ScriptStep.Delay(100L, id = "delay"))
        )
        val incoming = listOf(
            existingSame,
            ScriptDefinition(id = "changed", name = "New name", version = 2),
            ScriptDefinition(id = "new", name = "New", version = 1)
        )
        val json = ScriptTransfer.export(incoming, exportedAt = 123L)

        val preview = ScriptTransfer.previewImport(json, listOf(existingSame, existingChanged))

        assertEquals(3, preview.totalCount)
        assertEquals(listOf("new"), preview.newScripts.map { it.id })
        assertEquals(listOf("changed"), preview.replacements.map { it.id })
        assertEquals(listOf("same"), preview.unchanged.map { it.id })
        assertTrue(preview.requiresOverwriteConfirmation)
        // The preview contains only identity/label metadata, never serialized step payloads.
        assertEquals("New", preview.newScripts.single().name)
    }

    @Test
    fun `import preview rejects duplicate IDs before returning a plan`() {
        val json = """{"app":"ai-automation-hub","version":1,"scripts":[{"id":"dup","name":"One","version":1},{"id":"dup","name":"Two","version":1}]}"""
        assertThrows(IllegalArgumentException::class.java) {
            ScriptTransfer.previewImport(json, emptyList())
        }
    }

    @Test
    fun `workflow diff reports changed fields without exposing payloads`() {
        val existing = ScriptDefinition(
            id = "diff-1",
            name = "Original",
            version = 1,
            steps = listOf(ScriptStep.Delay(100L, id = "delay-a")),
            connections = emptyMap()
        )
        val incoming = existing.copy(
            name = "Renamed",
            version = 2,
            steps = listOf(ScriptStep.Delay(200L, id = "delay-a"))
        )

        val diff = ScriptTransfer.previewDiff(existing, incoming)

        assertTrue(diff.hasChanges)
        assertTrue(diff.nameChanged)
        assertTrue(diff.versionChanged)
        assertTrue(diff.stepsChanged)
        assertEquals(false, diff.connectionsChanged)
        assertEquals(false, diff.layoutChanged)
        assertEquals("diff-1", diff.id)
        assertTrue(!diff.toString().contains("200"))
    }

    @Test
    fun `workflow diff rejects different IDs`() {
        val existing = ScriptDefinition(id = "left", name = "A", version = 1)
        val incoming = ScriptDefinition(id = "right", name = "B", version = 1)
        assertThrows(IllegalArgumentException::class.java) {
            ScriptTransfer.previewDiff(existing, incoming)
        }
    }

    @Test
    fun `export contains format version`() {
        val json = ScriptTransfer.export(
            listOf(ScriptDefinition(id = "export-version", name = "Version", version = 1))
        )
        assertTrue(json.contains(ScriptTransfer.APP_ID))
        assertTrue(json.contains("\"version\":1"))
    }

    @Test
    fun `export rejects literal credential-bearing HTTP headers without echoing secrets`() {
        val secret = "private-provider-token-DO-NOT-EXPORT"
        val script = ScriptDefinition(
            id = "credential-export",
            name = "Credential export",
            steps = listOf(
                ScriptStep.HttpRequest(
                    method = "GET",
                    url = "https://example.com/api",
                    headers = mapOf(
                        "Authorization" to "Bearer $secret",
                        "Cookie" to "session=$secret"
                    ),
                    id = "request"
                )
            )
        )

        val error = assertThrows(IllegalArgumentException::class.java) {
            ScriptTransfer.export(listOf(script))
        }

        assertTrue(error.message.orEmpty().contains("секретные значения"))
        assertTrue(!error.message.orEmpty().contains(secret))
    }

    @Test
    fun `export preserves secret references but never serializes credential values`() {
        val script = ScriptDefinition(
            id = "credential-reference-export",
            name = "Credential reference export",
            steps = listOf(
                ScriptStep.HttpRequest(
                    method = "GET",
                    url = "https://example.com/api",
                    headers = mapOf(
                        "Authorization" to "Bearer {{secret:provider_token}}",
                        "Cookie" to "{{secret:session_cookie}}"
                    ),
                    id = "request"
                )
            )
        )

        val json = ScriptTransfer.export(listOf(script), exportedAt = 1L)

        assertTrue(json.contains("{{secret:provider_token}}"))
        assertTrue(json.contains("{{secret:session_cookie}}"))
        assertTrue(!json.contains("private-provider-token"))
    }

    @Test
    fun `export rejects empty workflow collection`() {
        assertThrows(IllegalArgumentException::class.java) {
            ScriptTransfer.export(emptyList())
        }
    }

    @Test
    fun `import rejects oversized and deeply nested JSON before parsing`() {
        val oversized = " ".repeat(ScriptTransfer.MAX_IMPORT_CHARS + 1)
        assertThrows(IllegalArgumentException::class.java) {
            ScriptTransfer.parse(oversized)
        }

        val deeplyNested = "[".repeat(80) + "0" + "]".repeat(80)
        assertThrows(IllegalArgumentException::class.java) {
            ScriptTransfer.parse(deeplyNested)
        }
    }
}
