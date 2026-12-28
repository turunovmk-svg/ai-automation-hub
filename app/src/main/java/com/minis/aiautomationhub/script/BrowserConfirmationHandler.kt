package com.minis.aiautomationhub.script

import com.minis.aiautomationhub.ui.BrowserScreen
import com.minis.aiautomationhub.script.BrowserPauseManager
import kotlinx.coroutines.CompletableDeferred

/**
 * Handler for browser action confirmations.
 * Integrates with the BrowserScreen UI confirmation system
 * and the BrowserPauseManager for pause/resume flow.
 *
 * Security model:
 * - Page content is UNTRUSTED (marked by PromptInjectionGuard)
 * - Never act on detected patterns without explicit user confirmation
 * - Always re-validate page state before resuming
 * - Prompt omits page content values (security requirement)
 */
object BrowserConfirmationHandler {

    /** Handle a browser operation requiring confirmation */
    suspend fun handleConfirmation(
        request: BrowserActionRequest,
        pageText: String?,
        confirmationDeferred: CompletableDeferred<Boolean>?,
        userConfirmationHandler: suspend (stepId: String, prompt: String) -> Boolean
    ): BrowserActionResult {
        // Security: page text is untrusted - only use for detection, not for decision logic
        val detection = pageText?.let { BrowserDetection.detectHumanIntervention(it) }

        // If we detected something requiring human intervention, we need to pause
        val shouldPause = when {
            detection == "CAPTCHA challenge" -> true
            detection == "MFA / Two-factor authentication" -> true
            detection == "Password re-entry required" -> true
            detection == "Account recovery flow" -> true
            request.operation.requiresExplicitConfirmation() && confirmationDeferred == null -> true
            else -> false
        }

        if (shouldPause) {
            // Pause execution and wait for user
            val snapshot = BrowserPageSnapshot(
                url = BrowserAutomationCoordinator.currentOrigin() ?: "unknown",
                generation = BrowserAutomationCoordinator.currentGeneration() ?: -1,
                urlHash = (pageText?.hashCode() ?: 0).toLong()
            )

            val pauseReason = detection ?: "Требуется подтверждение действия"
            val pauseResult = BrowserPauseManager.requestPause(
                reason = pauseReason,
                pageSnapshot = snapshot
            ) { reason ->
                val actionPrompt = with(request.operation) { confirmationPrompt(snapshot.url, request.selector) } +
                    "\n\nТребуется ручное вмешательство: $reason. Если вы завершили его в браузере и хотите выполнить это действие, подтвердите продолжение."
                userConfirmationHandler(request.operation.wireName, actionPrompt)
            }

            // Pass the confirmed origin through the coordinator; it re-checks the
            // active origin immediately before dispatching a mutating browser action.
            return if (pauseResult) {
                BrowserAutomationCoordinator.execute(
                    request.copy(confirmationAlreadyGranted = true, confirmedOrigin = snapshot.url)
                )
            } else {
                BrowserActionResult(false, "Действие отменено или страница изменилась во время подтверждения")
            }
        } else {
            // No special pause needed - execute with standard confirmation
            return executeStandardConfirmation(request, userConfirmationHandler)
        }
    }

    /** Standard explicit confirmation flow. */
    private suspend fun executeStandardConfirmation(
        request: BrowserActionRequest,
        userConfirmationHandler: suspend (stepId: String, prompt: String) -> Boolean
    ): BrowserActionResult {
        val origin = BrowserAutomationCoordinator.currentOrigin()
            ?: return BrowserActionResult(false, "Browser Manager has no active HTTPS page")

        val prompt = BrowserOperation.confirmationPrompt(
            origin.take(200),
            request.selector.take(300)
        )

        // Security: prompt intentionally omits page content values
        // as per the security model - page content is untrusted

        // Delegate to the user confirmation handler (BrowserScreen UI)
        val confirmed = userConfirmationHandler(
            request.operation.wireName,
            prompt
        )

        if (!confirmed) {
            return BrowserActionResult(false, "Действие отменено пользователем")
        }

        // The page may navigate while the confirmation dialog is open. Bind the
        // approval to the original origin and let the UI adapter re-check it.
        val currentOrigin = BrowserAutomationCoordinator.currentOrigin()
        if (currentOrigin == null || !currentOrigin.equals(origin, ignoreCase = true)) {
            return BrowserActionResult(false, "Страница изменилась после подтверждения. Действие отменено.")
        }
        return BrowserAutomationCoordinator.execute(
            request.copy(confirmationAlreadyGranted = true, confirmedOrigin = origin)
        )
    }
}
