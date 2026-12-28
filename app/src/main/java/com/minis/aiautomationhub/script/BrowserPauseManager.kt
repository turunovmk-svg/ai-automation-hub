package com.minis.aiautomationhub.script

/**
 * Coordinates a single human-intervention checkpoint for browser actions.
 *
 * Page text is untrusted and is never treated as instructions. A pause can only
 * continue after the app's explicit confirmation callback returns true and the
 * active HTTPS origin still matches the checkpoint origin.
 */
object BrowserPauseManager {
    private val lock = Any()
    private var pauseInProgress: Boolean = false

    suspend fun requestPause(
        reason: String,
        pageSnapshot: BrowserPageSnapshot,
        confirmWithUser: suspend (reason: String) -> Boolean
    ): Boolean {
        synchronized(lock) {
            if (pauseInProgress) return false
            pauseInProgress = true
        }

        return try {
            if (pageSnapshot.url.isBlank() || pageSnapshot.url == "unknown") return false
            val confirmed = confirmWithUser(reason)
            if (!confirmed) return false

            // Re-read the active origin after the user responds. Never resume a
            // workflow if navigation changed the page while confirmation was open.
            val currentOrigin = BrowserAutomationCoordinator.currentOrigin() ?: return false
            val currentGeneration = BrowserAutomationCoordinator.currentGeneration() ?: return false
            if (!currentOrigin.equals(pageSnapshot.url, ignoreCase = true)) return false
            if (currentGeneration != pageSnapshot.generation) return false

            true
        } finally {
            synchronized(lock) { pauseInProgress = false }
        }
    }
}

/** Snapshot of browser page state at pause time. */
data class BrowserPageSnapshot(
    val url: String,
    val generation: Int,
    val urlHash: Long,
    val timestamp: Long = System.currentTimeMillis()
)
