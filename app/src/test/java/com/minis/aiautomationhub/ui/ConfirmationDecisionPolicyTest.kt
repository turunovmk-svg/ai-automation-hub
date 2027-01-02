package com.minis.aiautomationhub.ui

import com.minis.aiautomationhub.script.ExecutionResult
import com.minis.aiautomationhub.script.ScriptStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ConfirmationDecisionPolicyTest {
    @Test
    fun successfulApprovalHasNoErrorEvenWhenNextStepCanPauseAgain() {
        assertNull(
            confirmationDecisionError(
                approved = true,
                result = ExecutionResult(status = ScriptStatus.WAITING_CONFIRMATION)
            )
        )
        assertNull(
            confirmationDecisionError(
                approved = true,
                result = ExecutionResult(status = ScriptStatus.COMPLETED)
            )
        )
    }

    @Test
    fun failedApprovalSurfacesSafeErrorCodeNotExecutionLog() {
        val message = confirmationDecisionError(
            approved = true,
            result = ExecutionResult(
                status = ScriptStatus.FAILED,
                error = "MISSING_SECRETS",
                log = listOf("do-not-display-this-log")
            )
        )
        assertEquals(
            "Не удалось продолжить сценарий (MISSING_SECRETS). Подтверждение не повторяйте автоматически.",
            message
        )
    }

    @Test
    fun rejectionFeedbackReflectsPersistenceOutcome() {
        assertNull(confirmationDecisionError(approved = false, rejectionSaved = true))
        assertEquals(
            "Не удалось сохранить отклонение. Подтверждение осталось без изменений.",
            confirmationDecisionError(approved = false, rejectionSaved = false)
        )
    }
}
