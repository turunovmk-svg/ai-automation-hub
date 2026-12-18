package com.minis.aiautomationhub.ui

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.minis.aiautomationhub.script.ModelGson
import com.minis.aiautomationhub.script.ScriptRepository
import com.minis.aiautomationhub.script.ScriptStep
import com.minis.aiautomationhub.script.ScriptValue
import com.minis.aiautomationhub.script.ShiftPlan
import com.minis.aiautomationhub.script.ShiftAuditEvent
import com.minis.aiautomationhub.script.ShiftPlanRepository
import com.minis.aiautomationhub.script.ShiftScheduler
import com.minis.aiautomationhub.script.ShiftStatus
import com.minis.aiautomationhub.script.ShiftUndoOutcome
import com.minis.aiautomationhub.script.workflowFingerprint
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Calendar
import java.util.Locale

private data class ShiftTarget(val step: ScriptStep, val path: String)

@Composable
fun ShiftScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val colors = hubColors()
    val typography = hubTypography()
    val scriptsRepo = remember { ScriptRepository.getInstance(context) }
    val plansRepo = remember { ShiftPlanRepository(context) }
    val scheduler = remember { ShiftScheduler(context) }
    var refresh by remember { mutableStateOf(0) }
    val scripts = remember(refresh) { scriptsRepo.getScripts() }
    var selectedScriptId by remember(refresh) { mutableStateOf(scripts.firstOrNull()?.id.orEmpty()) }
    val selectedScript = scripts.firstOrNull { it.id == selectedScriptId }
    val targets = remember(selectedScript) {
        selectedScript?.let { collectShiftTargets(it.steps) }.orEmpty()
    }
    var selectedStepId by remember(selectedScriptId, refresh) { mutableStateOf(targets.firstOrNull()?.step?.id.orEmpty()) }
    val selectedTarget = targets.firstOrNull { it.step.id == selectedStepId }
    var replacementText by remember(selectedStepId, selectedScriptId, refresh) {
        mutableStateOf(selectedTarget?.step?.let(::editableText).orEmpty())
    }
    var scheduleTime by remember { mutableStateOf(System.currentTimeMillis() + 60 * 60 * 1000L) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    val timeFormatter = remember { DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm", Locale.getDefault()) }
    val zone = remember { ZoneId.systemDefault() }

    Column(modifier = Modifier.fillMaxSize()) {
        commonStatusBar()
        commonSheet(scrollable = true) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onBack) { Text("← Расписания") }
            Text("СДВИГ / ПЛАНИРОВАНИЕ", style = typography.monoSmall, color = colors.onSurfaceVariant,
                modifier = Modifier.padding(top = 12.dp))
        }
        Text("Изменить один шаг в будущем", style = typography.bodyLarge, color = colors.onSurface,
            modifier = Modifier.padding(top = 12.dp))
        Text("Меняется сохранённый сценарий для следующих запусков. Уже запущенный сценарий не меняется.",
            style = typography.bodySmall, color = colors.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))

        if (scripts.isEmpty()) {
            Text("Пока нет сохранённых сценариев. Создайте сценарий в разделе «Маршруты».",
                style = typography.bodyLarge, color = colors.onSurface, modifier = Modifier.padding(top = 18.dp))
        } else {
            Text("1 · СЦЕНАРИЙ", style = typography.monoSmall, color = colors.plot,
                modifier = Modifier.padding(top = 20.dp, bottom = 8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                scripts.forEach { script ->
                    SelectableShiftRow(
                        title = script.name,
                        detail = "v${script.version} · ${countShiftTargets(script.steps)} шагов",
                        selected = script.id == selectedScriptId,
                        onClick = { selectedScriptId = script.id }
                    )
                }
            }
            Text("2 · ЦЕЛЕВОЙ ШАГ", style = typography.monoSmall, color = colors.plot,
                modifier = Modifier.padding(top = 16.dp, bottom = 8.dp))
            if (targets.isEmpty()) {
                Text("В этом сценарии нет доступных шагов.", style = typography.bodyLarge, color = colors.onSurfaceVariant)
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    targets.forEach { target ->
                        SelectableShiftRow(
                            title = target.step.javaClass.simpleName,
                            detail = "${target.path} · ID ${target.step.id}",
                            selected = target.step.id == selectedStepId,
                            onClick = {
                                selectedStepId = target.step.id
                                replacementText = editableText(target.step)
                            }
                        )
                    }
                }
                Text("3 · НОВАЯ КОНФИГУРАЦИЯ", style = typography.monoSmall, color = colors.plot,
                    modifier = Modifier.padding(top = 16.dp, bottom = 8.dp))
                when (val step = selectedTarget?.step) {
                    is ScriptStep.SetVariable -> if (step.value is ScriptValue.Str) {
                        OutlinedTextField(value = replacementText, onValueChange = { replacementText = it },
                            label = { Text("Текст переменной «${step.name}»") },
                            supportingText = { Text("Подходит для шаблонов и промптов, хранящихся в строковой переменной.") },
                            modifier = Modifier.fillMaxWidth(), maxLines = 5)
                    } else {
                        Text("Визуальное редактирование поддерживает только строковые переменные.",
                            style = typography.bodySmall, color = colors.warning)
                    }
                    is ScriptStep.Log -> {
                        OutlinedTextField(value = replacementText, onValueChange = { replacementText = it },
                            label = { Text("Текст записи в журнал") }, modifier = Modifier.fillMaxWidth(), maxLines = 5)
                    }
                    is ScriptStep.Notification -> {
                        OutlinedTextField(value = replacementText, onValueChange = { replacementText = it },
                            label = { Text("Заголовок и текст через новую строку") },
                            supportingText = { Text("Первая строка — заголовок; остальные — текст уведомления.") },
                            modifier = Modifier.fillMaxWidth(), maxLines = 5)
                    }
                    is ScriptStep.OpenUrl -> {
                        OutlinedTextField(value = replacementText, onValueChange = { replacementText = it },
                            label = { Text("URL (без логина, пароля и секретов)") }, modifier = Modifier.fillMaxWidth())
                    }
                    is ScriptStep.XPublishText -> {
                        OutlinedTextField(value = replacementText, onValueChange = { replacementText = it },
                            label = { Text("Текст публикации X") }, supportingText = { Text("Публикация не выполняется при применении сдвига — изменяется только сохранённый шаг.") },
                            modifier = Modifier.fillMaxWidth(), maxLines = 5)
                    }
                    null -> Unit
                    else -> Text(
                        "Для шага типа ${step.javaClass.simpleName} пока нет безопасного визуального редактора. Поддерживаются строковая переменная, Log, Notification, OpenUrl и XPublishText.",
                        style = typography.bodySmall, color = colors.warning, modifier = Modifier.padding(vertical = 6.dp))
                }
                Text("4 · ДАТА И ВРЕМЯ", style = typography.monoSmall, color = colors.plot,
                    modifier = Modifier.padding(top = 16.dp, bottom = 8.dp))
                Text(Instant.ofEpochMilli(scheduleTime).atZone(zone).format(timeFormatter) + " · " + zone.id,
                    style = typography.bodyLarge, color = colors.onSurface)
                Text("Время сохраняется как конкретный момент в выбранном часовом поясе. Android может выполнить сдвиг позже из-за энергосбережения или выключенного устройства.",
                    style = typography.bodySmall, color = colors.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                    OutlinedButton(onClick = {
                        val c = Calendar.getInstance().apply { timeInMillis = scheduleTime }
                        DatePickerDialog(context, { _, year, month, day ->
                            val chosen = Calendar.getInstance().apply {
                                timeInMillis = scheduleTime
                                set(Calendar.YEAR, year); set(Calendar.MONTH, month); set(Calendar.DAY_OF_MONTH, day)
                            }
                            scheduleTime = chosen.timeInMillis
                        }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show()
                    }) { Text("Выбрать дату") }
                    OutlinedButton(onClick = {
                        val c = Calendar.getInstance().apply { timeInMillis = scheduleTime }
                        TimePickerDialog(context, { _, hour, minute ->
                            val chosen = Calendar.getInstance().apply {
                                timeInMillis = scheduleTime
                                set(Calendar.HOUR_OF_DAY, hour); set(Calendar.MINUTE, minute); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
                            }
                            scheduleTime = chosen.timeInMillis
                        }, c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), true).show()
                    }) { Text("Выбрать время") }
                }

                Card(modifier = Modifier.fillMaxWidth().padding(top = 16.dp), colors = CardDefaults.cardColors(containerColor = colors.surfaceElevated)) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text("ПРЕДПРОСМОТР", style = typography.monoSmall, color = colors.plot)
                        Text("Было: ${selectedTarget?.step?.let(::editableText) ?: "—"}", style = typography.bodySmall, color = colors.onSurface,
                            modifier = Modifier.padding(top = 8.dp))
                        Text("Станет: $replacementText", style = typography.bodySmall, color = colors.onSurface,
                            modifier = Modifier.padding(top = 8.dp))
                        Text("Если сценарий изменится до указанного времени, сдвиг завершится конфликтом и не перезапишет новые данные.",
                            style = typography.bodySmall, color = colors.warning, modifier = Modifier.padding(top = 8.dp))
                    }
                }
                Button(
                    onClick = {
                        val script = selectedScript
                        val target = selectedTarget?.step
                        if (script == null || target == null) {
                            statusMessage = "Выбери сценарий и шаг."
                        } else if (targets.count { it.step.id == target.id } != 1) {
                            statusMessage = "Нельзя запланировать: ID шага не уникален в сценарии. Сначала исправь дубликаты."
                        } else if (scheduleTime <= System.currentTimeMillis()) {
                            statusMessage = "Выбери время в будущем."
                        } else {
                            val replacement = buildReplacement(target, replacementText)
                            if (replacement == null) {
                                statusMessage = "Не удалось собрать новую конфигурацию. Проверь поля."
                            } else {
                                val plan = ShiftPlan(
                                    scriptId = script.id,
                                    targetStepId = target.id,
                                    expectedScriptVersion = script.version,
                                    expectedWorkflowFingerprint = workflowFingerprint(script),
                                    replacementStepJson = ModelGson.gson.toJson(replacement),
                                    originalStepJson = ModelGson.gson.toJson(target),
                                    scheduledAtEpochMillis = scheduleTime,
                                    timeZoneId = zone.id
                                )
                                if (plan.validate() != null || !plansRepo.create(plan)) {
                                    statusMessage = "Не удалось сохранить план. Обнови список и проверь время."
                                } else if (!scheduler.schedule(plan.id)) {
                                    plansRepo.transition(plan.id, ShiftStatus.SCHEDULED, ShiftStatus.FAILED, errorCode = "SCHEDULER_REJECTED")
                                    statusMessage = "План сохранён, но планировщик не принял задание. Повтори попытку."
                                } else {
                                    statusMessage = "Сдвиг запланирован. Сценарий изменится только в указанное время."
                                    refresh++
                                }
                            }
                        }
                    },
                    enabled = selectedTarget?.step?.let { supportsShiftEdit(it) } == true,
                    modifier = Modifier.fillMaxWidth().padding(top = 14.dp)
                ) { Text("Создать сдвиг") }
                statusMessage?.let { Text(it, style = typography.bodyLarge, color = colors.onSurface, modifier = Modifier.padding(top = 8.dp)) }
            }
        }

        Text("АКТИВНЫЕ И ЗАВЕРШЁННЫЕ СДВИГИ", style = typography.monoSmall, color = colors.plot,
            modifier = Modifier.padding(top = 22.dp, bottom = 8.dp))
        val plans = remember(refresh) { plansRepo.getAll() }
        val auditByPlan = remember(refresh, plans) {
            plans.associate { plan -> plan.id to plansRepo.getAuditTrail(plan.id).takeLast(5).asReversed() }
        }
        if (plans.isEmpty()) {
            Text("Здесь появятся запланированные изменения и их статусы.", style = typography.bodySmall, color = colors.onSurfaceVariant)
        } else {
            plans.forEach { plan ->
                Card(modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                    colors = CardDefaults.cardColors(containerColor = colors.surfaceElevated)) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text("${scriptsRepo.getScriptById(plan.scriptId)?.name ?: plan.scriptId} · ${shiftStatusLabel(plan.status)}",
                            style = typography.bodyLarge, color = colors.onSurface)
                        Text("Шаг ${plan.targetStepId} · ${Instant.ofEpochMilli(plan.scheduledAtEpochMillis).atZone(runCatching { ZoneId.of(plan.timeZoneId) }.getOrDefault(zone)).format(timeFormatter)} · ${plan.timeZoneId}",
                            style = typography.bodySmall, color = colors.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
                        if (plan.status == ShiftStatus.SCHEDULED) {
                            OutlinedButton(onClick = {
                                statusMessage = if (scheduler.reschedule(plan.id, System.currentTimeMillis() + 1_000L)) {
                                    "Сдвиг поставлен на применение сейчас."
                                } else {
                                    "Не удалось запустить немедленное применение."
                                }
                                refresh++
                            }, modifier = Modifier.padding(top = 6.dp)) { Text("Применить сейчас") }
                            OutlinedButton(onClick = {
                                statusMessage = if (scheduler.cancel(plan.id)) "Сдвиг отменён." else "Не удалось отменить: он мог уже начать применяться."
                                refresh++
                            }, modifier = Modifier.padding(top = 6.dp)) { Text("Отменить") }
                            OutlinedButton(onClick = {
                                val calendar = Calendar.getInstance().apply { timeInMillis = plan.scheduledAtEpochMillis }
                                DatePickerDialog(context, { _, year, month, day ->
                                    val chosen = Calendar.getInstance().apply {
                                        timeInMillis = plan.scheduledAtEpochMillis
                                        set(Calendar.YEAR, year); set(Calendar.MONTH, month); set(Calendar.DAY_OF_MONTH, day)
                                    }
                                    TimePickerDialog(context, { _, hour, minute ->
                                        chosen.set(Calendar.HOUR_OF_DAY, hour); chosen.set(Calendar.MINUTE, minute)
                                        chosen.set(Calendar.SECOND, 0); chosen.set(Calendar.MILLISECOND, 0)
                                        statusMessage = if (scheduler.reschedule(plan.id, chosen.timeInMillis)) {
                                            "Время сдвига изменено."
                                        } else {
                                            "Не удалось перенести: проверь новое время."
                                        }
                                        refresh++
                                    }, calendar.get(Calendar.HOUR_OF_DAY), calendar.get(Calendar.MINUTE), true).show()
                                }, calendar.get(Calendar.YEAR), calendar.get(Calendar.MONTH), calendar.get(Calendar.DAY_OF_MONTH)).show()
                            }, modifier = Modifier.padding(top = 6.dp)) { Text("Перенести") }
                        }
                        if (plan.status == ShiftStatus.APPLIED) {
                            OutlinedButton(onClick = {
                                when (scriptsRepo.undoShiftPlan(plan)) {
                                    ShiftUndoOutcome.UNDONE, ShiftUndoOutcome.ALREADY_UNDONE -> {
                                        val currentPlan = plansRepo.get(plan.id)
                                        statusMessage = if (currentPlan != null &&
                                            plansRepo.transition(plan.id, ShiftStatus.APPLIED, ShiftStatus.UNDONE)
                                        ) "Сдвиг отменён: исходная конфигурация восстановлена."
                                        else "Изменение восстановлено, но статус плана нужно проверить после перезапуска."
                                    }
                                    ShiftUndoOutcome.CONFLICT -> statusMessage = "Безопасный откат невозможен: сценарий изменился после применения."
                                    ShiftUndoOutcome.PERSISTENCE_FAILURE -> statusMessage = "Не удалось сохранить откат. Повтори попытку."
                                }
                                refresh++
                            }, modifier = Modifier.padding(top = 6.dp)) { Text("Безопасно отменить изменение") }
                        }
                        plan.lastErrorCode?.let { Text("Код: $it", style = typography.monoSmall, color = colors.warning) }
                        val auditEvents = auditByPlan[plan.id].orEmpty()
                        if (auditEvents.isNotEmpty()) {
                            Text("ЖУРНАЛ ИЗМЕНЕНИЙ", style = typography.monoSmall, color = colors.plot, modifier = Modifier.padding(top = 8.dp))
                            auditEvents.forEach { event ->
                                Text(
                                    "${Instant.ofEpochMilli(event.timestampEpochMillis).atZone(zone).format(timeFormatter)} · ${shiftAuditLabel(event)}",
                                    style = typography.bodySmall,
                                    color = colors.onSurfaceVariant,
                                    modifier = Modifier.padding(top = 3.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
        }
        }
    }
}

@Composable
private fun SelectableShiftRow(title: String, detail: String, selected: Boolean, onClick: () -> Unit) {
    val colors = hubColors()
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = if (selected) colors.plot.copy(alpha = 0.16f) else colors.surfaceElevated)
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Text(title, style = hubTypography().bodyLarge, color = colors.onSurface)
            Text(detail, style = hubTypography().monoSmall, color = colors.onSurfaceVariant)
        }
    }
}

private fun shiftAuditLabel(event: ShiftAuditEvent): String = when (event.eventType) {
    "CREATED" -> "План создан"
    "CLAIMED" -> "Начато применение"
    "RESCHEDULED" -> "Изменено время"
    "PLAN_DELETED" -> "План удалён из списка"
    "STATUS_TRANSITION" -> "Статус: ${event.fromStatus?.let(::shiftStatusLabel) ?: "—"} → ${event.toStatus?.let(::shiftStatusLabel) ?: "—"}"
    else -> "Событие: ${event.eventType}"
}

private fun supportsShiftEdit(step: ScriptStep): Boolean =
    step is ScriptStep.Log || step is ScriptStep.Notification ||
        step is ScriptStep.OpenUrl || step is ScriptStep.XPublishText ||
        (step is ScriptStep.SetVariable && step.value is ScriptValue.Str)

private fun editableText(step: ScriptStep): String = when (step) {
    is ScriptStep.SetVariable -> (step.value as? ScriptValue.Str)?.value.orEmpty()
    is ScriptStep.Log -> step.message
    is ScriptStep.Notification -> "${step.title}\n${step.text}"
    is ScriptStep.OpenUrl -> step.url
    is ScriptStep.XPublishText -> step.text
    else -> ""
}

private fun buildReplacement(step: ScriptStep, value: String): ScriptStep? = try {
    when (step) {
        is ScriptStep.SetVariable -> if (step.value is ScriptValue.Str && value.length <= 20_000)
            step.copy(value = ScriptValue.Str(value)) else null
        is ScriptStep.Log -> if (value.length <= 20_000) step.copy(message = value) else null
        is ScriptStep.Notification -> {
            if (value.length > 20_000) null else {
                val split = value.split("\n", limit = 2)
                val title = split.firstOrNull().orEmpty()
                val body = split.getOrElse(1) { "" }
                if (title.isBlank() || body.isBlank()) null else step.copy(title = title, text = body)
            }
        }
        is ScriptStep.OpenUrl -> {
            val trimmed = value.trim()
            val uri = java.net.URI(trimmed)
            val scheme = uri.scheme?.lowercase(Locale.ROOT)
            if (uri.userInfo != null || scheme !in setOf("http", "https") || uri.host.isNullOrBlank() ||
                trimmed.contains("{{secret:", ignoreCase = true)
            ) null else step.copy(url = trimmed)
        }
        is ScriptStep.XPublishText -> {
            val text = value.trim()
            if (text.isEmpty() || text.codePointCount(0, text.length) > 280 ||
                text.contains("{{secret:", ignoreCase = true)
            ) null else step.copy(text = text)
        }
        else -> null
    }
} catch (_: Exception) { null }

private fun collectShiftTargets(steps: List<ScriptStep>, prefix: String = ""): List<ShiftTarget> =
    buildList {
        steps.forEachIndexed { index, step ->
            val path = if (prefix.isEmpty()) "${index + 1}" else "$prefix.${index + 1}"
            add(ShiftTarget(step, path))
            when (step) {
                is ScriptStep.Condition -> {
                    addAll(collectShiftTargets(step.onTrue, "$path.T"))
                    addAll(collectShiftTargets(step.onFalse, "$path.F"))
                }
                is ScriptStep.UserConfirmation -> {
                    addAll(collectShiftTargets(step.onConfirm, "$path.OK"))
                    addAll(collectShiftTargets(step.onCancel, "$path.CANCEL"))
                }
                is ScriptStep.Loop -> addAll(collectShiftTargets(step.body, "$path.LOOP"))
                is ScriptStep.Foreach -> addAll(collectShiftTargets(step.body, "$path.EACH"))
                else -> Unit
            }
        }
    }

private fun countShiftTargets(steps: List<ScriptStep>): Int = collectShiftTargets(steps).size


private fun shiftStatusLabel(status: ShiftStatus): String = when (status) {
    ShiftStatus.SCHEDULED -> "ЗАПЛАНИРОВАН"
    ShiftStatus.APPLYING -> "ПРИМЕНЯЕТСЯ"
    ShiftStatus.APPLIED -> "ПРИМЕНЁН"
    ShiftStatus.UNDONE -> "ОТКАЧЕН"
    ShiftStatus.CONFLICT -> "КОНФЛИКТ"
    ShiftStatus.CANCELLED -> "ОТМЕНЁН"
    ShiftStatus.FAILED -> "ОШИБКА"
}
