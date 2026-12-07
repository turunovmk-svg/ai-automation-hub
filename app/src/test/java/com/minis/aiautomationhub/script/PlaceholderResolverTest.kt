package com.minis.aiautomationhub.script

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaceholderResolverTest {
    @Test
    fun jsonPlaceholderEscapesQuotesBackslashesAndControlCharacters() {
        val original = "line one\n\"quoted\" \\ tab\t control\u0001"
        val context = ExecutionContext().apply {
            put("message", ScriptValue.Str(original))
        }
        val body = PlaceholderResolver.resolve(
            """{"message":"{{json:message}}"}""",
            context
        ) { null }

        assertEquals(original, JSONObject(body).getString("message"))
    }

    @Test
    fun jsonSecretPlaceholderEscapesSecretAndKeepsSecretNameAuditable() {
        val secret = "token\"part\\line\nnext"
        val context = ExecutionContext()
        val body = PlaceholderResolver.resolve(
            """{"token":"{{json:secret:API_TOKEN}}"}""",
            context
        ) { name -> if (name == "API_TOKEN") secret else null }

        assertEquals(secret, JSONObject(body).getString("token"))
        assertEquals(
            listOf("API_TOKEN"),
            PlaceholderResolver.referencedSecrets("""{"token":"{{json:secret:API_TOKEN}}"}""")
        )
    }

    @Test
    fun ordinaryVariableSubstitutionRemainsUnescaped() {
        val context = ExecutionContext().apply { put("message", ScriptValue.Str("a\"b")) }
        assertEquals(
            "a\"b",
            PlaceholderResolver.resolve("{{message}}", context) { null }
        )
    }

    @Test
    fun unknownJsonVariableFailsWithoutReturningPartialValue() {
        val context = ExecutionContext()
        try {
            PlaceholderResolver.resolve("""{"message":"{{json:missing}}"}""", context) { null }
            throw AssertionError("Expected ResolutionException")
        } catch (e: PlaceholderResolver.ResolutionException) {
            assertTrue(e.message!!.contains("missing"))
        }
    }
}
