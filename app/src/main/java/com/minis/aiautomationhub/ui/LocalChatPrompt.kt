package com.minis.aiautomationhub.ui

/**
 * Builds a bounded conversation while always preserving the newest user message.
 * Older turns are included only when they fit; the model provider also enforces its
 * own input cap, so the current turn must be placed last rather than truncated away.
 */
internal fun buildLocalChatPrompt(
    history: List<Pair<String, String>>,
    currentPrompt: String,
    maxChars: Int = 12_000
): String {
    require(maxChars > 32) { "maxChars must be greater than the conversation prefix" }
    val currentPrefix = "Пользователь: "
    val currentSuffix = "\nПомощник:"
    val boundedCurrent = currentPrompt.take((maxChars - currentPrefix.length - currentSuffix.length).coerceAtLeast(1))
    val currentBlock = "$currentPrefix$boundedCurrent$currentSuffix"
    var remaining = maxChars - currentBlock.length
    val includedHistory = mutableListOf<String>()

    for ((user, assistant) in history.asReversed()) {
        val block = "Пользователь: $user\nПомощник: $assistant"
        val cost = block.length + 1
        if (cost > remaining) break
        includedHistory += block
        remaining -= cost
    }

    return (includedHistory.asReversed() + currentBlock).joinToString("\n")
}
