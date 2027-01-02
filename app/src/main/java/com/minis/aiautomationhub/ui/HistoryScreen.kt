package com.minis.aiautomationhub.ui

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.repeatOnLifecycle
import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.minis.aiautomationhub.script.ExecutionRecord
import com.minis.aiautomationhub.persistent.PersistentTaskRepository
import com.minis.aiautomationhub.persistent.PersistentExecutionService
import com.minis.aiautomationhub.persistent.PersistentTaskRuntime
import com.minis.aiautomationhub.persistent.persistentTaskShowsLiveControls
import com.minis.aiautomationhub.persistent.PersistentExecutionResult
import com.minis.aiautomationhub.persistent.PersistentTaskSnapshot
import com.minis.aiautomationhub.persistent.PersistentTaskState
import com.minis.aiautomationhub.persistent.PersistentTaskStoreResult
import com.minis.aiautomationhub.persistent.PersistentTaskWriteResult
import com.minis.aiautomationhub.ui.hubColors
import com.minis.aiautomationhub.ui.hubTypography
import com.minis.aiautomationhub.script.ScriptDefinition
import com.minis.aiautomationhub.script.ScriptRepository
import com.minis.aiautomationhub.script.ScriptStatus
import com.minis.aiautomationhub.ui.RouteStep
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay

/**
 * Экран «Журнал» — реальная история выполнения сценариев.
 *
 * Данные берутся из [ScriptRepository.getExecutionHistory].
 * Лог последнего запуска отображается построчно.
 */
@Composable
fun HistoryScreen(
    context: Context,
    onScriptClick: (ScriptDefinition) -> Unit = {},
    onExportLog: () -> Unit = {},
) {
    val colors = hubColors()
    val typography = hubTypography()
    val repository = ScriptRepository.getInstance(context)
    val persistentActionScope = rememberCoroutineScope()
    var persistentActionMessage by remember { mutableStateOf<String?>(null) }

    var scripts by remember { mutableStateOf(repository.getScripts()) }
    var executionHistory by remember { mutableStateOf(repository.getExecutionHistory()) }
    val persistentRepository = remember(context) { PersistentTaskRepository.from(context) }
    var persistentTasks by remember { mutableStateOf(emptyList<PersistentTaskSnapshot>()) }
    var persistentTaskError by remember { mutableStateOf<String?>(null) }

    fun refreshPersistentTasks() {
        when (val result = persistentRepository.list()) {
            is PersistentTaskStoreResult.Success -> {
                persistentTasks = result.tasks
                persistentTaskError = null
            }
            is PersistentTaskStoreResult.Failure -> {
                persistentTaskError = "Не удалось прочитать состояние длительных задач: " + result.reason.name
            }
        }
    }

    LaunchedEffect(persistentRepository) {
        // Initialize the process singleton so restart recovery runs before displaying persisted state.
        PersistentTaskRuntime.getInstance(context)
        refreshPersistentTasks()
    }

    // Repository snapshots are not observable: refresh when returning to the app.
    val lifecycleOwner = LocalLifecycleOwner.current

    // Keep the journal live only while it is visible. Polling a back-stack screen while the
    // Activity is paused wastes work and can refresh stale UI behind another destination.
    val hasActivePersistentTasks = shouldPollPersistentTasks(persistentTasks)
    LaunchedEffect(hasActivePersistentTasks, lifecycleOwner) {
        if (!hasActivePersistentTasks) return@LaunchedEffect
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                delay(1_000L)
                refreshPersistentTasks()
            }
        }
    }
    DisposableEffect(lifecycleOwner, repository) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                scripts = repository.getScripts()
                executionHistory = repository.getExecutionHistory()
                refreshPersistentTasks()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var selectedRecordId by remember { mutableStateOf<String?>(null) }
    var historyFilter by remember { mutableStateOf(ExecutionHistoryFilter.ALL) }
    val filteredHistory = filterExecutionHistory(executionHistory, historyFilter)
    val recent = filteredHistory.firstOrNull { it.id == selectedRecordId }
        ?: filteredHistory.firstOrNull()

    Column(modifier = Modifier.fillMaxSize()) {
        // Статус-бар

        // Основное полотно
        commonSheet {
            commonMarginalia("ЛИСТ 014 · ЖУРНАЛ · HUB/07")

            commonMasthead(
                title = "Журнал",
                subtitle = if (executionHistory.isEmpty()) "ЗАПУСКОВ НЕТ" else "ЗАПУСКОВ: ${executionHistory.size}"
            )
            if (persistentTasks.isNotEmpty() || persistentTaskError != null) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = HubSpacing.screenPadding, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("ДЛИТЕЛЬНЫЕ ЗАДАЧИ · PERSISTENT MODE", style = typography.monoSmall, color = colors.plot)
                    persistentTaskError?.let { error ->
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(error, style = typography.bodySmall, color = colors.error)
                            Button(
                                onClick = { refreshPersistentTasks() },
                                modifier = Modifier.height(HubComponent.ghostButtonHeight),
                                colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent),
                                shape = HubShape.none
                            ) {
                                Text("ПОВТОРИТЬ", style = typography.monoSmall, color = colors.error)
                            }
                        }
                    }
                    persistentTasks.take(10).forEach { task ->
                        val stateColor = when (task.state) {
                            PersistentTaskState.COMPLETED -> colors.plot
                            PersistentTaskState.FAILED -> colors.error
                            PersistentTaskState.STOPPED -> colors.onSurfaceVariant
                            PersistentTaskState.RECOVERY_REQUIRED -> colors.warning
                            PersistentTaskState.WAITING_APPROVAL -> colors.warning
                            else -> colors.onSurface
                        }
                        Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = (scripts.firstOrNull { it.id == task.sourceScriptId }?.name ?: task.sourceScriptId).take(80),
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    style = typography.monoSmall,
                                    color = colors.onSurface
                                )
                                Text(persistentTaskStateLabel(task.state), style = typography.monoSmall, color = stateColor)
                            }
                            Text(
                                "Шаги: " + task.completedSteps + "/" + task.limits.maxSteps,
                                style = typography.bodySmall,
                                color = colors.onSurfaceVariant
                            )
                            if (task.state == PersistentTaskState.RECOVERY_REQUIRED) {
                                Text(
                                    "Требуется ручное восстановление. Автоматический перезапуск запрещён.",
                                    style = typography.bodySmall,
                                    color = colors.warning
                                )
                                Button(
                                    onClick = {
                                        persistentActionScope.launch {
                                            val script = repository.getScriptById(task.sourceScriptId)
                                            if (script == null) {
                                                persistentActionMessage = "Сценарий не найден; восстановление невозможно."
                                            } else {
                                                val serviceReady = runCatching {
                                                    PersistentExecutionService.start(context)
                                                }.isSuccess
                                                if (!serviceReady) {
                                                    persistentActionMessage = "Не удалось запустить фоновую службу. Возобновление не выполнено."
                                                } else {
                                                    when (val result = PersistentTaskRuntime.getInstance(context).resume(script, task.taskId)) {
                                                        is PersistentExecutionResult.Finished -> persistentActionMessage = "Восстановление завершено: " + persistentTaskStateLabel(result.task.state)
                                                        is PersistentExecutionResult.Rejected -> persistentActionMessage = "Восстановление отклонено: " + result.reason.name
                                                    }
                                                }
                                                refreshPersistentTasks()
                                            }
                                        }
                                    },
                                    modifier = Modifier.height(HubComponent.ghostButtonHeight),
                                    colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent),
                                    shape = HubShape.none
                                ) { Text("ПРОВЕРИТЬ ЧЕКПОИНТ И ВОЗОБНОВИТЬ", style = typography.monoSmall, color = colors.warning) }
                            }
                            if (persistentTaskShowsLiveControls(task.state)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        enabled = task.state == PersistentTaskState.RUNNING,
                                        onClick = {
                                            val accepted = PersistentTaskRuntime.getInstance(context).requestPause(task.taskId)
                                            persistentActionMessage = if (accepted) {
                                                "Пауза запрошена. Она будет подтверждена только на безопасной контрольной точке."
                                            } else {
                                                "Не удалось запросить паузу: активный исполнитель не найден или состояние изменилось."
                                            }
                                            refreshPersistentTasks()
                                        },
                                        modifier = Modifier.height(HubComponent.ghostButtonHeight),
                                        colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent),
                                        shape = HubShape.none
                                    ) { Text(if (task.state == PersistentTaskState.RUNNING) "ПАУЗА" else "ПАУЗА ЗАПРОШЕНА", style = typography.monoSmall, color = colors.warning) }
                                    Button(
                                        onClick = {
                                            val accepted = PersistentTaskRuntime.getInstance(context).requestStop(task.taskId)
                                            persistentActionMessage = if (accepted) {
                                                "Остановка запрошена; статус изменится после подтверждённой отмены движком."
                                            } else {
                                                "Активный исполнитель не найден. Автоматический повтор запрещён; требуется восстановление."
                                            }
                                            refreshPersistentTasks()
                                        },
                                        modifier = Modifier.height(HubComponent.ghostButtonHeight),
                                        colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent),
                                        shape = HubShape.none
                                    ) { Text("ОСТАНОВИТЬ", style = typography.monoSmall, color = colors.error) }
                                }
                            }
                            if (task.state == PersistentTaskState.WAITING_APPROVAL && task.pendingApprovalId != null) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = {
                                            persistentActionScope.launch {
                                                val script = repository.getScriptById(task.sourceScriptId)
                                                if (script == null) {
                                                    persistentActionMessage = "Сценарий не найден; действие не одобрено."
                                                } else {
                                                    val serviceReady = runCatching {
                                                        PersistentExecutionService.start(context)
                                                    }.isSuccess
                                                    if (!serviceReady) {
                                                        persistentActionMessage = "Не удалось запустить фоновую службу. Действие не одобрено."
                                                    } else {
                                                        when (val result = PersistentTaskRuntime.getInstance(context).approve(script, task.pendingApprovalId, task.taskId)) {
                                                            is PersistentExecutionResult.Finished -> persistentActionMessage = "Решение обработано: " + persistentTaskStateLabel(result.task.state)
                                                            is PersistentExecutionResult.Rejected -> persistentActionMessage = "Одобрение отклонено: " + result.reason.name
                                                        }
                                                    }
                                                    refreshPersistentTasks()
                                                }
                                            }
                                        },
                                        modifier = Modifier.height(HubComponent.ghostButtonHeight),
                                        colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent),
                                        shape = HubShape.none
                                    ) { Text("ОДОБРИТЬ", style = typography.monoSmall, color = colors.plot) }
                                    Button(
                                        onClick = {
                                            val script = repository.getScriptById(task.sourceScriptId)
                                            persistentActionMessage = if (script == null) {
                                                "Сценарий не найден; действие не отклонено."
                                            } else when (val result = PersistentTaskRuntime.getInstance(context).reject(script, task.pendingApprovalId, task.taskId)) {
                                                is PersistentExecutionResult.Finished -> "Действие отклонено."
                                                is PersistentExecutionResult.Rejected -> "Отклонение не выполнено: " + result.reason.name
                                            }
                                            refreshPersistentTasks()
                                        },
                                        modifier = Modifier.height(HubComponent.ghostButtonHeight),
                                        colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent),
                                        shape = HubShape.none
                                    ) { Text("ОТКЛОНИТЬ", style = typography.monoSmall, color = colors.error) }
                                }
                            }
                            persistentActionMessage?.let { message ->
                                Text(message, style = typography.bodySmall, color = colors.onSurfaceVariant)
                            }
                            if (task.state in setOf(PersistentTaskState.COMPLETED, PersistentTaskState.FAILED, PersistentTaskState.STOPPED)) {
                                Button(
                                    onClick = {
                                        when (persistentRepository.delete(task.taskId, task.revision)) {
                                            is PersistentTaskWriteResult.Saved -> refreshPersistentTasks()
                                            is PersistentTaskWriteResult.Failure -> persistentTaskError = "Не удалось удалить запись длительной задачи."
                                        }
                                    },
                                    modifier = Modifier.height(HubComponent.ghostButtonHeight),
                                    colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent),
                                    shape = HubShape.none
                                ) {
                                    Text("УДАЛИТЬ ЗАПИСЬ", style = typography.monoSmall, color = colors.onSurfaceVariant)
                                }
                            }
                        }
                    }
                    if (persistentTasks.size > 10) {
                        Text("Показаны первые 10 из " + persistentTasks.size + " записей.", style = typography.bodySmall, color = colors.onSurfaceVariant)
                    }
                }
            }


            // Compact filters keep long journals usable without hiding the source data.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = HubSpacing.screenPadding, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = historyFilter == ExecutionHistoryFilter.ALL,
                    onClick = { historyFilter = ExecutionHistoryFilter.ALL; selectedRecordId = null },
                    label = { Text("Все " + executionHistory.size, style = typography.labelMedium) }
                )
                FilterChip(
                    selected = historyFilter == ExecutionHistoryFilter.SUCCESS,
                    onClick = { historyFilter = ExecutionHistoryFilter.SUCCESS; selectedRecordId = null },
                    label = { Text("Успешно", style = typography.labelMedium) }
                )
                FilterChip(
                    selected = historyFilter == ExecutionHistoryFilter.ATTENTION,
                    onClick = { historyFilter = ExecutionHistoryFilter.ATTENTION; selectedRecordId = null },
                    label = { Text("Внимание", style = typography.labelMedium) }
                )
            }

            // Filtered persisted records; selecting one opens its real details.
            if (filteredHistory.size > 1) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = HubSpacing.screenPadding, top = 12.dp, end = HubSpacing.screenPadding)
                ) {
                    Text(
                        text = "ЗАПИСИ (${filteredHistory.size})",
                        style = typography.monoSmall,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 6.dp)
                    )
                    filteredHistory.take(20).forEach { record ->
                        val statusColor = when (record.status) {
                            ScriptStatus.COMPLETED -> colors.plot
                            ScriptStatus.FAILED -> colors.error
                            ScriptStatus.CANCELLED -> colors.warning
                            ScriptStatus.WAITING_CONFIRMATION -> colors.warning
                            else -> colors.onSurfaceVariant
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(role = Role.Button, onClickLabel = "Открыть запись запуска") { selectedRecordId = record.id }
                                .padding(vertical = 5.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = record.scriptName,
                                style = typography.monoSmall,
                                color = colors.onSurface,
                                maxLines = 1
                            )
                            Text(
                                text = record.status.name,
                                style = typography.monoSmall,
                                color = statusColor
                            )
                            Text(
                                text = record.startedAt.substringAfter(" "),
                                style = typography.monoSmall,
                                color = colors.onSurfaceVariant
                            )
                        }
                    }
                    if (filteredHistory.size > 20) {
                        Text(
                            text = "… и ещё ${filteredHistory.size - 20}",
                            style = typography.monoSmall,
                            color = colors.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 4.dp)
                        )
                    }
                }
            }

            if (recent != null) {
                // Детали выбранной записи — реальная запись
                commonRunBlock(
                    label = "Последний запуск",
                    number = recent.status.name,
                    time = if (recent.durationMs >= 1000)
                        "%.1fs".format(recent.durationMs / 1000.0) else "${recent.durationMs}ms",
                    suffix = formatDuration(recent),
                    name = recent.scriptName,
                    meta = "запущен ${recent.startedAt}" +
                        if (recent.finishedAt != null) " · завершён ${recent.finishedAt}" else "",
                    steps = executionStepLabels(recent),
                    onRunNow = {
                        val script = scripts.firstOrNull { it.id == recent.scriptId }
                        if (script != null) onScriptClick(script)
                    },
                    onOpenScenario = {
                        val script = scripts.firstOrNull { it.id == recent.scriptId }
                        if (script != null) onScriptClick(script)
                    }
                )

                // Лог последнего запуска — реальные строки
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = HubSpacing.screenPadding, top = 20.dp, end = HubSpacing.screenPadding)
                ) {
                    Text(
                        text = "Лог выполнения",
                        style = typography.titleLarge,
                        color = colors.onSurface,
                        modifier = Modifier.padding(bottom = 10.dp)
                    )
                    recent.log.forEach { line ->
                        Text(
                            text = line,
                            style = typography.monoSmall,
                            color = colors.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 2.dp)
                        )
                    }
                }
            } else {
                commonEmptyState(
                    title = if (executionHistory.isEmpty()) "Журнал пуст" else "Нет записей по фильтру",
                    subtitle = if (executionHistory.isEmpty()) {
                        "Запустите сценарий в разделе Маршруты, и здесь появится история выполнения."
                    } else {
                        "Выберите другой фильтр, чтобы посмотреть остальные операции."
                    }
                )
            }

            // Индекс сценариев (для перехода к ним)
            commonIndexBlock(
                title = "Сценарии",
                linkLabel = "все ${scripts.size} →",
                scripts = scripts,
                onScriptClick = onScriptClick
            )

            // Кнопка экспорта
            Button(
                onClick = onExportLog,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(HubComponent.ghostButtonHeight),
                colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent),
                shape = HubShape.none
            ) {
                Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    Text(text = "📤", style = typography.monoMedium, color = colors.onSurface)
                    Text(text = "ЭКСПОРТ ЛОГА →", style = typography.monoMedium, color = colors.onSurface)
                }
            }
        }

        // Фиксированный док
    }
}

/** Форматирование длительности человекочитаемо. */
private fun formatDuration(record: ExecutionRecord): String {
    val seconds = record.durationMs / 1000.0
    return "длительность " + if (seconds >= 1) "%.1f с".format(seconds) else "${record.durationMs} мс"
}

/**
 * Метки для цепочки шагов на баннере запуска: каждая строка лога
 * соответствует выполненному шагу.
 */
private fun executionStepLabels(record: ExecutionRecord): List<RouteStep> {
    val icons = mapOf(
        "Переменная" to commonIcons.routeJournal,
        "Уведомление" to commonIcons.routeTg,
        "Задержка" to commonIcons.routeClock,
        "HTTP" to commonIcons.routeApi,
        "Условие" to commonIcons.routeCheck,
        "Цикл" to commonIcons.routeCheck,
        "Лог" to commonIcons.routeJournal,
        "Ошибка" to commonIcons.routeCheck
    )
    return record.log
        .filter { it.isNotBlank() }
        .take(6)
        .map { line ->
            val icon = icons.entries.firstOrNull { line.startsWith(it.key) }?.value ?: commonIcons.routeJournal
            RouteStep(
                label = if (line.length > 24) line.take(24) + "…" else line,
                icon = icon,
                done = true,
                active = false
            )
        }
}

internal enum class ExecutionHistoryFilter { ALL, SUCCESS, ATTENTION }

internal fun filterExecutionHistory(
    records: List<ExecutionRecord>,
    filter: ExecutionHistoryFilter
): List<ExecutionRecord> = when (filter) {
    ExecutionHistoryFilter.ALL -> records
    ExecutionHistoryFilter.SUCCESS -> records.filter { it.status == ScriptStatus.COMPLETED }
    ExecutionHistoryFilter.ATTENTION -> records.filter {
        it.status == ScriptStatus.FAILED ||
            it.status == ScriptStatus.CANCELLED ||
            it.status == ScriptStatus.WAITING_CONFIRMATION
    }
}

/** Poll only while a task can still change without an explicit user action. */
internal fun shouldPollPersistentTasks(tasks: List<PersistentTaskSnapshot>): Boolean =
    tasks.any { it.state == PersistentTaskState.RUNNING || it.state == PersistentTaskState.PAUSE_REQUESTED }

/** Stable Russian labels for persisted lifecycle states; raw enum names are implementation details. */
internal fun persistentTaskStateLabel(state: PersistentTaskState): String = when (state) {
    PersistentTaskState.IDLE -> "Ожидает запуска"
    PersistentTaskState.RUNNING -> "Выполняется"
    PersistentTaskState.PAUSE_REQUESTED -> "Пауза запрошена"
    PersistentTaskState.PAUSED -> "Приостановлена"
    PersistentTaskState.WAITING_APPROVAL -> "Ожидает подтверждения"
    PersistentTaskState.RECOVERY_REQUIRED -> "Требует восстановления"
    PersistentTaskState.COMPLETED -> "Завершена"
    PersistentTaskState.FAILED -> "Ошибка"
    PersistentTaskState.STOPPED -> "Остановлена"
}
