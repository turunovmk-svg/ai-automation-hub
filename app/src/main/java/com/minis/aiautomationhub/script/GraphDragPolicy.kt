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
 * Pixel translation that places the complete graph bounds at the center of the viewport.
 * Node positions are persisted in unscaled dp; pan is held in physical pixels by Compose.
 * Returns null for an empty layout so callers can safely keep the current viewport.
 */
internal data class GraphPanPosition(val xPx: Float, val yPx: Float)

internal fun centerGraphPan(
    layout: Map<String, NodePosition>,
    scale: Float,
    viewportWidthDp: Float,
    viewportHeightDp: Float,
    density: Float
): GraphPanPosition? {
    require(scale.isFinite() && scale > 0f) { "Graph scale must be finite and positive" }
    require(density.isFinite() && density > 0f) { "Display density must be finite and positive" }
    require(viewportWidthDp.isFinite() && viewportWidthDp >= 0f) { "Viewport width must be finite and non-negative" }
    require(viewportHeightDp.isFinite() && viewportHeightDp >= 0f) { "Viewport height must be finite and non-negative" }
    if (layout.isEmpty()) return null

    var minX = Float.POSITIVE_INFINITY
    var minY = Float.POSITIVE_INFINITY
    var maxX = Float.NEGATIVE_INFINITY
    var maxY = Float.NEGATIVE_INFINITY
    val width = graphNodeWidthDp(scale)
    val height = 80f * scale
    layout.values.forEach { position ->
        require(position.x.isFinite() && position.y.isFinite()) { "Graph coordinates must be finite" }
        val left = position.x * scale
        val top = position.y * scale
        val right = left + width
        val bottom = top + height
        require(left.isFinite() && top.isFinite() && right.isFinite() && bottom.isFinite()) {
            "Graph bounds are out of range"
        }
        minX = minOf(minX, left)
        minY = minOf(minY, top)
        maxX = maxOf(maxX, right)
        maxY = maxOf(maxY, bottom)
    }

    val centerX = (minX + maxX) / 2f
    val centerY = (minY + maxY) / 2f
    val panX = viewportWidthDp * density / 2f - centerX * density
    val panY = viewportHeightDp * density / 2f - centerY * density
    require(panX.isFinite() && panY.isFinite()) { "Graph centering translation is out of range" }
    return GraphPanPosition(panX, panY)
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
