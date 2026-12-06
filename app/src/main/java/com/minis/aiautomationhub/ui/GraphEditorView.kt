package com.minis.aiautomationhub.ui

import androidx.compose.runtime.saveable.rememberSaveable

import androidx.compose.material.icons.filled.*

import androidx.compose.ui.text.font.FontWeight

import androidx.compose.ui.graphics.vector.ImageVector

import androidx.compose.foundation.layout.*

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material.Button
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Redo
import androidx.compose.material.icons.filled.Undo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.minis.aiautomationhub.script.EditHistory
import com.minis.aiautomationhub.script.NodePos
import com.minis.aiautomationhub.script.ScriptDefinition
import com.minis.aiautomationhub.script.ScriptStep
import com.minis.aiautomationhub.script.StepFactory
import com.minis.aiautomationhub.script.WorkflowGraphBuilder
import com.minis.aiautomationhub.script.WorkflowGraphOps
import kotlin.math.roundToInt

private const val NODE_W = 220f
private const val NODE_H = 64f

/**
 * Канвас графового редактора: узлы с позициями, панорамирование/масштабирование,
 * перетаскивание узлов касанием, соединения между узлами, undo/redo,
 * подсветка выполняемого узла, валидация графа.
 *
 * Позиции хранятся в ScriptDefinition.layout — единая каноническая модель
 * с пошаговым списком (переключение режимов не теряет расположение).
 */
@Composable
fun GraphEditorView(
    script: ScriptDefinition,
    onScriptChange: (ScriptDefinition) -> Unit,
    runningStepIndex: Int? = null
) {
    val steps = script.steps
    val graph = WorkflowGraphBuilder.build(steps)
    val validationErrors = WorkflowGraphBuilder.validate(script)

    val history = remember(script.id) { EditHistory(script) }
    var selectedNodeId by remember { mutableStateOf<String?>(null) }
    var showEdit by remember { mutableStateOf(false) }
    var showAdd by remember { mutableStateOf(false) }

    // Авто-раскладка при отсутствии позиций
    val layout = remember(script.layout, graph.nodes.size) {
        if (script.layout.isNotEmpty()) script.layout
        else {
            val auto = mutableMapOf<String, NodePos>()
            graph.nodes.forEachIndexed { i, node ->
                auto[node.id] = NodePos(40f + node.depth * 60f, 40f + i * 90f)
            }
            auto
        }
    }

    fun commit(next: ScriptDefinition) {
        history.push(next)
        onScriptChange(next)
    }

    fun applySteps(newSteps: List<ScriptStep>) = commit(script.copy(steps = newSteps))

    fun applyLayout(newLayout: Map<String, NodePos>) = commit(script.copy(layout = newLayout))

    var scale by remember { mutableStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    val transformState = rememberTransformableState { zoomChange, panChange, _ ->
        scale = (scale * zoomChange).coerceIn(0.3f, 3f)
        pan = pan + panChange
    }
    val textMeasurer = rememberTextMeasurer()

    Column(modifier = Modifier.fillMaxSize()) {
        if (validationErrors.isNotEmpty()) {
            Column(
                modifier = Modifier.fillMaxWidth()
                    .background(LocalHubColors.current.bannerBackground)
                    .padding(8.dp)
            ) {
                validationErrors.forEach { e ->
                    BasicText(text = "• $e", style = TextStyle(fontSize = 12.sp, color = LocalHubColors.current.error))
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Button(onClick = { history.undo()?.let { onScriptChange(it) } }, enabled = history.canUndo) {
                Icon(imageVector = Icons.Default.Undo, contentDescription = "Отменить", modifier = Modifier.size(20.dp))
            }
            Button(onClick = { history.redo()?.let { onScriptChange(it) } }, enabled = history.canRedo) {
                Icon(imageVector = Icons.Default.Redo, contentDescription = "Повторить", modifier = Modifier.size(20.dp))
            }
            Button(onClick = { scale = (scale * 1.2f).coerceAtMost(3f) }) { Text("+", style = TextStyle(fontSize = 12.sp)) }
            Button(onClick = { scale = (scale / 1.2f).coerceAtLeast(0.3f) }) { Text("−", style = TextStyle(fontSize = 12.sp)) }
            Button(onClick = { showAdd = true }) { Text("+ Узел", style = TextStyle(fontSize = 12.sp)) }
            if (selectedNodeId != null) {
                Button(onClick = { WorkflowGraphOps.removeNode(steps, selectedNodeId!!)?.let { applySteps(it) }; selectedNodeId = null }) {
                    Icon(imageVector = Icons.Default.Close, contentDescription = "Удалить", modifier = Modifier.size(20.dp))
                }
                Button(onClick = { WorkflowGraphOps.duplicateNode(steps, selectedNodeId!!)?.let { applySteps(it) } }) {
                    Icon(imageVector = Icons.Default.ContentCopy, contentDescription = "Дублировать", modifier = Modifier.size(20.dp))
                }
                Button(onClick = { showEdit = true }) {
                    Icon(imageVector = Icons.Default.Edit, contentDescription = "Редактировать", modifier = Modifier.size(20.dp))
                }
            }
        }
        if (showAdd) {
            Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                StepFactory.AVAILABLE_TYPES.forEach { (type, label) ->
                    Button(onClick = { applySteps(steps + StepFactory.create(type)); showAdd = false }) {
                        Text(text = "+ $label", style = TextStyle(fontSize = 12.sp), maxLines = 1)
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(4.dp))

        val edgeColor = LocalHubColors.current.primary
        val edgeLabelSize = 11.sp
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .background(LocalHubColors.current.codeBackground)
                .transformable(transformState)
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val s = scale
                for (edge in graph.edges) {
                    val from = layout[edge.from] ?: continue
                    val to = layout[edge.to] ?: continue
                    val p1 = Offset((from.x + NODE_W / 2) * s + pan.x, (from.y + NODE_H) * s + pan.y)
                    val p2 = Offset((to.x + NODE_W / 2) * s + pan.x, to.y * s + pan.y)
                    val path = Path().apply {
                        moveTo(p1.x, p1.y)
                        cubicTo(p1.x, (p1.y + p2.y) / 2, p2.x, (p1.y + p2.y) / 2, p2.x, p2.y)
                    }
                    val color = if (edge.label != null) edgeColor else Color.Gray
                    drawPath(path, color = color, style = Stroke(width = 2f * s))
                    if (edge.label != null) {
                        val measured = textMeasurer.measure(edge.label, TextStyle(fontSize = edgeLabelSize * s))
                        drawText(measured, topLeft = Offset((p1.x + p2.x) / 2 + 6, (p1.y + p2.y) / 2 - 10))
                    }
                }
            }
            graph.nodes.forEach { node ->
                val pos = layout[node.id] ?: NodePos(40f + node.depth * 60f, 40f)
                val isRunning = runningStepIndex != null && node.id.startsWith("$runningStepIndex")
                NodeBox(
                    nodeId = node.id,
                    label = renderStep(node.step),
                    pos = pos,
                    scale = scale,
                    pan = pan,
                    selected = selectedNodeId == node.id,
                    running = isRunning,
                    onTap = { selectedNodeId = node.id },
                    onDragEnd = { newPos -> applyLayout(layout.toMutableMap().apply { put(node.id, newPos) }) }
                )
            }
        }

        if (showEdit && selectedNodeId != null) {
            val node = WorkflowGraphOps.findNode(steps, selectedNodeId!!)
            if (node != null) {
                StepEditDialog(
                    step = node,
                    onSave = { newStep ->
                        WorkflowGraphOps.replaceNode(steps, selectedNodeId!!, newStep)?.let { applySteps(it) }
                        showEdit = false
                    },
                    onCancel = { showEdit = false }
                )
            }
        }
    }
}

@Composable
private fun NodeBox(
    nodeId: String,
    label: String,
    pos: NodePos,
    scale: Float,
    pan: Offset,
    selected: Boolean,
    running: Boolean,
    onTap: () -> Unit,
    onDragEnd: (NodePos) -> Unit
) {
    var dragDelta by remember { mutableStateOf(Offset.Zero) }
    var moved by remember { mutableStateOf(false) }
    val x = ((pos.x + dragDelta.x / scale) * scale + pan.x).roundToInt()
    val y = ((pos.y + dragDelta.y / scale) * scale + pan.y).roundToInt()
    Box(
        modifier = Modifier
            .offset { IntOffset(x, y) }
            .size((NODE_W * scale).dp, (NODE_H * scale).dp)
            .background(
                when {
                    running -> LocalHubColors.current.activeStatus
                    selected -> LocalHubColors.current.primary
                    else -> LocalHubColors.current.card
                },
                RoundedCornerShape(8.dp)
            )
            .clip(RoundedCornerShape(8.dp))
            .pointerInput(nodeId) {
                detectDragGestures(
                    onDragStart = { moved = false },
                    onDragEnd = {
                        if (moved) {
                            onDragEnd(NodePos(pos.x + dragDelta.x / scale, pos.y + dragDelta.y / scale))
                        } else {
                            onTap()
                        }
                        dragDelta = Offset.Zero
                        moved = false
                    }
                ) { change, dragAmount ->
                    change.consume()
                    moved = true
                    dragDelta += dragAmount
                }
            }
            .padding(6.dp)
    ) {
        BasicText(
            text = label,
            style = TextStyle(
                fontSize = (12 * scale).sp,
                color = if (selected || running) LocalHubColors.current.onPrimary else LocalHubColors.current.onSurface
            ),
            maxLines = 2
        )
    }
}
