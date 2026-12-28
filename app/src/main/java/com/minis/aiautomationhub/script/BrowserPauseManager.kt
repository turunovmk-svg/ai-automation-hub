package com.minis.aiautomationhub.script

/**
 * Conservative pause gate for browser operations that require human intervention.
 * This class never reads credentials or treats page text as instructions. It does not
 * claim to persist execution state; callers must own workflow checkpoint persistence.
 */
object BrowserPauseManager {
    @Volatile
    private var pendingPause: BrowserPause? = null

    /**
     * Asks the existing UI confirmation callback to let the user handle the challenge,
     * then rejects continuation if the browser origin changed.
     */
    suspend fun requestPause(
        reason: String,
        pageSnapshot: BrowserPageSnapshot,
        confirmUser: suspend (String) -> Boolean,
        currentUrl: () -> String?
    ): Boolean {
        if (pendingPause != null) return false
        val pause = BrowserPause(
            id = System.currentTimeMillis(),
            reason = reason,
            pageSnapshot = pageSnapshot
        )
        pendingPause = pause
        return try {
            val confirmed = confirmUser(reason)
            val current = currentUrl()
            confirmed && current != null &&
                stateValidForResume(pageSnapshot, pageSnapshot.copy(url = current))
        } finally {
            pendingPause = null
        }
    }

    fun hasPendingPause(): Boolean = pendingPause != null

    private fun stateValidForResume(
        before: BrowserPageSnapshot,
        after: BrowserPageSnapshot
    ): Boolean = before.url == after.url && before.generation == after.generation
}

/** Minimal, non-secret checkpoint of the browser state. */
data class BrowserPageSnapshot(
    val url: String,
    val generation: Int,
    val urlHash: Long,
    val timestamp: Long = System.currentTimeMillis()
)

/** Pause metadata; no page text, cookies, tokens, or credentials are retained. */
data class BrowserPause(
    val id: Long,
    val reason: String,
    val pageSnapshot: BrowserPageSnapshot
)
