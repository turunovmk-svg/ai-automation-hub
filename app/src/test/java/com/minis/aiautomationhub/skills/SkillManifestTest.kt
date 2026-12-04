package com.minis.aiautomationhub.skills

import org.junit.Assert.*
import org.junit.Test

class SkillManifestTest {

    private fun validJson() = """
        {
          "id": "my-skill",
          "version": "1.0.0",
          "name": "My Skill",
          "description": "Делает полезное",
          "author": "tester",
          "sandbox": true,
          "parameters": [
            {"name": "url", "type": "string", "description": "адрес", "required": true},
            {"name": "count", "type": "number", "required": false}
          ],
          "requiredPermissions": ["notifications"],
          "allowedTools": ["set-variable", "notification"]
        }
    """.trimIndent()

    // 1. Корректный манифест парсится
    @Test
    fun validManifestParses() {
        val m = SkillManifest.parse(validJson())
        assertEquals("my-skill", m.id)
        assertEquals("1.0.0", m.version)
        assertEquals("My Skill", m.name)
        assertEquals(2, m.parameters.size)
        assertEquals(listOf("notifications"), m.requiredPermissions)
        assertEquals(listOf("set-variable", "notification"), m.allowedTools)
        assertTrue(m.sandbox)
    }

    // 2. sandbox=false отклоняется (нет безопасного исполнителя)
    @Test
    fun sandboxFalseRejected() {
        val json = validJson().replace("\"sandbox\": true", "\"sandbox\": false")
        try {
            SkillManifest.parse(json)
            fail("Expected rejection")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("sandbox"))
        }
    }

    // 3. Запрещённое разрешение (internet) отклоняется
    @Test
    fun forbiddenPermissionRejected() {
        val json = validJson().replace("[\"notifications\"]", "[\"internet\"]")
        try {
            SkillManifest.parse(json)
            fail("Expected rejection")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("Forbidden permission"))
        }
    }

    // 4. Неизвестное разрешение отклоняется
    @Test
    fun unknownPermissionRejected() {
        val json = validJson().replace("[\"notifications\"]", "[\"camera\"]")
        try {
            SkillManifest.parse(json)
            fail("Expected rejection")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("Forbidden") || e.message!!.contains("Unknown"))
        }
    }

    // 5. Неподдерживаемый инструмент отклоняется
    @Test
    fun unsupportedToolRejected() {
        val json = validJson().replace("[\"set-variable\", \"notification\"]", "[\"http-request\"]")
        try {
            SkillManifest.parse(json)
            fail("Expected rejection")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("Unsupported tool"))
        }
    }

    // 6. Поле с кодом/URL отклоняется (никакого исполняемого кода)
    @Test
    fun executableFieldRejected() {
        val json = validJson().replace("\"sandbox\": true", "\"sandbox\": true, \"code\": \"rm -rf /\"")
        try {
            SkillManifest.parse(json)
            fail("Expected rejection")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("executable/network field"))
        }
    }

    // 7. Невалидный id отклоняется
    @Test
    fun invalidIdRejected() {
        val json = validJson().replace("\"id\": \"my-skill\"", "\"id\": \"My Skill!!\"")
        try {
            SkillManifest.parse(json)
            fail("Expected rejection")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("id"))
        }
    }

    // 8. Невалидная версия отклоняется
    @Test
    fun invalidVersionRejected() {
        val json = validJson().replace("\"version\": \"1.0.0\"", "\"version\": \"v1\"")
        try {
            SkillManifest.parse(json)
            fail("Expected rejection")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("version"))
        }
    }

    // 9. Невалидный JSON отклоняется
    @Test
    fun invalidJsonRejected() {
        try {
            SkillManifest.parse("{not json")
            fail("Expected rejection")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("Invalid manifest JSON"))
        }
    }

    // 10. Пустой манифест отклоняется
    @Test
    fun emptyManifestRejected() {
        try {
            SkillManifest.parse("   ")
            fail("Expected rejection")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("empty"))
        }
    }

    // 11. Дублирующееся имя параметра отклоняется
    @Test
    fun duplicateParamRejected() {
        val json = validJson().replace(
            "{\"name\": \"count\", \"type\": \"number\", \"required\": false}",
            "{\"name\": \"url\", \"type\": \"number\", \"required\": false}"
        )
        try {
            SkillManifest.parse(json)
            fail("Expected rejection")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("Duplicate"))
        }
    }

    // 12. Неподдерживаемый тип параметра отклоняется
    @Test
    fun unsupportedParamTypeRejected() {
        val json = validJson().replace("\"type\": \"number\"", "\"type\": \"object\"")
        try {
            SkillManifest.parse(json)
            fail("Expected rejection")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("Unsupported parameter type"))
        }
    }
}
