package com.minis.aiautomationhub.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.minis.aiautomationhub.script.GraphEdge
import com.minis.aiautomationhub.ui.hubColors
import com.minis.aiautomationhub.ui.hubTypography
import com.minis.aiautomationhub.script.GraphModel
import com.minis.aiautomationhub.script.NodePosition
import com.minis.aiautomationhub.script.ScriptDefinition
import com.minis.aiautomationhub.script.ScriptStep

/**
 * Визуальный редактор графа сценария.
 *
 * - Перемещение узлов: перетаскивание (drag)
 * - Масштаб и панорамирование: жесты transformable
 * - Порты Condition: отдельные выходы TRUE / FALSE
 * - Позиции узлов хранятся в [ScriptDefinition.layout] (NodePosition в dp)
 *
 * Позиции из сохранённого layout являются источником истины; соединения
 * рисуются в той же системе dp, что и узлы, с плавными кривыми.
 */
@Composable
fun GraphEditor(
    script: ScriptDefinition,
    graph: GraphModel,
    selectedStepId: String?,
    onStepSelected: (String) -> Unit,
    onNodeMoved: (String, Float, Float) -> Unit,
    onPortTap: (stepId: String, portId: String) -> Unit = { _, _ -> },
    pendingPort: Pair<String, String>? = null,
    modifier: Modifier = Modifier
) {
    val colors = hubColors()
    val density = LocalDensity.current.density

    // Масштаб и смещение рабочей области
    var scale by remember { mutableStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }

    // Автоматическая раскладка по умолчанию, если layout пуст
    val layout = remember(script.id, script.layout, script.steps) {
        val map = mutableMapOf<String, NodePosition>()

        // Lay out every nested node, not only direct Condition children. Without this,
        // nodes inside confirmation/loop/foreach blocks fall back to (24, 0) and overlap.
        var place: (ScriptStep, Float, Float) -> Float = { _, _, y -> y + 80f }

        fun placeSequence(steps: List<ScriptStep>, x: Float, startY: Float): Float {
            var cursor = startY
            steps.forEach { step ->
                cursor = place(step, x, cursor) + 16f
            }
            return if (steps.isEmpty()) startY else cursor - 16f
        }

        place = { step, x, y ->
            map[step.id] = NodePosition(x = x, y = y)
            when (step) {
                is ScriptStep.Condition -> maxOf(
                    y + 80f,
                    placeSequence(step.onTrue, x + 236f, y + 96f),
                    placeSequence(step.onFalse, x, y + 96f)
                )
                is ScriptStep.UserConfirmation -> maxOf(
                    y + 80f,
                    placeSequence(step.onConfirm, x + 236f, y + 96f),
                    placeSequence(step.onCancel, x, y + 96f)
                )
                is ScriptStep.Loop -> maxOf(
                    y + 80f,
                    placeSequence(step.body, x + 236f, y + 96f)
                )
                is ScriptStep.Foreach -> maxOf(
                    y + 80f,
                    placeSequence(step.body, x + 236f, y + 96f)
                )
                else -> y + 80f
            }
        }

        var rootY = 24f
        script.steps.forEach { step ->
            rootY = place(step, 24f, rootY) + 48f
        }
        // Saved coordinates override generated defaults, including after reopening.
        map.putAll(script.layout ?: emptyMap())
        map
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background)
            .pointerInput(Unit) {
                detectTransformGestures(
                    onGesture = { _, gesturePan, gestureZoom, _ ->
                        scale = (scale * gestureZoom).coerceIn(0.4f, 2.5f)
                        pan = pan + gesturePan
                    }
                )
            }
    ) {
        // Слой соединений
        androidx.compose.foundation.Canvas(
            modifier = Modifier.fillMaxSize()
        ) {
            // Lightweight technical dot grid; no blur or continuous animation.
            val gridStep = 28f * density * scale.coerceAtLeast(0.7f)
            var gridX = pan.x % gridStep
            while (gridX < size.width) {
                var gridY = pan.y % gridStep
                while (gridY < size.height) {
                    drawCircle(
                        color = colors.outlineVariant.copy(alpha = 0.22f),
                        radius = 1.05f * density,
                        center = Offset(gridX, gridY)
                    )
                    gridY += gridStep
                }
                gridX += gridStep
            }

            graph.edges.forEach { edge ->
                val fromPos = layout[edge.fromStepId]
                val toPos = layout[edge.toStepId]
                if (fromPos != null && toPos != null) {
                    // Convert dp coordinates to canvas pixels and use the same pan
                    // transform as the node modifiers, so wires stay attached.
                    val nodeWidthDp = (200f * scale).coerceIn(120f, 320f)
                    // Node positions are stored in dp; pan is in pixels and zoom scales positions.
                    val startX = fromPos.x * scale * density + pan.x + nodeWidthDp * density
                    val startY = fromPos.y * scale * density + pan.y + 40f * density
                    val endX = toPos.x * scale * density + pan.x
                    val endY = toPos.y * scale * density + pan.y + 40f * density
                    val color = when (edge.fromPortId) {
                        "true" -> Color(0xFF34D399)
                        "false" -> Color(0xFFFF6A55)
                        else -> Color(0xFFC6F24E)
                    }
                    val curve = Path().apply {
                        moveTo(startX, startY)
                        val bend = ((endX - startX) * 0.45f).coerceAtLeast(36f * density)
                        cubicTo(startX + bend, startY, endX - bend, endY, endX, endY)
                    }
                    // Two-pass restrained glow without expensive blur effects.
                    drawPath(path = curve, color = color.copy(alpha = 0.16f), style = Stroke(width = 7f * density))
                    drawPath(path = curve, color = color, style = Stroke(width = 2f * density))
                    drawCircle(color = color.copy(alpha = 0.28f), radius = 7f * density, center = Offset(endX, endY))
                    drawCircle(color = color, radius = 3.2f * density, center = Offset(endX, endY))
                }
            }
        }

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
                    onNodeMoved(node.stepId, pos.x + dx / density / scale, pos.y + dy / density / scale)
                }
            )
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
    onMoved: (Float, Float) -> Unit
) {
    val colors = hubColors()
    val density = LocalDensity.current.density
    val nodeWidth = (200f * scale).coerceIn(120f, 320f)
    val borderColor = if (selected) colors.plot else colors.outlineVariant
    val typeColor = when (node.step) {
        is ScriptStep.Condition -> Color(0xFFB18CFF)       // decision / branching
        is ScriptStep.BrowserAction, is ScriptStep.OpenUrl -> Color(0xFF54D9F5) // browser
        is ScriptStep.HttpRequest -> Color(0xFF6CA8FF)     // network / API
        is ScriptStep.Delay, is ScriptStep.Loop, is ScriptStep.Foreach -> Color(0xFFFFC857) // timing / loops
        is ScriptStep.XPublishText -> Color(0xFFFF8DB3)    // social
        is ScriptStep.AndroidAppAction, is ScriptStep.LaunchApp -> Color(0xFF7CE7A6) // device
        else -> colors.plot
    }
    val branchColor = when (node.branchLabel) {
        "TRUE" -> Color(0xFF34D399)
        "FALSE" -> Color(0xFFFF6A55)
        else -> typeColor
    }

    Box(
        modifier = Modifier
            .offset(
                x = (pos.x * scale + pan.x / density).dp,
                y = (pos.y * scale + pan.y / density).dp
            )
            .width(nodeWidth.dp)
            .height(80.dp)
            .shadow(
                elevation = if (selected) 12.dp else 4.dp,
                shape = RoundedCornerShape(14.dp),
                ambientColor = branchColor.copy(alpha = 0.24f),
                spotColor = branchColor.copy(alpha = 0.32f)
            )
            .clip(RoundedCornerShape(14.dp))
            .background(
                Brush.linearGradient(
                    colors = listOf(colors.surfaceElevated, colors.surface, colors.surfaceElevated)
                )
            )
            .border(
                width = if (selected) 1.8.dp else 1.dp,
                color = if (selected) branchColor else borderColor,
                shape = RoundedCornerShape(14.dp)
            )
            .pointerInput(Unit) {
                detectTapGestures(onTap = { onSelect() })
            }
            .pointerInput(Unit) {
                detectDragGestures { _, dragAmount -> onMoved(dragAmount.x, dragAmount.y) }
            }
    ) {
        // Category accent rail adds identity without visually heavy decoration.
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .width(3.dp)
                .height(80.dp)
                .background(branchColor.copy(alpha = if (selected) 1f else 0.72f))
        )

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
            val portY = 8 + index * 48
            val isPending = pendingPort?.first == node.stepId && pendingPort.second == port.id
            Box(
                modifier = Modifier
                    .padding(start = (nodeWidth - 24f).dp, top = (portY - 18).dp)
                    .size(48.dp)
                    .clickable(
                        onClickLabel = "Порт " + port.label.ifBlank { "следующий шаг" }
                    ) { onPortTap(node.stepId, port.id) },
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