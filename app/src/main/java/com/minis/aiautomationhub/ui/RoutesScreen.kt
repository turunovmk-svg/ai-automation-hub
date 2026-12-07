package com.minis.aiautomationhub.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.minis.aiautomationhub.script.GraphModel
import com.minis.aiautomationhub.script.NodePosition
import com.minis.aiautomationhub.script.ScriptDefinition
import com.minis.aiautomationhub.script.ScriptGraphBuilder
import com.minis.aiautomationhub.script.ScriptGraphValidator
import com.minis.aiautomationhub.script.ScriptRepository
import com.minis.aiautomationhub.script.ScriptStep
import com.minis.aiautomationhub.script.ScriptTransfer
import com.minis.aiautomationhub.script.ScriptValue
import com.minis.aiautomationhub.script.ValidationIssue

private enum class EditorMode { Graph, List }

@Composable
fun RoutesScreen(
    context: Context,
    initialScript: ScriptDefinition? = null,
    onScriptClick: (ScriptDefinition) -> Unit = {},
    onCreateScript: () -> Unit = {},
    onSaveRoute: () -> Unit = {},
    onAddStep: () -> Unit = {},
    onRunScript: (ScriptDefinition) -> Unit = {},
) {
    val colors = hubColors()
    val typography = hubTypography()
    val repository = ScriptRepository.getInstance(context)

    val scripts by remember { mutableStateOf(repository.getScripts()) }

    var editing by remember { mutableStateOf(initialScript ?: scripts.firstOrNull()) }
    var mode by remember { mutableStateOf(EditorMode.Graph) }
    var selectedStepId by remember { mutableStateOf<String?>(null) }
    var layout by remember { mutableStateOf(editing?.layout ?: emptyMap()) }
    var validationMessage by remember { mutableStateOf<String?>(null) }

    val graph: GraphModel? = remember(editing) {
        editing?.let { ScriptGraphBuilder.build(it) }
    }
    val issues: List<ValidationIssue> = remember(editing) {
        editing?.let { ScriptGraphValidator.validate(it) } ?: emptyList()
    }

    fun persist(updated: ScriptDefinition) {
        editing = updated
        repository.saveScript(updated, overwrite = true)
    }

    fun addStepOfType(type: String) {
        val current = editing ?: return
        val newStep: ScriptStep = when (type) {
            "delay" -> ScriptStep.Delay(1000L)
            "notification" -> ScriptStep.Notification("Уведомление", "Текст уведомления")
            "http" -> ScriptStep.HttpRequest(method = "GET", url = "https://example.com")
            "condition" -> ScriptStep.Condition(
                left = ScriptValue.Str("{{value}}"),
                operator = ">=",
                right = ScriptValue.Num(30.0),
                onTrue = listOf(ScriptStep.Notification("Результат", "Порог пройден")),
                onFalse = listOf(ScriptStep.Notification("Результат", "Порог не пройден"))
            )
            "log" -> ScriptStep.Log("Сообщение в журнал")
            "variable" -> ScriptStep.SetVariable("myVar", ScriptValue.Str("0"))
            else -> return
        }
        persist(current.copy(steps = current.steps + newStep, version = current.version + 1))
    }

    fun deleteStep(stepId: String) {
        val current = editing ?: return
        persist(
            current.copy(
                steps = current.steps.filterNot { it.id == stepId },
                connections = current.connections.filterNot { it.key == stepId || it.value.contains(stepId) },
                version = current.version + 1
            )
        )
        if (selectedStepId == stepId) selectedStepId = null
    }

    fun moveStep(index: Int, direction: Int) {
        val current = editing ?: return
        val steps = current.steps.toMutableList()
        val target = index + direction
        if (target in steps.indices) {
            steps.add(target, steps.removeAt(index))
            persist(current.copy(steps = steps.toList(), version = current.version + 1))
        }
    }

    Column(modifier = Modifier
        .fillMaxSize()
        .background(colors.background)) {
        commonStatusBar()

        // Полотно
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(start = 22.dp, end = 20.dp)
        ) {
            // Мастхед + переключатель режима
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Column {
                    commonMarginalia("ЛИСТ 014 · МАРШРУТЫ · HUB/07")
                    Text(
                        text = "МАРШРУТЫ",
                        style = typography.displayLarge,
                        color = colors.onSurface
                    )
                    Text(
                        text = editing?.name ?: "НЕТ АКТИВНОГО СЦЕНАРИЯ",
                        style = typography.monoMedium,
                        color = colors.onSurfaceVariant
                    )
                }
                Row {
                    ModeButton(mode = EditorMode.Graph, current = mode, label = "СХЕМА") {
                        mode = EditorMode.Graph
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    ModeButton(mode = EditorMode.List, current = mode, label = "СПИС") {
                        mode = EditorMode.List
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Сообщения валидации и сохранения
            validationMessage?.let { msg ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp)
                        .background(
                            if (msg.startsWith("Ошибка")) colors.error.copy(alpha = 0.12f) else colors.plot.copy(alpha = 0.12f),
                            RoundedCornerShape(2.dp)
                        )
                        .padding(10.dp)
                ) {
                    Text(
                        text = msg,
                        style = typography.monoSmall,
                        color = if (msg.startsWith("Ошибка")) colors.error else colors.plot
                    )
                }
            }

            if (editing == null) {
                // Пустое состояние — нет сценариев
                commonEmptyState(
                    title = "Нет сценариев",
                    subtitle = "Создайте новый сценарий, чтобы начать редактирование."
                )
                Spacer(modifier = Modifier.height(12.dp))
                Button(
                    onClick = onCreateScript,
                    modifier = Modifier.fillMaxWidth().height(HubComponent.buttonHeight),
                    colors = ButtonDefaults.buttonColors(containerColor = colors.plot, contentColor = colors.plotInverse),
                    shape = HubShape.none
                ) {
                    Text("СОЗДАТЬ СЦЕНАРИЙ", style = typography.monoMedium, color = colors.plotInverse)
                }
            } else {
                // Переключатель сценариев (если их несколько)
                if (scripts.size > 1) {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(72.dp)
                            .padding(bottom = 8.dp)
                    ) {
                        itemsIndexed(scripts) { _, script ->
                            Text(
                                text = if (script.id == editing?.id) "▸ ${script.name}" else script.name,
                                style = typography.monoSmall,
                                color = if (script.id == editing?.id) colors.plot else colors.onSurfaceVariant,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { editing = script; selectedStepId = null }
                                    .padding(vertical = 6.dp)
                            )
                        }
                    }
                }

                when (mode) {
                    EditorMode.Graph -> {
                        if (graph != null) {
                            GraphEditor(
                                script = editing!!,
                                graph = graph,
                                selectedStepId = selectedStepId,
                                onStepSelected = { selectedStepId = it },
                                onNodeMoved = { stepId, x, y ->
                                    val updatedLayout = layout + (stepId to NodePosition(x, y))
                                    layout = updatedLayout
                                    editing?.let {
                                        persist(it.copy(layout = updatedLayout))
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                                    .background(colors.surface, RoundedCornerShape(2.dp))
                            )
                        }
                    }
                    EditorMode.List -> {
                        LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f)) {
                            itemsIndexed(editing!!.steps) { index, step ->
                                StepListRow(
                                    index = index + 1,
                                    step = step,
                                    selected = selectedStepId == step.id,
                                    onClick = { selectedStepId = step.id },
                                    onMoveUp = { moveStep(index, -1) },
                                    onMoveDown = { moveStep(index, 1) },
                                    onDelete = { deleteStep(step.id) }
                                )
                            }
                        }
                    }
                }

                // Валидация
                if (issues.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp)
                    ) {
                        issues.take(5).forEach { issue ->
                            Text(
                                text = "${if (issue.severity.name == "ERROR") "✗" else "⚠"} ${issue.message}",
                                style = typography.monoSmall,
                                color = if (issue.severity.name == "ERROR") colors.error else colors.warning,
                                modifier = Modifier.padding(vertical = 2.dp)
                            )
                        }
                    }
                }

                // Добавление шагов
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    AddStepButton("ЗАДЕРЖКА") { addStepOfType("delay") }
                    AddStepButton("УВЕД") { addStepOfType("notification") }
                    AddStepButton("HTTP") { addStepOfType("http") }
                    AddStepButton("УСЛОВИЕ") { addStepOfType("condition") }
                }

                // Экспорт / Импорт через буфер обмена
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            val scripts = repository.getScripts()
                            if (scripts.isEmpty()) {
                                validationMessage = "Ошибка: нет сценариев для экспорта"
                            } else {
                                val json = ScriptTransfer.export(scripts)
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                clipboard.setPrimaryClip(
                                    android.content.ClipData.newPlainText("AI Automation Hub сценарии", json)
                                )
                                validationMessage = "Экспортировано сценариев: ${scripts.size}"
                            }
                        },
                        modifier = Modifier.weight(1f).height(HubComponent.ghostButtonHeight),
                        colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent),
                        shape = HubShape.none
                    ) {
                        Text("ЭКСПОРТ →", style = typography.monoMedium, color = colors.onSurface)
                    }
                    Button(
                        onClick = {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                            val clip = clipboard.primaryClip
                            val json = clip?.getItemAt(0)?.text?.toString()
                            if (json.isNullOrBlank()) {
                                validationMessage = "Ошибка: буфер обмена пуст"
                            } else {
                                try {
                                    val imported = ScriptTransfer.parse(json)
                                    imported.forEach { repository.saveScript(it, overwrite = true) }
                                    validationMessage = "Импортировано сценариев: ${imported.size}"
                                } catch (e: Exception) {
                                    validationMessage = "Ошибка импорта: ${e.message}"
                                }
                            }
                        },
                        modifier = Modifier.weight(1f).height(HubComponent.ghostButtonHeight),
                        colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent),
                        shape = HubShape.none
                    ) {
                        Text("← ИМПОРТ", style = typography.monoMedium, color = colors.onSurface)
                    }
                }

                // Запуск сценария
                Button(
                    onClick = { editing?.let { onRunScript(it) } },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(HubComponent.buttonHeight)
                        .padding(top = 8.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = colors.plot, contentColor = colors.plotInverse),
                    shape = HubShape.none
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null, tint = colors.plotInverse)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("ЗАПУСТИТЬ СЦЕНАРИЙ", style = typography.monoMedium, color = colors.plotInverse)
                }

                // Сохранение
                Button(
                    onClick = {
                        val errors = issues.filter { it.severity.name == "ERROR" }
                        if (errors.isNotEmpty()) {
                            validationMessage = "Ошибка: сценарий не сохранён (${errors.size} критических проблем)"
                        } else {
                            editing?.let { repository.saveScript(it.copy(layout = layout), overwrite = true) }
                            validationMessage = "Сценарий сохранён"
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(HubComponent.buttonHeight),
                    colors = ButtonDefaults.buttonColors(containerColor = colors.plot, contentColor = colors.plotInverse),
                    shape = HubShape.none
                ) {
                    Icon(Icons.Default.Save, contentDescription = null, tint = colors.plotInverse)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("СОХРАНИТЬ МАРШРУТ", style = typography.monoMedium, color = colors.plotInverse)
                }
            }
        }

        commonDock(
            items = listOf(
                DockItem(icon = commonIcons.dockPulse, label = "Пульс", active = false),
                DockItem(icon = commonIcons.dockRoutes, label = "Маршруты", active = true),
                DockItem(icon = commonIcons.dockJournal, label = "Журнал", active = false),
                DockItem(icon = commonIcons.dockIntegrations, label = "Интеграции", active = false),
                DockItem(icon = commonIcons.dockSettings, label = "Настройки", active = false)
            )
        )
    }
}

/** Кнопка переключения режима редактора. */
@Composable
private fun ModeButton(
    mode: EditorMode,
    current: EditorMode,
    label: String,
    onClick: () -> Unit
) {
    val colors = hubColors()
    val typography = hubTypography()
    val active = mode == current
    Box(
        modifier = Modifier
            .background(
                if (active) colors.plot else colors.surfaceElevated,
                RoundedCornerShape(2.dp)
            )
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Text(
            text = label,
            style = typography.monoSmall,
            color = if (active) colors.plotInverse else colors.onSurfaceVariant,
            fontWeight = FontWeight.W700
        )
    }
}

/** Кнопка добавления шага определённого типа. */
@Composable
private fun AddStepButton(label: String, onClick: () -> Unit) {
    val colors = hubColors()
    val typography = hubTypography()
    Box(
        modifier = Modifier
            .background(colors.surfaceElevated, RoundedCornerShape(2.dp))
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        Text(text = label, style = typography.monoSmall, color = colors.onSurface)
    }
}

/** Строка списка шагов. */
@Composable
private fun StepListRow(
    index: Int,
    step: ScriptStep,
    selected: Boolean,
    onClick: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onDelete: () -> Unit
) {
    val colors = hubColors()
    val typography = hubTypography()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .width(2.dp)
                .height(40.dp)
                .background(if (selected) colors.plot else colors.outlineVariant)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = "$index",
            style = typography.monoSmall,
            color = colors.onSurfaceVariant
        )
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stepLabel(step),
                style = typography.bodyLarge,
                color = colors.onSurface,
                maxLines = 1
            )
        }
        Text("↑", color = colors.onSurfaceVariant, modifier = Modifier.clickable { onMoveUp() }.padding(4.dp))
        Text("↓", color = colors.onSurfaceVariant, modifier = Modifier.clickable { onMoveDown() }.padding(4.dp))
        IconButton(onClick = onDelete) {
            Icon(Icons.Default.Delete, contentDescription = "Удалить шаг", tint = colors.error)
        }
    }
}

/** Короткая подпись шага для списка. */
private fun stepLabel(step: ScriptStep): String = when (step) {
    is ScriptStep.SetVariable -> "Переменная: ${step.name}"
    is ScriptStep.Notification -> "Уведомление: ${step.title}"
    is ScriptStep.Delay -> "Задержка ${step.ms} мс"
    is ScriptStep.Condition -> "Условие (TRUE/FALSE)"
    is ScriptStep.Foreach -> "Цикл: ${step.collectionVariable}"
    is ScriptStep.HttpRequest -> "${step.method} ${step.url.take(40)}"
    is ScriptStep.Log -> "Лог: ${step.message.take(30)}"
}