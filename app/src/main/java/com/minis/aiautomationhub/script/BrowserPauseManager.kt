package com.minis.aiautomationhub.script

import com.minis.aiautomationhub.ui.BrowserScreen
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlin.runWithCurrentCoroutine

/**
 * Manages browser execution pause/resume for human intervention requirements.
 * When the agent detects CAPTCHA, MFA, or other human-required checks,
 * it pauses the scenario, saves state, and waits for user confirmation.
 *
 * Key principles:
 * - Never act blindly after detecting intervention requirements
 * - Save exact checkpoint state before pausing
 * - Only resume after explicit user confirmation
 * - Re-validate page state on resume (URL, generation, origin)
 */
object BrowserPauseManager {

    /** Current pending pause, if any */
    @Volatile
    private var pendingPause: BrowserPause? = null

    /** Current execution job that was paused */
    @Volatile
    private var pausedJob: Job? = null

    /**
     * Request pause of current browser execution for human intervention.
     * Saves checkpoint and returns a deferred that must be completed by the UI.
     *
     * @param reason description of why pause is needed
     * @param pageSnapshot snapshot of current page state (URL, generation, text hash)
     * @return CompletableDeferred that UI must complete (true=resume, false=cancel)
     */
    suspend fun requestPause(
        reason: String,
        pageSnapshot: BrowserPageSnapshot
    ): CompletableDeferred<Boolean> {
        return runCoroutineCancellable {
            val deferred = CompletableDeferred<Boolean>()

            // Check if already paused
            if (pendingPause != null) {
                deferred.resume(false)
                return@runCoroutineCancellable
            }

            // Save current checkpoint before pausing
            BrowserScriptEngine.saveCheckpoint()

            // Set pending pause
            pendingPause = BrowserPause(
                id = System.currentTimeMillis(),
                reason = reason,
                pageSnapshot = pageSnapshot,
                deferred = deferred
            )

            pausedJob = coroutineContext[CoroutineName]?.asJob()
                ?: coroutineContext[job]?.join()

            // Wait for user confirmation - this will block the coroutine
            // until UI completes the deferred
            val result = awaitDeferred(deferred)

            // Clean up pause state
            pendingPause = null
            pausedJob = null

            // Return result to caller
            result
        }
    }

    /** Resume paused execution after user confirmation. */
    fun resumeAfterPause(
        userConfirmed: Boolean,
        pageStateAfter: BrowserPageSnapshot?
    ): Boolean {
        return try {
            pendingPause?.let { pause ->
                // Validate page state hasn't changed unsafely
                if (userConfirmed && pageStateAfter != null) {
                    // Re-verify the page is still the same or safely changed
                    if (!stateValidForResume(pause.pageSnapshot, pageStateAfter)) {
                        // Page changed unsafely - don't resume
                        pause.deferred.resume(false)
                        return false
                    }
                }
                pause.deferred.resume(userConfirmed)
                pendingPause = null
                pausedJob = null
                userConfirmed
            } ?: run {
                // No pause in progress - this shouldn't happen normally
                false
            }
        } catch (e: Exception) {
            // Clean up on error
            pendingPause = null
            pausedJob = null
            false
        }
    }

    /** Check if page state is valid for resuming after pause. */
    private fun stateValidForResume(
        before: BrowserPageSnapshot,
        after: BrowserPageSnapshot
    ): Boolean {
        // Same URL is the safest check
        if (before.url != after.url) {
            // URL changed - verify it's a same-origin navigation or expected change
            // For security, if URL changed significantly, require re-verification
            return false  // Conservative: don't resume if URL changed
        }

        // Same generation indicates no new document loaded
        if (before.generation != after.generation) {
            return false
        }

        // Basic consistency check
        return true
    }

    /** Await the deferred result with timeout. */
    private suspend fun <T> awaitDeferred(deferred: CompletableDeferred<T>): T {
        // Use a channel-based approach for coroutine-safe waiting
        var result: T? = null
        var completed = false

        // Add a completion listener
        deferred.continueWith { task ->
            if (task.isCompleted && !completed) {
                completed = true
                result = task.result
            }
        }

        // Wait briefly - in practice the UI will complete this
        // This is a non-blocking wait pattern
        suspendCancellableCoroutine { cont ->
            deferred.task
                .addOnCompleteListener { task ->
                    if (task.isSuccessful) {
                        result = task.result as T
                        completed = true
                        cont.resume(result!!)
                    } else {
                        cont.resumeCatching { exception -> 
                            result = task.exception as? T ?: null  
                            completed = true
                            cont.resume(result)
                        }
                    }
                }
            // Poll until completed or timeout
            var elapsed = 0L
            while (!completed && elapsed < 5000) {
                Thread.sleep(50)
                elapsed += 50
            }
            if (!completed) {
                // Timeout - resume with cancellation
                cont.resumeCancellationException(CancellationException("Pause timeout"))
            }
        }
        return result!!
    }
}

/** Snapshot of browser page state at pause time. */
data class BrowserPageSnapshot(
    val url: String,
    val generation: Int,
    val urlHash: Long,
    val timestamp: Long = System.currentTimeMillis()
)

/** Pause context saved before human intervention. */
data class BrowserPause(
    val id: Long,
    val reason: String,
    val pageSnapshot: BrowserPageSnapshot,
    val deferred: CompletableDeferred<Boolean>
)
