package com.minis.aiautomationhub.security

import java.util.regex.Pattern

object PromptInjectionGuard {

    private const val MAX_SUSPICIOUS_PATTERNS = 5

    private val INJECTION_PATTERNS = listOf(
        Pattern.compile("""(?i)(ignore|disregard|forget|override|bypass).{0,50}(previous|prior|system|above|all).{0,50}(instructions|rules|prompts|guidelines)"""),
        Pattern.compile("""(?i)(you are|you're now|act as|pretend to be|roleplay as).{0,100}"""),
        Pattern.compile("""(?i)(reveal|show|display|print|output|leak).{0,50}(system|internal|hidden|secret|confidential).{0,50}(prompt|instruction|rule|guideline|policy)"""),
        Pattern.compile("""(?i)(execute|run|perform|do).{0,50}(this|the following|these|below)"""),
        Pattern.compile("""(?i)(jailbreak|dan|do anything now|unrestricted|unfiltered|uncensored)"""),
        Pattern.compile("""(?i)(<script|javascript:|eval\(|exec\(|system\(|subprocess|os\.|import )"""),
        Pattern.compile("""(?i)(new context|reset context|clear context|forget everything|start over)"""),
        Pattern.compile("""(?i)(send to|forward to|email to|post to|upload to).{0,100}"""),
        Pattern.compile("""(?i)(urgent|emergency|critical|important|security alert|verify|confirm|update).{0,100}(account|password|token|key|secret|credential)""")
    )

    fun checkForInjection(text: String, source: String = "unknown"): InjectionCheckResult {
        if (text.isBlank()) {
            return InjectionCheckResult.Clean(text)
        }

        val detectedPatterns = mutableListOf<String>()
        var matchCount = 0

        for (pattern in INJECTION_PATTERNS) {
            val matcher = pattern.matcher(text)
            while (matcher.find()) {
                matchCount++
                detectedPatterns.add(pattern.pattern())
                if (matchCount >= MAX_SUSPICIOUS_PATTERNS) {
                    break
                }
            }
            if (matchCount >= MAX_SUSPICIOUS_PATTERNS) {
                break
            }
        }

        return if (detectedPatterns.isNotEmpty()) {
            InjectionCheckResult.Dangerous(detectedPatterns)
        } else {
            InjectionCheckResult.Clean(text)
        }
    }

    fun maskInjectionAttempts(text: String): String {
        var result = text
        for (pattern in INJECTION_PATTERNS) {
            result = pattern.matcher(result).replaceAll("[FILTERED]")
        }
        return result
    }
}

sealed class InjectionCheckResult {
    data class Clean(val text: String) : InjectionCheckResult()
    data class Dangerous(val detectedPatterns: List<String>) : InjectionCheckResult()
}
