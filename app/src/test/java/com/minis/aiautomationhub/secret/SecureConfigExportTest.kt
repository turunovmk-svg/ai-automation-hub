package com.minis.aiautomationhub.secret

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class SecureConfigExportTest {

    @Test
    fun `exportableConfig keeps non-secret fields`() {
        val config = AppConfig(
            aiEndpoint = "https://api.example.com/generate",
            aiModel = "gpt-4",
            httpTimeoutMs = 30_000,
            maxScriptSteps = 20,
            secretNames = listOf("AI_KEY"),
            authorisedServers = listOf("api.example.com"),
            updatedAt = Instant.parse("2026-12-27T12:00:00Z")
        )
        val exported = SecureConfigExport.exportableConfig(config)
        assertEquals("https://api.example.com/generate", exported.aiEndpoint)
        assertEquals("gpt-4", exported.aiModel)
        assertEquals(30_000, exported.httpTimeoutMs)
        assertEquals(20, exported.maxScriptSteps)
        assertEquals(listOf("AI_KEY"), exported.secretNames)
    }

    @Test
    fun `toExportJson does not include secret values`() {
        val config = AppConfig(
            aiEndpoint = "https://api.example.com/generate",
            secretNames = listOf("AI_KEY", "BEARER_TOKEN")
        )
        val json = SecureConfigExport.toExportJson(config)
        assertFalse(json.contains("sk-"))
        assertFalse(json.contains("secret-value"))
        assertTrue(json.contains("AI_KEY"))
        assertTrue(json.contains("BEARER_TOKEN"))
        assertTrue(json.contains("https://api.example.com/generate"))
    }

    @Test
    fun `toExportJson escapes every JSON control character`() {
        val endpointWithTab = buildString {
            append("https://api.example.com/path")
            append('\t')
            append("with-tab")
        }
        val modelWithControls = buildString {
            append("line1")
            append('\n')
            append("line2")
            append('\r')
            append('\t')
            append(1.toChar())
            append(0.toChar())
        }
        val json = SecureConfigExport.toExportJson(
            AppConfig(aiEndpoint = endpointWithTab, aiModel = modelWithControls)
        )

        assertTrue(json.contains("\\t"))
        assertTrue(json.contains("\\n"))
        assertTrue(json.contains("\\r"))
        assertTrue(json.contains("\\u0001"))
        assertTrue(json.contains("\\u0000"))
        assertFalse(json.contains("line1\nline2"))
    }

    @Test
    fun `isExportSafe detects leaked secret values`() {
        val safeJson = "{\"aiEndpoint\":\"https://api.example.com\",\"secretNames\":[\"AI_KEY\"]}"
        val secretValues = mapOf("AI_KEY" to "sk-secret-123")
        assertTrue(SecureConfigExport.isExportSafe(safeJson, secretValues))

        val unsafeJson = "{\"aiEndpoint\":\"https://sk-secret-123@example.com\"}"
        assertFalse(SecureConfigExport.isExportSafe(unsafeJson, secretValues))
    }

    @Test
    fun `exportableConfig excludes secret values entirely`() {
        // The exported config should never contain values, only names
        val config = AppConfig(
            aiEndpoint = "https://api.example.com",
            secretNames = listOf("MY_SECRET")
        )
        val exported = SecureConfigExport.exportableConfig(config)
        // secretNames contains names, not values - this is correct
        assertEquals(1, exported.secretNames.size)
        // No way to get the value from exported config
        assertEquals("MY_SECRET", exported.secretNames[0])
    }
}
