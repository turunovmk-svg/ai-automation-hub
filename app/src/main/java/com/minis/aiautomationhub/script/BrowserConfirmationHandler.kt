package com.minis.aiautomationhub.script

/**
 * Routes sensitive browser actions through explicit user approval.
 * Page content is untrusted and used only to detect possible intervention screens.
 */
object BrowserConfirmationHandler {
    suspend fun handleConfirmation(
        request: BrowserActionRequest,
        pageText: String?,
        confirmationDeferred: kotlinx.coroutines.CompletableDeferred<Boolean>?,
        userConfirmationHandler: suspend (stepId: String, prompt: String) -> Boolean
    ): BrowserActionResult {
        val originBefore = BrowserAutomationCoordinator.currentOrigin()
            ?: return BrowserActionResult(false, "Нет активной HTTPS-страницы в Browser Manager")

        val detection = pageText?.let(BrowserDetection::detectHumanIntervention)
        if (detection != null) {
            val snapshot = BrowserPageSnapshot(
                url = originBefore,
                generation = 0,
                urlHash = originBefore.hashCode().toLong()
            )
            val resumed = BrowserPauseManager.requestPause(
                reason = detection,
                pageSnapshot = snapshot
            ) { pause ->
                userConfirmationHandler(
                    "browser-intervention",
                    "Требуется действие пользователя: ${pause.reason}.\n" +
                        "Заверши проверку вручную в открытом браузере, затем подтверди продолжение.\n" +
                        "Сайт: ${pause.pageSnapshot.url}"
                )
            }
            if (!resumed) return BrowserActionResult(false, "Действие приостановлено или отменено пользователем")
            val currentOrigin = BrowserAutomationCoordinator.currentOrigin()
            if (currentOrigin.isNullOrBlank() || !currentOrigin.equals(originBefore, ignoreCase = true)) {
                return BrowserActionResult(false, "Страница изменилась после проверки человека. Запусти шаг заново.")
            }
        }

        // If the caller already provided a confirmation deferred, honor it without
        // displaying a second prompt; otherwise use the same in-app confirmation UI.
        val confirmed = if (confirmationDeferred != null) {
            confirmationDeferred.await()
        } else if (request.operation.requiresExplicitConfirmation()) {
            val prompt = request.operation.confirmationPrompt(originBefore, request.selector)
            userConfirmationHandler(request.operation.wireName, prompt)
        } else {
            true
        }
        if (!confirmed) return BrowserActionResult(false, "Действие отменено пользователем")

        val currentOrigin = BrowserAutomationCoordinator.currentOrigin()
        if (currentOrigin.isNullOrBlank() || !currentOrigin.equals(originBefore, ignoreCase = true)) {
            return BrowserActionResult(false, "Страница изменилась после подтверждения. Действие отменено.")
        }

        return BrowserAutomationCoordinator.execute(
            request.copy(
                confirmationAlreadyGranted = request.operation.requiresExplicitConfirmation(),
                confirmedOrigin = if (request.operation.requiresExplicitConfirmation()) originBefore else null
            )
        )
    }
}
