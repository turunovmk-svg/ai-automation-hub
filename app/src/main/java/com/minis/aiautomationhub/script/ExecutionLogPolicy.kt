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
    private const val TRUNCATED_MARKER = "[часть журнала сокращена]"
    private val bearerPattern = Regex("""(?i)\bBearer\s+[A-Za-z0-9._~+/=-]{6,}""")
    private val querySecretPattern = Regex(
        """(?i)([?&](?:access_token|refresh_token|token|api_key|client_secret|password|secret|session|credential|signature)=)[^&#\s]+"""
    )
    // Cookie headers are a compound value: masking only the first semicolon-delimited
    // pair leaves subsequent session/authentication cookies exposed in diagnostics.
    private val cookieHeaderPattern = Regex(
        """(?i)\b(?:cookie|set-cookie)\b\s*[:=]\s*[^\r\n]+"""
    )
    private val keyValueSecretPattern = Regex(
        """(?i)\b(?:authorization|proxy-authorization|api[_-]?key|access[_-]?token|refresh[_-]?token|client[_-]?secret|password|passwd|secret|session(?:[_-]?id)?|credential|signature)\b\s*[:=]\s*([^&\s,;]+)"""
    )

    fun redactSensitiveText(input: String): String {
        var safe = bearerPattern.replace(input, "Bearer ***")
        safe = querySecretPattern.replace(safe) { match -> match.groupValues[1] + "***" }
        safe = cookieHeaderPattern.replace(safe) { match ->
            match.value.substringBefore(Regex("""\s*[:=]\s*""").find(match.value)?.value ?: "") + "***"
        }
        safe = keyValueSecretPattern.replace(safe) { match ->
            match.value.substringBefore(match.groupValues[1]) + "***"
        }
        return safe
    }

    fun boundLines(input: List<String>): List<String> {
        val candidates = input.takeLast(MAX_LINES)
        val selectedNewestFirst = ArrayList<String>(candidates.size)
        var total = 0
        var truncated = input.size > candidates.size
        for (untrusted in candidates.asReversed()) {
            val raw = redactSensitiveText(untrusted)
            if (total >= MAX_TOTAL_CHARS) {
                truncated = true
                break
            }
            if (raw.length > MAX_LINE_CHARS) truncated = true
            val allowed = minOf(MAX_LINE_CHARS, MAX_TOTAL_CHARS - total)
            val line = raw.take(allowed)
            selectedNewestFirst += line
            total += line.length
            if (line.length < raw.length) {
                truncated = true
                break
            }
        }
        val output = selectedNewestFirst.asReversed().toMutableList()
        if (truncated) {
            while (output.isNotEmpty() &&
                (output.size >= MAX_LINES || output.sumOf { it.length.toLong() } + TRUNCATED_MARKER.length > MAX_TOTAL_CHARS)
            ) {
                output.removeAt(0)
            }
            output.add(0, TRUNCATED_MARKER)
        }
        return output
    }

    fun appendBounded(target: MutableList<String>, message: String) {
        target += redactSensitiveText(message).take(MAX_LINE_CHARS)
        while (target.size > MAX_LINES) target.removeAt(0)
        var total = target.sumOf { it.length.toLong() }
        while (target.isNotEmpty() && total > MAX_TOTAL_CHARS) {
            total -= target.removeAt(0).length
        }
    }

    fun boundRecord(record: ExecutionRecord): ExecutionRecord = record.copy(
        scriptName = redactSensitiveText(record.scriptName).take(MAX_SCRIPT_NAME_CHARS),
        startedAt = record.startedAt.take(64),
        finishedAt = record.finishedAt?.take(64),
        durationMs = record.durationMs.coerceAtLeast(0L),
        log = boundLines(record.log)
    )
}
