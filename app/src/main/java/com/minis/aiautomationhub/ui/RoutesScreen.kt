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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.minis.aiautomationhub.script.GraphModel
import com.minis.aiautomationhub.script.NodePosition
import com.minis.aiautomationhub.script.ScriptDefinition
import com.minis.aiautomationhub.script.ScriptGraphBuilder
import com.minis.aiautomationhub.script.ScriptGraphValidator
import com.minis.aiautomationhub.script.reorderTopLevelStepAfter
import com.minis.aiautomationhub.script.Severity
import com.minis.aiautomationhub.script.ScriptRepository
import com.minis.aiautomationhub.script.ScriptStep
import com.minis.aiautomationhub.script.ScriptTransfer
import com.minis.aiautomationhub.script.ScriptValue
import com.minis.aiautomationhub.script.ValidationIssue
import com.minis.aiautomationhub.script.WorkflowPreflight
import com.minis.aiautomationhub.script.ExecutionResult
import com.minis.aiautomationhub.script.ScriptStatus
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay

private enum class EditorMode { Graph, List }

internal fun nextScriptVersion(currentVersion: Int, proposedVersion: Int): Int? {
    if (currentVersion == Int.MAX_VALUE && proposedVersion <= currentVersion) return null
    return if (proposedVersion <= currentVersion) currentVersion + 1 else proposedVersion
}

/** Replace a step by ID at any nesting depth, preserving all other branch/body data. */
internal fun replaceStepRecursively(steps: List<ScriptStep>, updated: ScriptStep): List<ScriptStep> =
    steps.map { current ->
        if (current.id == updated.id) {
            updated
        } else {
            when (current) {
                is ScriptStep.Condition -> current.copy(
                    onTrue = replaceStepRecursively(current.onTrue, updated),
                    onFalse = replaceStepRecursively(current.onFalse, updated)
                )
                is ScriptStep.UserConfirmation -> current.copy(
                    onConfirm = replaceStepRecursively(current.onConfirm, updated),
                    onCancel = replaceStepRecursively(current.onCancel, updated)
                )
                is ScriptStep.Loop -> current.copy(body = replaceStepRecursively(current.body, updated))
                is ScriptStep.Foreach -> current.copy(body = replaceStepRecursively(current.body, updated))
                else -> current
            }
        }
    }


internal fun findStepRecursively(step: ScriptStep, stepId: String): ScriptStep? {
    if (step.id == stepId) return step
    val children = when (step) {
        is ScriptStep.Condition -> step.onTrue + step.onFalse
        is ScriptStep.UserConfirmation -> step.onConfirm + step.onCancel
        is ScriptStep.Loop -> step.body
        is ScriptStep.Foreach -> step.body
        else -> emptyList()
    }
    return children.firstNotNullOfOrNull { findStepRecursively(it, stepId) }
}

/** Remove a step at any nesting depth without discarding sibling branches or loop bodies. */
internal fun removeStepRecursively(steps: List<ScriptStep>, stepId: String): List<ScriptStep> =
    steps.filterNot { it.id == stepId }.map { current ->
        when (current) {
            is ScriptStep.Condition -> current.copy(
                onTrue = removeStepRecursively(current.onTrue, stepId),
                onFalse = removeStepRecursively(current.onFalse, stepId)
            )
            is ScriptStep.UserConfirmation -> current.copy(
                onConfirm = removeStepRecursively(current.onConfirm, stepId),
                onCancel = removeStepRecursively(current.onCancel, stepId)
            )
            is ScriptStep.Loop -> current.copy(body = removeStepRecursively(current.body, stepId))
            is ScriptStep.Foreach -> current.copy(body = removeStepRecursively(current.body, stepId))
            else -> current
        }
    }

/** Collect IDs from a step and all descendants before removing graph metadata. */
internal fun collectStepIdsRecursively(step: ScriptStep): Set<String> = buildSet {
    add(step.id)
    val children = when (step) {
        is ScriptStep.Condition -> step.onTrue + step.onFalse
        is ScriptStep.UserConfirmation -> step.onConfirm + step.onCancel
        is ScriptStep.Loop -> step.body
        is ScriptStep.Foreach -> step.body
        else -> emptyList()
    }
    children.forEach { addAll(collectStepIdsRecursively(it)) }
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
    val settingsPrefs = remember {
        context.getSharedPreferences("ai_automation_hub_settings", Context.MODE_PRIVATE)
    }
    var experienceMode by remember {
        mutableStateOf(settingsPrefs.getString("experience_mode", "simple") ?: "simple")
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, settingsPrefs) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                experienceMode = settingsPrefs.getString("experience_mode", "simple") ?: "simple"
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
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
    /** Final result of the most recent run; separate from live progress below. */
    var lastExecution by remember { mutableStateOf<ExecutionResult?>(null) }
    var liveProgress by remember {
        mutableStateOf<com.minis.aiautomationhub.script.ScriptExecutionProgress?>(null)
    }

    LaunchedEffect(runningScriptId) {
        val id = runningScriptId ?: return@LaunchedEffect
        var checks = 0
        while (!runner.isRunning(id) && checks < 20) {
            liveProgress = runner.progress(id)
            delay(50)
            checks++
        }
        while (runner.isRunning(id)) {
            liveProgress = runner.progress(id)
            delay(300)
        }
        liveProgress = null
    }

    /** TASK B: тап по порту выбирает источник связи */
    fun selectPort(stepId: String, portId: String) {
        pendingPort = if (pendingPort?.first == stepId && pendingPort?.second == portId) null else (stepId to portId)
    }

    var validationMessage by remember { mutableStateOf<String?>(null) }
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

    /** A wire gesture reorders executable top-level steps; it never creates decorative edges. */
    fun connectTo(stepId: String) {
        val from = pendingPort ?: return
        val current = editing ?: return
        if (from.second != "out") {
            validationMessage = "Выходы ветвей и циклов нельзя переназначить вручную. Настройте вложенные шаги в свойствах блока."
            pendingPort = null
            return
        }
        val reordered = reorderTopLevelStepAfter(current, from.first, stepId)
        if (reordered == null) {
            validationMessage = "Соединять можно только обычные шаги верхнего уровня. Ветви настройте внутри блока «Условие»."
        } else if (reordered.steps == current.steps) {
            validationMessage = "Эти шаги уже стоят в таком порядке"
        } else if (persist(reordered.copy(connections = emptyMap(), version = current.version + 1))) {
            validationMessage = "Порядок шагов изменён: выбранный блок будет выполнен сразу после источника"
        }
        pendingPort = null
    }

    var layout by remember(editing?.id) { mutableStateOf(editing?.layout ?: emptyMap()) }

    val graph: GraphModel? = remember(editing) {
        editing?.let { ScriptGraphBuilder.build(it) }
    }
    val issues: List<ValidationIssue> = remember(editing) {
        if (editing == null) emptyList() else runCatching { ScriptGraphValidator.validate(editing!!) }
            .getOrElse { listOf(ValidationIssue(Severity.ERROR, null, "Не удалось проверить сценарий. Проверьте импортированные данные.")) }
    }
    val preflightReport = remember(editing) { editing?.let(WorkflowPreflight::analyze) }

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
            "xPublish" -> ScriptStep.XPublishText("Текст публикации")
            "androidAction" -> ScriptStep.AndroidAppAction(
                operation = com.minis.aiautomationhub.script.AndroidActionOperation.WAIT_FOR_TEXT,
                targetPackage = "com.example.app", selector = "Continue"
            )
            "openUrl" -> ScriptStep.OpenUrl("https://example.com")
            else -> return
        }
        if (persist(current.copy(steps = current.steps + newStep, version = current.version + 1))) {
            // Open the property editor only after the new step is durably saved.
            // Otherwise a failed write leaves an editor for a step that does not exist.
            stepToEdit = newStep
            selectedStepId = newStep.id
            validationMessage = null
        }
    }

    fun deleteStep(stepId: String) {
        val current = editing ?: return
        val target = current.steps.firstNotNullOfOrNull { root ->
            findStepRecursively(root, stepId)
        } ?: return
        val removedIds = collectStepIdsRecursively(target)
        val saved = persist(
            current.copy(
                steps = removeStepRecursively(current.steps, stepId),
                connections = current.connections
                    .filterKeys { it !in removedIds }
                    .mapValues { (_, targets) -> targets.filterNot { it in removedIds } }
                    .filterValues { it.isNotEmpty() },
                layout = current.layout?.filterKeys { it !in removedIds },
                version = current.version + 1
            )
        )
        if (saved) {
            if (selectedStepId?.let { it in removedIds } == true) selectedStepId = null
            if (stepToEdit?.id?.let { it in removedIds } == true) stepToEdit = null
            pendingPort = pendingPort?.takeIf { it.first !in removedIds }
        }
    }

    fun moveStep(index: Int, direction: Int) {
        val current = editing ?: return
        val steps = current.steps.toMutableList()
        val target = index + direction
        if (target in steps.indices) {
            steps.add(target, steps.removeAt(index))
            // Manual reordering defines the execution order; discard old explicit edges
            // so a stale graph cannot contradict the reordered list.
            persist(current.copy(
                steps = steps.toList(),
                connections = emptyMap(),
                version = current.version + 1
            ))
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
            Column(modifier = Modifier.fillMaxWidth()) {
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
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ModeButton(
                        mode = EditorMode.List, current = mode, label = "СПИСОК ШАГОВ",
                        modifier = Modifier.weight(1f)
                    ) { mode = EditorMode.List }
                    ModeButton(
                        mode = EditorMode.Graph, current = mode, label = "ВИЗУАЛЬНАЯ СХЕМА",
                        modifier = Modifier.weight(1f)
                    ) { mode = EditorMode.Graph }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = if (mode == EditorMode.Graph)
                    "Собирайте сценарий узлами: перетащите блоки, коснитесь выходного порта, затем нужного блока — между ними появится связь. Масштабируйте и перемещайте полотно двумя пальцами."
                else
                    "Добавляйте шаги снизу и нажимайте на шаг, чтобы настроить его. Перед запуском проверьте предупреждения.",
                style = typography.bodyMedium,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 8.dp)
            )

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
                                onStepSelected = { stepId ->
                                    if (pendingPort != null) {
                                        connectTo(stepId)
                                    } else {
                                        selectedStepId = stepId
                                        editing?.steps?.firstOrNull { it.id == stepId }?.let { stepToEdit = it }
                                    }
                                },
                                onPortTap = ::selectPort,
                                pendingPort = pendingPort,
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
                                  onClick = { selectedStepId = step.id; stepToEdit = step },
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

                preflightReport?.let { report ->
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            "ПРЕДЗАПУСК · ${report.totalSteps} шагов · ${report.networkSteps} сетевых · ${report.externalWrites} потенциальных изменений",
                            style = typography.monoSmall,
                            color = if (report.hasBlockingIssues) colors.error else if (report.externalWrites > 0) colors.warning else colors.onSurfaceVariant
                        )
                        report.findings.take(2).forEach { finding ->
                            Text(
                                "ШАГ ${finding.stepNumber} · ${finding.category}: ${finding.explanation}",
                                style = typography.bodySmall,
                                color = if (finding.category == "ВНЕШНЕЕ ИЗМЕНЕНИЕ" || finding.category == "НЕТ ПОДТВЕРЖДЕНИЯ") colors.warning else colors.onSurfaceVariant
                            )
                        }
                        report.warnings.filter {
                            it.startsWith("СЕТЬ:") || it.startsWith("ВНЕШНИЕ ИЗМЕНЕНИЯ:") ||
                                it.startsWith("СЕКРЕТЫ:") || it.startsWith("ПРЕДУПРЕЖДЕНИЕ:")
                        }.take(3).forEach { warning ->
                            Text(warning, style = typography.bodySmall, color = colors.onSurfaceVariant)
                        }
                    }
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
                } else {
                    // Добавление шагов в профессиональном режиме.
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
                                    val failed = imported.count { !repository.saveScript(it, overwrite = true) }
                                    scripts = repository.getScripts()
                                    editing = scripts.firstOrNull { current -> current.id == editing?.id } ?: editing ?: scripts.firstOrNull()
                                    validationMessage = if (failed == 0) {
                                        "Импортировано сценариев: ${imported.size}"
                                    } else {
                                        "Импортировано: ${imported.size - failed}; не сохранено: $failed"
                                    }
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

                // PC-03: одна кнопка «Запустить/Остановить» для активного сценария
                val isThisRunning = runningScriptId == editing?.id
                Button(
                    onClick = {
                        val script = editing ?: return@Button
                        if (isThisRunning) {
                            runner.cancel(script.id)
                            validationMessage = "Отправлен запрос на остановку сценария"
                        } else if (issues.any { it.severity.name == "ERROR" } || preflightReport?.hasBlockingIssues == true) {
                            validationMessage = "Ошибка: исправьте критические проблемы сценария перед запуском"
                        } else {
                            runningScriptId = script.id
                            validationMessage = "Сценарий запущен: " + script.name
                            runScope.launch {
                                try {
                                    val result = runner.run(script)
                                    lastExecution = result
                                    validationMessage = "Выполнение завершено: " + when (result.status) {
                                        ScriptStatus.COMPLETED -> "успешно"
                                        ScriptStatus.FAILED -> "ошибка"
                                        ScriptStatus.CANCELLED -> "отменено"
                                        ScriptStatus.WAITING_CONFIRMATION -> "ожидает подтверждения"
                                        ScriptStatus.RUNNING -> "выполняется"
                                        ScriptStatus.QUEUED -> "в очереди"
                                    }
                                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                                    validationMessage = "Выполнение отменено"
                                    throw cancelled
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

                if (isThisRunning) {
                    val progressSnapshot = liveProgress
                    val progressTotal = progressSnapshot?.totalSteps ?: 0
                    val progressFraction = if (progressSnapshot != null && progressTotal > 0) {
                        progressSnapshot.completedStepIds.size.toFloat() / progressTotal
                    } else 0f
                    val currentStepLabel = when (progressSnapshot?.currentStepType) {
                        "SetVariable" -> "установка переменной"
                        "Condition" -> "проверка условия"
                        "Notification" -> "уведомление"
                        "Delay" -> "ожидание"
                        "Log" -> "запись в журнал"
                        "Foreach" -> "цикл по элементам"
                        "Loop" -> "цикл"
                        "UserConfirmation" -> "ожидание подтверждения"
                        "LaunchApp" -> "запуск приложения"
                        "XPublishText" -> "публикация в X"
                        "AndroidAppAction" -> "действие Android"
                        "OpenUrl" -> "открытие ссылки"
                        "BrowserAction" -> "действие в браузере"
                        "HttpRequest" -> "HTTP-запрос"
                        null -> "подготовка следующего шага"
                        else -> progressSnapshot?.currentStepType ?: "подготовка следующего шага"
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp)
                            .background(colors.surfaceElevated, RoundedCornerShape(2.dp))
                            .padding(12.dp)
                    ) {
                        Text("СЦЕНАРИЙ ВЫПОЛНЯЕТСЯ", style = typography.monoMedium, color = colors.plot)
                        Text(
                            text = "Сейчас: $currentStepLabel",
                            style = typography.bodyMedium,
                            color = colors.onSurface,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                        Text(
                            text = "Завершено шагов: ${progressSnapshot?.completedStepIds?.size ?: 0} / ${progressSnapshot?.totalSteps ?: (editing?.steps?.size ?: 0)}",
                            style = typography.monoSmall,
                            color = colors.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp, bottom = 8.dp)
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(colors.outlineVariant)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(progressFraction.coerceIn(0f, 1f))
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(colors.plot)
                            )
                        }
                    }
                }

                // Показываем результат последнего завершённого запуска отдельно от live-прогресса.
                lastExecution?.let { result ->
                    val topLevelStepIds = editing?.steps?.map { it.id }.orEmpty()
                    val completedStepIds = topLevelStepIds.filter { stepId ->
                        result.log.any { it.startsWith("✓ ${stepId.take(8)}") }
                    }
                    val totalSteps = topLevelStepIds.size
                    val progress = if (totalSteps > 0) completedStepIds.size.toFloat() / totalSteps else 0f
                    val statusLabel = when (result.status) {
                        ScriptStatus.COMPLETED -> "ЗАВЕРШЁН"
                        ScriptStatus.FAILED -> "ОШИБКА"
                        ScriptStatus.CANCELLED -> "ОТМЕНЁН"
                        ScriptStatus.WAITING_CONFIRMATION -> "ЖДЁТ ПОДТВЕРЖДЕНИЯ"
                        ScriptStatus.RUNNING -> "ВЫПОЛНЯЕТСЯ"
                        ScriptStatus.QUEUED -> "В ОЧЕРЕДИ"
                    }
                    val statusColor = when (result.status) {
                        ScriptStatus.COMPLETED -> colors.plot
                        ScriptStatus.FAILED -> colors.error
                        ScriptStatus.CANCELLED -> colors.onSurfaceVariant
                        ScriptStatus.WAITING_CONFIRMATION -> colors.warning
                        else -> colors.onSurfaceVariant
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp)
                            .background(colors.surfaceElevated, RoundedCornerShape(2.dp))
                            .padding(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            
                        ) {
                            Text(
                                text = "ПОСЛЕДНИЙ ЗАПУСК",
                                style = typography.monoSmall,
                                color = colors.onSurfaceVariant
                            )
                            Text(
                                text = statusLabel,
                                style = typography.monoSmall,
                                color = statusColor,
                                fontWeight = FontWeight.W600
                            )
                        }
                        Text(
                            text = "Длительность: ${result.durationMs / 1000}.${result.durationMs % 1000} с  ·  Шаги: ${completedStepIds.size} / $totalSteps",
                            style = typography.monoSmall,
                            color = colors.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp, bottom = 8.dp)
                        )
                        androidx.compose.foundation.layout.Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(colors.outlineVariant)
                        ) {
                            androidx.compose.foundation.layout.Box(
                                modifier = Modifier
                                    .fillMaxWidth(progress.coerceIn(0f, 1f))
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(statusColor)
                            )
                        }
                        if (result.log.isNotEmpty()) {
                            Text(
                                text = "Лог:",
                                style = typography.monoSmall,
                                color = colors.onSurfaceVariant,
                                modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)
                            )
                            result.log.takeLast(5).forEach { line ->
                                Text(
                                    text = line.take(120),
                                    style = typography.monoSmall,
                                    color = colors.onSurface,
                                    modifier = Modifier.padding(vertical = 1.dp)
                                )
                            }
                        }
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
                    if (current == null) {
                        validationMessage = "Ошибка: сценарий больше не выбран; изменения шага не сохранены"
                    } else {
                        val stepStillExists = current.steps.any { root ->
                            findStepRecursively(root, updatedStep.id) != null
                        }
                        if (!stepStillExists) {
                            validationMessage = "Ошибка: шаг уже удалён; повторно откройте редактор"
                            stepToEdit = null
                        } else {
                            val newSteps = replaceStepRecursively(current.steps, updatedStep)
                            if (persist(current.copy(
                                steps = newSteps,
                                version = current.version + 1
                            ))) {
                                validationMessage = "Шаг «${stepLabelOf(updatedStep)}» сохранён"
                                stepToEdit = null
                            }
                        }
                    }
                }
            )
        }

    }
}
}
}
}

/** Кнопка переключения режима редактора. */
@Composable
private fun ModeButton(
    mode: EditorMode,
    current: EditorMode,
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val colors = hubColors()
    val typography = hubTypography()
    val active = mode == current
    Box(
        modifier = modifier
            .sizeIn(minHeight = HubSpacing.minTouchTarget)
            .background(
                if (active) colors.plot else colors.surfaceElevated,
                RoundedCornerShape(2.dp)
            )
            .clickable { onClick() }
            .padding(horizontal = 6.dp, vertical = 10.dp),
        contentAlignment = androidx.compose.ui.Alignment.Center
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
            .sizeIn(minHeight = HubSpacing.minTouchTarget)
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
            .padding(vertical = 6.dp)
            .clickable { onClick() },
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
                text = stepLabelOf(step),
                style = typography.bodyLarge,
                color = colors.onSurface,
                maxLines = 1
            )
        }
        Box(
            modifier = Modifier
                .sizeIn(minWidth = HubSpacing.minTouchTarget, minHeight = HubSpacing.minTouchTarget)
                .clickable { onMoveUp() },
            contentAlignment = androidx.compose.ui.Alignment.Center
        ) {
            Text("↑", color = colors.onSurfaceVariant)
        }
        Box(
            modifier = Modifier
                .sizeIn(minWidth = HubSpacing.minTouchTarget, minHeight = HubSpacing.minTouchTarget)
                .clickable { onMoveDown() },
            contentAlignment = androidx.compose.ui.Alignment.Center
        ) {
            Text("↓", color = colors.onSurfaceVariant)
        }
        IconButton(onClick = onDelete) {
            Icon(Icons.Filled.Delete, contentDescription = "Удалить шаг", tint = colors.error)
        }
    }
}


/** Подпись шага для сообщений (общая для UI). */
internal fun stepLabelOf(step: ScriptStep): String = when (step) {
    is ScriptStep.SetVariable -> "переменная ${step.name}"
    is ScriptStep.Notification -> "уведомление"
    is ScriptStep.Delay -> "задержка"
    is ScriptStep.Log -> "журнал"
    is ScriptStep.LaunchApp -> "запуск приложения"
    is ScriptStep.XPublishText -> "публикация в X"
    is ScriptStep.AndroidAppAction -> "Android · ${step.operation.wireName}"
    is ScriptStep.OpenUrl -> "URL"
    is ScriptStep.Condition -> "условие"
    is ScriptStep.UserConfirmation -> "подтверждение"
    is ScriptStep.Loop -> "цикл"
    is ScriptStep.Foreach -> "перебор"
    is ScriptStep.HttpRequest -> "${step.method} ${step.url.take(30)}"
    is ScriptStep.BrowserAction -> "браузер ${step.operation.wireName}"
}
