package com.minis.aiautomationhub.script

/**
 * Builds a complete layout for the current step tree.
 *
 * Persisted positions win for every step that still exists. Missing positions
 * receive deterministic defaults, including for nested branches and loop bodies.
 * Stale persisted IDs are intentionally omitted.
 */
internal fun buildGraphNodeLayout(
    steps: List<ScriptStep>,
    savedLayout: Map<String, NodePosition>?
): Map<String, NodePosition> {
    val result = linkedMapOf<String, NodePosition>()
    val persisted = savedLayout.orEmpty()
    val visited = HashSet<String>()

    fun place(step: ScriptStep, defaultX: Float, defaultY: Float) {
        if (!visited.add(step.id)) return
        result[step.id] = persisted[step.id] ?: NodePosition(defaultX, defaultY)

        when (step) {
            is ScriptStep.Condition -> {
                step.onTrue.forEachIndexed { index, child ->
                    place(child, defaultX + 236f, defaultY + 90f + index * 80f)
                }
                step.onFalse.forEachIndexed { index, child ->
                    place(child, defaultX, defaultY + 90f + index * 80f)
                }
            }
            is ScriptStep.UserConfirmation -> {
                step.onConfirm.forEachIndexed { index, child ->
                    place(child, defaultX + 236f, defaultY + 90f + index * 80f)
                }
                step.onCancel.forEachIndexed { index, child ->
                    place(child, defaultX, defaultY + 90f + index * 80f)
                }
            }
            is ScriptStep.Loop -> step.body.forEachIndexed { index, child ->
                place(child, defaultX + 236f, defaultY + 90f + index * 80f)
            }
            is ScriptStep.Foreach -> step.body.forEachIndexed { index, child ->
                place(child, defaultX + 236f, defaultY + 90f + index * 80f)
            }
            else -> Unit
        }
    }

    steps.forEachIndexed { index, step ->
        place(step, defaultX = 24f, defaultY = index * 160f)
    }
    return result
}
