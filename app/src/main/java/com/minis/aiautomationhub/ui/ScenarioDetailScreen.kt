package com.minis.aiautomationhub.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.minis.aiautomationhub.script.ExecutionRecord
import com.minis.aiautomationhub.script.ExecutionResult
import com.minis.aiautomationhub.script.ScriptDefinition
import com.minis.aiautomationhub.script.AppSecrets
import com.minis.aiautomationhub.script.ScriptPreflight
import com.minis.aiautomationhub.script.ScriptRepository
import com.minis.aiautomationhub.script.ScriptStatus
import com.minis.aiautomationhub.script.ScriptStep
import kotlinx.coroutines.launch

@Composable
fun ScenarioDetailScreen(
    context: Context,
    scenarioId: String,
    onExportLog: () -> Unit = {},
    onRunNow: suspend (ScriptDefinition) -> ExecutionResult,
    onOpenEditor: (ScriptDefinition) -> Unit = {},
    onBackToHistory: () -> Unit = {},
) {
    val colors = hubColors()
    val typography = hubTypography()
    val repository = remember(context) { ScriptRepository.getInstance(context) }
    var refreshVersion by remember(scenarioId) { mutableStateOf(0) }
    val script = remember(scenarioId, refreshVersion) { repository.getScriptById(scenarioId) }
    val scope = rememberCoroutineScope()
    var isRunning by remember(scenarioId) { mutableStateOf(false) }
    var runMessage by remember(scenarioId) { mutableStateOf<String?>(null) }
    val records = remember(scenarioId, refreshVersion) {
        repository.getExecutionHistory().filter { it.scriptId == scenarioId }.take(30)
    }
    val latest = records.firstOrNull()

    Column(modifier = Modifier.fillMaxSize()) {
        commonSheet(scrollable = true) {
            commonMarginalia("ЛИСТ 014 · ИСТОРИЯ СЦЕНАРИЯ · HUB/07")
            commonMasthead(
                title = script?.name ?: "Сценарий не найден",
                subtitle = if (script == null) "ЗАПИСЬ НЕДОСТУПНА" else
                    "${script.steps.size} ШАГОВ · ВЕРСИЯ ${script.version}"
            )
            Button(
                onClick = onBackToHistory,
                modifier = Modifier.fillMaxWidth().padding(horizontal = HubSpacing.screenPadding, vertical = 8.dp),
                colors = ButtonDefaults.buttonColors(containerColor = colors.surfaceElevated),
                shape = RoundedCornerShape(2.dp)
            ) {
                Text("← В ЖУРНАЛ", style = typography.monoSmall, color = colors.onSurface)
            }

            if (script == null) {
                commonEmptyState(
                    title = "Сценарий недоступен",
                    subtitle = "Он мог быть удалён или синхронизация изменила локальные данные. Вернитесь в журнал и выберите существующую запись."
                )
            } else {
                Text(
                    text = "ЗАПИСЬ СЦЕНАРИЯ · ВЕРСИЯ ${script.version}",
                    style = typography.monoSmall,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = HubSpacing.screenPadding, vertical = 8.dp)
                )
                runMessage?.let { message ->
                    Text(
                        text = message,
                        style = typography.monoSmall,
                        color = if (message.contains("COMPLETED")) colors.plot else colors.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = HubSpacing.screenPadding, vertical = 4.dp)
                    )
                }
                val availableSecretNames = remember(scenarioId, refreshVersion) {
                    runCatching {
                        com.minis.aiautomationhub.script.ScriptSecretRequirements.usableNames(
                            AppSecrets.names().toSet(),
                            AppSecrets.corruptedNames()
                        )
                    }.getOrDefault(emptySet())
                }
                val preflight = remember(scenarioId, refreshVersion, script.id, script.version, script.steps, availableSecretNames) {
                    ScriptPreflight.inspect(script, availableSecretNames)
                }
                Column(
                    modifier = Modifier.fillMaxWidth()
                        .padding(horizontal = HubSpacing.screenPadding, vertical = 8.dp)
                        .background(colors.surfaceElevated, RoundedCornerShape(2.dp))
                        .padding(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("ПРОВЕРКА ПЕРЕД ЗАПУСКОМ", style = typography.monoSmall, color = colors.onSurfaceVariant)
                        Button(
                            onClick = { refreshVersion++ },
                            colors = ButtonDefaults.buttonColors(containerColor = colors.background),
                            shape = RoundedCornerShape(2.dp)
                        ) {
                            Text("ОБНОВИТЬ", style = typography.monoSmall, color = colors.onSurface)
                        }
                    }
                    Text(
                        text = "${preflight.stepCount} шагов · ${preflight.warningCount} предупреждений",
                        style = typography.monoMedium,
                        color = colors.onSurface,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                    Text(
                        text = if (preflight.canRun) "Ошибок, блокирующих запуск, не найдено. Внешние действия всё равно могут требовать подтверждения."
                               else "Запуск заблокирован: исправьте ошибки ниже.",
                        style = typography.monoSmall,
                        color = if (preflight.canRun) colors.onSurfaceVariant else Color(0xFFFF6A55),
                        modifier = Modifier.padding(top = 6.dp)
                    )
                    if (preflight.missingSecrets.isNotEmpty()) {
                        Text(
                            text = "НЕ ХВАТАЕТ СЕКРЕТОВ: ${preflight.missingSecrets.joinToString(", ")}. Добавьте их в разделе «Секреты».",
                            style = typography.monoSmall,
                            color = Color(0xFFFF6A55),
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }
                    preflight.validationIssues.take(5).forEach { issue ->
                        val stepNumber = issue.stepId?.let { stepId ->
                            preflight.actions.firstOrNull { it.stepId == stepId }?.index
                        }
                        Text(
                            text = "${if (issue.severity.name == "ERROR") "ОШИБКА" else "ПРЕДУПРЕЖДЕНИЕ"}${stepNumber?.let { " · ШАГ $it" } ?: ""}: ${issue.message}",
                            style = typography.monoSmall,
                            color = if (issue.severity.name == "ERROR") Color(0xFFFF6A55) else colors.onSurfaceVariant,
                            modifier = Modifier.padding(top = 5.dp)
                        )
                    }
                    if (preflight.validationIssues.size > 5) {
                        Text(
                            text = "Ещё проблем: ${preflight.validationIssues.size - 5}",
                            style = typography.monoSmall,
                            color = colors.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                    preflight.actions.take(12).forEach { action ->
                        Text(
                            text = "${action.index.toString().padStart(2, '0')} · ${action.label} — ${action.effect}${if (action.requiresConfirmation) " · подтверждение" else ""}",
                            style = typography.monoSmall,
                            color = colors.onSurface,
                            modifier = Modifier.padding(top = 5.dp)
                        )
                    }
                    if (preflight.actions.size > 12) {
                        Text(
                            text = "Показаны первые 12 действий из ${preflight.actions.size}.",
                            style = typography.monoSmall,
                            color = colors.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = HubSpacing.screenPadding, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            if (!isRunning) scope.launch {
                                isRunning = true
                                runMessage = null
                                try {
                                    val result = onRunNow(script)
                                    refreshVersion++
                                    runMessage = "РЕЗУЛЬТАТ ЗАПУСКА: ${result.status}"
                                } catch (_: Exception) {
                                    runMessage = "Запуск не завершён штатно. Проверьте журнал выполнения."
                                } finally {
                                    isRunning = false
                                }
                            }
                        },
                        enabled = !isRunning && preflight.canRun,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = colors.plot),
                        shape = RoundedCornerShape(2.dp)
                    ) {
                        Text(
                            if (isRunning) "ВЫПОЛНЯЕТСЯ…" else "ЗАПУСТИТЬ",
                            color = Color.Black,
                            style = typography.monoSmall
                        )
                    }
                    Button(
                        onClick = { onOpenEditor(script) },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = colors.surfaceElevated),
                        shape = RoundedCornerShape(2.dp)
                    ) { Text("ИЗМЕНИТЬ", color = colors.onSurface, style = typography.monoSmall) }
                }

                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = HubSpacing.screenPadding, vertical = 12.dp)
                        .background(colors.surfaceElevated, RoundedCornerShape(2.dp)).padding(12.dp)
                ) {
                    Text("ШАГИ СЦЕНАРИЯ", style = typography.monoSmall, color = colors.onSurfaceVariant)
                    if (script.steps.isEmpty()) {
                        Text(
                            "Шагов пока нет. Откройте редактор, чтобы добавить первый шаг.",
                            style = typography.monoSmall,
                            color = colors.onSurface,
                            modifier = Modifier.padding(top = 10.dp)
                        )
                    } else {
                        script.steps.forEachIndexed { index, step ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Text(
                                    text = (index + 1).toString().padStart(2, '0'),
                                    style = typography.monoSmall,
                                    color = colors.plot,
                                    modifier = Modifier.padding(end = 10.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(stepTitle(step), style = typography.monoMedium, color = colors.onSurface)
                                    Text(
                                        text = "ID ${step.id.take(8)}",
                                        style = typography.monoSmall,
                                        color = colors.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                Text(
                    text = "ИСТОРИЯ ВЫПОЛНЕНИЙ · ${records.size}",
                    style = typography.monoSmall,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(start = HubSpacing.screenPadding, top = 12.dp, end = HubSpacing.screenPadding, bottom = 6.dp)
                )
                if (records.isEmpty()) {
                    commonEmptyState(
                        title = "Запусков нет",
                        subtitle = "История появится после первого реального выполнения сценария."
                    )
                } else {
                    records.forEach { record ->
                        ExecutionRecordRow(record = record)
                    }
                    if (latest != null) {
                        Text(
                            text = "ПОСЛЕДНИЙ ЖУРНАЛ",
                            style = typography.monoSmall,
                            color = colors.onSurfaceVariant,
                            modifier = Modifier.padding(start = HubSpacing.screenPadding, top = 14.dp, end = HubSpacing.screenPadding)
                        )
                        latest.log.forEach { line ->
                            Text(
                                text = line.take(500),
                                style = typography.monoSmall,
                                color = colors.onSurface,
                                modifier = Modifier.padding(horizontal = HubSpacing.screenPadding, vertical = 3.dp)
                            )
                        }
                    }
                }

                Button(
                    onClick = onExportLog,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = HubSpacing.screenPadding, vertical = 16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = colors.surfaceElevated),
                    shape = RoundedCornerShape(2.dp)
                ) {
                    Text("ЭКСПОРТ ЛОГА", style = typography.monoSmall, color = colors.onSurface)
                }
            }
        }
    }
}

@Composable
private fun ExecutionRecordRow(record: ExecutionRecord) {
    val colors = hubColors()
    val typography = hubTypography()
    val statusColor = when (record.status) {
        ScriptStatus.COMPLETED -> colors.plot
        ScriptStatus.FAILED -> colors.error
        ScriptStatus.CANCELLED, ScriptStatus.WAITING_CONFIRMATION -> colors.warning
        else -> colors.onSurfaceVariant
    }
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = HubSpacing.screenPadding, vertical = 5.dp)
            .background(colors.surfaceElevated, RoundedCornerShape(2.dp)).padding(10.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(record.status.name, style = typography.monoSmall, color = statusColor)
            Text(
                if (record.durationMs >= 1000) "${record.durationMs / 1000.0}s" else "${record.durationMs}ms",
                style = typography.monoSmall,
                color = colors.onSurfaceVariant
            )
        }
        Text(record.startedAt, style = typography.monoSmall, color = colors.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
        if (record.finishedAt != null) {
            Text("Завершён: ${record.finishedAt}", style = typography.monoSmall, color = colors.onSurfaceVariant)
        }
    }
}

private fun stepTitle(step: ScriptStep): String = when (step) {
    is ScriptStep.SetVariable -> "Переменная · ${step.name}"
    is ScriptStep.Notification -> "Уведомление"
    is ScriptStep.Delay -> "Задержка · ${step.ms} мс"
    is ScriptStep.Log -> "Запись в журнал"
    is ScriptStep.Condition -> "Условие · ${step.operator}"
    is ScriptStep.Foreach -> "Для каждого · ${step.collectionVariable}"
    is ScriptStep.Loop -> "Цикл · ${step.count} итераций"
    is ScriptStep.UserConfirmation -> "Подтверждение пользователя"
    is ScriptStep.LaunchApp -> "Запуск приложения"
    is ScriptStep.TermuxCommand -> "Команда Termux"
    is ScriptStep.XPublishText -> "Публикация текста в X"
    is ScriptStep.AndroidAppAction -> "Действие Android · ${step.operation.wireName}"
    is ScriptStep.OpenUrl -> "Открыть URL"
    is ScriptStep.BrowserAction -> "Действие браузера · ${step.operation}"
    is ScriptStep.HttpRequest -> "HTTP · ${step.method}"
}
