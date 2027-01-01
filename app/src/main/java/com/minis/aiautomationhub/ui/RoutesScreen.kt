package com.minis.aiautomationhub.ui

import android.content.Context
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.minis.aiautomationhub.script.GraphModel
import com.minis.aiautomationhub.ui.hubColors
import com.minis.aiautomationhub.ui.hubTypography
import com.minis.aiautomationhub.script.NodePosition
import com.minis.aiautomationhub.script.commitGraphNodePositionIfSaved
import com.minis.aiautomationhub.script.ScriptDefinition
import com.minis.aiautomationhub.script.CheckpointResetResult
import com.minis.aiautomationhub.script.ScriptGraphBuilder
import com.minis.aiautomationhub.script.ScriptGraphValidator
import com.minis.aiautomationhub.script.Severity
import com.minis.aiautomationhub.script.ScriptRepository
import com.minis.aiautomationhub.script.ScriptStep
import com.minis.aiautomationhub.script.ScriptTransfer
import com.minis.aiautomationhub.script.ScriptValue
import com.minis.aiautomationhub.script.ValidationIssue
import com.minis.aiautomationhub.persistent.PersistentTaskRuntime
import com.minis.aiautomationhub.persistent.PersistentTaskLimits
import com.minis.aiautomationhub.persistent.PersistentExecutionResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class EditorMode { Graph, List }

private data class PendingScriptImport(
    val scriptsToApply: List<ScriptDefinition>,
    val preview: com.minis.aiautomationhub.script.ScriptImportPreview,
    val expectedExistingScripts: List<ScriptDefinition>
)


internal fun nextScriptVersion(currentVersion: Int, proposedVersion: Int): Int? {
    if (currentVersion == Int.MAX_VALUE && proposedVersion <= currentVersion) return null
    return if (proposedVersion <= currentVersion) currentVersion + 1 else proposedVersion
}

/** Child steps for iterative traversal/rebuild; keeps every branch type in one place. */
private fun ScriptStep.nestedChildren(): List<ScriptStep> = when (this) {
    is ScriptStep.Condition -> onTrue + onFalse
    is ScriptStep.UserConfirmation -> onConfirm + onCancel
    is ScriptStep.Loop -> body
    is ScriptStep.Foreach -> body
    else -> emptyList()
}

/** Rebuild a parent after its children have been transformed, preserving branch boundaries. */
private fun ScriptStep.withNestedChildren(children: List<ScriptStep>): ScriptStep = when (this) {
    is ScriptStep.Condition -> copy(
        onTrue = children.take(onTrue.size),
        onFalse = children.drop(onTrue.size)
    )
    is ScriptStep.UserConfirmation -> copy(
        onConfirm = children.take(onConfirm.size),
        onCancel = children.drop(onConfirm.size)
    )
    is ScriptStep.Loop -> copy(body = children)
    is ScriptStep.Foreach -> copy(body = children)
    else -> this
}

private data class StepVisit(val step: ScriptStep, val expanded: Boolean)

/** Find a step by ID at any nesting depth without recursive stack growth. */
internal fun findStepRecursively(steps: List<ScriptStep>, stepId: String): ScriptStep? {
    val pending = ArrayDeque<ScriptStep>()
    steps.asReversed().forEach(pending::addLast)
    while (pending.isNotEmpty()) {
        val step = pending.removeLast()
        if (step.id == stepId) return step
        step.nestedChildren().asReversed().forEach(pending::addLast)
    }
    return null
}

/** Replace a nested step with an explicit post-order traversal; sibling data is preserved. */
internal fun replaceStepRecursively(steps: List<ScriptStep>, updated: ScriptStep): List<ScriptStep> {
    val transformed = java.util.IdentityHashMap<ScriptStep, ScriptStep>()
    val pending = ArrayDeque<StepVisit>()
    steps.asReversed().forEach { pending.addLast(StepVisit(it, expanded = false)) }
    while (pending.isNotEmpty()) {
        val visit = pending.removeLast()
        val step = visit.step
        if (transformed.containsKey(step)) continue
        if (step.id == updated.id) {
            transformed[step] = updated
            continue
        }
        val children = step.nestedChildren()
        if (!visit.expanded) {
            pending.addLast(StepVisit(step, expanded = true))
            children.asReversed().forEach { child ->
                if (!transformed.containsKey(child)) pending.addLast(StepVisit(child, expanded = false))
            }
        } else {
            transformed[step] = step.withNestedChildren(children.map { transformed[it] ?: it })
        }
    }
    return steps.map { transformed[it] ?: it }
}

/** Remove a nested step with an explicit post-order traversal, preserving all other branches. */
internal fun removeStepRecursively(steps: List<ScriptStep>, stepId: String): List<ScriptStep> {
    val transformed = java.util.IdentityHashMap<ScriptStep, ScriptStep?>()
    val pending = ArrayDeque<StepVisit>()
    steps.asReversed().forEach { pending.addLast(StepVisit(it, expanded = false)) }
    while (pending.isNotEmpty()) {
        val visit = pending.removeLast()
        val step = visit.step
        if (transformed.containsKey(step)) continue
        if (step.id == stepId) {
            transformed[step] = null
            continue
        }
        val children = step.nestedChildren()
        if (!visit.expanded) {
            pending.addLast(StepVisit(step, expanded = true))
            children.asReversed().forEach { child ->
                if (!transformed.containsKey(child)) pending.addLast(StepVisit(child, expanded = false))
            }
        } else {
            // Transform each branch independently. Flattening Condition/UserConfirmation
            // children and splitting by the old branch size would move siblings across
            // branch boundaries whenever a child is removed.
            fun keep(branch: List<ScriptStep>): List<ScriptStep> = branch.mapNotNull { child ->
                if (transformed.containsKey(child)) transformed[child] else child
            }
            transformed[step] = when (step) {
                is ScriptStep.Condition -> step.copy(
                    onTrue = keep(step.onTrue),
                    onFalse = keep(step.onFalse)
                )
                is ScriptStep.UserConfirmation -> step.copy(
                    onConfirm = keep(step.onConfirm),
                    onCancel = keep(step.onCancel)
                )
                is ScriptStep.Loop -> step.copy(body = keep(step.body))
                is ScriptStep.Foreach -> step.copy(body = keep(step.body))
                else -> step
            }
        }
    }
    return steps.mapNotNull { transformed[it] }
}

/** Collect every step ID, including IDs in nested branches and loop bodies, without recursion. */
internal fun collectStepIdsRecursively(steps: List<ScriptStep>): Set<String> {
    val ids = LinkedHashSet<String>()
    val pending = ArrayDeque<ScriptStep>()
    steps.asReversed().forEach(pending::addLast)
    while (pending.isNotEmpty()) {
        val step = pending.removeLast()
        ids.add(step.id)
        step.nestedChildren().asReversed().forEach(pending::addLast)
    }
    return ids
}

@Composable
fun RoutesScreen(
    context: Context,
    initialScript: ScriptDefinition? = null,
    onScriptClick: (ScriptDefinition) -> Unit = {},
    onCreateScript: () -> Unit = {},
    onSaveRoute: () -> Unit = {},
    onAddStep: () -> Unit = {},
    onAiGenerate: () -> Unit = {},
    onScriptChanged: (ScriptDefinition) -> Unit = {},
) {
    val colors = hubColors()
    val typography = hubTypography()
    val repository = ScriptRepository.getInstance(context)

    var scripts by remember(initialScript) { mutableStateOf(repository.getScripts()) }

    // Reinitialize when the parent selects a script, but prefer the freshest persisted
    // copy so a stale parent object cannot roll the editor back after navigating away.
    var editing by remember(initialScript) {
        mutableStateOf(
            initialScript?.id?.let(repository::getScriptById) ?: initialScript ?: scripts.firstOrNull()
        )
    }
    val experienceMode = remember {
        context.getSharedPreferences("ai_automation_hub_settings", Context.MODE_PRIVATE)
            .getString("experience_mode", "simple") ?: "simple"
    }
    var mode by remember(experienceMode) {
        mutableStateOf(if (experienceMode == "professional") EditorMode.Graph else EditorMode.List)
    }
    var selectedStepId by remember { mutableStateOf<String?>(null) }
    var stepToEdit by remember { mutableStateOf<ScriptStep?>(null) }
    var pendingPort by remember { mutableStateOf<Pair<String, String>?>(null) }
    val runner = remember { com.minis.aiautomationhub.script.ScriptRunner(context) }
    val runScope = rememberCoroutineScope()
    var runningScriptId by remember { mutableStateOf<String?>(null) }
    var showCheckpointResetDialog by remember { mutableStateOf(false) }

    /** TASK B: тап по порту выбирает источник связи */
    fun selectPort(stepId: String, portId: String) {
        pendingPort = if (pendingPort?.first == stepId && pendingPort?.second == portId) null else (stepId to portId)
    }

    var validationMessage by remember { mutableStateOf<String?>(null) }
    var pendingImport by remember { mutableStateOf<PendingScriptImport?>(null) }
    var showMoreStepTypes by remember { mutableStateOf(false) }

    fun persist(updated: ScriptDefinition): Boolean {
        val currentVersion = editing?.version ?: 0
        // Every persisted change, including graph-layout-only changes, must advance
        // the version so backend sync can detect and propagate it.
        val nextVersion = nextScriptVersion(currentVersion, updated.version)
        if (nextVersion == null) {
            validationMessage = "Ошибка: достигнут предел версии сценария; экспортируйте его и создайте копию"
            return false
        }
        val versioned = updated.copy(version = nextVersion)
        if (repository.saveScript(versioned, overwrite = true)) {
            editing = versioned
            scripts = repository.getScripts()
            onScriptChanged(versioned)
            return true
        } else {
            validationMessage = "Ошибка: сценарий не сохранён"
            return false
        }
    }

    /** Тап по узлу завершает связь из выбранного порта (если выбран) */
    fun connectTo(stepId: String) {
        val from = pendingPort ?: return
        val current = editing ?: return
        if (from.first == stepId) {
            validationMessage = "Нельзя соединить узел с самим собой"
            pendingPort = null
            return
        }
        val existingForPort = current.connectionPorts[from.first]?.get(from.second) ?: emptyList()
        if (stepId in existingForPort) {
            validationMessage = "Связь с этого выхода уже существует"
            pendingPort = null
            return
        }
        val newPortTargets = existingForPort + stepId
        val newPortMap = current.connectionPorts +
            (from.first to ((current.connectionPorts[from.first] ?: emptyMap()) + (from.second to newPortTargets)))
        val legacyTargets = current.connections[from.first] ?: emptyList()
        val newConnections = current.connections +
            (from.first to if (stepId in legacyTargets) legacyTargets else legacyTargets + stepId)
        val saved = persist(current.copy(
            connections = newConnections,
            connectionPorts = newPortMap,
            version = current.version + 1
        ))
        if (saved) {
            validationMessage = "Связь ${from.second} → узел сохранена"
            pendingPort = null
        } else {
            // Keep the selected source port so the user can retry after a transient save failure.
            validationMessage = "Ошибка: связь не сохранена. Повторите попытку."
        }
    }

    /** Удалить связь, не затрагивая одноимённое ребро с другого выхода. */
    fun disconnect(fromId: String, toId: String, portId: String? = null) {
        val current = editing ?: return
        val sourcePorts = current.connectionPorts[fromId] ?: emptyMap()
        val updatedPorts = if (portId == null) {
            sourcePorts.mapValues { (_, targets) -> targets - toId }.filterValues { it.isNotEmpty() }
        } else {
            sourcePorts.mapValues { (candidatePort, targets) ->
                if (candidatePort == portId) targets - toId else targets
            }.filterValues { it.isNotEmpty() }
        }
        val newPortMap = if (updatedPorts.isEmpty()) current.connectionPorts - fromId
            else current.connectionPorts + (fromId to updatedPorts)
        val stillPortConnected = newPortMap[fromId].orEmpty().values.any { toId in it }
        val newTargets = (current.connections[fromId] ?: emptyList()).let { targets ->
            if (stillPortConnected) targets else targets - toId
        }
        val newConnections = if (newTargets.isEmpty()) current.connections - fromId
            else current.connections + (fromId to newTargets)
        persist(current.copy(
            connections = newConnections,
            connectionPorts = newPortMap,
            version = current.version + 1
        ))
    }
    var layout by remember(editing?.id) { mutableStateOf(editing?.layout ?: emptyMap()) }

    val graph: GraphModel? = remember(editing) {
        editing?.let { ScriptGraphBuilder.build(it) }
    }
    val issues: List<ValidationIssue> = remember(editing) {
        if (editing == null) emptyList() else runCatching { ScriptGraphValidator.validate(editing!!) }
            .getOrElse { listOf(ValidationIssue(Severity.ERROR, null, "Не удалось проверить сценарий. Проверьте импортированные данные.")) }
    }

    fun addStepOfType(type: String) {
        val current = editing ?: return
        val newStep: ScriptStep = when (type) {
            "delay" -> ScriptStep.Delay(1000L)
            "notification" -> ScriptStep.Notification("Уведомление", "Текст уведомления")
            "http" -> ScriptStep.HttpRequest(method = "GET", url = "https://example.com")
            "browser" -> ScriptStep.BrowserAction(operation = com.minis.aiautomationhub.script.BrowserOperation.READ_TEXT, storeAs = "pageText")
            "condition" -> ScriptStep.Condition(
                left = ScriptValue.Str("{{value}}"),
                operator = ">=",
                right = ScriptValue.Num(30.0),
                onTrue = listOf(ScriptStep.Notification("Результат", "Порог пройден")),
                onFalse = listOf(ScriptStep.Notification("Результат", "Порог не пройден"))
            )
            "log" -> ScriptStep.Log("Сообщение в журнал")
            "variable" -> ScriptStep.SetVariable("myVar", ScriptValue.Str("0"))
            "loop" -> ScriptStep.Loop(count = 3, body = listOf(ScriptStep.Log("Итерация {{__loop_index}}")))
            "foreach" -> ScriptStep.Foreach(collectionVariable = "items", itemVariable = "item", body = listOf(ScriptStep.Log("{{item}}")))
            "confirmation" -> ScriptStep.UserConfirmation(
                prompt = "Продолжить выполнение?",
                onConfirm = listOf(ScriptStep.Log("Пользователь подтвердил")),
                onCancel = listOf(ScriptStep.Log("Пользователь отменил"))
            )
            "launchApp" -> ScriptStep.LaunchApp("com.example.app")
            "termux" -> ScriptStep.TermuxCommand(executable = "\\$PREFIX/bin/python", arguments = listOf("--version"), label = "Проверка Python")
            "xPublish" -> ScriptStep.XPublishText("Текст публикации")
            "androidAction" -> ScriptStep.AndroidAppAction(
                operation = com.minis.aiautomationhub.script.AndroidActionOperation.WAIT_FOR_TEXT,
                targetPackage = "com.example.app", selector = "Continue"
            )
            "openUrl" -> ScriptStep.OpenUrl("https://example.com")
            else -> return
        }
        // Do not open an editor for a step that was not persisted; otherwise
        // a later save could appear successful while the step is absent from the script.
        if (persist(current.copy(steps = current.steps + newStep, version = current.version + 1))) {
            // Open the actual property editor immediately; otherwise new blocks keep
            // placeholder values (for example https://example.com or a fixed delay).
            stepToEdit = newStep
        }
    }

    fun deleteStep(stepId: String) {
        val current = editing ?: return
        val updatedSteps = removeStepRecursively(current.steps, stepId)
        val removedIds = collectStepIdsRecursively(current.steps) - collectStepIdsRecursively(updatedSteps)
        if (removedIds.isEmpty()) {
            validationMessage = "Шаг уже отсутствует в сценарии"
            return
        }
        val updatedConnections = current.connections
            .filterNot { (from, _) -> from in removedIds }
            .mapValues { (_, targets) -> targets.filterNot { it in removedIds } }
            .filterValues { it.isNotEmpty() }
        val updatedConnectionPorts = current.connectionPorts
            .filterNot { (from, _) -> from in removedIds }
            .mapValues { (_, ports) ->
                ports.mapValues { (_, targets) -> targets.filterNot { it in removedIds } }
                    .filterValues { it.isNotEmpty() }
            }
            .filterValues { it.isNotEmpty() }
        if (persist(current.copy(
                steps = updatedSteps,
                connections = updatedConnections,
                connectionPorts = updatedConnectionPorts,
                version = current.version + 1
            ))) {
            if (selectedStepId?.let { it in removedIds } == true) selectedStepId = null
        }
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
                if (experienceMode == "professional") {
                    Row {
                        ModeButton(mode = EditorMode.Graph, current = mode, label = "СХЕМА") {
                            mode = EditorMode.Graph
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        ModeButton(mode = EditorMode.List, current = mode, label = "СПИС") {
                            mode = EditorMode.List
                        }
                    }
                } else {
                    Text(
                        text = "ПРОСТОЙ РЕЖИМ · СПИСОК ШАГОВ",
                        style = typography.monoSmall,
                        color = colors.plot
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (experienceMode == "simple") {
                Text(
                    text = "Добавляйте шаги снизу и нажимайте на шаг, чтобы настроить его. Перед запуском проверьте предупреждения.",
                    style = typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
            }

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
                                    .clickable(role = Role.Button, onClickLabel = "Выбрать сценарий") {
                                        // Do not leave a property dialog bound to a step from the
                                        // previously selected script; IDs may collide across scripts.
                                        editing = script
                                        selectedStepId = null
                                        stepToEdit = null
                                        pendingPort = null
                                    }
                                    .padding(vertical = 6.dp)
                            )
                        }
                    }
                }

                when (mode) {
                    EditorMode.Graph -> {
                        if (graph != null) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val sourceLabel = pendingPort?.let { (stepId, portId) ->
                                    val nodeLabel = graph.nodes.firstOrNull { it.stepId == stepId }?.label ?: "узел"
                                    "Источник: $nodeLabel · $portId. Теперь выберите целевой узел."
                                }
                                Text(
                                    text = sourceLabel
                                        ?: "Связь: нажмите выход справа у узла, затем целевой узел. Нажмите узел, чтобы изменить шаг.",
                                    style = typography.monoSmall,
                                    color = if (pendingPort != null) colors.plot else colors.onSurfaceVariant,
                                    modifier = Modifier.weight(1f)
                                )
                                if (pendingPort != null) {
                                    TextButton(
                                        onClick = { pendingPort = null },
                                        modifier = Modifier.padding(start = 4.dp)
                                    ) {
                                        Text("ОТМЕНА", style = typography.monoSmall, color = colors.onSurface)
                                    }
                                }
                            }
                            GraphEditor(
                                script = editing!!,
                                graph = graph,
                                selectedStepId = selectedStepId,
                                onStepSelected = { stepId ->
                                    if (pendingPort != null) {
                                        connectTo(stepId)
                                    } else {
                                        selectedStepId = stepId
                                        editing?.let { current -> findStepRecursively(current.steps, stepId)?.let { stepToEdit = it } }
                                    }
                                },
                                onPortTap = ::selectPort,
                                pendingPort = pendingPort,
                                onNodeMoved = { stepId, x, y ->
                                    val updatedLayout = layout + (stepId to NodePosition(x, y))
                                    val saved = editing?.let { persist(it.copy(layout = updatedLayout)) } == true
                                    layout = commitGraphNodePositionIfSaved(layout, stepId, NodePosition(x, y), saved)
                                    saved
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
                                  onClick = { selectedStepId = step.id; stepToEdit = step },
                                    onMoveUp = { moveStep(index, -1) },
                                    onMoveDown = { moveStep(index, 1) },
                                    onDelete = { deleteStep(step.id) }
                                )
                            }
                        }
                    }
                }

                // Валидация: каждая проблема со связанной нодой ведёт прямо к её редактору.
                if (issues.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp)
                    ) {
                        Text(
                            text = "ПРОВЕРКА СЦЕНАРИЯ · ${issues.count { it.severity.name == "ERROR" }} ОШИБ. · ${issues.count { it.severity.name == "WARNING" }} ПРЕДУПР.",
                            style = typography.monoSmall,
                            color = if (issues.any { it.severity.name == "ERROR" }) colors.error else colors.warning,
                            modifier = Modifier.padding(bottom = 4.dp)
                        )
                        issues.take(8).forEach { issue ->
                            val canOpenStep = issue.stepId != null &&
                                editing?.let { findStepRecursively(it.steps, issue.stepId) } != null
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .then(
                                        if (canOpenStep) Modifier.clickable(role = Role.Button, onClickLabel = "Открыть шаг для исправления") {
                                            val stepId = issue.stepId
                                            val current = editing
                                            if (stepId != null && current != null) {
                                                findStepRecursively(current.steps, stepId)?.let { step ->
                                                    selectedStepId = stepId
                                                    stepToEdit = step
                                                    validationMessage = "Открыт шаг «${stepLabelOf(step)}» для исправления"
                                                }
                                            }
                                        } else Modifier
                                    )
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${if (issue.severity.name == "ERROR") "✗" else "⚠"} ${issue.message}",
                                    style = typography.monoSmall,
                                    color = if (issue.severity.name == "ERROR") colors.error else colors.warning,
                                    modifier = Modifier.weight(1f)
                                )
                                if (canOpenStep) {
                                    Text(
                                        text = "ИСПРАВИТЬ →",
                                        style = typography.monoSmall,
                                        color = colors.plot,
                                        modifier = Modifier.padding(start = 8.dp)
                                    )
                                }
                            }
                        }
                        if (issues.size > 8) {
                            Text(
                                text = "Ещё проблем: ${issues.size - 8}. Исправляйте показанные ошибки по очереди.",
                                style = typography.monoSmall,
                                color = colors.onSurfaceVariant,
                                modifier = Modifier.padding(top = 3.dp)
                            )
                        }
                    }
                }

                if (experienceMode == "professional") {
                // Список связей (TASK B: удаление)
                val currentEdit = editing
                if (currentEdit != null && (currentEdit.connections.isNotEmpty() || currentEdit.connectionPorts.isNotEmpty())) {
                    val connectionRows = buildList {
                        currentEdit.connectionPorts.forEach { (fromId, ports) ->
                            ports.forEach { (portId, targets) ->
                                targets.forEach { toId -> add(Triple(fromId, portId, toId)) }
                            }
                        }
                        currentEdit.connections.forEach { (fromId, targets) ->
                            targets.forEach { toId ->
                                val representedByPort = currentEdit.connectionPorts[fromId].orEmpty().values.any { toId in it }
                                if (!representedByPort) add(Triple(fromId, "out", toId))
                            }
                        }
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = HubSpacing.screenPadding, vertical = 6.dp)
                    ) {
                        Text(
                            text = "СВЯЗИ (${connectionRows.size})",
                            style = typography.monoSmall,
                            color = colors.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 4.dp)
                        )
                        connectionRows.forEach { (fromId, portId, toId) ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "$fromId · $portId → $toId",
                                    style = typography.monoSmall,
                                    color = colors.onSurface,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "УДАЛИТЬ",
                                    style = typography.monoSmall,
                                    color = colors.error,
                                    modifier = Modifier
                                        .clickable(role = Role.Button, onClickLabel = "Удалить соединение") { disconnect(fromId, toId, if (portId == "out") null else portId) }
                                        .padding(4.dp)
                                )
                            }
                        }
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
                    AddStepButton("БРАУЗЕР") { addStepOfType("browser") }
                    AddStepButton("УСЛОВИЕ") { addStepOfType("condition") }
                }
                if (experienceMode == "simple") {
                    Button(
                        onClick = { addStepOfType("xPublish") },
                        modifier = Modifier.fillMaxWidth().height(HubComponent.ghostButtonHeight),
                        colors = ButtonDefaults.buttonColors(containerColor = colors.surfaceElevated, contentColor = colors.onSurface),
                        shape = HubShape.none
                    ) { Text("СОЗДАТЬ ПУБЛИКАЦИЮ В X →", style = typography.monoMedium) }
                    Button(
                        onClick = { addStepOfType("androidAction") },
                        modifier = Modifier.fillMaxWidth().height(HubComponent.ghostButtonHeight),
                        colors = ButtonDefaults.buttonColors(containerColor = colors.surfaceElevated, contentColor = colors.onSurface),
                        shape = HubShape.none
                    ) {
                        Text("УПРАВЛЯТЬ ДРУГИМ ПРИЛОЖЕНИЕМ →", style = typography.monoMedium)
                    }
                    Text(
                        "Выбери установленное приложение и укажи, какой элемент нажать или заполнить. Перед каждым действием будет подтверждение.",
                        style = typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 6.dp)
                    )
                }
                if (experienceMode == "professional") {
                    Button(
                        onClick = { showMoreStepTypes = true },
                        modifier = Modifier.fillMaxWidth().height(HubComponent.ghostButtonHeight),
                        colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent),
                        shape = HubShape.none
                    ) { Text("ДРУГИЕ ТИПЫ ШАГОВ +", style = typography.monoMedium, color = colors.onSurface) }
                }

                // AI-генерация
                Button(
                    onClick = onAiGenerate,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(HubComponent.ghostButtonHeight)
                        .padding(top = 8.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent),
                    shape = HubShape.none
                ) {
                    Icon(
                        imageVector = commonIcons.theme,
                        contentDescription = null
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("AI-ГЕНЕРАЦИЯ →", style = typography.monoMedium, color = colors.onSurface)
                }

                if (experienceMode == "professional") {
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
                                try {
                                    val json = ScriptTransfer.export(scripts)
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                    clipboard.setPrimaryClip(
                                        android.content.ClipData.newPlainText("AI Automation Hub сценарии", json)
                                    )
                                    validationMessage = "Экспортировано сценариев: ${scripts.size}"
                                } catch (_: Exception) {
                                    // Export limits/invalid records are expected input failures, not UI crashes.
                                    validationMessage = "Ошибка: не удалось подготовить экспорт. Проверьте сценарии и размер документа"
                                }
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
                                    val existing = repository.getScripts()
                                    val preview = ScriptTransfer.previewImport(json, existing)
                                    val applyIds = (preview.newScripts + preview.replacements).map { it.id }.toSet()
                                    val replaceIds = preview.replacements.map { it.id }.toSet()
                                    pendingImport = PendingScriptImport(
                                        scriptsToApply = imported.filter { it.id in applyIds },
                                        preview = preview,
                                        expectedExistingScripts = existing.filter { it.id in replaceIds }
                                    )
                                    validationMessage = null
                                } catch (e: Exception) {
                                    validationMessage = "Ошибка импорта: формат или содержимое сценария недопустимо"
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
                }

                // PC-03: одна кнопка «Запустить/Остановить» для активного сценария
                val isThisRunning = runningScriptId == editing?.id
                Button(
                    onClick = {
                        val script = editing ?: return@Button
                        if (isThisRunning) {
                            runner.cancel(script.id)
                            validationMessage = "Отправлен запрос на остановку сценария"
                        } else if (script.steps.isEmpty()) {
                            validationMessage = "Добавьте хотя бы один шаг в сценарий перед запуском"
                        } else if (issues.any { it.severity.name == "ERROR" }) {
                            validationMessage = "Ошибка: исправьте критические проблемы сценария перед запуском"
                        } else {
                            runningScriptId = script.id
                            validationMessage = "Сценарий запущен: " + script.name
                            runScope.launch {
                                try {
                                    val result = runner.run(script)
                                    validationMessage = "Выполнение завершено: " + result.status.name
                                } catch (_: kotlinx.coroutines.CancellationException) {
                                    validationMessage = "Выполнение отменено"
                                } catch (_: Exception) {
                                    validationMessage = "Ошибка выполнения сценария"
                                } finally {
                                    if (runningScriptId == script.id) runningScriptId = null
                                }
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(HubComponent.buttonHeight)
                        .padding(top = 8.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isThisRunning) colors.error else colors.plot,
                        contentColor = colors.plotInverse
                    ),
                    shape = HubShape.none
                ) {
                    Icon(
                        imageVector = if (isThisRunning) commonIcons.sync else commonIcons.routeTg,
                        contentDescription = null
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isThisRunning) "ОСТАНОВИТЬ ВЫПОЛНЕНИЕ" else "ЗАПУСТИТЬ СЦЕНАРИЙ",
                        style = typography.monoMedium,
                        color = if (isThisRunning) colors.error else colors.plotInverse
                    )
                }

                Button(
                    onClick = {
                        val current = editing
                        val errors = issues.filter { it.severity == Severity.ERROR }
                        if (current == null) {
                            validationMessage = "Сначала создайте или выберите сценарий."
                        } else if (errors.isNotEmpty()) {
                            validationMessage = "Persistent Mode заблокирован: сценарий содержит ${errors.size} критических ошибок."
                        } else if (current.version == Int.MAX_VALUE) {
                            validationMessage = "Невозможно сохранить сценарий: версия достигла предела."
                        } else {
                            val saved = current.copy(layout = layout, version = current.version + 1)
                            if (!persist(saved)) {
                                validationMessage = "Persistent Mode не запущен: не удалось сохранить сценарий."
                            } else {
                                val stored = repository.getScriptById(saved.id)
                                if (stored == null) {
                                    validationMessage = "Persistent Mode не запущен: сохранённый сценарий не найден."
                                } else {
                                    runScope.launch {
                                        val result = runCatching {
                                            PersistentTaskRuntime.getInstance(context).start(
                                                script = stored,
                                                limits = PersistentTaskLimits(
                                                    maxSteps = 1_000,
                                                    deadlineAtEpochMs = System.currentTimeMillis() + 30L * 60L * 1000L
                                                )
                                            )
                                        }.getOrElse { _ ->
                                            validationMessage = "Persistent Mode не запущен: не удалось активировать foreground service."
                                            return@launch
                                        }
                                        validationMessage = when (result) {
                                            is PersistentExecutionResult.Finished ->
                                                "Persistent Mode: ${result.task.state.name}; шаги ${result.task.completedSteps}/${result.task.limits.maxSteps}"
                                            is PersistentExecutionResult.Rejected ->
                                                "Persistent Mode не запущен/остановлен: ${result.reason.name}"
                                        }
                                    }
                                }
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(HubComponent.ghostButtonHeight)
                        .padding(top = 6.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.Transparent,
                        contentColor = colors.plot
                    ),
                    shape = HubShape.none
                ) {
                    Text("ЗАПУСТИТЬ В PERSISTENT MODE · ЛИМИТ 1000 ШАГОВ / 30 МИН", style = typography.monoSmall, color = colors.plot)
                }
                Text(
                    "При активном сценарии Android показывает постоянное уведомление. Если ОС всё же завершит процесс, автоматический повтор запрещён: потребуется ручная проверка и восстановление.",
                    style = typography.bodySmall,
                    color = colors.onSurfaceVariant
                )

                // A checkpoint may contain completed-step state from a workflow that
                // already caused external effects. Reset is explicit and never auto-runs.
                if (editing?.let { it.id != runningScriptId && !runner.isRunning(it.id) && runner.hasCheckpoint(it.id) } == true) {
                    Button(
                        onClick = { showCheckpointResetDialog = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(HubComponent.ghostButtonHeight),
                        colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent),
                        shape = HubShape.none
                    ) {
                        Text(
                            "СБРОСИТЬ ПРОГРЕСС ВОЗОБНОВЛЕНИЯ",
                            style = typography.monoMedium,
                            color = colors.error
                        )
                    }
                }

                // Сохранение
                Button(
                    onClick = {
                        val errors = issues.filter { it.severity.name == "ERROR" }
                        if (errors.isNotEmpty()) {
                            validationMessage = "Ошибка: сценарий не сохранён (${errors.size} критических проблем)"
                        } else {
                            val current = editing
                            if (current != null && persist(current.copy(layout = layout, version = current.version + 1))) {
                                validationMessage = "Сценарий сохранён"
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(HubComponent.buttonHeight),
                    colors = ButtonDefaults.buttonColors(containerColor = colors.plot, contentColor = colors.plotInverse),
                    shape = HubShape.none
                ) {
                    Icon(Icons.Filled.Save, contentDescription = null, tint = colors.plotInverse)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("СОХРАНИТЬ МАРШРУТ", style = typography.monoMedium, color = colors.plotInverse)
                }
        }

                }

        pendingImport?.let { plan ->
            val preview = plan.preview
            AlertDialog(
                onDismissRequest = { pendingImport = null },
                title = { Text("ПРЕДПРОСМОТР ИМПОРТА", style = typography.titleLarge, color = colors.onSurface) },
                text = {
                    Column {
                        Text("Новые: ${preview.newScripts.size}", style = typography.bodyMedium, color = colors.onSurface)
                        Text("Будут заменены: ${preview.replacements.size}", style = typography.bodyMedium, color = if (preview.replacements.isEmpty()) colors.onSurfaceVariant else colors.error)
                        Text("Без изменений: ${preview.unchanged.size}", style = typography.bodyMedium, color = colors.onSurfaceVariant)
                        if (preview.replacements.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text("Подтверждение разрешит перезаписать только эти сценарии:", style = typography.bodySmall, color = colors.error)
                            preview.replacements.take(12).forEach { item ->
                                Text("• ${item.name} · ${item.id}", style = typography.bodySmall, color = colors.onSurface)
                            }
                            if (preview.replacements.size > 12) {
                                Text("…и ещё ${preview.replacements.size - 12}", style = typography.bodySmall, color = colors.onSurfaceVariant)
                            }
                        }
                        Text(
                            "Изменения будут записаны одним пакетом. Если существующий сценарий изменился после предпросмотра, импорт будет отклонён.",
                            style = typography.bodySmall,
                            color = colors.onSurfaceVariant
                        )
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            pendingImport = null
                            if (plan.scriptsToApply.isEmpty()) {
                                validationMessage = "Импорт не требует изменений: все сценарии уже совпадают."
                            } else {
                                val saved = repository.importScriptsAtomically(
                                    scripts = plan.scriptsToApply,
                                    approvedOverwriteIds = preview.replacements.map { it.id }.toSet(),
                                    expectedExistingScripts = plan.expectedExistingScripts
                                )
                                if (saved) {
                                    val selectedScriptId = editing?.id
                                    scripts = repository.getScripts()
                                    editing = scripts.firstOrNull { current -> current.id == selectedScriptId }
                                        ?: scripts.firstOrNull()
                                    layout = editing?.layout ?: emptyMap()
                                    selectedStepId = null
                                    stepToEdit = null
                                    pendingPort = null
                                    validationMessage = "Импортировано новых/изменённых сценариев: ${plan.scriptsToApply.size}"
                                } else {
                                    validationMessage = "Импорт отклонён: список конфликтов или сохранённые версии изменились после предпросмотра. Повторите импорт."
                                }
                            }
                        }
                    ) {
                        Text(if (preview.replacements.isEmpty()) "ИМПОРТИРОВАТЬ" else "ПОДТВЕРДИТЬ ЗАМЕНУ", color = if (preview.replacements.isEmpty()) colors.plot else colors.error)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { pendingImport = null }) {
                        Text("ОТМЕНА", color = colors.onSurface)
                    }
                }
            )
        }

        if (showCheckpointResetDialog) {
            AlertDialog(
                onDismissRequest = { showCheckpointResetDialog = false },
                title = {
                    Text(
                        "СБРОСИТЬ КОНТРОЛЬНУЮ ТОЧКУ?",
                        style = typography.titleLarge,
                        color = colors.error
                    )
                },
                text = {
                    Text(
                        "Будет удалён сохранённый прогресс возобновления. Это не отменит внешние действия, которые могли уже выполниться. Следующий запуск начнётся с начала и может повторить публикации, запросы или другие эффекты. Продолжайте только после проверки истории выполнения.",
                        style = typography.bodyMedium,
                        color = colors.onSurface
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            val target = editing
                            showCheckpointResetDialog = false
                            if (target != null) {
                                if (target.id == runningScriptId || runner.isRunning(target.id)) {
                                    validationMessage = "Нельзя сбросить контрольную точку во время выполнения сценария."
                                    return@TextButton
                                }
                                runScope.launch {
                                    val resetResult = withContext(Dispatchers.IO) {
                                        runner.clearCheckpointIfIdle(target.id)
                                    }
                                    validationMessage = when (resetResult) {
                                        CheckpointResetResult.CLEARED ->
                                            "Контрольная точка удалена. Следующий запуск начнётся с начала; проверьте, не повторятся ли внешние действия."
                                        CheckpointResetResult.ALREADY_RUNNING ->
                                            "Нельзя сбросить контрольную точку во время выполнения сценария."
                                        CheckpointResetResult.PENDING_CONFIRMATION ->
                                            "Сначала разрешите или отклоните ожидающее подтверждение. Сброс контрольной точки не должен оставлять подтверждение без безопасного продолжения."
                                        CheckpointResetResult.STORAGE_UNAVAILABLE_OR_CLEAR_FAILED ->
                                            "Не удалось подтвердить удаление контрольной точки. Новый запуск заблокирован до восстановления защищённого хранилища или повторной проверки."
                                    }
                                }
                            }
                        }
                    ) {
                        Text("СБРОСИТЬ КОНТРОЛЬНУЮ ТОЧКУ", color = colors.error)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showCheckpointResetDialog = false }) {
                        Text("ОТМЕНА", color = colors.onSurface)
                    }
                }
            )
        }

        if (showMoreStepTypes) {
            AlertDialog(
                onDismissRequest = { showMoreStepTypes = false },
                title = { Text("ДОПОЛНИТЕЛЬНЫЕ ШАГИ", style = typography.titleLarge, color = colors.onSurface) },
                text = {
                    Column {
                        listOf(
                            "variable" to "Переменная",
                            "log" to "Запись в журнал",
                            "loop" to "Цикл",
                            "foreach" to "Перебор коллекции",
                            "confirmation" to "Подтверждение пользователя",
                            "launchApp" to "Запуск приложения",
                            "xPublish" to "Публикация текста в X",
                            "termux" to "Команда Termux",
                            "androidAction" to "Действие Android-приложения",
                            "openUrl" to "Открыть URL"
                        ).forEach { (type, label) ->
                            TextButton(
                                onClick = { addStepOfType(type); showMoreStepTypes = false },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text(label, color = colors.plot) }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { showMoreStepTypes = false }) { Text("Закрыть") } }
            )
        }

        // Редактор свойств выбранного шага (TASK A)
        stepToEdit?.let { editingStep ->
            StepEditDialog(
                step = editingStep,
                onDismiss = { stepToEdit = null },
                onSave = { updatedStep ->
                    val current = editing
                    if (current != null) {
                        val newSteps = replaceStepRecursively(current.steps, updatedStep)
                        if (persist(current.copy(
                            steps = newSteps,
                            version = current.version + 1
                        ))) {
                            validationMessage = "Шаг «${stepLabelOf(updatedStep)}» сохранён"
                            stepToEdit = null
                        }
                        // Keep the dialog open on persistence failure so the user can retry
                        // without losing the values currently entered in the editor.
                    }
                }
            )
        }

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
            .clickable(role = Role.Button, onClickLabel = label) { onClick() }
            .heightIn(min = 48.dp)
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
            .clickable(role = Role.Button, onClickLabel = "Добавить шаг: $label") { onClick() }
            .heightIn(min = 48.dp)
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
        Column(
            modifier = Modifier
                .weight(1f)
                .clickable(role = Role.Button, onClickLabel = "Выбрать шаг: ${stepLabel(step)}") { onClick() }
        ) {
            Text(
                text = stepLabel(step),
                style = typography.bodyLarge,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Text(
            "↑",
            color = colors.onSurfaceVariant,
            modifier = Modifier
                .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                .clickable(role = Role.Button, onClickLabel = "Переместить шаг вверх") { onMoveUp() }
                .padding(4.dp)
        )
        Text(
            "↓",
            color = colors.onSurfaceVariant,
            modifier = Modifier
                .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                .clickable(role = Role.Button, onClickLabel = "Переместить шаг вниз") { onMoveDown() }
                .padding(4.dp)
        )
        IconButton(onClick = onDelete) {
            Icon(Icons.Filled.Delete, contentDescription = "Удалить шаг", tint = colors.error)
        }
    }
}


/** Подпись шага для сообщений (общая для UI). */
internal fun stepLabelOf(step: ScriptStep): String = when (step) {
    // Used in save feedback; never echo user-supplied URLs, variable names or payload text.
    is ScriptStep.SetVariable -> "переменная"
    is ScriptStep.Notification -> "уведомление"
    is ScriptStep.Delay -> "задержка"
    is ScriptStep.Log -> "журнал"
    is ScriptStep.LaunchApp -> "запуск приложения"
    is ScriptStep.TermuxCommand -> "команда Termux"
    is ScriptStep.XPublishText -> "публикация в X"
    is ScriptStep.AndroidAppAction -> "действие Android"
    is ScriptStep.OpenUrl -> "открытие URL"
    is ScriptStep.Condition -> "условие"
    is ScriptStep.UserConfirmation -> "подтверждение"
    is ScriptStep.Loop -> "цикл"
    is ScriptStep.Foreach -> "перебор"
    is ScriptStep.HttpRequest -> "HTTP-запрос"
    is ScriptStep.BrowserAction -> "действие в браузере"
}
