package com.minis.aiautomationhub.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.minis.aiautomationhub.script.centerGraphPan
import com.minis.aiautomationhub.script.buildGraphNodeLayout
import com.minis.aiautomationhub.script.GraphEdge
import com.minis.aiautomationhub.script.graphNodePositionAfterDrag
import com.minis.aiautomationhub.script.graphNodeWidthDp
import com.minis.aiautomationhub.script.graphPortCenterYDp
import com.minis.aiautomationhub.script.graphPortTopOffsetDp
import com.minis.aiautomationhub.ui.hubColors
import com.minis.aiautomationhub.ui.hubTypography
import com.minis.aiautomationhub.script.GraphModel
import com.minis.aiautomationhub.script.NodePosition
import com.minis.aiautomationhub.script.ScriptDefinition

/**
 * Визуальный редактор графа сценария.
 *
 * - Перемещение узлов: перетаскивание (drag)
 * - Масштаб и панорамирование: жесты одного/двух пальцев и viewport controls
 * - Порты Condition: отдельные выходы TRUE / FALSE
 * - Позиции узлов хранятся в [ScriptDefinition.layout] (NodePosition в dp)
 *
 * Runtime state is supplied by the runner separately; this editor renders the graph model
 * and persists positions/edges without embedding execution state into the graph data.
 */
@Composable
fun GraphEditor(
    script: ScriptDefinition,
    graph: GraphModel,
    selectedStepId: String?,
    onStepSelected: (String) -> Unit,
    onNodeMoved: (String, Float, Float) -> Boolean,
    onPortTap: (stepId: String, portId: String) -> Unit = { _, _ -> },
    pendingPort: Pair<String, String>? = null,
    modifier: Modifier = Modifier
) {
    val colors = hubColors()
    val density = LocalDensity.current.density

    // Масштаб и смещение рабочей области
    var scale by remember { mutableStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    var dragMessage by remember(script.id) { mutableStateOf<String?>(null) }

    // Restore saved positions and generate defaults for new or nested steps.
    // Key by the full step tree and saved layout so edits/imports refresh the canvas.
    val layout = remember(script.id, script.steps, script.layout) {
        buildGraphNodeLayout(script.steps, script.layout)
    }
    // Read the latest graph transform/layout without restarting an in-flight gesture.
    val currentLayout by rememberUpdatedState(layout)
    val currentScale by rememberUpdatedState(scale)
    val currentPan by rememberUpdatedState(pan)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background)
            // Reserve one-finger gestures for node selection/dragging. The previous
            // transform detector also consumed single-finger pans on this parent Box,
            // competing with each node's drag detector and making drag behavior fragile.
            // Two or more pointers are used for canvas pan/zoom; a single pointer remains
            // available to the node underneath it.
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val gestureScale = currentScale
                    val nodeWidthPx = graphNodeWidthDp(gestureScale) * density
                    // A one-finger drag pans only when it starts on empty canvas.
                    // Node bodies and output ports retain their own tap/drag targets.
                    val startedOnNode = graph.nodes.any { node ->
                        val pos = currentLayout[node.stepId] ?: NodePosition(24f, 0f)
                        val left = pos.x * gestureScale * density + currentPan.x
                        val top = pos.y * gestureScale * density + currentPan.y
                        val insideBody = down.position.x >= left &&
                            down.position.x <= left + nodeWidthPx &&
                            down.position.y >= top &&
                            down.position.y <= top + 80f * gestureScale * density
                        val insidePort = node.ports.indices.any { index ->
                            val portLeft = left + (graphNodeWidthDp(gestureScale) - 30f) * density
                            val portTop = top + graphPortTopOffsetDp(index, gestureScale) * density
                            down.position.x >= portLeft &&
                                down.position.x <= portLeft + 48f * density &&
                                down.position.y >= portTop &&
                                down.position.y <= portTop + 48f * density
                        }
                        insideBody || insidePort
                    }
                    var accumulatedPan = Offset.Zero
                    var canvasPanStarted = false
                    do {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.size >= 2) {
                            val currentCentroid = pressed.fold(Offset.Zero) { sum, change ->
                                sum + change.position
                            } / pressed.size.toFloat()
                            val previousCentroid = pressed.fold(Offset.Zero) { sum, change ->
                                sum + change.previousPosition
                            } / pressed.size.toFloat()
                            val currentSpan = pressed.map { (it.position - currentCentroid).getDistance() }
                                .average().toFloat()
                            val previousSpan = pressed.map { (it.previousPosition - previousCentroid).getDistance() }
                                .average().toFloat()
                            val gestureZoom = if (previousSpan > 0.001f) currentSpan / previousSpan else 1f
                            val previousScale = scale
                            val nextScale = (previousScale * gestureZoom).coerceIn(0.4f, 2.5f)
                            // Keep the graph point under the fingers anchored to the moving
                            // pinch centroid instead of scaling around the canvas origin.
                            pan = currentCentroid - (previousCentroid - pan) * (nextScale / previousScale)
                            scale = nextScale
                            canvasPanStarted = true
                            event.changes.forEach { it.consume() }
                        } else if (pressed.size == 1 && !startedOnNode) {
                            val change = pressed.first()
                            val delta = change.position - change.previousPosition
                            if (!canvasPanStarted) {
                                accumulatedPan += delta
                                if (accumulatedPan.getDistance() > viewConfiguration.touchSlop) {
                                    canvasPanStarted = true
                                    pan = pan + accumulatedPan
                                    accumulatedPan = Offset.Zero
                                    change.consume()
                                }
                            } else {
                                pan = pan + delta
                                change.consume()
                            }
                        }
                    } while (event.changes.any { it.pressed })
                }
            }
    ) {

        // Capture BoxWithConstraints dimensions before entering clickable's receiver scope.
        // This keeps centering tied to the actual viewport and avoids implicit-receiver ambiguity.
        val viewportWidth = maxWidth.value
        val viewportHeight = maxHeight.value

        // Слой соединений
        androidx.compose.foundation.Canvas(
            modifier = Modifier.fillMaxSize()
        ) {
            graph.edges.forEach { edge ->
                val fromPos = layout[edge.fromStepId]
                val toPos = layout[edge.toStepId]
                val fromNode = graph.nodes.firstOrNull { it.stepId == edge.fromStepId }
                if (fromPos != null && toPos != null) {
                    val sourcePortIndex = fromNode?.ports?.indexOfFirst { it.id == edge.fromPortId } ?: -1
                    val sourcePortY = if (sourcePortIndex >= 0) {
                        graphPortCenterYDp(sourcePortIndex, scale)
                    } else {
                        40f * scale
                    }
                    val nodeWidth = graphNodeWidthDp(scale)
                    val startX = (fromPos.x * scale + nodeWidth - 6f) * density + pan.x
                    val startY = (fromPos.y * scale + sourcePortY) * density + pan.y
                    val endX = toPos.x * scale * density + pan.x
                    val endY = (toPos.y + 40f) * scale * density + pan.y
                    val color = when (edge.fromPortId) {
                        "true" -> Color(0xFF34D399)
                        "false" -> Color(0xFFFF6A55)
                        else -> Color(0xFFC6F24E)
                    }
                    drawLine(
                        color = color,
                        start = Offset(startX, startY),
                        end = Offset(endX, endY),
                        strokeWidth = 1.5f
                    )
                    // Точка в конечной точке
                    drawCircle(color = color, radius = 3f, center = Offset(endX, endY))
                }
            }
        }

        // Подсказка действий остаётся видимой и объясняет, как создавать/отменять связь.
        Text(
            text = dragMessage ?: if (pendingPort == null) {
                "Связь: нажмите на порт справа у шага, затем на целевой шаг. Повторный тап по порту отменяет выбор."
            } else {
                "Выберите целевой шаг для связи. Чтобы отменить, снова нажмите выбранный порт."
            },
            color = colors.onSurface,
            fontSize = 11.sp,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(8.dp)
                .background(colors.surfaceElevated.copy(alpha = 0.96f), RoundedCornerShape(2.dp))
                .border(1.dp, colors.outlineVariant, RoundedCornerShape(2.dp))
                .padding(horizontal = 10.dp, vertical = 8.dp)
        )

        // Узлы
        graph.nodes.forEach { node ->
            val pos = layout[node.stepId] ?: NodePosition(24f, 0f)
            GraphNodeView(
                node = node,
                pos = pos,
                scale = scale,
                pan = pan,
                selected = selectedStepId == node.stepId,
                onSelect = { onStepSelected(node.stepId) },
                onPortTap = onPortTap,
                pendingPort = pendingPort,
                onMoved = { dx, dy ->
                    val saved = try {
                        val target = graphNodePositionAfterDrag(pos, dx, dy, scale, density)
                        onNodeMoved(node.stepId, target.x, target.y)
                    } catch (_: Exception) {
                        false
                    }
                    // Do not silently discard a failed persistence result. The node returns
                    // to its last committed position, and the editor explains why.
                    dragMessage = if (saved) null else "Не удалось сохранить положение узла. Изменение отменено; попробуйте ещё раз."
                    saved
                }
            )
        }

        // Phone-friendly viewport controls: zooming must not depend on a two-finger gesture.
        Row(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(8.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(colors.surfaceElevated.copy(alpha = 0.96f))
                .border(1.dp, colors.outlineVariant, RoundedCornerShape(4.dp)),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .semantics { contentDescription = "Уменьшить масштаб графа" }
                    .clickable {
                        val nextScale = (scale / 1.2f).coerceIn(0.4f, 2.5f)
                        val viewportCenter = Offset(viewportWidth * density / 2f, viewportHeight * density / 2f)
                        pan = viewportCenter - (viewportCenter - pan) * (nextScale / scale)
                        scale = nextScale
                    },
                contentAlignment = Alignment.Center
            ) {
                Text("−", color = colors.onSurface, fontSize = 22.sp)
            }
            Text(
                text = "${(scale * 100).toInt()}%",
                color = colors.onSurface,
                fontSize = 11.sp,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .semantics { contentDescription = "Увеличить масштаб графа" }
                    .clickable {
                        val nextScale = (scale * 1.2f).coerceIn(0.4f, 2.5f)
                        val viewportCenter = Offset(viewportWidth * density / 2f, viewportHeight * density / 2f)
                        pan = viewportCenter - (viewportCenter - pan) * (nextScale / scale)
                        scale = nextScale
                    },
                contentAlignment = Alignment.Center
            ) {
                Text("+", color = colors.onSurface, fontSize = 22.sp)
            }
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .semantics { contentDescription = "Центрировать граф" }
                    .clickable {
                        centerGraphPan(
                            layout = layout,
                            scale = scale,
                            viewportWidthDp = viewportWidth,
                            viewportHeightDp = viewportHeight,
                            density = density
                        )?.let { centered -> pan = Offset(centered.xPx, centered.yPx) }
                    },
                contentAlignment = Alignment.Center
            ) {
                Text("⌖", color = colors.onSurface, fontSize = 20.sp)
            }
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .semantics { contentDescription = "Сбросить масштаб графа до 100 процентов" }
                    .clickable {
                        val nextScale = 1f
                        val viewportCenter = Offset(viewportWidth * density / 2f, viewportHeight * density / 2f)
                        pan = viewportCenter - (viewportCenter - pan) * (nextScale / scale)
                        scale = nextScale
                    },
                contentAlignment = Alignment.Center
            ) {
                Text("1:1", color = colors.onSurface, fontSize = 11.sp, fontWeight = FontWeight.W600)
            }
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .semantics { contentDescription = "Центрировать граф" }
                    .clickable {
                        val positions = layout.values
                        if (positions.isNotEmpty()) {
                            val nodeWidth = graphNodeWidthDp(scale)
                            val nodeHeight = 80f * scale
                            val minX = positions.minOf { it.x * scale }
                            val minY = positions.minOf { it.y * scale }
                            val maxX = positions.maxOf { it.x * scale + nodeWidth }
                            val maxY = positions.maxOf { it.y * scale + nodeHeight }
                            val offsetX = (viewportWidth - (maxX - minX)) / 2f - minX
                            val offsetY = (viewportHeight - (maxY - minY)) / 2f - minY
                            pan = Offset(offsetX * density, offsetY * density)
                        } else {
                            pan = Offset.Zero
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Text("◎", color = colors.onSurface, fontSize = 20.sp)
            }
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .semantics { contentDescription = "Вписать весь граф в экран" }
                    .clickable {
                        val positions = layout.values
                        if (positions.isNotEmpty()) {
                            val minX = positions.minOf { it.x }
                            val minY = positions.minOf { it.y }
                            val availableWidth = (viewportWidth - 32f).coerceAtLeast(1f)
                            val availableHeight = (viewportHeight - 88f).coerceAtLeast(1f)

                            // Solve against the dimensions actually rendered by GraphNodeView.
                            // Node width is clamped at extreme zoom levels, so a simple
                            // viewport/content ratio can otherwise leave nodes clipped.
                            var low = 0.4f
                            var high = 2.5f
                            repeat(24) {
                                val candidate = (low + high) / 2f
                                val nodeWidth = graphNodeWidthDp(candidate)
                                val minLeft = positions.minOf { it.x * candidate }
                                val maxRight = positions.maxOf { it.x * candidate + nodeWidth }
                                val minTop = minY * candidate
                                val maxBottom = positions.maxOf { it.y * candidate + 80f * candidate }
                                val fits = maxRight - minLeft <= availableWidth &&
                                    maxBottom - minTop <= availableHeight
                                if (fits) low = candidate else high = candidate
                            }
                            val fittedScale = low
                            val fittedNodeWidth = graphNodeWidthDp(fittedScale)
                            val scaledMinX = positions.minOf { it.x * fittedScale }
                            val scaledMinY = minY * fittedScale
                            val scaledMaxX = positions.maxOf { it.x * fittedScale + fittedNodeWidth }
                            val scaledMaxY = positions.maxOf { it.y * fittedScale + 80f * fittedScale }
                            scale = fittedScale
                            pan = Offset(
                                x = ((viewportWidth - (scaledMaxX - scaledMinX)) / 2f - scaledMinX) * density,
                                y = ((viewportHeight - (scaledMaxY - scaledMinY)) / 2f - scaledMinY) * density
                            )
                        } else {
                            scale = 1f
                            pan = Offset.Zero
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Text("↗", color = colors.onSurface, fontSize = 20.sp)
            }
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .semantics { contentDescription = "Сбросить масштаб и положение графа" }
                    .clickable {
                        scale = 1f
                        pan = Offset.Zero
                    },
                contentAlignment = Alignment.Center
            ) {
                Text("↺", color = colors.onSurface, fontSize = 20.sp)
            }
        }
    }
}

/** Один узел графа. */
@Composable
private fun GraphNodeView(
    node: com.minis.aiautomationhub.script.GraphNode,
    pos: NodePosition,
    scale: Float,
    pan: Offset,
    selected: Boolean,
    onSelect: () -> Unit,
    onPortTap: (String, String) -> Unit,
    pendingPort: Pair<String, String>?,
    onMoved: (Float, Float) -> Boolean
) {
    val colors = hubColors()
    val density = LocalDensity.current.density
    var dragOffset by remember(node.stepId) { mutableStateOf(Offset.Zero) }
    val borderColor = if (selected) colors.plot else colors.outlineVariant
    val branchColor = when (node.branchLabel) {
        "TRUE" -> Color(0xFF34D399)
        "FALSE" -> Color(0xFFFF6A55)
        else -> colors.plot
    }

    Box(
        modifier = Modifier
            // Use offset rather than padding: padding changes layout geometry and clamps
            // negative coordinates, while edges are drawn in the graph's true coordinate
            // space. Keeping both layers on the same transform prevents node/edge drift
            // when the canvas is panned or a saved node is outside the top-left corner.
            .offset(
                x = (pos.x * scale + (pan.x + dragOffset.x) / density).dp,
                y = (pos.y * scale + (pan.y + dragOffset.y) / density).dp
            )
            .width(graphNodeWidthDp(scale).dp)
            .height((80f * scale).dp)
            .clip(RoundedCornerShape(2.dp))
            .background(colors.surfaceElevated)
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = borderColor,
                shape = RoundedCornerShape(2.dp)
            )
            .pointerInput(Unit) {
                detectTapGestures(onTap = { onSelect() })
            }
            // Restart the detector after a committed position or zoom change. The
            // drag-end closure uses both values to convert px into persisted graph dp;
            // keeping an old closure would make the second drag start from stale coords.
            .pointerInput(node.stepId, pos, scale) {
                detectDragGestures(
                    onDragEnd = {
                        val completedDrag = dragOffset
                        if (completedDrag != Offset.Zero) {
                            // Save once per completed gesture, not once per pointer delta.
                            onMoved(completedDrag.x, completedDrag.y)
                            dragOffset = Offset.Zero
                        }
                    },
                    onDragCancel = { dragOffset = Offset.Zero }
                ) { _, dragAmount ->
                    dragOffset += dragAmount
                }
            }
    ) {
        // Заголовок узла
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = if (node.isBranchChild) 10.dp else 8.dp, end = 8.dp, top = 8.dp, bottom = 8.dp)
        ) {
            if (node.branchLabel != null) {
                Text(
                    text = node.branchLabel,
                    color = branchColor,
                    fontSize = 8.sp,
                    fontWeight = FontWeight.W700,
                    modifier = Modifier.padding(bottom = 2.dp)
                )
            }
            Text(
                text = node.label,
                color = colors.onSurface,
                fontSize = (12f * scale).coerceIn(10f, 16f).sp,
                maxLines = 2,
                fontWeight = if (selected) FontWeight.W600 else FontWeight.W500
            )
        }

        // Порты выхода (справа)
        node.ports.forEachIndexed { index, port ->
            val portY = 16f + index * 24f
            val isPending = pendingPort?.first == node.stepId && pendingPort.second == port.id
            Box(
                modifier = Modifier
                    // The hit target is centered on the port. offset supports negative
                    // coordinates; padding rejects negative values at common zoom levels.
                    .offset(
                        x = (graphNodeWidthDp(scale) - 30f).dp,
                        y = graphPortTopOffsetDp(index, scale).dp
                    )
                    .size(48.dp)
                    .semantics { contentDescription = "Выход ${port.id} узла ${node.label}" }
                    .clickable { onPortTap(node.stepId, port.id) },
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(
                            when (port.id) {
                                "true" -> Color(0xFF34D399)
                                "false" -> Color(0xFFFF6A55)
                                else -> colors.plot
                            }
                        )
                        .border(
                            width = if (isPending) 2.dp else 0.dp,
                            color = if (isPending) colors.plot else Color.Transparent,
                            shape = RoundedCornerShape(6.dp)
                        )
                )
            }
        }

        // Индикатор выделения
        if (selected) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(2.dp)
                    .border(1.dp, colors.plot.copy(alpha = 0.4f), RoundedCornerShape(2.dp))
            )
        }
    }
}