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
    require(scale.isFinite() && scale > 0f) { "Graph scale must be finite and positive" }
    require(density.isFinite() && density > 0f) { "Display density must be finite and positive" }
    require(start.x.isFinite() && start.y.isFinite()) { "Starting graph coordinates must be finite" }
    require(deltaPxX.isFinite() && deltaPxY.isFinite()) { "Drag delta must be finite" }
    val coordinateScale = scale * density
    require(coordinateScale.isFinite() && coordinateScale > 0f) { "Graph coordinate scale is out of range" }
    val result = NodePosition(
        x = start.x + deltaPxX / coordinateScale,
        y = start.y + deltaPxY / coordinateScale
    )
    require(result.x.isFinite() && result.y.isFinite()) { "Dragged graph coordinates must be finite" }
    return result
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

/** Width in dp used by both node rendering and connection geometry. */
internal fun graphNodeWidthDp(scale: Float): Float {
    require(scale.isFinite() && scale > 0f) { "Graph scale must be finite and positive" }
    return (200f * scale).coerceIn(120f, 320f)
}

/** Centerline of the indexed output port in the graph's scaled dp coordinate space. */
internal fun graphPortCenterYDp(index: Int, scale: Float): Float {
    require(index >= 0) { "Port index must not be negative" }
    require(scale.isFinite() && scale > 0f) { "Graph scale must be finite and positive" }
    val center = (16f + index * 24f) * scale
    require(center.isFinite()) { "Graph port position is out of range" }
    return center
}

/** Top offset of a 48dp port hit target whose center sits on the port centerline. */
internal fun graphPortTopOffsetDp(index: Int, scale: Float): Float =
    graphPortCenterYDp(index, scale) - 24f
