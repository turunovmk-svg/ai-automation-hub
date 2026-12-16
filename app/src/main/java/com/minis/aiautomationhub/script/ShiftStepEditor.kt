package com.minis.aiautomationhub.script

/**
 * Conflict-safe, pure core for a scheduled single-step change ("Сдвиг").
 *
 * The scheduler must persist the plan separately and call [apply] only when it
 * becomes due. This class deliberately performs no I/O and never executes a
 * workflow. Callers must persist the returned ScriptDefinition atomically with
 * the plan's terminal status; a running execution keeps its existing snapshot.
 */
internal object ShiftStepEditor {

    enum class Failure {
        SCRIPT_ID_MISMATCH,
        SCRIPT_VERSION_CHANGED,
        WORKFLOW_CHANGED,
        TARGET_MISSING,
        TARGET_AMBIGUOUS,
        STEP_TYPE_CHANGED,
        REPLACEMENT_ID_MISMATCH,
        VERSION_EXHAUSTED
    }

    sealed class Result {
        data class Applied(val script: ScriptDefinition) : Result()
        data class Conflict(val reason: Failure) : Result()
    }

    /**
     * Replaces exactly one step addressed by stable ID, including nested steps.
     * The original script version and executable fingerprint must still match
     * the values captured when the user scheduled the change.
     */
    fun apply(
        current: ScriptDefinition,
        expectedScriptId: String,
        expectedVersion: Int,
        expectedFingerprint: String,
        targetStepId: String,
        replacement: ScriptStep
    ): Result {
        if (current.id != expectedScriptId) return Result.Conflict(Failure.SCRIPT_ID_MISMATCH)
        if (current.version != expectedVersion) return Result.Conflict(Failure.SCRIPT_VERSION_CHANGED)
        if (expectedFingerprint.isBlank() ||
            !expectedFingerprint.matches(Regex("^[a-f0-9]{64}$")) ||
            workflowFingerprint(current) != expectedFingerprint
        ) return Result.Conflict(Failure.WORKFLOW_CHANGED)
        if (targetStepId.isBlank() || replacement.id != targetStepId) {
            return Result.Conflict(Failure.REPLACEMENT_ID_MISMATCH)
        }
        if (current.version == Int.MAX_VALUE) return Result.Conflict(Failure.VERSION_EXHAUSTED)

        val matches = countMatches(current.steps, targetStepId)
        if (matches == 0) return Result.Conflict(Failure.TARGET_MISSING)
        if (matches > 1) return Result.Conflict(Failure.TARGET_AMBIGUOUS)

        val found = findStep(current.steps, targetStepId) ?: return Result.Conflict(Failure.TARGET_MISSING)
        if (found.javaClass != replacement.javaClass) return Result.Conflict(Failure.STEP_TYPE_CHANGED)

        val updatedSteps = replaceInList(current.steps, targetStepId, replacement)
        return Result.Applied(current.copy(steps = updatedSteps, version = current.version + 1))
    }

    internal fun findUniqueStep(steps: List<ScriptStep>, id: String): ScriptStep? {
        if (countMatches(steps, id) != 1) return null
        return findStep(steps, id)
    }

    private fun countMatches(steps: List<ScriptStep>, id: String): Int =
        steps.sumOf { step ->
            (if (step.id == id) 1 else 0) + nestedSteps(step).let { countMatches(it, id) }
        }

    private fun findStep(steps: List<ScriptStep>, id: String): ScriptStep? {
        for (step in steps) {
            if (step.id == id) return step
            findStep(nestedSteps(step), id)?.let { return it }
        }
        return null
    }

    private fun replaceInList(
        steps: List<ScriptStep>,
        targetId: String,
        replacement: ScriptStep
    ): List<ScriptStep> = steps.map { step ->
        if (step.id == targetId) replacement else when (step) {
            is ScriptStep.Condition -> step.copy(
                onTrue = replaceInList(step.onTrue, targetId, replacement),
                onFalse = replaceInList(step.onFalse, targetId, replacement)
            )
            is ScriptStep.UserConfirmation -> step.copy(
                onConfirm = replaceInList(step.onConfirm, targetId, replacement),
                onCancel = replaceInList(step.onCancel, targetId, replacement)
            )
            is ScriptStep.Loop -> step.copy(body = replaceInList(step.body, targetId, replacement))
            is ScriptStep.Foreach -> step.copy(body = replaceInList(step.body, targetId, replacement))
            else -> step
        }
    }

    private fun nestedSteps(step: ScriptStep): List<ScriptStep> = when (step) {
        is ScriptStep.Condition -> step.onTrue + step.onFalse
        is ScriptStep.UserConfirmation -> step.onConfirm + step.onCancel
        is ScriptStep.Loop -> step.body
        is ScriptStep.Foreach -> step.body
        else -> emptyList()
    }
}
