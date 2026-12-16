package com.minis.aiautomationhub.script

/**
 * Bounds execution diagnostics before they enter in-memory state or persistent preferences.
 * Workflow text and remote responses are untrusted and must not grow history without limit.
 */
object ExecutionLogPolicy {
    const val MAX_LINES = 500
    const val MAX_LINE_CHARS = 2_000
    const val MAX_TOTAL_CHARS = 100_000
    const val MAX_SCRIPT_NAME_CHARS = 200

    fun boundLines(input: List<String>): List<String> {
        val output = ArrayList<String>(minOf(input.size, MAX_LINES))
        var total = 0
        for (raw in input.takeLast(MAX_LINES)) {
            if (total >= MAX_TOTAL_CHARS) break
            val remaining = MAX_TOTAL_CHARS - total
            val line = raw.take(minOf(MAX_LINE_CHARS, remaining))
            output += line
            total += line.length
        }
        if (output.size < input.size || input.takeLast(MAX_LINES).sumOf { it.length.toLong() } > total) {
            val marker = "[часть журнала сокращена]"
            if (total + marker.length <= MAX_TOTAL_CHARS) {
                if (output.size == MAX_LINES) output.removeAt(0)
                output += marker
            }
        }
        return output
    }

    fun appendBounded(target: MutableList<String>, message: String) {
        target += message.take(MAX_LINE_CHARS)
        while (target.size > MAX_LINES) target.removeAt(0)
        var total = target.sumOf { it.length.toLong() }
        while (target.isNotEmpty() && total > MAX_TOTAL_CHARS) {
            total -= target.removeAt(0).length
        }
    }
}
