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
    fun `live append keeps only bounded recent lines`() {
        val live = mutableListOf<String>()
        repeat(ExecutionLogPolicy.MAX_LINES + 10) { ExecutionLogPolicy.appendBounded(live, "line-$it") }
        assertEquals(ExecutionLogPolicy.MAX_LINES, live.size)
        assertTrue(live.last().contains("line-509"))
        assertTrue(live.first().contains("line-10"))
    }
}
