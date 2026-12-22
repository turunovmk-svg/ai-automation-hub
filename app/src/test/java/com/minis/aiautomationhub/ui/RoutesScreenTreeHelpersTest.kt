package com.minis.aiautomationhub.ui

import com.minis.aiautomationhub.script.ScriptStep
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RoutesScreenTreeHelpersTest {
    @Test
    fun `nested editor helpers handle deep trees without recursion`() {
        var nested: ScriptStep = ScriptStep.HttpRequest(method = "GET", url = "https://old.example", id = "deep-http")
        repeat(2_500) { index ->
            nested = ScriptStep.Loop(count = 1, body = listOf(nested), id = "editor-loop-$index")
        }
        val original = listOf(nested)

        assertEquals(2_501, collectStepIdsRecursively(original).size)
        assertTrue(findStepRecursively(original, "deep-http") is ScriptStep.HttpRequest)

        val replacement = ScriptStep.HttpRequest(method = "GET", url = "https://new.example", id = "deep-http")
        val replaced = replaceStepRecursively(original, replacement)
        val foundReplacement = findStepRecursively(replaced, "deep-http") as? ScriptStep.HttpRequest
        assertEquals("https://new.example", foundReplacement?.url)
        assertEquals(2_501, collectStepIdsRecursively(replaced).size)

        val removed = removeStepRecursively(replaced, "deep-http")
        assertNull(findStepRecursively(removed, "deep-http"))
        assertEquals(2_500, collectStepIdsRecursively(removed).size)
    }
}
