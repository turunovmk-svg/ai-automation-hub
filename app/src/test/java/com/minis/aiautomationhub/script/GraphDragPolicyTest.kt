package com.minis.aiautomationhub.script

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class GraphDragPolicyTest {
    @Test
    fun `drag delta converts physical pixels to dp using scale and density`() {
        assertEquals(
            NodePosition(110f, 60f),
            graphNodePositionAfterDrag(
                start = NodePosition(100f, 50f),
                deltaPxX = 30f,
                deltaPxY = 30f,
                scale = 1.5f,
                density = 2f
            )
        )
    }

    @Test
    fun `successful save commits exactly the target node position`() {
        val current = mapOf(
            "node-a" to NodePosition(10f, 20f),
            "node-b" to NodePosition(30f, 40f)
        )
        val moved = commitGraphNodePositionIfSaved(current, "node-a", NodePosition(50f, 60f), saved = true)

        assertEquals(NodePosition(50f, 60f), moved["node-a"])
        assertEquals(NodePosition(30f, 40f), moved["node-b"])
        assertNotSame(current, moved)
    }

    @Test
    fun `failed save preserves exact committed layout instance`() {
        val current = mapOf("node-a" to NodePosition(10f, 20f))

        val result = commitGraphNodePositionIfSaved(current, "node-a", NodePosition(90f, 90f), saved = false)

        assertSame(current, result)
        assertEquals(NodePosition(10f, 20f), result["node-a"])
    }

    @Test
    fun `centering places full graph bounds at viewport center in physical pixels`() {
        val result = centerGraphPan(
            layout = mapOf(
                "left" to NodePosition(0f, 0f),
                "right" to NodePosition(400f, 200f)
            ),
            scale = 1f,
            viewportWidthDp = 500f,
            viewportHeightDp = 400f,
            density = 2f
        )

        // Bounds: x=[0,600], y=[0,280], center=(300,140) dp.
        // Viewport center=(500,400) px; graph center=(600,280) px.
        assertEquals(-100f, result!!.xPx, 0f)
        assertEquals(120f, result.yPx, 0f)
    }

    @Test
    fun `centering handles negative saved positions and scaled nodes`() {
        val result = centerGraphPan(
            layout = mapOf(
                "left" to NodePosition(-200f, -100f),
                "right" to NodePosition(100f, 50f)
            ),
            scale = 1.5f,
            viewportWidthDp = 360f,
            viewportHeightDp = 640f,
            density = 3f
        )

        val nodeWidth = graphNodeWidthDp(1.5f)
        val left = -200f * 1.5f
        val top = -100f * 1.5f
        val right = 100f * 1.5f + nodeWidth
        val bottom = 50f * 1.5f + 80f * 1.5f
        val graphCenterXPx = (left + right) / 2f * 3f + result!!.xPx
        val graphCenterYPx = (top + bottom) / 2f * 3f + result.yPx

        assertEquals(360f * 3f / 2f, graphCenterXPx, 0.001f)
        assertEquals(640f * 3f / 2f, graphCenterYPx, 0.001f)
    }

    @Test
    fun `fit graph chooses largest scale that respects available viewport bounds`() {
        val layout = mapOf(
            "left" to NodePosition(-100f, 20f),
            "right" to NodePosition(100f, 100f)
        )

        val result = fitGraphViewport(layout, viewportWidthDp = 360f, viewportHeightDp = 640f, density = 3f)

        assertTrue(result != null)
        assertTrue(result!!.scale in 0.4f..2.5f)
        val width = graphNodeWidthDp(result.scale)
        val minX = layout.values.minOf { it.x * result.scale }
        val maxX = layout.values.maxOf { it.x * result.scale + width }
        val minY = layout.values.minOf { it.y * result.scale }
        val maxY = layout.values.maxOf { it.y * result.scale + 80f * result.scale }
        assertTrue(maxX - minX <= 328.01f)
        assertTrue(maxY - minY <= 552.01f)
        assertTrue(result.pan.xPx.isFinite() && result.pan.yPx.isFinite())
    }

    @Test
    fun `fit graph resets an empty layout to neutral viewport`() {
        assertEquals(
            GraphViewportFit(1f, GraphPanPosition(0f, 0f)),
            fitGraphViewport(emptyMap(), 360f, 640f, 3f)
        )
    }

    @Test
    fun `fit graph rejects corrupt saved coordinates instead of emitting invalid pan`() {
        assertEquals(null, fitGraphViewport(mapOf("bad" to NodePosition(Float.NaN, 10f)), 360f, 640f, 3f))
    }

    @Test
    fun `fit graph uses minimum scale when layout cannot fit at any supported zoom`() {
        val result = fitGraphViewport(
            layout = mapOf("a" to NodePosition(0f, 0f), "b" to NodePosition(10_000f, 0f)),
            viewportWidthDp = 320f,
            viewportHeightDp = 500f,
            density = 2f
        )
        assertEquals(0.4f, result!!.scale, 0.0001f)
        assertTrue(result.pan.xPx.isFinite() && result.pan.yPx.isFinite())
    }

    @Test
    fun `centering returns null for an empty graph`() {
        assertEquals(null, centerGraphPan(emptyMap(), 1f, 300f, 500f, 2f))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `centering rejects non finite saved coordinates`() {
        centerGraphPan(mapOf("bad" to NodePosition(Float.NaN, 0f)), 1f, 300f, 500f, 2f)
    }

    @Test
    fun `node width and output port anchors use the same scaled geometry`() {
        assertEquals(120f, graphNodeWidthDp(0.4f), 0f)
        assertEquals(300f, graphNodeWidthDp(1.5f), 0f)
        assertEquals(16f, graphPortCenterYDp(0, 1f), 0f)
        assertEquals(40f, graphPortCenterYDp(1, 1f), 0f)
        assertEquals(60f, graphPortCenterYDp(1, 1.5f), 0f)
        assertEquals(-8f, graphPortTopOffsetDp(0, 1f), 0f)
        assertEquals(-17.6f, graphPortTopOffsetDp(0, 0.4f), 0.001f)
        assertTrue(graphNodeWidthDp(2.5f) <= 320f)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `negative port index is rejected`() {
        graphPortCenterYDp(-1, 1f)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `zero scale is rejected instead of producing invalid coordinates`() {
        graphNodePositionAfterDrag(NodePosition(0f, 0f), 1f, 1f, scale = 0f, density = 1f)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `zero density is rejected instead of producing invalid coordinates`() {
        graphNodePositionAfterDrag(NodePosition(0f, 0f), 1f, 1f, scale = 1f, density = 0f)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `infinite display density is rejected before coordinates can be persisted`() {
        graphNodePositionAfterDrag(NodePosition(0f, 0f), 1f, 1f, scale = 1f, density = Float.POSITIVE_INFINITY)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `NaN drag delta is rejected before coordinates can be persisted`() {
        graphNodePositionAfterDrag(NodePosition(0f, 0f), Float.NaN, 1f, scale = 1f, density = 1f)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `overflowing coordinate scale is rejected`() {
        graphNodePositionAfterDrag(NodePosition(0f, 0f), 1f, 1f, scale = Float.MAX_VALUE, density = 2f)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `non finite node position is rejected`() {
        graphNodePositionAfterDrag(NodePosition(Float.NaN, 0f), 1f, 1f, scale = 1f, density = 1f)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `non finite scale is rejected for port geometry`() {
        graphPortCenterYDp(0, Float.POSITIVE_INFINITY)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `NaN scale is rejected instead of poisoning graph coordinates`() {
        graphNodePositionAfterDrag(NodePosition(1f, 2f), 1f, 1f, scale = Float.NaN, density = 1f)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `infinite drag delta is rejected instead of persisting an invalid node position`() {
        graphNodePositionAfterDrag(NodePosition(1f, 2f), Float.POSITIVE_INFINITY, 1f, scale = 1f, density = 1f)
    }

}
