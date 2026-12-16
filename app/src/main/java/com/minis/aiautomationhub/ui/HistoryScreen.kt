package com.minis.aiautomationhub.ui

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.minis.aiautomationhub.script.ExecutionRecord
import com.minis.aiautomationhub.ui.hubColors
import com.minis.aiautomationhub.ui.hubTypography
import com.minis.aiautomationhub.script.ScriptDefinition
import com.minis.aiautomationhub.script.ScriptRepository
import com.minis.aiautomationhub.script.ScriptStatus
import com.minis.aiautomationhub.script.ScriptStep
import com.minis.aiautomationhub.ui.RouteStep
import com.minis.aiautomationhub.ui.CommonIcons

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

    var scripts by remember { mutableStateOf(repository.getScripts()) }
    var executionHistory by remember { mutableStateOf(repository.getExecutionHistory()) }
    val lifecycleOwner = LocalLifecycleOwner.current

    // The history destination may remain composed while another screen runs a
    // workflow. Refresh from durable storage whenever the user returns to it.
    DisposableEffect(lifecycleOwner, repository) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                scripts = repository.getScripts()
                executionHistory = repository.getExecutionHistory()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var selectedRecordId by remember { mutableStateOf<String?>(null) }
    val recent = executionHistory.firstOrNull { it.id == selectedRecordId }
        ?: executionHistory.firstOrNull()

    Column(modifier = Modifier.fillMaxSize()) {
        // Статус-бар
        commonStatusBar()

        // Основное полотно
        commonSheet {
            commonMarginalia("ЛИСТ 014 · ЖУРНАЛ · HUB/07")

            commonMasthead(
                title = "Журнал",
                subtitle = if (executionHistory.isEmpty()) "ЗАПУСКОВ НЕТ" else "ЗАПУСКОВ: ${executionHistory.size}"
            )

            // TASK G: список ВСЕХ записей (выбор = детали)
            if (executionHistory.size > 1) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = HubSpacing.screenPadding, top = 12.dp, end = HubSpacing.screenPadding)
                ) {
                    Text(
                        text = "ЗАПИСИ (${executionHistory.size})",
                        style = typography.monoSmall,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 6.dp)
                    )
                    executionHistory.take(20).forEach { record ->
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
                                .clickable { selectedRecordId = record.id }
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
                    if (executionHistory.size > 20) {
                        Text(
                            text = "… и ещё ${executionHistory.size - 20}",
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
                    title = "Журнал пуст",
                    subtitle = "Запустите сценарий в разделе Маршруты, и здесь появится история выполнения."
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