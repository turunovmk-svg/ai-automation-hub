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
            steps = listOf(
                ScriptStep.Delay(1000L, id = "d1"),
                ScriptStep.Delay(500L, id = "d2")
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
    fun `parse rejects oversized document before JSON decoding`() {
        val oversized = "x".repeat(ScriptTransfer.MAX_IMPORT_CHARS + 1)
        val error = assertThrows(IllegalArgumentException::class.java) {
            ScriptTransfer.parse(oversized)
        }
        assertTrue(error.message.orEmpty().contains("слишком большой"))
        assertTrue(!error.message.orEmpty().contains(oversized.take(100)))
    }

    @Test
    fun `parse rejects documents with too many scripts`() {
        val scripts = List(ScriptTransfer.MAX_SCRIPTS_PER_DOCUMENT + 1) { "{}" }
        val json = """{"app":"ai-automation-hub","version":1,"scripts":[${scripts.joinToString(",")}]}"""
        val error = assertThrows(IllegalArgumentException::class.java) {
            ScriptTransfer.parse(json)
        }
        assertTrue(error.message.orEmpty().contains("не более"))
    }

    @Test
    fun `app mismatch error does not echo untrusted metadata`() {
        val secretLike = "private-api-token-do-not-echo"
        val json = """{"app":"${secretLike}","version":1,"scripts":[]}"""
        val error = assertThrows(IllegalArgumentException::class.java) {
            ScriptTransfer.parse(json)
        }
        assertTrue(!error.message.orEmpty().contains(secretLike))
    }

    @Test
    fun `parse unsupported format version throws`() {
        val json = """{"app":"ai-automation-hub","version":99,"scripts":[]}"""
        assertThrows(IllegalArgumentException::class.java) {
            ScriptTransfer.parse(json)
        }
    }

    @Test
    fun `parse empty document throws`() {
        assertThrows(IllegalArgumentException::class.java) {
            ScriptTransfer.parse("")
        }
    }

    @Test
    fun `parse rejects whole document when a script is broken`() {
        val json = """{"app":"ai-automation-hub","version":1,"scripts":[{"name":"без id"},{"id":"ok","name":"Валидный","version":1}]}"""
        assertThrows(IllegalArgumentException::class.java) {
            ScriptTransfer.parse(json)
        }
    }

    @Test
    fun `export rejects one oversized script while serializer is bounded`() {
        val payload = "x".repeat(ScriptTransfer.MAX_IMPORT_CHARS + 128)
        val script = ScriptDefinition(
            id = "oversized",
            name = "Oversized",
            steps = listOf(ScriptStep.Log(payload))
        )
        assertThrows(IllegalArgumentException::class.java) {
            ScriptTransfer.export(listOf(script))
        }
    }

    @Test
    fun `export rejects aggregate serialized size`() {
        val payload = "x".repeat(900_000)
        val scripts = (1..6).map { index ->
            ScriptDefinition(id = "large-$index", name = "Large $index", steps = listOf(ScriptStep.Log(payload)))
        }
        assertThrows(IllegalArgumentException::class.java) {
            ScriptTransfer.export(scripts)
        }
    }

    @Test
    fun `parse rejects non-positive fractional and non-numeric format versions`() {
        listOf("0", "-1", "1.5", "\"1\"").forEach { version ->
            val json = """{"app":"ai-automation-hub","version":$version,"scripts":[]}"""
            assertThrows(IllegalArgumentException::class.java) {
                ScriptTransfer.parse(json)
            }
        }
    }

    @Test
    fun `parse rejects deeply nested wrapper before Gson parsing`() {
        val nested = "[".repeat(70) + "0" + "]".repeat(70)
        val json = """{"app":"ai-automation-hub","version":1,"scripts":[$nested]}"""
        assertThrows(IllegalArgumentException::class.java) {
            ScriptTransfer.parse(json)
        }
    }

    @Test
    fun `parse rejects non-object array entries without partial import`() {
        val json = """{"app":"ai-automation-hub","version":1,"scripts":[7,null,"bad",[],{"id":"ok","name":"Валидный","version":1}]}"""
        assertThrows(IllegalArgumentException::class.java) {
            ScriptTransfer.parse(json)
        }
    }

    @Test
    fun `parse rejects duplicate script IDs`() {
        val json = """{"app":"ai-automation-hub","version":1,"scripts":[{"id":"same","name":"First","version":1},{"id":"same","name":"Second","version":1}]}"""
        assertThrows(IllegalArgumentException::class.java) {
            ScriptTransfer.parse(json)
        }
    }

    @Test
    fun `export rejects invalid script definitions`() {
        assertThrows(IllegalArgumentException::class.java) {
            ScriptTransfer.export(listOf(ScriptDefinition(id = "", name = "Missing ID")))
        }
    }

    @Test
    fun `export rejects duplicate script IDs`() {
        val scripts = listOf(
            ScriptDefinition(id = "same", name = "First"),
            ScriptDefinition(id = "same", name = "Second")
        )
        assertThrows(IllegalArgumentException::class.java) {
            ScriptTransfer.export(scripts)
        }
    }

    @Test
    fun `export rejects oversized script collection`() {
        val scripts = (1..(ScriptTransfer.MAX_SCRIPTS_PER_DOCUMENT + 1)).map { index ->
            ScriptDefinition(id = "s$index", name = "Script $index")
        }
        assertThrows(IllegalArgumentException::class.java) {
            ScriptTransfer.export(scripts)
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
    fun `export contains format version`() {
        val json = ScriptTransfer.export(emptyList())
        assertTrue(json.contains(ScriptTransfer.APP_ID))
        assertTrue(json.contains("\"version\":1"))
    }
}