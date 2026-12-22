package com.minis.aiautomationhub.script

/**
 * Convert the drag detector's physical-pixel delta to the graph's persisted dp coordinates.
 * The drag detector reports the total accumulated gesture offset at drag end.
 */
internal fun graphNodePositionAfterDrag(
    start: NodePosition,
    deltaPxX: Float,
    deltaPxY: Float,
    scale: Float,
    density: Float
): NodePosition {
    require(scale > 0f) { "Graph scale must be positive" }
    require(density > 0f) { "Display density must be positive" }
    val coordinateScale = scale * density
    return NodePosition(
        x = start.x + deltaPxX / coordinateScale,
        y = start.y + deltaPxY / coordinateScale
    )
}

/**
 * Keep the last committed graph layout unchanged when persistence fails.
 * A successful save atomically promotes the dragged position to local committed state.
 */
internal fun commitGraphNodePositionIfSaved(
    current: Map<String, NodePosition>,
    stepId: String,
    position: NodePosition,
    saved: Boolean
): Map<String, NodePosition> =
    if (saved) current + (stepId to position) else current
