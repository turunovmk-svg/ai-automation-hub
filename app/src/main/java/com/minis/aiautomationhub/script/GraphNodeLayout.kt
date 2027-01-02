package com.minis.aiautomationhub.script

/**
 * Builds a complete layout for the current step tree.
 *
 * Persisted positions win for every step that still exists. Missing positions
 * receive deterministic defaults, including for nested branches and loop bodies.
 * Stale persisted IDs are intentionally omitted.
 *
 * Iterative traversal is deliberate: imported/programmatically-created workflows
 * must not be able to overflow the call stack while opening the graph editor.
 */
internal fun buildGraphNodeLayout(
    steps: List<ScriptStep>,
    savedLayout: Map<String, NodePosition>?
): Map<String, NodePosition> {
    data class PendingPlacement(
        val step: ScriptStep,
        val defaultX: Float,
        val defaultY: Float
    )

    val result = linkedMapOf<String, NodePosition>()
    val persisted = savedLayout.orEmpty()
    val visited = HashSet<String>()
    val pending = ArrayDeque<PendingPlacement>()

    steps.forEachIndexed { index, step ->
        pending.addLast(PendingPlacement(step, defaultX = 24f, defaultY = index * 160f))
    }
    // Reverse root insertion so removeLast() preserves the original order.
    val roots = pending.toList()
    pending.clear()
    roots.asReversed().forEach(pending::addLast)

    while (pending.isNotEmpty()) {
        val item = pending.removeLast()
        val step = item.step
        if (!visited.add(step.id)) continue
        // Imported or corrupted saved layouts must never feed NaN/Infinity into Compose
        // offsets or propagate invalid coordinates into generated nested positions.
        val position = persisted[step.id]
            ?.takeIf { it.x.isFinite() && it.y.isFinite() }
            ?: NodePosition(item.defaultX, item.defaultY)
        result[step.id] = position
        // Child defaults must follow the parent's committed position. Otherwise
        // dragging a parent while its children have no persisted coordinates leaves
        // those children behind at their original generated coordinates.
        val baseX = position.x
        val baseY = position.y

        val children = when (step) {
            is ScriptStep.Condition -> buildList {
                step.onTrue.forEachIndexed { index, child ->
                    add(PendingPlacement(child, baseX + 236f, baseY + 90f + index * 80f))
                }
                step.onFalse.forEachIndexed { index, child ->
                    add(PendingPlacement(child, baseX, baseY + 90f + index * 80f))
                }
            }
            is ScriptStep.UserConfirmation -> buildList {
                step.onConfirm.forEachIndexed { index, child ->
                    add(PendingPlacement(child, baseX + 236f, baseY + 90f + index * 80f))
                }
                step.onCancel.forEachIndexed { index, child ->
                    add(PendingPlacement(child, baseX, baseY + 90f + index * 80f))
                }
            }
            is ScriptStep.Loop -> step.body.mapIndexed { index, child ->
                PendingPlacement(child, baseX + 236f, baseY + 90f + index * 80f)
            }
            is ScriptStep.Foreach -> step.body.mapIndexed { index, child ->
                PendingPlacement(child, baseX + 236f, baseY + 90f + index * 80f)
            }
            else -> emptyList()
        }
        children.asReversed().forEach(pending::addLast)
    }
    return result
}
