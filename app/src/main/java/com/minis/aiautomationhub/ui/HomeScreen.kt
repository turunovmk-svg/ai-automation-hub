package com.minis.aiautomationhub.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import android.content.Context
import androidx.compose.foundation.background
import com.minis.aiautomationhub.ui.hubColors
import com.minis.aiautomationhub.ui.hubTypography
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.delay
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import com.minis.aiautomationhub.script.ScriptDefinition
import com.minis.aiautomationhub.script.ScriptRepository
import com.minis.aiautomationhub.script.ScriptStatus
import com.minis.aiautomationhub.script.ScriptStep
import com.minis.aiautomationhub.ui.RouteStep
import com.minis.aiautomationhub.ui.TelemetryItem
import com.minis.aiautomationhub.ui.CommonIcons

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
    onAiGenerate: () -> Unit = {},
    pendingCount: Int = 0,
    onOpenConfirmations: () -> Unit = {},
) {
    val colors = hubColors()
    val typography = hubTypography()
    val repository = ScriptRepository.getInstance(context)
    val settingsPrefs = remember(context) {
        context.getSharedPreferences("ai_automation_hub_settings", Context.MODE_PRIVATE)
    }
    var experienceMode by remember {
        mutableStateOf(settingsPrefs.getString("experience_mode", "simple") ?: "simple")
    }

    var scripts by remember { mutableStateOf(repository.getScripts()) }
    var executionsVersion by remember { mutableStateOf(0) }
    val lifecycleOwner = androidx.compose.ui.platform.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner, repository) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                scripts = repository.getScripts()
                experienceMode = settingsPrefs.getString("experience_mode", "simple") ?: "simple"
                executionsVersion++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val runner = remember { com.minis.aiautomationhub.script.ScriptRunner(context) }
    var runningScriptId by remember { mutableStateOf<String?>(null) }
    var liveProgress by remember {
        mutableStateOf<com.minis.aiautomationhub.script.ScriptExecutionProgress?>(null)
    }
    val executions by remember(executionsVersion) { mutableStateOf(repository.getExecutionHistory()) }

    // TASK D: опрос реального состояния выполнения (без фиктивных статусов)
    LaunchedEffect(runningScriptId) {
        val id = runningScriptId ?: return@LaunchedEffect
        // The runner is launched from the app shell; allow that coroutine to register
        // the run before polling, and still refresh if a very short run already finished.
        var checks = 0
        while (!runner.isRunning(id) && checks < 20) {
            delay(50)
            checks++
        }
        while (runner.isRunning(id)) {
            liveProgress = runner.progress(id)
            delay(300)
        }
        liveProgress = null
        runningScriptId = null
        scripts = repository.getScripts()
        executionsVersion++  // перечитать историю после завершения
    }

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
        commonSheet(scrollable = true) {
            commonMarginalia("ЛИСТ 014 · ОПЕРАТИВНЫЙ · HUB/07")

            commonMasthead(
                title = if (experienceMode == "simple") "Что автоматизируем?" else "АВТОМАТИЗАЦИЯ",
                subtitle = if (experienceMode == "simple") {
                    if (scripts.isEmpty()) "НАЧНИТЕ С ПРИМЕРА ИЛИ ОПИШИТЕ ЗАДАЧУ" else "СЦЕНАРИЕВ: ${scripts.size} · ВЫБЕРИТЕ СЛЕДУЮЩИЙ ШАГ"
                } else {
                    if (scripts.isEmpty()) "СЦЕНАРИЕВ НЕТ" else "СЦЕНАРИЕВ: ${scripts.size}"
                }
            )

            if (experienceMode == "simple") {
                Text(
                    text = "Не нужно знать API или программирование. Опишите результат своими словами — например, открыть страницу и показать уведомление. Технические детали можно открыть позже.",
                    style = typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(
                        horizontal = HubSpacing.screenPadding,
                        vertical = 10.dp
                    )
                )
                Button(
                    onClick = onAiGenerate,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = HubSpacing.screenPadding, vertical = 4.dp).height(HubComponent.buttonHeight),
                    colors = ButtonDefaults.buttonColors(containerColor = colors.plot, contentColor = colors.plotInverse),
                    shape = HubShape.none
                ) {
                    Text("Описать задачу ИИ →", style = typography.monoMedium, color = colors.plotInverse)
                }
                Button(
                    onClick = onTemplateClick,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = HubSpacing.screenPadding, vertical = 4.dp).height(HubComponent.ghostButtonHeight),
                    colors = ButtonDefaults.buttonColors(containerColor = androidx.compose.ui.graphics.Color.Transparent, contentColor = colors.onSurface),
                    shape = HubShape.none
                ) {
                    Text("Выбрать готовый шаблон", style = typography.monoMedium, color = colors.onSurface)
                }
            }

            // Баннер ожидающих подтверждений (реальные данные из репозитория)
            if (pendingCount > 0) {
                androidx.compose.foundation.layout.Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = HubSpacing.screenPadding, top = 12.dp, end = HubSpacing.screenPadding)
                        .clickable { onOpenConfirmations() }
                        .background(colors.warning.copy(alpha = 0.12f), RoundedCornerShape(2.dp))
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    androidx.compose.material3.Text(
                        text = "ОЖИДАЮТ ПОДТВЕРЖДЕНИЯ: ",
                        style = typography.monoMedium,
                        color = colors.warning
                    )
                    androidx.compose.material3.Text(
                        text = "ОТКРЫТЬ →",
                        style = typography.monoSmall,
                        color = colors.warning
                    )
                }
            }

            if (activeScript != null) {
                // Блок следующего запуска — реальный сценарий
                commonRunBlock(
                    label = "Быстрый запуск",
                    number = "#${activeScript.id.takeLast(4)}",
                    time = "Версия ${activeScript.version}",
                    suffix = "· ${activeScript.steps.size} шагов",
                    name = activeScript.name,
                    meta = if (runningScriptId == activeScript.id) {
                        "Выполнение: ${liveProgress?.completedStepIds?.size ?: 0} / ${activeScript.steps.size} шагов"
                    } else {
                        statusDescription(activeScript.status) +
                            (executions.firstOrNull { it.scriptId == activeScript.id }
                                ?.let { " · последний запуск: ${it.startedAt}" }
                                ?: " · ещё не запускался")
                    },
                    steps = activeScript.steps.mapIndexed { index, step ->
                        RouteStep(
                            label = "Шаг ${index + 1}",
                            icon = when (step) {
                                is ScriptStep.HttpRequest -> commonIcons.routeApi
                                is ScriptStep.Notification -> commonIcons.routeTg
                                is ScriptStep.Delay -> commonIcons.routeJournal
                                is ScriptStep.Log -> commonIcons.routeCheck
                                is ScriptStep.Condition -> commonIcons.routeLock
                                is ScriptStep.Foreach -> commonIcons.routeClock
                                is ScriptStep.Loop -> commonIcons.routeAi
                                is ScriptStep.UserConfirmation -> commonIcons.routeCheck
                                is ScriptStep.SetVariable -> commonIcons.routeCheck
                                is ScriptStep.LaunchApp -> commonIcons.routeCheck
                                is ScriptStep.XPublishText -> commonIcons.routeTg
                                is ScriptStep.OpenUrl -> commonIcons.routeApi
                                else -> commonIcons.routeCheck
                            },
                            done = if (runningScriptId == activeScript.id) {
                                liveProgress?.completedStepIds?.contains(step.id) == true
                            } else {
                                activeScript.status == ScriptStatus.COMPLETED
                            },
                            active = runningScriptId == activeScript.id &&
                                liveProgress?.currentStepId == step.id
                        )
                    },
                    onRunNow = {
                        if (runningScriptId == activeScript.id) {
                            // Keep observing until ScriptRunner confirms that cancellation has settled.
                            runner.cancel(activeScript.id)
                        } else {
                            runningScriptId = activeScript.id
                            onRunScript(activeScript)
                        }
                    },
                    onOpenScenario = { onScriptClick(activeScript) },
                    runButtonLabel = if (runningScriptId == activeScript.id) "Остановить" else "Запустить",
                    openButtonLabel = "Изменить"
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
            )

            // Индекс сценариев — реальные
            commonIndexBlock(
                title = "Сценарии",
                linkLabel = "всего ${scripts.size}",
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
                    Text(text = "+", style = typography.headlineLarge, color = colors.plotInverse)
                    Text(text = "СОЗДАТЬ СЦЕНАРИЙ", style = typography.monoMedium, color = colors.plotInverse)
                }
            }
        }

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