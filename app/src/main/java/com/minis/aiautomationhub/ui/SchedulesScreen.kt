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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.minis.aiautomationhub.script.ScheduleManager
import com.minis.aiautomationhub.script.ScriptStep
import com.minis.aiautomationhub.ui.hubColors
import com.minis.aiautomationhub.ui.hubTypography
import com.minis.aiautomationhub.script.ScriptDefinition
import com.minis.aiautomationhub.script.ScheduleStatus
import com.minis.aiautomationhub.script.ScriptRepository

/**
 * Экран «Расписания» — управление фоновым выполнением сценариев.
 *
 * Переключение реально ставит/снимает периодическую задачу WorkManager
 * через [ScheduleManager]. Интервал выбирается из предустановок
 * (15 мин / 1 ч / 6 ч / 24 ч) и сохраняется в SharedPreferences.
 */
@Composable
fun SchedulesScreen() {
    val colors = hubColors()
    val typography = hubTypography()
    val context = androidx.compose.ui.platform.LocalContext.current
    val repository = ScriptRepository.getInstance(context)
    val scheduleManager = remember { ScheduleManager(context) }
    val prefs = remember { context.getSharedPreferences("ai_automation_hub_schedules", Context.MODE_PRIVATE) }
    var showShift by remember { mutableStateOf(false) }
    if (showShift) {
        ShiftScreen(onBack = { showShift = false })
        return
    }

    var scripts by remember { mutableStateOf(repository.getScripts()) }
    var refreshKey by remember { mutableStateOf(0) }
    var scheduleMessage by remember { mutableStateOf<String?>(null) }
    val lifecycleOwner = androidx.compose.ui.platform.LocalLifecycleOwner.current

    // Refresh schedules after returning from the editor; the screen may remain composed
    // underneath navigation, so an initial remember(repository.getScripts()) is stale.
    androidx.compose.runtime.DisposableEffect(lifecycleOwner, repository) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                scripts = repository.getScripts()
                refreshKey++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // TASK E: сценарий с HTTP требует сети — WorkManager отложит запуск,
    // вместо того чтобы завершить его ошибкой (не создаём фиктивный SKIPPED)
    fun needsNetwork(script: ScriptDefinition): Boolean {
        fun stepsNeed(steps: List<ScriptStep>): Boolean = steps.any { step ->
            when (step) {
                is ScriptStep.HttpRequest, is ScriptStep.OpenUrl, is ScriptStep.BrowserAction, is ScriptStep.XPublishText -> true
                is ScriptStep.Condition -> stepsNeed(step.onTrue) || stepsNeed(step.onFalse)
                is ScriptStep.UserConfirmation -> stepsNeed(step.onConfirm) || stepsNeed(step.onCancel)
                is ScriptStep.Loop -> stepsNeed(step.body)
                is ScriptStep.Foreach -> stepsNeed(step.body)
                else -> false
            }
        }
        return stepsNeed(script.steps)
    }

    fun requiresOpenBrowser(script: ScriptDefinition): Boolean {
        fun contains(steps: List<ScriptStep>): Boolean = steps.any { step ->
            when (step) {
                is ScriptStep.BrowserAction -> true
                is ScriptStep.Condition -> contains(step.onTrue) || contains(step.onFalse)
                is ScriptStep.UserConfirmation -> contains(step.onConfirm) || contains(step.onCancel)
                is ScriptStep.Loop -> contains(step.body)
                is ScriptStep.Foreach -> contains(step.body)
                else -> false
            }
        }
        return contains(script.steps)
    }

    // Old schedules from a previous version must not keep retrying browser steps in a headless worker.
    LaunchedEffect(scripts) {
        var cancelledLegacySchedule = false
        scripts.filter { requiresOpenBrowser(it) && prefs.getBoolean("enabled_${it.id}", false) }.forEach { script ->
            // Cancel both periodic and queued one-time work: a headless worker cannot
            // safely execute a browser step even if it was queued by an older app version.
            scheduleManager.cancelPeriodic(script.id)
            scheduleManager.cancelOnce(script.id)
            val saved = prefs.edit().putBoolean("enabled_${script.id}", false).commit()
            if (!saved) {
                scheduleMessage = "Ошибка: фоновая задача браузера отменена, но не удалось сохранить выключенное расписание."
            }
            cancelledLegacySchedule = true
        }
        if (cancelledLegacySchedule) refreshKey++
    }

    // Интервалы: scriptId -> минуты
    fun intervals(id: String): Long = com.minis.aiautomationhub.script.normalizeScheduleIntervalMinutes(
        prefs.getLong("interval_$id", 60L)
    )
    fun enabled(id: String): Boolean = prefs.getBoolean("enabled_$id", false)

    Column(modifier = Modifier.fillMaxSize()) {
        commonStatusBar()

        commonSheet(scrollable = true) {
            commonMarginalia("ЛИСТ 014 · РАСПИСАНИЯ · HUB/07")

            commonMasthead(
                title = "Расписания",
                subtitle = "ФОНОВОЕ ВЫПОЛНЕНИЕ · ТОЧНОЕ ВРЕМЯ НЕ ГАРАНТИРУЕТСЯ"
            )

            scheduleMessage?.let { message ->
                Text(
                    text = message,
                    style = typography.monoSmall,
                    color = if (message.startsWith("Ошибка")) colors.error else colors.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = HubSpacing.screenPadding, vertical = 6.dp)
                )
            }

            androidx.compose.material3.Button(
                onClick = { showShift = true },
                modifier = Modifier.fillMaxWidth().padding(
                    start = HubSpacing.screenPadding,
                    end = HubSpacing.screenPadding,
                    top = 12.dp
                )
            ) {
                Text("Сдвиг · запланировать изменение шага")
            }

            if (scripts.isEmpty()) {
                commonEmptyState(
                    title = "Сценариев нет",
                    subtitle = "Создайте сценарий в разделе Маршруты, чтобы запланировать выполнение."
                )
            }

            // Force rows to be recreated after preference/WorkManager changes so the
            // switch and persisted schedule status immediately reflect the action.
            key(refreshKey) {
                scripts.forEach { script ->
                ScheduleRow(
                    script = script,
                    enabled = enabled(script.id),
                    intervalMinutes = intervals(script.id),
                    scheduleStatus = scheduleManager.statusOf(script.id),
                    requiresOpenBrowser = requiresOpenBrowser(script),
                    onToggle = { newValue ->
                        val oldEnabled = enabled(script.id)
                        val persisted = prefs.edit().putBoolean("enabled_${script.id}", newValue).commit()
                        if (!persisted) {
                            scheduleMessage = "Ошибка: не удалось сохранить состояние расписания."
                        } else {
                            try {
                                if (newValue) {
                                    scheduleManager.schedulePeriodic(
                                        script.id,
                                        intervals(script.id),
                                        requiresNetwork = needsNetwork(script)
                                    )
                                } else {
                                    scheduleManager.cancelPeriodic(script.id)
                                }
                                scheduleMessage = null
                            } catch (_: Exception) {
                                val rollbackSaved = prefs.edit().putBoolean("enabled_${script.id}", oldEnabled).commit()
                                runCatching {
                                    if (oldEnabled) {
                                        scheduleManager.schedulePeriodic(
                                            script.id,
                                            intervals(script.id),
                                            requiresNetwork = needsNetwork(script)
                                        )
                                    } else {
                                        scheduleManager.cancelPeriodic(script.id)
                                    }
                                }
                                scheduleMessage = if (rollbackSaved) {
                                    "Ошибка: изменение расписания не применено. Предыдущее значение переключателя восстановлено; проверьте состояние фонового задания и ограничения системы."
                                } else {
                                    "Ошибка: изменение расписания не применено, и не удалось восстановить сохранённое значение переключателя. Проверьте настройки расписания."
                                }
                            }
                        }
                        refreshKey++
                    },
                    onIntervalChange = { newInterval ->
                        val oldInterval = intervals(script.id)
                        val persisted = prefs.edit().putLong("interval_${script.id}", newInterval).commit()
                        if (!persisted) {
                            scheduleMessage = "Ошибка: не удалось сохранить интервал."
                        } else {
                            try {
                                if (enabled(script.id)) {
                                    scheduleManager.schedulePeriodic(
                                        script.id,
                                        newInterval,
                                        requiresNetwork = needsNetwork(script)
                                    )
                                }
                                scheduleMessage = null
                            } catch (_: Exception) {
                                val rollbackSaved = prefs.edit().putLong("interval_${script.id}", oldInterval).commit()
                                runCatching {
                                    if (enabled(script.id)) {
                                        scheduleManager.schedulePeriodic(
                                            script.id,
                                            oldInterval,
                                            requiresNetwork = needsNetwork(script)
                                        )
                                    }
                                }
                                scheduleMessage = if (rollbackSaved) {
                                    "Ошибка: не удалось применить интервал. Предыдущее значение восстановлено."
                                } else {
                                    "Ошибка: не удалось применить интервал и восстановить сохранённое значение. Проверьте настройки расписания."
                                }
                            }
                        }
                        refreshKey++
                    }
                )
                }
            }
        }

    }
}

/** Строка расписания сценария. */
@Composable
private fun ScheduleRow(
    script: ScriptDefinition,
    enabled: Boolean,
    intervalMinutes: Long,
    scheduleStatus: ScheduleStatus = ScheduleStatus.NOT_SCHEDULED,
    requiresOpenBrowser: Boolean = false,
    onToggle: (Boolean) -> Unit,
    onIntervalChange: (Long) -> Unit
) {
    val colors = hubColors()
    val typography = hubTypography()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = HubSpacing.screenPadding, top = 16.dp, end = HubSpacing.screenPadding)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = script.name,
                    style = typography.bodyLarge,
                    color = colors.onSurface
                )
                Text(
                    text = "шагов: ${script.steps.size} · статус: ${script.status.name}",
                    style = typography.monoSmall,
                    color = colors.onSurfaceVariant
                )
                if (enabled) {
                    val (statusText, statusColor) = when (scheduleStatus) {
                        ScheduleStatus.PENDING_NETWORK -> "ОТЛОЖЕНО: ЖДЁТ СЕТЬ" to colors.warning
                        ScheduleStatus.SCHEDULED -> "РАСПИСАНИЕ АКТИВНО" to colors.plot
                        ScheduleStatus.PAUSED -> "ПАУЗА: ФОНОВЫЙ ЗАПУСК ВЫКЛЮЧЕН" to colors.warning
                        ScheduleStatus.NOT_SCHEDULED -> "НЕ ЗАПЛАНИРОВАНО" to colors.onSurfaceVariant
                    }
                    Text(
                        text = statusText,
                        style = typography.monoSmall,
                        color = statusColor,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
            }
            Switch(
                checked = enabled,
                onCheckedChange = onToggle,
                enabled = !requiresOpenBrowser,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = colors.plotInverse,
                    checkedTrackColor = colors.plot,
                    uncheckedTrackColor = colors.surfaceElevated
                )
            )
        }

        if (requiresOpenBrowser) {
            Text(
                "Фоновое расписание недоступно: шаги браузера требуют открытого Browser Manager и авторизованной сессии. Запускайте этот сценарий из браузера.",
                style = typography.bodySmall,
                color = colors.warning,
                modifier = Modifier.padding(top = 6.dp)
            )
        }

        // Выбор интервала (только когда включено)
        if (enabled && !requiresOpenBrowser) {
            Row(
                modifier = Modifier.padding(top = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(15L to "15м", 60L to "1ч", 360L to "6ч", 1440L to "24ч").forEach { (minutes, label) ->
                    val active = intervalMinutes == minutes
                    Box(
                        modifier = Modifier
                            .background(
                                if (active) colors.plot else colors.surfaceElevated,
                                RoundedCornerShape(2.dp)
                            )
                            .clickable { onIntervalChange(minutes) }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = label,
                            style = typography.monoSmall,
                            color = if (active) colors.plotInverse else colors.onSurfaceVariant
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(colors.outlineVariant)
        )
    }
}