package com.minis.aiautomationhub.script

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExecutionLogPolicyTest {
    @Test
    fun `bounds line count and individual line size`() {
        val bounded = ExecutionLogPolicy.boundLines(
            List(ExecutionLogPolicy.MAX_LINES + 20) { "x".repeat(ExecutionLogPolicy.MAX_LINE_CHARS + 50) }
        )
        assertTrue(bounded.size <= ExecutionLogPolicy.MAX_LINES)
        assertTrue(bounded.all { it.length <= ExecutionLogPolicy.MAX_LINE_CHARS })
        assertTrue(bounded.sumOf { it.length } <= ExecutionLogPolicy.MAX_TOTAL_CHARS)
    }

    @Test
    fun `bounds cumulative history while retaining recent diagnostics`() {
        val input = List(100) { "line-$it:" + "x".repeat(1_500) }
        val bounded = ExecutionLogPolicy.boundLines(input)
        assertTrue(bounded.sumOf { it.length } <= ExecutionLogPolicy.MAX_TOTAL_CHARS)
        assertTrue(bounded.size <= ExecutionLogPolicy.MAX_LINES)
        assertTrue(bounded.any { it.contains("line-99") })
    }



    @Test
    fun `redacts bearer tokens query credentials and sensitive key values`() {
        val raw = "Authorization: Bearer abcdef123456; password=hunter2 URL https://example.test/?access_token=private123&ok=1"
        val safe = ExecutionLogPolicy.redactSensitiveText(raw)
        assertTrue(!safe.contains("abcdef123456"))
        assertTrue(!safe.contains("hunter2"))
        assertTrue(!safe.contains("private123"))
        assertTrue(safe.contains("ok=1"))
    }

    @Test
    fun `redacts the entire compound cookie header`() {
        val raw = "Cookie: session=first-secret; auth=second-secret; preferences=third-value"
        val safe = ExecutionLogPolicy.redactSensitiveText(raw)
        assertTrue(!safe.contains("first-secret"))
        assertTrue(!safe.contains("second-secret"))
        assertTrue(!safe.contains("third-value"))
        assertTrue(safe.contains("Cookie: ***"))
    }

    @Test
    fun `redacts set-cookie headers and cookie query parameters`() {
        val raw = "Set-Cookie: session=header-secret; HttpOnly URL https://example.test/?cookie=query-secret&ok=1"
        val safe = ExecutionLogPolicy.redactSensitiveText(raw)
        assertTrue(!safe.contains("header-secret"))
        assertTrue(!safe.contains("query-secret"))
    }

    @Test
    fun `redacts cookie values written as key value diagnostics`() {
        val safe = ExecutionLogPolicy.redactSensitiveText("cookie=private-cookie")
        assertTrue(!safe.contains("private-cookie"))
    }

    @Test
    fun `redaction also applies to live and persisted logs`() {
        val live = mutableListOf<String>()
        ExecutionLogPolicy.appendBounded(live, "api_key=secret-value")
        assertTrue(!live.single().contains("secret-value"))
        val bounded = ExecutionLogPolicy.boundLines(listOf("cookie=private-cookie"))
        assertTrue(!bounded.joinToString().contains("private-cookie"))
    }

    @Test
    fun `bounds persisted execution record fields and preserves newest lines`() {
        val record = ExecutionRecord(
            id = "exec-id",
            scriptId = "script-id",
            scriptName = "n".repeat(ExecutionLogPolicy.MAX_SCRIPT_NAME_CHARS + 100),
            status = ScriptStatus.FAILED,
            startedAt = "s".repeat(100),
            finishedAt = "f".repeat(100),
            durationMs = -10,
            log = List(100) { "line-$it:" + "x".repeat(1_500) }
        )
        val bounded = ExecutionLogPolicy.boundRecord(record)
        assertEquals(ExecutionLogPolicy.MAX_SCRIPT_NAME_CHARS, bounded.scriptName.length)
        assertTrue(!bounded.scriptName.contains("workflow-secret-"))
        val secretNameRecord = record.copy(scriptName = "api_key=workflow-secret-value")
        assertTrue(!ExecutionLogPolicy.boundRecord(secretNameRecord).scriptName.contains("workflow-secret-value"))
        assertEquals(64, bounded.startedAt.length)
        assertEquals(64, bounded.finishedAt!!.length)
        assertEquals(0L, bounded.durationMs)
        assertTrue(bounded.log.sumOf { it.length } <= ExecutionLogPolicy.MAX_TOTAL_CHARS)
        assertTrue(bounded.log.any { it.contains("line-99") })
    }

    @Test
    fun `live append keeps only bounded recent lines`() {
        val live = mutableListOf<String>()
        repeat(ExecutionLogPolicy.MAX_LINES + 10) { ExecutionLogPolicy.appendBounded(live, "line-$it") }
        assertEquals(ExecutionLogPolicy.MAX_LINES, live.size)
        assertTrue(live.last().contains("line-509"))
        assertTrue(live.first().contains("line-10"))
    }
}
