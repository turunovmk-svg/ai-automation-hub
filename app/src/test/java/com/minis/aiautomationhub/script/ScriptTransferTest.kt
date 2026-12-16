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
        val script = ScriptDefinition(
            id = "script-1",
            name = "Тестовый",
            version = 1,
            steps = listOf(ScriptStep.Delay(1000L, id = "d1")),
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
    fun `parse rejects JSON null root`() {
        assertThrows(IllegalArgumentException::class.java) {
            ScriptTransfer.parse("null")
        }
    }

    @Test
    fun `parse rejects primitive JSON root`() {
        assertThrows(IllegalArgumentException::class.java) {
            ScriptTransfer.parse("true")
        }
    }

    @Test
    fun `parse empty document throws`() {
        assertThrows(IllegalArgumentException::class.java) {
            ScriptTransfer.parse("")
        }
    }

    @Test
    fun `parse rejects document containing broken scripts instead of partial restore`() {
        val json = """{"app":"ai-automation-hub","version":1,"scripts":[{"name":"без id"},{"id":"ok","name":"Валидный","version":1}]}"""
        assertThrows(IllegalArgumentException::class.java) {
            ScriptTransfer.parse(json)
        }
    }

    @Test
    fun `parse rejects duplicate script ids`() {
        val json = """{"app":"ai-automation-hub","version":1,"scripts":[{"id":"same","name":"Первый","version":1},{"id":"same","name":"Второй","version":1}]}"""
        assertThrows(IllegalArgumentException::class.java) {
            ScriptTransfer.parse(json)
        }
    }

    @Test
    fun `parse rejects oversized document before parsing`() {
        assertThrows(IllegalArgumentException::class.java) {
            ScriptTransfer.parse("x".repeat(ScriptTransfer.MAX_IMPORT_CHARS + 1))
        }
    }

    @Test
    fun `parse rejects fractional format version`() {
        val json = """{"app":"ai-automation-hub","version":1.5,"scripts":[{"id":"s1","name":"Test","version":1}]}"""
        assertThrows(IllegalArgumentException::class.java) {
            ScriptTransfer.parse(json)
        }
    }

    @Test
    fun `parse rejects out of range format version`() {
        val json = """{"app":"ai-automation-hub","version":999999999999,"scripts":[{"id":"s1","name":"Test","version":1}]}"""
        assertThrows(IllegalArgumentException::class.java) {
            ScriptTransfer.parse(json)
        }
    }

    @Test
    fun `parse rejects unsupported older format version`() {
        val json = """{"app":"ai-automation-hub","version":0,"scripts":[{"id":"s1","name":"Test","version":1}]}"""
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
    fun `parse rejects a single workflow with a critical graph error`() {
        val invalid = ScriptDefinition(
            id = "bad-http",
            name = "Bad HTTP",
            steps = listOf(ScriptStep.HttpRequest(method = "GET", url = "javascript:alert(1)", id = "h1"))
        )
        assertThrows(IllegalArgumentException::class.java) {
            ScriptTransfer.parse(ModelGson.gson.toJson(invalid))
        }
    }

    @Test
    fun `parse rejects an entire package when one workflow graph is invalid`() {
        val good = ScriptDefinition(
            id = "good",
            name = "Good",
            steps = listOf(ScriptStep.Delay(1000L, id = "d1"))
        )
        val invalid = ScriptDefinition(
            id = "bad",
            name = "Bad",
            steps = listOf(ScriptStep.HttpRequest(method = "GET", url = "javascript:alert(1)", id = "h1"))
        )
        val packageMap = mapOf(
            "app" to ScriptTransfer.APP_ID,
            "version" to ScriptTransfer.FORMAT_VERSION,
            "scripts" to listOf(good, invalid).map {
                ModelGson.gson.fromJson(ModelGson.gson.toJson(it), Map::class.java)
            }
        )
        val json = com.google.gson.Gson().toJson(packageMap)
        assertThrows(IllegalArgumentException::class.java) {
            ScriptTransfer.parse(json)
        }
    }

    @Test
    fun `parse allows graph warnings but rejects only critical errors`() {
        val script = ScriptDefinition(
            id = "warning-only",
            name = "Warning only",
            steps = listOf(ScriptStep.Delay(1000L, id = "d1")),
            connections = mapOf("d1" to listOf("legacy-missing-target"))
        )
        val parsed = ScriptTransfer.parse(ModelGson.gson.toJson(script))
        assertEquals("warning-only", parsed.single().id)
    }



    @Test
    fun `parse rejects critical errors in nested executable branches`() {
        val invalid = ScriptDefinition(
            id = "nested-invalid",
            name = "Nested invalid",
            steps = listOf(
                ScriptStep.Loop(
                    count = 1,
                    body = listOf(
                        ScriptStep.HttpRequest(
                            method = "GET",
                            url = "javascript:private-token-must-not-appear",
                            id = "nested-http"
                        )
                    ),
                    id = "loop"
                )
            )
        )
        val error = assertThrows(IllegalArgumentException::class.java) {
            ScriptTransfer.parse(ModelGson.gson.toJson(invalid))
        }
        assertTrue(!error.message.orEmpty().contains("private-token-must-not-appear"))
    }

    @Test
    fun `parse rejects duplicate step ids inside nested branches`() {
        val duplicateId = "same-step"
        val invalid = ScriptDefinition(
            id = "nested-duplicate",
            name = "Nested duplicate",
            steps = listOf(
                ScriptStep.UserConfirmation(
                    prompt = "Continue?",
                    onConfirm = listOf(ScriptStep.Log("confirm", id = duplicateId)),
                    onCancel = emptyList(),
                    id = "confirm"
                ),
                ScriptStep.Loop(
                    count = 1,
                    body = listOf(ScriptStep.Log("loop", id = duplicateId)),
                    id = "loop"
                )
            )
        )
        assertThrows(IllegalArgumentException::class.java) {
            ScriptTransfer.parse(ModelGson.gson.toJson(invalid))
        }
    }

    @Test
    fun `export refuses critical graph errors`() {
        val invalid = ScriptDefinition(
            id = "bad-export",
            name = "Bad export",
            steps = listOf(ScriptStep.HttpRequest(method = "GET", url = "javascript:alert(1)", id = "h1"))
        )
        assertThrows(IllegalArgumentException::class.java) {
            ScriptTransfer.export(listOf(invalid))
        }
    }

    @Test
    fun `export refuses packages larger than the import limit`() {
        val valid = ScriptDefinition(id = "s1", name = "Valid")
        assertThrows(IllegalArgumentException::class.java) {
            ScriptTransfer.export(List(ScriptTransfer.MAX_IMPORTED_SCRIPTS + 1) { index ->
                valid.copy(id = "s$index")
            })
        }
    }

    @Test
    fun `export contains format version`() {
        val json = ScriptTransfer.export(emptyList())
        assertTrue(json.contains(ScriptTransfer.APP_ID))
        assertTrue(json.contains("\"version\":1"))
    }
}