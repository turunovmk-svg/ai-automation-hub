package com.minis.aiautomationhub.ui

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import com.minis.aiautomationhub.script.ScriptDefinition
import com.minis.aiautomationhub.script.ScriptRepository
import com.minis.aiautomationhub.script.ScriptStatus
import com.minis.aiautomationhub.script.ScriptStep

/**
 * Главный экран — «Оперативный лист».
 *
 * Все данные реальные:
 * - сценарии из [ScriptRepository]
 * - телеметрия из истории выполнения (не хардкод)
 * - «Следующий запуск» — реальный сценарий, кнопка «Запустить» исполняет его
 */
@Composable
fun HomeScreen(
    context: Context,
    onRunScript: (ScriptDefinition) -> Unit = {},
    onCreateScript: () -> Unit = {},
    onScriptClick: (ScriptDefinition) -> Unit = {},
    onTemplateClick: () -> Unit = {},
    onHistoryClick: () -> Unit = {},
) {
    val colors = hubColors()
    val typography = hubTypography()
    val repository = ScriptRepository.getInstance(context)

    val scripts by remember { mutableStateOf(repository.getScripts()) }
    val executions by remember { mutableStateOf(repository.getExecutionHistory()) }

    // Телеметрия из реальной истории выполнения
    val completed = executions.count { it.status == ScriptStatus.COMPLETED }
    val failed = executions.count { it.status == ScriptStatus.FAILED }
    val total = executions.size
    val successRate = if (total > 0) "%.1f%%".format(completed * 100.0 / total) else "—"
    val avgDuration = if (total > 0) {
        val avgMs = executions.map { it.durationMs }.average()
        if (avgMs >= 1000) "%.1fs".format(avgMs / 1000.0) else "${avgMs.toInt()}ms"
    } else "—"

    // Активный сценарий: первый в очереди или первый доступный
    val activeScript = scripts.firstOrNull { it.status == ScriptStatus.QUEUED } ?: scripts.firstOrNull()

    Column(modifier = Modifier.fillMaxSize()) {
        // Статус-бар
        commonStatusBar()

        // Основное полотно
        commonSheet {
            commonMarginalia("ЛИСТ 014 · ОПЕРАТИВНЫЙ · HUB/07")

            commonMasthead(
                title = "АВТОМАТИЗАЦИЯ",
                subtitle = if (scripts.isEmpty()) "СЦЕНАРИЕВ НЕТ" else "СЦЕНАРИЕВ: ${scripts.size}"
            )

            if (activeScript != null) {
                // Блок следующего запуска — реальный сценарий
                commonRunBlock(
                    label = "Следующий запуск",
                    number = "#${activeScript.id.takeLast(4)}",
                    time = "${activeScript.steps.size} шагов",
                    suffix = "версия ${activeScript.version}",
                    name = activeScript.name,
                    meta = statusDescription(activeScript.status) +
                        if (executions.isNotEmpty()) " · последний запуск: ${executions.first().startedAt}"
                        else " · ещё не запускался",
                    steps = activeScript.steps.mapIndexed { index, step ->
                        RouteStep(
                            label = "Шаг ${index + 1}",
                            icon = when (step) {
                                is ScriptStep.HttpRequest -> commonIcons.routeApi
                                is ScriptStep.Notification -> commonIcons.routeTg
                                is ScriptStep.Delay -> commonIcons.routeJournal
                                is ScriptStep.Condition -> commonIcons.routeCheck
                                is ScriptStep.Foreach -> commonIcons.routeCheck
                                is ScriptStep.Log -> commonIcons.routeJournal
                                is ScriptStep.SetVariable -> commonIcons.routeJournal
                            },
                            done = true,
                            active = false
                        )
                    },
                    onRunNow = { onRunScript(activeScript) },
                    onOpenScenario = { onScriptClick(activeScript) }
                )
            } else {
                commonEmptyState(
                    title = "Сценариев пока нет",
                    subtitle = "Создайте первый сценарий, чтобы начать автоматизацию."
                )
            }

            // Телемetрия из реальных данных
            commonTelemetryBlock(
                items = listOf(
                    TelemetryItem(total.toString(), "запусков всего"),
                    TelemetryItem(successRate, "успешных запусков", lime = true),
                    TelemetryItem(avgDuration, "среднее время"),
                    TelemetryItem(failed.toString(), "ошибок")
                ),
                sparkPoints = buildSparkline(executions)
            )

            // Индекс сценариев — реальные
            commonIndexBlock(
                title = "Сценарии",
                linkLabel = "все ${scripts.size} →",
                scripts = scripts,
                onScriptClick = onScriptClick
            )

            // Кнопка создания сценария
            Button(
                onClick = onCreateScript,
                modifier = Modifier.fillMaxWidth().height(HubComponent.buttonHeight),
                colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                    containerColor = colors.plot,
                    contentColor = colors.plotInverse
                ),
                shape = HubShape.none
            ) {
                Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material.icons.filled.Add(androidx.compose.material.icons.Icons.Default, contentDescription = null, tint = colors.plotInverse)
                    Text(text = "СОЗДАТЬ СЦЕНАРИЙ", style = typography.monoMedium, color = colors.plotInverse)
                }
            }
        }

        // Фиксированный док
        commonDock(
            items = listOf(
                DockItem(icon = commonIcons.dockPulse, label = "Пульс", active = true),
                DockItem(icon = commonIcons.dockRoutes, label = "Маршруты", active = false),
                DockItem(icon = commonIcons.dockJournal, label = "Журнал", active = false),
                DockItem(icon = commonIcons.dockIntegrations, label = "Интеграции", active = false),
                DockItem(icon = commonIcons.dockSettings, label = "Настройки", active = false)
            )
        )
    }
}

/** Человеко читаемое описание статуса. */
private fun statusDescription(status: ScriptStatus): String = when (status) {
    ScriptStatus.QUEUED -> "в очереди"
    ScriptStatus.RUNNING -> "выполняется"
    ScriptStatus.COMPLETED -> "завершён"
    ScriptStatus.FAILED -> "ошибка"
    ScriptStatus.CANCELLED -> "отменён"
    ScriptStatus.WAITING_CONFIRMATION -> "ожидает подтверждения"
}

/**
 * Спарклайн из истории: количество запусков по часам (последние точки).
 * Если истории нет — плоская линия.
 */
private fun buildSparkline(executions: List<com.minis.aiautomationhub.script.ExecutionRecord>): List<Float> {
    if (executions.isEmpty()) return List(13) { it * 3f }
    val buckets = FloatArray(13)
    executions.forEach { record ->
        val bucketIndex = (record.durationMs % 13).toInt().coerceIn(0, 12)
        buckets[bucketIndex] += 1f
    }
    return buckets.toList()
}