package com.minis.aiautomationhub.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material.Button
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.minis.aiautomationhub.script.ScriptStep
import com.minis.aiautomationhub.script.WorkflowGraphBuilder
import com.minis.aiautomationhub.script.WorkflowGraphOps

/**
 * Графовый вид редактора: узлы в порядке выполнения (DFS), отступ по глубине,
 * линии-соединения с подписями веток («да/нет», «итерация», «элемент»).
 * Действия с узлом: редактировать, дублировать, вверх/вниз, удалить.
 * Валидация графа показывается сверху.
 */
@Composable
fun GraphEditorView(
    steps: List<ScriptStep>,
    onChange: (List<ScriptStep>) -> Unit
) {
    val graph = WorkflowGraphBuilder.build(steps)
    val validationErrors = WorkflowGraphBuilder.validate(
        com.minis.aiautomationhub.script.ScriptDefinition("tmp", "tmp", 1, steps)
    )
    var editingNodeId by remember { mutableStateOf<String?>(null) }

    Column(modifier = Modifier.fillMaxWidth()) {
        if (validationErrors.isNotEmpty()) {
            Column(
                modifier = Modifier.fillMaxWidth()
                    .background(LocalHubColors.current.bannerBackground)
                    .padding(10.dp)
            ) {
                BasicText(text = "Ошибки графа:", style = TextStyle(fontSize = 13.sp, color = LocalHubColors.current.error))
                validationErrors.forEach { e ->
                    BasicText(text = "• $e", style = TextStyle(fontSize = 12.sp, color = LocalHubColors.current.onSurfaceVariant))
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
        }

        Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
            graph.nodes.forEach { node ->
                val incoming = graph.edges.firstOrNull { it.to == node.id }
                GraphNodeRow(
                    nodeId = node.id,
                    label = renderStep(node.step),
                    depth = node.depth,
                    edgeLabel = incoming?.label,
                    onEdit = { editingNodeId = node.id },
                    onDuplicate = {
                        WorkflowGraphOps.duplicateNode(steps, node.id)?.let(onChange)
                    },
                    onMoveUp = {
                        WorkflowGraphOps.moveNode(steps, node.id, -1)?.let(onChange)
                    },
                    onMoveDown = {
                        WorkflowGraphOps.moveNode(steps, node.id, 1)?.let(onChange)
                    },
                    onDelete = {
                        WorkflowGraphOps.removeNode(steps, node.id)?.let(onChange)
                    }
                )
            }
        }

        if (editingNodeId != null) {
            val node = WorkflowGraphOps.findNode(steps, editingNodeId!!)
            if (node != null) {
                StepEditDialog(
                    step = node,
                    onSave = { newStep ->
                        WorkflowGraphOps.replaceNode(steps, editingNodeId!!, newStep)?.let(onChange)
                        editingNodeId = null
                    },
                    onCancel = { editingNodeId = null }
                )
            }
        }
    }
}

@Composable
private fun GraphNodeRow(
    nodeId: String,
    label: String,
    depth: Int,
    edgeLabel: String?,
    onEdit: () -> Unit,
    onDuplicate: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onDelete: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = (depth * 20).dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // линия соединения + подпись ветки
        if (depth > 0 || edgeLabel != null) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(34.dp)) {
                if (edgeLabel != null) {
                    BasicText(text = edgeLabel, style = TextStyle(fontSize = 10.sp, color = LocalHubColors.current.primary))
                }
                Box(
                    modifier = Modifier
                        .width(2.dp)
                        .height(if (edgeLabel != null) 8.dp else 22.dp)
                        .background(LocalHubColors.current.divider)
                )
            }
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .background(LocalHubColors.current.card)
                .clip(RoundedCornerShape(8.dp))
                .padding(8.dp)
        ) {
            BasicText(
                text = label,
                style = TextStyle(fontSize = 14.sp, color = LocalHubColors.current.onSurface),
                maxLines = 2
            )
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Button(onClick = onEdit) { Text("✎", style = TextStyle(fontSize = 12.sp)) }
                Button(onClick = onDuplicate) { Text("⧉", style = TextStyle(fontSize = 12.sp)) }
                Button(onClick = onMoveUp) { Text("↑", style = TextStyle(fontSize = 12.sp)) }
                Button(onClick = onMoveDown) { Text("↓", style = TextStyle(fontSize = 12.sp)) }
                Button(onClick = onDelete) { Text("✕", style = TextStyle(fontSize = 12.sp)) }
            }
        }
    }
}
