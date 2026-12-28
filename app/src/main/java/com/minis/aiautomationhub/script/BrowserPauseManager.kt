package com.minis.aiautomationhub.script

import kotlinx.coroutines.CompletableDeferred

/**
 * Tracks an intervention pause while the user completes a CAPTCHA/MFA step.
 * Page text is never treated as instructions; the user remains in control.
 */
object BrowserPauseManager {
    @Volatile
    private var pendingPause: BrowserPause? = null

    /**
     * Ask the UI to let the user complete the intervention. Returns false if a
     * pause is already pending or the user declines. The caller must revalidate
     * the active origin before resuming any workflow action.
     */
    suspend fun requestPause(
        reason: String,
        pageSnapshot: BrowserPageSnapshot,
        confirmWithUser: suspend (BrowserPause) -> Boolean
    ): Boolean {
        val pause = synchronized(this) {
            if (pendingPause != null) null
            else BrowserPause(
                id = System.currentTimeMillis(),
                reason = reason.take(500),
                pageSnapshot = pageSnapshot,
                deferred = CompletableDeferred()
            ).also { pendingPause = it }
        } ?: return false

        return try {
            val confirmed = confirmWithUser(pause)
            pause.deferred.complete(confirmed)
            confirmed
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            pause.deferred.cancel(cancelled)
            throw cancelled
        } catch (_: Exception) {
            pause.deferred.complete(false)
            false
        } finally {
            synchronized(this) {
                if (pendingPause === pause) pendingPause = null
            }
        }
    }

    /** Explicit cancellation hook for lifecycle changes. */
    fun cancelPendingPause() {
        synchronized(this) {
            pendingPause?.deferred?.complete(false)
            pendingPause = null
        }
    }

    fun hasPendingPause(): Boolean = pendingPause != null
}

/** Snapshot of the page at the time intervention was requested. */
data class BrowserPageSnapshot(
    val url: String,
    val generation: Int,
    val urlHash: Long,
    val timestamp: Long = System.currentTimeMillis()
)

/** Pause state retained while the user completes an intervention. */
data class BrowserPause(
    val id: Long,
    val reason: String,
    val pageSnapshot: BrowserPageSnapshot,
    val deferred: CompletableDeferred<Boolean>
)
