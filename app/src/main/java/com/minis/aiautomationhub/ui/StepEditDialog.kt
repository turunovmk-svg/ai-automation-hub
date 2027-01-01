@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi::class)
package com.minis.aiautomationhub.ui


import com.minis.aiautomationhub.ui.hubColors
import com.minis.aiautomationhub.ui.hubTypography

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.platform.LocalContext
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.minis.aiautomationhub.script.ScriptStep
import com.minis.aiautomationhub.script.AndroidActionOperation
import com.minis.aiautomationhub.script.BrowserOperation
import com.minis.aiautomationhub.script.ScriptValue

/**
 * Редактор свойств шага — фактический диалог поверх реальных моделей.
 *
 * Поддержанные типы: SetVariable, Condition, HttpRequest, BrowserAction,
 * AndroidAppAction, XPublishText, TermuxCommand, Notification, Delay, UserConfirmation, LaunchApp, OpenUrl,
 * Log, Loop, Foreach.
 * Вложенные шаги ветвей и циклов можно добавлять, редактировать и удалять прямо из диалога.
 *
 * Секреты не отображаются и не подставляются: пользователь работает
 * только с подстановками {{secret:NAME}} / {{var}}.
 */
@kotlin.OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
private fun androidActionOperationLabel(operation: AndroidActionOperation): String = when (operation) {
    AndroidActionOperation.CLICK_TEXT -> "Нажать по тексту"
    AndroidActionOperation.CLICK_VIEW_ID -> "Нажать по ID элемента"
    AndroidActionOperation.SET_TEXT_BY_VIEW_ID -> "Ввести текст в поле"
    AndroidActionOperation.READ_TEXT_BY_VIEW_ID -> "Прочитать текст элемента"
    AndroidActionOperation.WAIT_FOR_TEXT -> "Дождаться появления текста"
    AndroidActionOperation.SCROLL_FORWARD -> "Прокрутить вниз"
    AndroidActionOperation.SCROLL_BACKWARD -> "Прокрутить вверх"
    AndroidActionOperation.PRESS_BACK -> "Нажать «Назад»"
}

private data class InstalledAndroidApp(val label: String, val packageName: String)

private fun loadLaunchableApps(context: Context): List<InstalledAndroidApp> {
    val manager = context.packageManager
    val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    return runCatching {
        manager.queryIntentActivities(intent, PackageManager.MATCH_ALL)
            .mapNotNull { resolveInfo ->
                val activity = resolveInfo.activityInfo ?: return@mapNotNull null
                val packageName = activity.packageName
                if (!activity.enabled || !activity.applicationInfo.enabled || packageName == context.packageName) {
                    return@mapNotNull null
                }
                val label = resolveInfo.loadLabel(manager).toString().trim()
                if (label.isBlank()) null else InstalledAndroidApp(label, packageName)
            }
            .distinctBy { it.packageName }
            .sortedBy { it.label.lowercase() }
    }.getOrDefault(emptyList())
}

@Composable
fun StepEditDialog(
    step: ScriptStep,
    onDismiss: () -> Unit,
    onSave: (ScriptStep) -> Unit,
) {
    val colors = hubColors()
    val typography = hubTypography()
    val context = LocalContext.current

    // Общее текстовое поле-помощник
    @Composable
    fun fieldColors() = androidx.compose.material3.TextFieldDefaults.textFieldColors(
        containerColor = colors.surfaceElevated,
        focusedIndicatorColor = colors.plot,
        unfocusedIndicatorColor = colors.outlineVariant
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        titleContentColor = colors.onSurface,
        textContentColor = colors.onSurface,
        title = { Text(stepTitle(step), style = typography.titleLarge, color = colors.onSurface) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                when (step) {
                    is ScriptStep.SetVariable -> {
                        var name by remember { mutableStateOf(step.name) }
                        var value by remember { mutableStateOf(step.value.toEditable()) }
                        LabeledField("Имя переменной", name, { name = it }, fieldColors())
                        LabeledField("Значение", value, { value = it }, fieldColors())
                        SaveAction { onSave(step.copy(name = name.trim(), value = value.toScriptValue())) }
                    }

                    is ScriptStep.Notification -> {
                        var title by remember { mutableStateOf(step.title) }
                        var text by remember { mutableStateOf(step.text) }
                        LabeledField("Заголовок", title, { title = it }, fieldColors())
                        LabeledField("Текст (можно {{var}} / {{secret:NAME}})", text, { text = it }, fieldColors())
                        SaveAction { onSave(step.copy(title = title.trim(), text = text)) }
                    }

                    is ScriptStep.Delay -> {
                        var ms by remember { mutableStateOf(step.ms.toString()) }
                        LabeledField("Длительность, мс", ms, { ms = it.filter { c -> c.isDigit() } }, fieldColors())
                        SaveAction { onSave(step.copy(ms = ms.toLongOrNull()?.coerceAtLeast(0) ?: step.ms)) }
                    }

                    is ScriptStep.Log -> {
                        var message by remember { mutableStateOf(step.message) }
                        LabeledField("Сообщение журнала", message, { message = it }, fieldColors())
                        SaveAction { onSave(step.copy(message = message)) }
                    }

                    is ScriptStep.LaunchApp -> {
                        var packageName by remember { mutableStateOf(step.packageName) }
                        LabeledField("Пакет приложения (com.example.app)", packageName, { packageName = it.trim() }, fieldColors())
                        SaveAction { onSave(step.copy(packageName = packageName)) }
                    }

                    is ScriptStep.OpenUrl -> {
                        var url by remember { mutableStateOf(step.url) }
                        LabeledField("URL (http/https)", url, { url = it.trim() }, fieldColors())
                        SaveAction {
                            val u = url
                            if (u.startsWith("http://") || u.startsWith("https://")) {
                                onSave(step.copy(url = u))
                            }
                        }
                    }

                    is ScriptStep.Condition -> {
                        var left by remember { mutableStateOf(step.left.toEditable()) }
                        var operator by remember { mutableStateOf(step.operator) }
                        var right by remember { mutableStateOf(step.right.toEditable()) }
                        var trueSteps by remember { mutableStateOf(step.onTrue) }
                        var falseSteps by remember { mutableStateOf(step.onFalse) }
                        LabeledField("Левое значение ({{var}} или число)", left, { left = it }, fieldColors())
                        Text("Оператор условия", style = typography.bodyMedium, color = colors.onSurface)
                        var operatorMenuExpanded by remember { mutableStateOf(false) }
                        val conditionOperators = listOf(
                            ">=" to "Больше или равно",
                            "<=" to "Меньше или равно",
                            ">" to "Больше",
                            "<" to "Меньше",
                            "==" to "Равно",
                            "!=" to "Не равно",
                            "contains" to "Содержит текст",
                            "!contains" to "Не содержит текст",
                            "startsWith" to "Начинается с",
                            "endsWith" to "Заканчивается на"
                        )
                        Button(
                            onClick = { operatorMenuExpanded = true },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.surfaceElevated,
                                contentColor = colors.onSurface
                            )
                        ) {
                            Text(conditionOperators.firstOrNull { it.first == operator }?.let { "${it.first} — ${it.second}" } ?: "== — Равно")
                        }
                        DropdownMenu(
                            expanded = operatorMenuExpanded,
                            onDismissRequest = { operatorMenuExpanded = false }
                        ) {
                            conditionOperators.forEach { (value, label) ->
                                DropdownMenuItem(
                                    text = { Text("$value — $label") },
                                    onClick = {
                                        operator = value
                                        operatorMenuExpanded = false
                                    }
                                )
                            }
                        }
                        LabeledField("Правое значение", right, { right = it }, fieldColors())
                        NestedStepsEditor("ВЕТВЬ TRUE", trueSteps, { trueSteps = it })
                        NestedStepsEditor("ВЕТВЬ FALSE", falseSteps, { falseSteps = it })
                        SaveAction {
                            val op = if (operator in setOf(">=", "<=", ">", "<", "==", "!=", "contains", "!contains", "startsWith", "endsWith")) operator else "=="
                            onSave(
                                step.copy(
                                    left = left.toScriptValue(),
                                    operator = op,
                                    right = right.toScriptValue(),
                                    onTrue = trueSteps,
                                    onFalse = falseSteps
                                )
                            )
                        }
                    }

                    is ScriptStep.UserConfirmation -> {
                        var prompt by remember { mutableStateOf(step.prompt) }
                        var confirmSteps by remember { mutableStateOf(step.onConfirm) }
                        var cancelSteps by remember { mutableStateOf(step.onCancel) }
                        LabeledField("Текст запроса подтверждения", prompt, { prompt = it }, fieldColors())
                        NestedStepsEditor("ПОСЛЕ ПОДТВЕРЖДЕНИЯ", confirmSteps, { confirmSteps = it })
                        NestedStepsEditor("ПОСЛЕ ОТКЛОНЕНИЯ", cancelSteps, { cancelSteps = it })
                        SaveAction { onSave(step.copy(prompt = prompt, onConfirm = confirmSteps, onCancel = cancelSteps)) }
                    }

                    is ScriptStep.Loop -> {
                        var count by remember { mutableStateOf(step.count.toString()) }
                        var bodySteps by remember { mutableStateOf(step.body) }
                        LabeledField("Число итераций (≤ 1000)", count, { count = it.filter { c -> c.isDigit() } }, fieldColors())
                        NestedStepsEditor("ТЕЛО ЦИКЛА", bodySteps, { bodySteps = it })
                        SaveAction { onSave(step.copy(count = (count.toIntOrNull() ?: step.count).coerceIn(0, 1000), body = bodySteps)) }
                    }

                    is ScriptStep.Foreach -> {
                        var listVariable by remember { mutableStateOf(step.collectionVariable) }
                        var itemVariable by remember { mutableStateOf(step.itemVariable) }
                        var bodySteps by remember { mutableStateOf(step.body) }
                        LabeledField("Переменная-коллекция", listVariable, { listVariable = it.trim() }, fieldColors())
                        LabeledField("Переменная элемента", itemVariable, { itemVariable = it.trim() }, fieldColors())
                        NestedStepsEditor("ТЕЛО ПЕРЕБОРА", bodySteps, { bodySteps = it })
                        SaveAction {
                            onSave(step.copy(collectionVariable = listVariable, itemVariable = itemVariable, body = bodySteps))
                        }
                    }

                    is ScriptStep.TermuxCommand -> {
                        var executable by remember { mutableStateOf(step.executable) }
                        var argumentsText by remember { mutableStateOf(step.arguments.joinToString("\n")) }
                        var workingDirectory by remember { mutableStateOf(step.workingDirectory) }
                        var timeout by remember { mutableStateOf((step.timeoutMs / 1000L).toString()) }
                        var maxOutput by remember { mutableStateOf(step.maxOutputChars.toString()) }
                        var label by remember { mutableStateOf(step.label) }
                        var stdoutVariable by remember { mutableStateOf(step.storeStdoutAs ?: "") }
                        var stderrVariable by remember { mutableStateOf(step.storeStderrAs ?: "") }
                        var exitVariable by remember { mutableStateOf(step.storeExitCodeAs ?: "") }
                        Text(
                            "Команда запускается через установленный Termux, без shell-склейки. Каждый аргумент указывается с новой строки. Перед каждым запуском требуется подтверждение; тайм-аут не гарантирует остановку внешнего процесса.",
                            style = typography.bodySmall,
                            color = colors.onSurfaceVariant
                        )
                        LabeledField("Метка команды", label, { label = it }, fieldColors())
                        LabeledField("Исполняемый файл (например, " + "\\$" + "PREFIX/bin/python)", executable, { executable = it.trim() }, fieldColors())
                        LabeledField("Аргументы — один на строку", argumentsText, { argumentsText = it }, fieldColors())
                        LabeledField("Рабочий каталог Termux (~ или ~/project)", workingDirectory, { workingDirectory = it.trim() }, fieldColors())
                        LabeledField("Тайм-аут, секунд (1–120)", timeout, { timeout = it.filter { ch -> ch.isDigit() } }, fieldColors())
                        LabeledField("Лимит вывода (1–12000 символов)", maxOutput, { maxOutput = it.filter { ch -> ch.isDigit() } }, fieldColors())
                        LabeledField("Переменная stdout (необязательно)", stdoutVariable, { stdoutVariable = it.trim() }, fieldColors())
                        LabeledField("Переменная stderr (необязательно)", stderrVariable, { stderrVariable = it.trim() }, fieldColors())
                        LabeledField("Переменная exit code (необязательно)", exitVariable, { exitVariable = it.trim() }, fieldColors())
                        SaveAction {
                            val timeoutMs = timeout.toLongOrNull()?.times(1_000L)
                            val outputLimit = maxOutput.toIntOrNull()
                            val args = argumentsText.split('\n').filter { it.isNotEmpty() }
                            val outputNames = listOf(stdoutVariable, stderrVariable, exitVariable).filter { it.isNotBlank() }
                            val validName = Regex("^[A-Za-z_][A-Za-z0-9_]{0,127}$")
                            if (label.isNotBlank() && executable.isNotBlank() &&
                                timeoutMs != null && timeoutMs in 1_000L..120_000L &&
                                outputLimit != null && outputLimit in 1..12_000 &&
                                outputNames.all { validName.matches(it) } &&
                                args.none { it.contains("{{secret:", ignoreCase = true) }
                            ) {
                                onSave(step.copy(
                                    executable = executable,
                                    arguments = args,
                                    workingDirectory = workingDirectory,
                                    timeoutMs = timeoutMs,
                                    maxOutputChars = outputLimit,
                                    label = label.trim(),
                                    storeStdoutAs = stdoutVariable.ifBlank { null },
                                    storeStderrAs = stderrVariable.ifBlank { null },
                                    storeExitCodeAs = exitVariable.ifBlank { null }
                                ))
                            }
                        }
                    }

                    is ScriptStep.XPublishText -> {
                        var postText by remember { mutableStateOf(step.text) }
                        Text(
                            "Публикация всегда требует отдельного подтверждения при запуске. Подключите X в разделе «Интеграции». Секреты в тексте запрещены.",
                            style = typography.bodySmall,
                            color = colors.onSurfaceVariant
                        )
                        TextField(
                            value = postText,
                            onValueChange = { postText = it.take(2000) },
                            label = { Text("Текст публикации в X") },
                            minLines = 3,
                            maxLines = 6,
                            colors = fieldColors(),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            "${postText.codePointCount(0, postText.length)} / 280 символов",
                            style = typography.monoSmall,
                            color = if (postText.codePointCount(0, postText.length) > 280) colors.error else colors.onSurfaceVariant
                        )
                        SaveAction {
                            if (postText.trim().isNotEmpty() &&
                                postText.codePointCount(0, postText.length) <= 280 &&
                                !postText.contains("{{secret:", ignoreCase = true)
                            ) onSave(step.copy(text = postText.trim()))
                        }
                    }

                    is ScriptStep.AndroidAppAction -> {
                        var operation by remember { mutableStateOf(step.operation) }
                        var operationMenuExpanded by remember { mutableStateOf(false) }
                        var targetPackage by remember { mutableStateOf(step.targetPackage) }
                        var selector by remember { mutableStateOf(step.selector) }
                        var value by remember { mutableStateOf(step.value) }
                        var storeAs by remember { mutableStateOf(step.storeAs ?: "") }
                        var timeout by remember { mutableStateOf(step.timeoutMs.toString()) }
                        var requireConfirmation by remember { mutableStateOf(step.requireConfirmation) }
                        var allowPasswordField by remember { mutableStateOf(step.allowPasswordField) }
                        var sensitiveOutput by remember { mutableStateOf(step.sensitiveOutput) }
                        Text(
                            "Действия выполняются только в выбранном приложении, когда оно на переднем плане. Подтверждение включено по умолчанию.",
                            style = typography.bodySmall, color = colors.onSurfaceVariant
                        )
                        Text("Операция", style = typography.bodyMedium, color = colors.onSurface)
                        Button(
                            onClick = { operationMenuExpanded = true },
                            colors = ButtonDefaults.buttonColors(containerColor = colors.surfaceElevated, contentColor = colors.onSurface)
                        ) { Text(androidActionOperationLabel(operation)) }
                        DropdownMenu(
                            expanded = operationMenuExpanded,
                            onDismissRequest = { operationMenuExpanded = false }
                        ) {
                            AndroidActionOperation.values().forEach { candidate ->
                                DropdownMenuItem(
                                    text = { Text(androidActionOperationLabel(candidate)) },
                                    onClick = { operation = candidate; operationMenuExpanded = false }
                                )
                            }
                        }
                        var showAppPicker by remember { mutableStateOf(false) }
                        var appSearch by remember { mutableStateOf("") }
                        val installedApps = remember(context) { loadLaunchableApps(context) }
                        Button(
                            onClick = { showAppPicker = true },
                            colors = ButtonDefaults.buttonColors(containerColor = colors.surfaceElevated, contentColor = colors.onSurface)
                        ) { Text("ВЫБРАТЬ УСТАНОВЛЕННОЕ ПРИЛОЖЕНИЕ") }
                        LabeledField("Package name целевого приложения", targetPackage, { targetPackage = it.trim() }, fieldColors())
                        if (showAppPicker) {
                            AlertDialog(
                                onDismissRequest = { showAppPicker = false },
                                title = { Text("Выбрать Android-приложение") },
                                text = {
                                    Column(modifier = Modifier.heightIn(max = 420.dp)) {
                                        TextField(
                                            value = appSearch,
                                            onValueChange = { appSearch = it },
                                            label = { Text("Поиск по названию или package") },
                                            singleLine = true
                                        )
                                        val filtered = installedApps.filter {
                                            it.label.contains(appSearch, ignoreCase = true) ||
                                                it.packageName.contains(appSearch, ignoreCase = true)
                                        }
                                        if (filtered.isEmpty()) {
                                            Text("Приложения не найдены", style = typography.bodySmall, color = colors.onSurfaceVariant)
                                        } else {
                                            LazyColumn(modifier = Modifier.weight(1f)) {
                                                items(filtered, key = { it.packageName }) { app ->
                                                    TextButton(
                                                        onClick = {
                                                            targetPackage = app.packageName
                                                            showAppPicker = false
                                                            appSearch = ""
                                                        },
                                                        modifier = Modifier.fillMaxWidth()
                                                    ) {
                                                        Column(modifier = Modifier.fillMaxWidth()) {
                                                            Text(app.label, color = colors.onSurface)
                                                            Text(app.packageName, style = typography.monoSmall, color = colors.onSurfaceVariant)
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                },
                                confirmButton = {
                                    TextButton(onClick = { showAppPicker = false }) { Text("Закрыть") }
                                }
                            )
                        }
                        if (operation != AndroidActionOperation.PRESS_BACK) {
                            LabeledField(
                                when (operation) {
                                    AndroidActionOperation.CLICK_TEXT, AndroidActionOperation.WAIT_FOR_TEXT -> "Текст элемента на экране"
                                    AndroidActionOperation.CLICK_VIEW_ID,
                                    AndroidActionOperation.SET_TEXT_BY_VIEW_ID,
                                    AndroidActionOperation.READ_TEXT_BY_VIEW_ID -> "Полный resource ID (например package:id/name)"
                                    AndroidActionOperation.SCROLL_FORWARD,
                                    AndroidActionOperation.SCROLL_BACKWARD -> "Resource ID контейнера прокрутки (необязательно)"
                                    AndroidActionOperation.PRESS_BACK -> "Не требуется"
                                },
                                selector,
                                { selector = it },
                                fieldColors()
                            )
                        }
                        if (operation == AndroidActionOperation.SET_TEXT_BY_VIEW_ID) {
                            LabeledField("Текст для ввода (поддерживает секреты)", value, { value = it }, fieldColors())
                            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                Checkbox(checked = allowPasswordField, onCheckedChange = { allowPasswordField = it })
                                Text("Разрешить ввод в поле пароля", style = typography.bodySmall, color = colors.onSurfaceVariant)
                            }
                        }
                        LabeledField("Сохранить результат в переменную (для READ/WAIT)", storeAs, { storeAs = it.trim() }, fieldColors())
                        LabeledField("Тайм-аут (мс, 250–30000)", timeout, { timeout = it.filter(Char::isDigit) }, fieldColors())
                        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            Checkbox(checked = requireConfirmation, onCheckedChange = { requireConfirmation = it })
                            Text("Спрашивать подтверждение перед действием", style = typography.bodySmall, color = colors.onSurfaceVariant)
                        }
                        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            Checkbox(checked = sensitiveOutput, onCheckedChange = { sensitiveOutput = it })
                            Text("Считать прочитанный текст чувствительным", style = typography.bodySmall, color = colors.onSurfaceVariant)
                        }
                        SaveAction {
                            val boundedTimeout = timeout.toLongOrNull()
                            if (targetPackage.matches(Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+$")) &&
                                boundedTimeout != null && boundedTimeout in 250L..30_000L &&
                                (operation !in setOf(
                                    AndroidActionOperation.CLICK_TEXT, AndroidActionOperation.CLICK_VIEW_ID,
                                    AndroidActionOperation.SET_TEXT_BY_VIEW_ID, AndroidActionOperation.READ_TEXT_BY_VIEW_ID,
                                    AndroidActionOperation.WAIT_FOR_TEXT
                                ) || selector.isNotBlank())
                            ) {
                                onSave(step.copy(
                                    operation = operation, targetPackage = targetPackage.trim(),
                                    selector = selector.trim(), value = value, storeAs = storeAs.ifBlank { null },
                                    timeoutMs = boundedTimeout, requireConfirmation = requireConfirmation,
                                    allowPasswordField = allowPasswordField, sensitiveOutput = sensitiveOutput
                                ))
                            }
                        }
                    }

                    is ScriptStep.BrowserAction -> {
                        var operation by remember { mutableStateOf(step.operation.wireName) }
                        var selector by remember { mutableStateOf(step.selector) }
                        var value by remember { mutableStateOf(step.value) }
                        var storeAs by remember { mutableStateOf(step.storeAs ?: "") }
                        Text("READ_TEXT только читает. FILL меняет поле. CLICK и SUBMIT требуют подтверждения во время запуска.", style = typography.bodySmall, color = colors.onSurfaceVariant)
                        LabeledField("Операция (read-text/fill/click/submit)", operation, { operation = it.trim().lowercase() }, fieldColors())
                        LabeledField("CSS-селектор (для чтения можно пустой)", selector, { selector = it }, fieldColors())
                        LabeledField("Значение для FILL", value, { value = it }, fieldColors())
                        LabeledField("Сохранить текст страницы в переменную", storeAs, { storeAs = it.trim() }, fieldColors())
                        SaveAction {
                            val op = runCatching { com.minis.aiautomationhub.script.BrowserOperation.fromWireName(operation) }.getOrNull()
                            if (op != null && (op == com.minis.aiautomationhub.script.BrowserOperation.READ_TEXT || selector.isNotBlank())) {
                                onSave(step.copy(operation = op, selector = selector.trim(), value = value, storeAs = storeAs.ifBlank { null }))
                            }
                        }
                    }

                    is ScriptStep.HttpRequest -> {
                        var method by remember { mutableStateOf(step.method) }
                        var url by remember { mutableStateOf(step.url) }
                        var body by remember { mutableStateOf(step.body ?: "") }
                        var headersText by remember { mutableStateOf(step.headers.entries.joinToString("\n") { "${it.key}: ${it.value}" }) }
                        var queryText by remember { mutableStateOf(step.query.entries.joinToString("\n") { "${it.key}: ${it.value}" }) }
                        var timeout by remember { mutableStateOf((step.timeoutMs / 1000).toString()) }
                        var retries by remember { mutableStateOf(step.maxRetries.toString()) }
                        var storeAs by remember { mutableStateOf(step.storeResponseAs ?: "") }
                        var extractText by remember { mutableStateOf(step.extract.entries.joinToString("\n") { "${it.key}=${it.value}" }) }
                        var failOnError by remember { mutableStateOf(step.failOnHttpError) }
                        var validationMessage by remember { mutableStateOf<String?>(null) }

                        LabeledField("Метод (GET/POST/PUT/PATCH/DELETE/HEAD/OPTIONS)", method, { method = it.trim().uppercase(); validationMessage = null }, fieldColors())
                        LabeledField("URL (http/https)", url, { url = it.trim(); validationMessage = null }, fieldColors())
                        validationMessage?.let { message ->
                            Text(
                                text = message,
                                style = typography.bodySmall,
                                color = colors.error,
                                modifier = Modifier.padding(bottom = 8.dp)
                            )
                        }
                        LabeledField("Тело запроса", body, { body = it }, fieldColors())
                        LabeledField("Заголовки: токены только через {{secret:NAME}}", headersText, { headersText = it; validationMessage = null }, fieldColors())
                        LabeledField("Query-параметры (Ключ: Значение)", queryText, { queryText = it }, fieldColors())
                        LabeledField("Таймаут, сек", timeout, { timeout = it.filter { c -> c.isDigit() } }, fieldColors())
                        LabeledField("Повторов при ошибке", retries, { retries = it.filter { c -> c.isDigit() } }, fieldColors())
                        LabeledField("Сохранить ответ в переменную", storeAs, { storeAs = it.trim() }, fieldColors())
                        LabeledField("Извлечь из JSON (переменная=путь)", extractText, { extractText = it }, fieldColors())
                        RowToggle("Падать при HTTP-ошибке", failOnError) { failOnError = it }

                        SaveAction {
                            val normalizedMethod = method.trim().uppercase()
                            val allowedMethods = setOf("GET", "POST", "PUT", "PATCH", "DELETE", "HEAD", "OPTIONS")
                            val urlValidation = validateHttpEditorUrl(url)
                            val parsedHeaders = parsePairs(headersText)
                            val parsedQuery = parsePairs(queryText)
                            val inlineCredential = parsedHeaders.any { (name, value) ->
                                isSensitiveHeader(name) && !isSafeSensitiveHeaderValue(name, value)
                            }
                            val inlineQueryCredential = parsedQuery.any { (name, value) ->
                                isSensitiveHeader(name) && value.isNotBlank() && !isSafeSensitiveHeaderValue(name, value)
                            }
                            val inlineBodyCredential = hasInlineSensitiveBodyCredential(body)
                            when {
                                normalizedMethod !in allowedMethods -> {
                                    validationMessage = "Выберите поддерживаемый HTTP-метод."
                                }
                                urlValidation != null -> {
                                    validationMessage = urlValidation
                                }
                                inlineCredential -> {
                                    validationMessage = "Не вставляйте ключ или cookie в заголовок напрямую. Используйте только {{secret:NAME}}."
                                }
                                inlineQueryCredential -> {
                                    validationMessage = "Не вставляйте токены и пароли в query-параметры напрямую. Используйте {{secret:NAME}} либо {{var}}."
                                }
                                inlineBodyCredential -> {
                                    validationMessage = "Обнаружено поле с возможными учётными данными в теле запроса. Используйте {{secret:NAME}} либо {{var}}."
                                }
                                else -> {
                                    validationMessage = null
                                    onSave(
                                    step.copy(
                                        method = normalizedMethod,
                                        url = url.trim(),
                                        body = body.ifBlank { null },
                                        headers = parsedHeaders,
                                        query = parsedQuery,
                                        timeoutMs = ((timeout.toIntOrNull() ?: 15).coerceIn(1, 300)) * 1000L,
                                        maxRetries = (retries.toIntOrNull() ?: 0).coerceIn(0, 5),
                                        storeResponseAs = storeAs.ifBlank { null },
                                        extract = parseExtract(extractText),
                                        failOnHttpError = failOnError
                                    )
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("ЗАКРЫТЬ", style = typography.monoMedium, color = colors.onSurfaceVariant)
            }
        }
    )
}

/** Готовое действие «Сохранить шаг» внутри диалога. */
@Composable
private fun SaveAction(onSave: () -> Unit) {
    val colors = hubColors()
    val typography = hubTypography()
    TextButton(
        onClick = {
            onSave()
        },
        modifier = Modifier.padding(top = 10.dp)
    ) {
        Text("СОХРАНИТЬ ШАГ", style = typography.monoMedium, color = colors.plot)
    }
}

@Composable
private fun LabeledField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    colors: androidx.compose.material3.TextFieldColors
) {
    val typography = hubTypography()
    val hubColors = hubColors()
    TextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label, style = typography.monoSmall, color = hubColors.onSurfaceVariant) },
        colors = colors,
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
    )
}

@Composable
private fun RowToggle(label: String, value: Boolean, onChange: (Boolean) -> Unit) {
    val colors = hubColors()
    val typography = hubTypography()
    androidx.compose.foundation.layout.Row(
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
    ) {
        Text(label, style = typography.bodyMedium, color = colors.onSurface, modifier = Modifier.weight(1f))
        androidx.compose.material3.Switch(
            checked = value,
            onCheckedChange = onChange,
            colors = androidx.compose.material3.SwitchDefaults.colors(
                checkedThumbColor = colors.plotInverse,
                checkedTrackColor = colors.plot,
                uncheckedTrackColor = colors.surfaceElevated
            )
        )
    }
}


/**
 * Inline editor for nested workflow steps. Each nested step uses the same validated
 * property dialog, so condition branches, confirmation branches and loop bodies are
 * genuinely editable rather than displaying counts only.
 */
@Composable
private fun NestedStepsEditor(
    title: String,
    steps: List<ScriptStep>,
    onChange: (List<ScriptStep>) -> Unit
) {
    val colors = hubColors()
    val typography = hubTypography()
    var selectedStep by remember { mutableStateOf<ScriptStep?>(null) }
    var showMoreTypes by remember { mutableStateOf(false) }

    Column(modifier = androidx.compose.ui.Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 6.dp)) {
        Text(title, style = typography.monoMedium, color = colors.plot)
        if (steps.isEmpty()) {
            Text("Нет вложенных шагов", style = typography.bodySmall, color = colors.onSurfaceVariant)
        }
        steps.forEachIndexed { index, nested ->
            Row(
                modifier = androidx.compose.ui.Modifier.fillMaxWidth().padding(vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "${index + 1}. ${stepTitle(nested)}",
                    style = typography.bodySmall,
                    color = colors.onSurface,
                    modifier = androidx.compose.ui.Modifier.weight(1f).padding(top = 8.dp)
                )
                TextButton(onClick = { selectedStep = nested }) { Text("Изменить") }
                TextButton(onClick = { onChange(steps.filterNot { it.id == nested.id }) }) { Text("Удалить") }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(onClick = {
                val next = ScriptStep.Delay(1000L)
                onChange(steps + next)
                selectedStep = next
            }) { Text("+ Задержка") }
            TextButton(onClick = {
                val next = ScriptStep.Notification("Уведомление", "Текст")
                onChange(steps + next)
                selectedStep = next
            }) { Text("+ Уведомление") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(onClick = {
                val next = ScriptStep.HttpRequest(method = "GET", url = "https://example.com")
                onChange(steps + next)
                selectedStep = next
            }) { Text("+ HTTP") }
            TextButton(onClick = {
                val next = ScriptStep.Log("Сообщение журнала")
                onChange(steps + next)
                selectedStep = next
            }) { Text("+ Журнал") }
        }
        TextButton(onClick = { showMoreTypes = true }) { Text("+ Другие типы шагов") }
    }

    if (showMoreTypes) {
        AlertDialog(
            onDismissRequest = { showMoreTypes = false },
            title = { Text("ДОПОЛНИТЕЛЬНЫЕ ВЛОЖЕННЫЕ ШАГИ") },
            text = {
                Column {
                    listOf(
                        "variable" to "Переменная",
                        "browser" to "Browser Manager",
                        "condition" to "Условие",
                        "loop" to "Цикл",
                        "foreach" to "Перебор коллекции",
                        "confirmation" to "Подтверждение пользователя",
                        "launchApp" to "Запуск приложения",
                        "termux" to "Команда Termux",
                        "androidAction" to "Действие Android-приложения",
                        "openUrl" to "Открыть URL"
                    ).forEach { (type, label) ->
                        TextButton(
                            onClick = {
                                val next: ScriptStep = when (type) {
                                    "variable" -> ScriptStep.SetVariable("myVar", ScriptValue.Str("0"))
                                    "browser" -> ScriptStep.BrowserAction(BrowserOperation.READ_TEXT, storeAs = "pageText")
                                    "condition" -> ScriptStep.Condition(
                                        ScriptValue.Str("{{value}}"), "==", ScriptValue.Num(1.0),
                                        listOf(ScriptStep.Log("TRUE")), listOf(ScriptStep.Log("FALSE"))
                                    )
                                    "loop" -> ScriptStep.Loop(1, listOf(ScriptStep.Log("Итерация {{__loop_index}}")))
                                    "foreach" -> ScriptStep.Foreach("items", "item", listOf(ScriptStep.Log("{{item}}")))
                                    "confirmation" -> ScriptStep.UserConfirmation(
                                        "Продолжить?", listOf(ScriptStep.Log("Подтверждено")), listOf(ScriptStep.Log("Отклонено"))
                                    )
                                    "launchApp" -> ScriptStep.LaunchApp("com.example.app")
                                    "termux" -> ScriptStep.TermuxCommand(
                                        executable = "\$PREFIX/bin/python",
                                        arguments = listOf("--version"),
                                        label = "Проверка Python"
                                    )
                                    "androidAction" -> ScriptStep.AndroidAppAction(AndroidActionOperation.WAIT_FOR_TEXT, "com.example.app", "Continue")
                                    else -> ScriptStep.OpenUrl("https://example.com")
                                }
                                onChange(steps + next)
                                selectedStep = next
                                showMoreTypes = false
                            },
                            modifier = androidx.compose.ui.Modifier.fillMaxWidth()
                        ) { Text(label, color = colors.plot) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showMoreTypes = false }) { Text("Закрыть") } }
        )
    }

    selectedStep?.let { nested ->
        StepEditDialog(
            step = nested,
            onDismiss = { selectedStep = null },
            onSave = { updated ->
                onChange(steps.map { if (it.id == updated.id) updated else it })
                selectedStep = null
            }
        )
    }
}

/** Заголовок диалога по типу шага. */
private fun stepTitle(step: ScriptStep): String = when (step) {
    is ScriptStep.SetVariable -> "Переменная"
    is ScriptStep.Notification -> "Уведомление"
    is ScriptStep.Delay -> "Задержка"
    is ScriptStep.Log -> "Журнал"
    is ScriptStep.LaunchApp -> "Запуск приложения"
    is ScriptStep.TermuxCommand -> "Команда Termux"
    is ScriptStep.XPublishText -> "Публикация текста в X"
    is ScriptStep.AndroidAppAction -> "Действие Android-приложения"
    is ScriptStep.OpenUrl -> "Открытие URL"
    is ScriptStep.Condition -> "Условие"
    is ScriptStep.UserConfirmation -> "Подтверждение"
    is ScriptStep.Loop -> "Цикл"
    is ScriptStep.Foreach -> "Перебор коллекции"
    is ScriptStep.HttpRequest -> "HTTP-запрос"
    is ScriptStep.BrowserAction -> "Browser Manager"
}

/** Редактируемое представление значения. */
private fun ScriptValue.toEditable(): String = when (this) {
    is ScriptValue.Str -> value
    is ScriptValue.Num -> if (value % 1.0 == 0.0) value.toLong().toString() else value.toString()
    is ScriptValue.Bool -> value.toString()
    is ScriptValue.JsonNull -> ""
}

/** Разбор обратно в значение: bool → num → строка. */
private fun String.toScriptValue(): ScriptValue {
    val t = trim()
    t.toBooleanStrictOrNull()?.let { return ScriptValue.Bool(it) }
    t.toDoubleOrNull()?.let { return ScriptValue.Num(it) }
    return ScriptValue.Str(t)
}

/** Sensitive HTTP fields must reference the encrypted secret store; ordinary variables are not accepted as credentials. */
internal val HEADER_PLACEHOLDER = Regex("""\{\{secret:[A-Za-z0-9_.-]+}}""")
private val BEARER_PLACEHOLDER = Regex("""(?i)Bearer\s+\{\{secret:[A-Za-z0-9_.-]+}}""")

internal fun isSafeSensitiveHeaderValue(name: String, value: String): Boolean {
    val trimmed = value.trim()
    return HEADER_PLACEHOLDER.matches(trimmed) ||
        (name.trim().equals("authorization", ignoreCase = true) ||
            name.trim().equals("proxy-authorization", ignoreCase = true)) &&
        BEARER_PLACEHOLDER.matches(trimmed)
}

internal fun isSensitiveHeader(name: String): Boolean {
    val key = name.trim().lowercase()
    return key in setOf("authorization", "proxy-authorization", "cookie", "set-cookie", "x-api-key", "x_api_key", "api-key", "apikey", "access-key", "x-access-key", "x-auth-token") ||
        key.contains("token") || key.contains("secret") || key.contains("password")
}


private val SENSITIVE_BODY_FIELD = Regex(
    """(?i)["']?(?:access[_-]?token|refresh[_-]?token|api[_-]?key|client[_-]?secret|password|authorization|cookie|secret|token)["']?\s*[:=]\s*["']?(Bearer\s+\{\{secret:[A-Za-z0-9_.-]+}}|\{\{secret:[A-Za-z0-9_.-]+}}|[^"'\s,}&]+)"""
)

internal fun hasInlineSensitiveBodyCredential(body: String): Boolean =
    SENSITIVE_BODY_FIELD.findAll(body).any { match ->
        val value = match.groupValues[1].trim()
        !(HEADER_PLACEHOLDER.matches(value) || BEARER_PLACEHOLDER.matches(value))
    }

/** Validate HTTP editor URLs and prevent credentials in URL user-info/query parameters. */
internal fun validateHttpEditorUrl(rawValue: String): String? {
    val raw = rawValue.trim()
    if (raw.isBlank()) return "Укажите адрес HTTP(S)."
    // Allow template placeholders in query/path while parsing the URL structure.
    val parseable = raw.replace(Regex("""\{\{[^}]+}}"""), "placeholder")
    val uri = try { java.net.URI(parseable) } catch (_: Exception) { null }
        ?: return "Проверьте формат URL."
    val scheme = uri.scheme?.lowercase()
    if (scheme != "http" && scheme != "https") return "Разрешены только адреса HTTP или HTTPS."
    if (uri.host.isNullOrBlank()) return "Укажите корректный адрес сервера."
    if (uri.rawUserInfo != null) return "Не помещайте логин или пароль в URL."
    val sensitiveQueryNames = setOf(
        "key", "api_key", "apikey", "api-key", "x-api-key", "x_api_key", "token", "access_token",
        "refresh_token", "auth", "authorization", "proxy-authorization", "password", "secret",
        "client_secret", "session", "cookie", "set-cookie", "access-key", "x-access-key", "x-auth-token"
    )
    val query = if (raw.contains('?')) raw.substringAfter('?').substringBefore('#') else ""
    for (part in query.split('&')) {
        if (part.isBlank()) continue
        val pieces = part.split('=', limit = 2)
        val name = runCatching {
            java.net.URLDecoder.decode(pieces[0], Charsets.UTF_8.name())
        }.getOrDefault(pieces[0]).lowercase()
        val value = pieces.getOrElse(1) { "" }
        if (name in sensitiveQueryNames && value.isNotBlank() &&
            !HEADER_PLACEHOLDER.matches(value.trim())
        ) {
            return "Не вставляйте ключи и токены в URL. Используйте только {{secret:NAME}}."
        }
    }
    return null
}

/** Разбор строк «Ключ: Значение» построчно. */
private fun parsePairs(text: String): Map<String, String> =
    text.lines()
        .map { it.split(":", limit = 2) }
        .filter { it.size == 2 && it[0].isNotBlank() }
        .associate { it[0].trim() to it[1].trim() }

/** Разбор строк «переменная=путь» построчно. */
private fun parseExtract(text: String): Map<String, String> =
    text.lines()
        .map { it.split("=", limit = 2) }
        .filter { it.size == 2 && it[0].isNotBlank() }
        .associate { it[0].trim() to it[1].trim() }