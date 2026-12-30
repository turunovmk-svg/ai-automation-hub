package com.minis.aiautomationhub.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.tween
import androidx.compose.ui.Modifier
import android.content.Context
import android.os.SystemClock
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import com.minis.aiautomationhub.script.ScriptDefinition
import com.minis.aiautomationhub.script.AppSecrets
import com.minis.aiautomationhub.script.ScriptPreflight
import com.minis.aiautomationhub.script.ScriptSecretRequirements
import com.minis.aiautomationhub.script.Severity
import com.minis.aiautomationhub.script.ValidationIssue
import com.minis.aiautomationhub.script.ScriptRepository
import com.minis.aiautomationhub.script.ScriptStatus
import com.minis.aiautomationhub.script.ScriptStep
import com.minis.aiautomationhub.ui.RouteStep
import com.minis.aiautomationhub.ui.TelemetryItem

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
    var scripts by remember { mutableStateOf(repository.getScripts()) }
    val runner = remember { com.minis.aiautomationhub.script.ScriptRunner(context) }
    var runningScriptId by remember { mutableStateOf<String?>(null) }
    var pendingRunScript by remember { mutableStateOf<ScriptDefinition?>(null) }
    var pendingRunPreflight by remember { mutableStateOf<ScriptPreflight?>(null) }
    var runBaselineRecordId by remember { mutableStateOf<String?>(null) }
    var executionsVersion by remember { mutableStateOf(0) }
    val executions by remember(executionsVersion) { mutableStateOf(repository.getExecutionHistory()) }

    // Refresh persisted data when returning from editor/settings or resuming the app.
    // The repository is not observable, so refresh explicitly at the lifecycle boundary.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, repository) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                scripts = repository.getScripts()
                executionsVersion++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // The runner registers on Dispatchers.IO, after this effect can start.
    // Wait for either that registration or a new persisted result before treating the
    // run as finished; otherwise a fast first poll can lose the live UI state.
    LaunchedEffect(runningScriptId) {
        val id = runningScriptId ?: return@LaunchedEffect
        val baselineRecordId = runBaselineRecordId
        val startupDeadline = SystemClock.elapsedRealtime() + 5_000L
        var nextHistoryCheckAt = 0L
        while (SystemClock.elapsedRealtime() < startupDeadline) {
            if (runner.isRunning(id)) break
            val now = SystemClock.elapsedRealtime()
            if (now >= nextHistoryCheckAt) {
                val latestRecordId = repository.getExecutionHistory().firstOrNull()?.id
                if (latestRecordId != null && latestRecordId != baselineRecordId) break
                nextHistoryCheckAt = now + 300L
            }
            delay(100)
        }
        while (runner.isRunning(id)) delay(250)
        // Includes success, cancellation and validation failure paths.
        scripts = repository.getScripts()
        executionsVersion++
        runningScriptId = null
        runBaselineRecordId = null
    }

    // Validation can traverse thousands of imported steps. Run it off the UI thread;
    // closing the dialog cancels this effect and never starts the runner.
    LaunchedEffect(pendingRunScript) {
        val script = pendingRunScript ?: return@LaunchedEffect
        pendingRunPreflight = null
        val result = withContext(Dispatchers.Default) {
            val secretAvailability = runCatching {
                ScriptSecretRequirements.usableNames(
                    AppSecrets.names().toSet(),
                    AppSecrets.corruptedNames()
                )
            }
            if (secretAvailability.isFailure) {
                val base = ScriptPreflight.inspect(script, emptySet())
                base.copy(
                    canRun = false,
                    validationIssues = base.validationIssues + ValidationIssue(
                        severity = Severity.ERROR,
                        stepId = null,
                        message = "Не удалось проверить доступность секретов; запуск заблокирован"
                    )
                )
            } else {
                ScriptPreflight.inspect(script, secretAvailability.getOrThrow())
            }
        }
        if (pendingRunScript?.id == script.id) pendingRunPreflight = result
    }

    // Метрики учитывают только завершившиеся запуски: queued/running и
    // ожидающие подтверждения не должны искусственно занижать успех или время.
    val completed = executions.count { it.status == ScriptStatus.COMPLETED }
    val failed = executions.count { it.status == ScriptStatus.FAILED }
    val terminalExecutions = executions.filter { isTerminalHomeExecution(it.status) }
    val total = executions.size
    val successRate = if (terminalExecutions.isNotEmpty()) {
        "%.1f%%".format(completed * 100.0 / terminalExecutions.size)
    } else "—"
    val avgDuration = if (terminalExecutions.isNotEmpty()) {
        val avgMs = terminalExecutions.map { it.durationMs }.average()
        if (avgMs >= 1000) "%.1fs".format(avgMs / 1000.0) else "${avgMs.toInt()}ms"
    } else "—"

    // Never offer a scenario that is already executing or awaiting human approval.
    val activeScript = selectNextHomeScript(scripts, runner::isRunning)

    Column(modifier = Modifier.fillMaxSize()) {
        // Статус-бар

        // Основное полотно
        commonSheet(scrollable = true) {
            commonMarginalia("ЛИСТ 014 · ОПЕРАТИВНЫЙ · HUB/07")

            commonMasthead(
                title = "Что автоматизируем?",
                subtitle = if (scripts.isEmpty()) {
                    "Опишите результат — агент подготовит план, который можно проверить перед запуском."
                } else {
                    "${scripts.size} планов · Состояние задач и история запусков — ниже."
                }
            )

            Text(
                text = "Сначала сформулируйте цель. Перед выполнением вы сможете проверить шаги и разрешения; готовые шаблоны — быстрый старт.",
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
                Text("ОПИСАТЬ ЗАДАЧУ", style = typography.monoMedium, color = colors.plotInverse, maxLines = 1)
            }
            Button(
                onClick = onTemplateClick,
                modifier = Modifier.fillMaxWidth().padding(horizontal = HubSpacing.screenPadding, vertical = 4.dp).height(HubComponent.ghostButtonHeight),
                colors = ButtonDefaults.buttonColors(containerColor = colors.surfaceElevated, contentColor = colors.onSurface),
                shape = HubShape.none
            ) {
                Text("НАЧАТЬ С ШАБЛОНА", style = typography.monoMedium, color = colors.onSurface, maxLines = 1)
            }

            // Баннер ожидающих подтверждений (реальные данные из репозитория)
            AnimatedVisibility(
                visible = pendingCount > 0,
                enter = fadeIn(tween(hubMotionDuration(220))) + expandVertically(tween(hubMotionDuration(220))),
                exit = fadeOut(tween(hubMotionDuration(150))) + shrinkVertically(tween(hubMotionDuration(150)))
            ) {
                androidx.compose.foundation.layout.Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = HubSpacing.screenPadding, top = 12.dp, end = HubSpacing.screenPadding)
                        .clickable(role = Role.Button) { onOpenConfirmations() }
                        .semantics(mergeDescendants = true) {}
                        .background(colors.warning.copy(alpha = 0.12f), RoundedCornerShape(2.dp))
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    androidx.compose.material3.Text(
                        text = "ОЖИДАЮТ ПОДТВЕРЖДЕНИЯ: $pendingCount",
                        modifier = Modifier.weight(1f),
                        style = typography.monoMedium,
                        color = colors.warning,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    androidx.compose.material3.Text(
                        text = "ОТКРЫТЬ →",
                        style = typography.monoSmall,
                        color = colors.warning,
                        maxLines = 1
                    )
                }
            }

            AnimatedVisibility(
                visible = runningScriptId != null,
                enter = fadeIn(tween(hubMotionDuration(220))) + expandVertically(tween(hubMotionDuration(220))),
                exit = fadeOut(tween(hubMotionDuration(150))) + shrinkVertically(tween(hubMotionDuration(150)))
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = HubSpacing.screenPadding, vertical = HubSpacing.s)
                        .background(colors.surfaceElevated, HubShape.small).padding(HubSpacing.m)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        androidx.compose.material3.CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = colors.plot,
                            strokeWidth = 2.dp
                        )
                        Column(modifier = Modifier.weight(1f).padding(start = HubSpacing.m)) {
                            Text("СЦЕНАРИЙ ВЫПОЛНЯЕТСЯ", style = typography.monoSmall, color = colors.plot)
                            Text(
                                scripts.firstOrNull { it.id == runningScriptId }?.name ?: "Подготовка запуска…",
                                style = typography.bodyMedium,
                                color = colors.onSurface,
                                maxLines = 2
                            )
                        }
                        androidx.compose.material3.TextButton(onClick = { runningScriptId?.let(runner::cancel) }) {
                            Text("СТОП", style = typography.monoSmall, color = colors.error)
                        }
                    }
                    androidx.compose.material3.LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth().padding(top = HubSpacing.m),
                        color = colors.plot,
                        trackColor = colors.outline
                    )
                }
            }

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
                            // Per-step execution state is not persisted yet. Only show
                            // completion when the whole script has a confirmed completed status.
                            done = activeScript.status == ScriptStatus.COMPLETED,
                            active = false
                        )
                    },
                    onRunNow = {
                        if (runningScriptId == activeScript.id) {
                            // Keep polling until ScriptRunner removes the shared running entry.
                            // Clearing this state here would cancel LaunchedEffect and skip refresh.
                            runner.cancel(activeScript.id)
                        } else {
                            // Show the real, side-effect-free execution plan first. Do not
                            // mark the run as active until the user confirms it.
                            pendingRunPreflight = null
                            pendingRunScript = activeScript
                        }
                    },
                    onOpenScenario = { onScriptClick(activeScript) }
                )
            } else {
                commonEmptyState(
                    title = if (scripts.isEmpty()) "Сценариев пока нет" else "Нет свободного сценария",
                    subtitle = if (scripts.isEmpty()) {
                        "Создайте первый сценарий, чтобы начать автоматизацию."
                    } else {
                        "Доступные сценарии сейчас выполняются или ожидают подтверждения."
                    }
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

            // Реальная лента недавних запусков вместо синтетической визуализации.
            commonRecentExecutions(executions, onHistoryClick)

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
                    Text(text = "+", style = typography.headlineLarge, color = colors.plotInverse)
                    Text(text = "СОЗДАТЬ ПУСТОЙ ПЛАН", style = typography.monoMedium, color = colors.plotInverse)
                }
            }
        }
    }

    pendingRunScript?.let { script ->
        RunPreflightDialog(
            script = script,
            preflight = pendingRunPreflight,
            onDismiss = {
                pendingRunScript = null
                pendingRunPreflight = null
            },
            onConfirm = {
                if (pendingRunPreflight?.canRun == true) {
                    pendingRunScript = null
                    pendingRunPreflight = null
                    runBaselineRecordId = repository.getExecutionHistory().firstOrNull()?.id
                    runningScriptId = script.id
                    onRunScript(script)
                }
            }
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


/** Select only scenarios that can actually be started from the dashboard. */
internal fun selectNextHomeScript(
    scripts: List<ScriptDefinition>,
    isRunning: (String) -> Boolean
): ScriptDefinition? {
    val available = scripts.filter {
        it.status != ScriptStatus.RUNNING &&
            it.status != ScriptStatus.WAITING_CONFIRMATION &&
            !isRunning(it.id)
    }
    return available.firstOrNull { it.status == ScriptStatus.QUEUED }
        ?: available.firstOrNull()
}


/** Only final outcomes contribute to success and duration metrics. */
internal fun isTerminalHomeExecution(status: ScriptStatus): Boolean = when (status) {
    ScriptStatus.COMPLETED, ScriptStatus.FAILED, ScriptStatus.CANCELLED -> true
    ScriptStatus.QUEUED, ScriptStatus.RUNNING, ScriptStatus.WAITING_CONFIRMATION -> false
}
