package com.minis.aiautomationhub.script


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
        confirmationDeferred: kotlinx.coroutines.CompletableDeferred<Boolean>?,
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
            val origin = BrowserAutomationCoordinator.currentOrigin()
                ?: return BrowserActionResult(false, "Нет активной страницы браузера")
            val snapshot = BrowserPageSnapshot(
                url = origin,
                generation = 0,
                urlHash = origin.hashCode().toLong()
            )

            val pauseResult = BrowserPauseManager.requestPause(
                reason = detection ?: "Требуется подтверждение действия",
                pageSnapshot = snapshot,
                confirmUser = { prompt ->
                    userConfirmationHandler(request.operation.wireName, prompt)
                },
                currentUrl = { BrowserAutomationCoordinator.currentOrigin() }
            )

            // Wait for user confirmation via the provided handler
            return if (pauseResult) {
                // User confirmed - resume and execute the action
                executeStandardConfirmation(request, userConfirmationHandler)
            } else {
                // User cancelled
                BrowserActionResult(false, "Действие отменено пользователем")
            }
        } else {
            // No special pause needed - execute with standard confirmation
            executeStandardConfirmation(request, userConfirmationHandler)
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

        if (confirmed) {
            // Execute the browser action
            return BrowserAutomationCoordinator.execute(request)
        } else {
            return BrowserActionResult(false, "Действие отменено пользователем")
        }
    }
}
