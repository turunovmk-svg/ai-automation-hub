package com.minis.aiautomationhub.ui

import androidx.compose.runtime.saveable.rememberSaveable

import androidx.compose.material.icons.filled.*

import androidx.compose.ui.text.font.FontWeight

import androidx.compose.ui.graphics.vector.ImageVector

import androidx.compose.foundation.layout.*

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.Button
import androidx.compose.material.Checkbox
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.minis.aiautomationhub.script.ScriptJsonParser
import com.minis.aiautomationhub.script.ScriptStep
import com.minis.aiautomationhub.script.ScriptValue
import com.minis.aiautomationhub.script.ScriptValueParser
import com.minis.aiautomationhub.script.StepFactory
import com.minis.aiautomationhub.ui.LocalHubColors

private val EditorCardBackground: Color @Composable get() = LocalHubColors.current.card
private val EditorOnSurface: Color @Composable get() = LocalHubColors.current.onSurface
private val EditorOnSurfaceVariant: Color @Composable get() = LocalHubColors.current.onSurfaceVariant
private val EditorError: Color @Composable get() = LocalHubColors.current.error
private val EditorAccent: Color @Composable get() = LocalHubColors.current.primary
private val EditorIndentBg: Color @Composable get() = LocalHubColors.current.indentBackground

/**
 * Рекурсивный визуальный редактор списка шагов.
 *
 * Поддерживает вложенные ветки condition (onTrue/onFalse), тела loop/foreach,
 * ветки user-confirmation: добавление, редактирование, перемещение и удаление
 * шагов на любом уровне. Все правки идут через onChange и пересериализуются
 * в исполняемый JSON родительским экраном.
 */
@Composable
fun StepTreeEditor(
    steps: List<ScriptStep>,
    onChange: (List<ScriptStep>) -> Unit,
    depth: Int = 0
) {
    val indent = (depth * 16).dp
    Column(
        modifier = Modifier.fillMaxWidth()
            .padding(start = indent)
            .background(if (depth > 0) EditorIndentBg else Color.Transparent)
    ) {
        steps.forEachIndexed { index, step ->
            var showEdit by remember(step) { mutableStateOf(false) }
            StepRow(
                step = step,
                index = index,
                total = steps.size,
                onEdit = { showEdit = true },
                onMoveUp = {
                    onChange(steps.toMutableList().apply { add(index - 1, removeAt(index)) })
                },
                onMoveDown = {
                    onChange(steps.toMutableList().apply { add(index + 1, removeAt(index)) })
                },
                onDelete = {
                    onChange(steps.toMutableList().apply { removeAt(index) })
                }
            )
            if (showEdit) {
                StepEditDialog(
                    step = step,
                    onSave = { newStep ->
                        onChange(steps.toMutableList().apply { set(index, newStep) })
                        showEdit = false
                    },
                    onCancel = { showEdit = false }
                )
            }
            // Дочерние ветки контейнеров
            StepFactory.childBranches(step).forEachIndexed { branchIndex, (branchLabel, branchSteps) ->
                BasicText(
                    text = "↳ $branchLabel:",
                    style = TextStyle(fontSize = 12.sp, color = EditorAccent),
                    modifier = Modifier.padding(start = 16.dp, top = 4.dp)
                )
                StepTreeEditor(
                    steps = branchSteps,
                    onChange = { newBranch ->
                        onChange(steps.toMutableList().apply {
                            set(index, StepFactory.withBranch(step, branchIndex, newBranch))
                        })
                    },
                    depth = depth + 1
                )
            }
        }
        // Добавление шага на этом уровне
        BasicText(
            text = if (steps.isEmpty()) "Шагов пока нет — добавьте первый:" else "Добавить шаг:",
            style = TextStyle(fontSize = 12.sp, color = EditorOnSurfaceVariant),
            modifier = Modifier.padding(top = 6.dp)
        )
        Column(modifier = Modifier.fillMaxWidth()) {
            StepFactory.AVAILABLE_TYPES.chunked(3).forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    row.forEach { (type, label) ->
                        Button(
                            modifier = Modifier.weight(1f),
                            onClick = { onChange(steps + StepFactory.create(type)) }
                        ) {
                            Text(text = label, maxLines = 2, style = TextStyle(fontSize = 11.sp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StepRow(
    step: ScriptStep,
    index: Int,
    total: Int,
    onEdit: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onDelete: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BasicText(
                text = "${index + 1}. ${renderStep(step)}",
                style = TextStyle(fontSize = 13.sp, color = EditorOnSurface),
                modifier = Modifier.weight(1f)
            )
            Button(onClick = onEdit) {
                Text("Изм.", style = TextStyle(fontSize = 12.sp))
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Button(modifier = Modifier.weight(1f), onClick = onMoveUp, enabled = index > 0) {
                Text("↑ Вверх", maxLines = 1, style = TextStyle(fontSize = 12.sp))
            }
            Button(modifier = Modifier.weight(1f), onClick = onMoveDown, enabled = index < total - 1) {
                Text("↓ Вниз", maxLines = 1, style = TextStyle(fontSize = 12.sp))
            }
            Button(modifier = Modifier.weight(1f), onClick = onDelete) {
                Text("Удалить", maxLines = 1, style = TextStyle(fontSize = 12.sp))
            }
        }
    }
}

/**
 * Диалог редактирования параметров одного шага. Поддерживает все типы шагов,
 * включая ссылки на переменные ({{...}}) и секреты ({{secret:...}}) в текстовых полях.
 */
@Composable
fun StepEditDialog(
    step: ScriptStep,
    onSave: (ScriptStep) -> Unit,
    onCancel: () -> Unit
) {
    var error by remember { mutableStateOf<String?>(null) }

    // Локальные поля редактирования, инициализированные из шага
    var fKey by remember(step) { mutableStateOf((step as? ScriptStep.SetVariable)?.key ?: "") }
    var fValue by remember(step) { mutableStateOf(ScriptValueParser.toValueText((step as? ScriptStep.SetVariable)?.value ?: ScriptValue.Str(""))) }
    var fMs by remember(step) { mutableStateOf(((step as? ScriptStep.Delay)?.ms ?: 1000L).toString()) }
    var fTitle by remember(step) { mutableStateOf((step as? ScriptStep.Notification)?.title ?: "") }
    var fMessage by remember(step) {
        mutableStateOf(when (step) {
            is ScriptStep.Notification -> step.message
            is ScriptStep.HttpRequest -> step.body.orEmpty()
            is ScriptStep.BrowserType -> step.text
            else -> ""
        })
    }
    var fPkg by remember(step) { mutableStateOf((step as? ScriptStep.LaunchApp)?.packageName ?: "") }
    var fMethod by remember(step) { mutableStateOf((step as? ScriptStep.HttpRequest)?.method ?: "GET") }
    var fUrl by remember(step) {
        mutableStateOf(when (step) {
            is ScriptStep.HttpRequest -> step.url
            is ScriptStep.OpenUrl -> step.url
            is ScriptStep.BrowserOpen -> step.url
            is ScriptStep.BrowserClick -> step.selector
            is ScriptStep.BrowserType -> step.selector
            is ScriptStep.BrowserExtractText -> step.selector
            is ScriptStep.BrowserExists -> step.selector
            else -> ""
        })
    }
    var fHeaders by remember(step) {
        mutableStateOf(when (step) {
            is ScriptStep.HttpRequest -> ScriptValueParser.toKeyValueLines(step.headers)
            is ScriptStep.BrowserWait -> step.selector.orEmpty()
            else -> ""
        })
    }
    var fBody by remember(step) { mutableStateOf((step as? ScriptStep.HttpRequest)?.body.orEmpty().ifBlank { (step as? ScriptStep.BrowserType)?.text.orEmpty() }) }
    var fTimeout by remember(step) {
        mutableStateOf((when (step) {
            is ScriptStep.HttpRequest -> step.timeoutMs
            is ScriptStep.BrowserOpen -> step.timeoutMs
            is ScriptStep.BrowserWait -> step.timeoutMs
            else -> 15000L
        }).toString())
    }
    var fRetries by remember(step) { mutableStateOf(((step as? ScriptStep.HttpRequest)?.maxRetries ?: 0).toString()) }
    var fStoreResp by remember(step) {
        mutableStateOf(when (step) {
            is ScriptStep.HttpRequest -> step.storeResponseAs.orEmpty()
            is ScriptStep.BrowserExtractText -> step.storeAs
            else -> ""
        })
    }
    var fStoreStatus by remember(step) {
        mutableStateOf(when (step) {
            is ScriptStep.HttpRequest -> step.storeStatusAs.orEmpty()
            is ScriptStep.BrowserExists -> step.storeAs
            else -> ""
        })
    }
    var fExtract by remember(step) { mutableStateOf(ScriptValueParser.toNamePathLines((step as? ScriptStep.HttpRequest)?.extract ?: emptyMap())) }
    var fFailOnError by remember(step) { mutableStateOf((step as? ScriptStep.HttpRequest)?.failOnHttpError ?: true) }
    var fLeft by remember(step) { mutableStateOf(ScriptValueParser.toValueText((step as? ScriptStep.Condition)?.left ?: ScriptValue.Str("{{x}}"))) }
    var fOp by remember(step) { mutableStateOf((step as? ScriptStep.Condition)?.operator ?: "==") }
    var fRight by remember(step) { mutableStateOf(ScriptValueParser.toValueText((step as? ScriptStep.Condition)?.right ?: ScriptValue.Num(0.0))) }
    var fCount by remember(step) { mutableStateOf(((step as? ScriptStep.Loop)?.count ?: 3).toString()) }
    var fListVar by remember(step) { mutableStateOf((step as? ScriptStep.ForEach)?.listVariable ?: "items") }
    var fItemVar by remember(step) { mutableStateOf((step as? ScriptStep.ForEach)?.itemVariable ?: "item") }
    var fPrompt by remember(step) { mutableStateOf((step as? ScriptStep.UserConfirmation)?.prompt ?: "") }

    fun variableNameValid(name: String): Boolean = Regex("^[a-zA-Z_][a-zA-Z0-9_]*$").matches(name)

    androidx.compose.ui.window.Dialog(onDismissRequest = onCancel) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp)
                .background(EditorCardBackground)
                .clip(RoundedCornerShape(16.dp))
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            BasicText(
                text = "Редактировать шаг: ${StepFactory.typeLabel(stepTypeId(step))}",
                style = TextStyle(fontSize = 18.sp, color = EditorOnSurface)
            )
            Spacer(modifier = Modifier.height(8.dp))

            when (step) {
                is ScriptStep.SetVariable -> {
                    Field("Имя переменной", fKey) { fKey = it }
                    Field("Значение (число/true/{{var}})", fValue) { fValue = it }
                }
                is ScriptStep.Delay -> Field("Миллисекунды (0..60000)", fMs) { fMs = it }
                is ScriptStep.Notification -> {
                    Field("Заголовок", fTitle) { fTitle = it }
                    Field("Текст (поддерживает {{переменная}})", fMessage) { fMessage = it }
                }
                is ScriptStep.LaunchApp -> Field("Имя пакета", fPkg) { fPkg = it }
                is ScriptStep.OpenUrl -> Field("URL (поддерживает {{var}})", fUrl) { fUrl = it }
                is ScriptStep.BrowserOpen -> {
                    Field("URL страницы", fUrl) { fUrl = it }
                    Field("Таймаут загрузки, мс", fTimeout) { fTimeout = it }
                }
                is ScriptStep.BrowserWait -> {
                    Field("Селектор (пусто = ждать загрузки)", fHeaders) { fHeaders = it }
                    Field("Таймаут, мс", fTimeout) { fTimeout = it }
                }
                is ScriptStep.BrowserClick -> Field("CSS-селектор", fUrl) { fUrl = it }
                is ScriptStep.BrowserType -> {
                    Field("CSS-селектор поля", fUrl) { fUrl = it }
                    Field("Текст (поддерживает {{var}})", fBody) { fBody = it }
                }
                is ScriptStep.BrowserExtractText -> {
                    Field("CSS-селектор", fUrl) { fUrl = it }
                    Field("Сохранить в переменную", fStoreResp) { fStoreResp = it }
                }
                is ScriptStep.BrowserExists -> {
                    Field("CSS-селектор", fUrl) { fUrl = it }
                    Field("Сохранить (true/false) в переменную", fStoreStatus) { fStoreStatus = it }
                }
                is ScriptStep.BrowserClose -> {}
                is ScriptStep.HttpRequest -> {
                    Field("Метод (GET/POST/PUT/PATCH/DELETE/HEAD)", fMethod) { fMethod = it }
                    Field("URL (поддерживает {{var}} и {{secret:имя}})", fUrl) { fUrl = it }
                    Field("Заголовки (по одному 'Ключ: Значение' на строку)", fHeaders) { fHeaders = it }
                    Field("Тело запроса (пусто — без тела)", fBody) { fBody = it }
                    Field("Таймаут, мс", fTimeout) { fTimeout = it }
                    Field("Повторы (0..5)", fRetries) { fRetries = it }
                    Field("Сохранить ответ в переменную", fStoreResp) { fStoreResp = it }
                    Field("Сохранить статус в переменную", fStoreStatus) { fStoreStatus = it }
                    Field("Извлечь JSON-поля ('имя = путь' на строку)", fExtract) { fExtract = it }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = fFailOnError, onCheckedChange = { fFailOnError = it })
                        BasicText("Падать при HTTP-ошибке (>=400)", style = TextStyle(fontSize = 13.sp, color = EditorOnSurface))
                    }
                }
                is ScriptStep.Condition -> {
                    Field("Левый операнд", fLeft) { fLeft = it }
                    Field("Оператор (==,!=,<,<=,>,>=,contains...)", fOp) { fOp = it }
                    Field("Правый операнд", fRight) { fRight = it }
                }
                is ScriptStep.Loop -> Field("Количество итераций (1..1000)", fCount) { fCount = it }
                is ScriptStep.ForEach -> {
                    Field("Переменная со списком (JSON-массив)", fListVar) { fListVar = it }
                    Field("Переменная элемента", fItemVar) { fItemVar = it }
                }
                is ScriptStep.UserConfirmation -> Field("Текст подтверждения", fPrompt) { fPrompt = it }
            }

            error?.let {
                Spacer(modifier = Modifier.height(8.dp))
                BasicText(text = it, style = TextStyle(fontSize = 13.sp, color = EditorError))
            }
            Spacer(modifier = Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.Center) {
                Button(onClick = {
                    try {
                        val newStep = buildStep(
                            step, fKey, fValue, fMs, fTitle, fMessage, fPkg, fMethod, fUrl,
                            fHeaders, fBody, fTimeout, fRetries, fStoreResp, fStoreStatus,
                            fExtract, fFailOnError, fLeft, fOp, fRight, fCount, fListVar, fItemVar, fPrompt
                        )
                        // Проверяем, что шаг валидно сериализуется и парсится обратно (round-trip)
                        val json = ScriptJsonParser.serialize(
                            com.minis.aiautomationhub.script.ScriptDefinition("tmp", "tmp", 1, listOf(newStep))
                        )
                        ScriptJsonParser.parse(json)
                        error = null
                        onSave(newStep)
                    } catch (e: Exception) {
                        error = e.message ?: "Некорректные данные"
                    }
                }) { Text(text = "Сохранить") }
                Spacer(modifier = Modifier.width(8.dp))
                Button(onClick = onCancel) { Text(text = "Отмена") }
            }
        }
        }
    }
}

private fun stepTypeId(step: ScriptStep): String = when (step) {
    is ScriptStep.SetVariable -> "set-variable"
    is ScriptStep.Delay -> "delay"
    is ScriptStep.Notification -> "notification"
    is ScriptStep.LaunchApp -> "launch-app"
    is ScriptStep.OpenUrl -> "open-url"
    is ScriptStep.BrowserOpen -> "browser-open"
    is ScriptStep.BrowserWait -> "browser-wait"
    is ScriptStep.BrowserClick -> "browser-click"
    is ScriptStep.BrowserType -> "browser-type"
    is ScriptStep.BrowserExtractText -> "browser-extract-text"
    is ScriptStep.BrowserExists -> "browser-exists"
    is ScriptStep.BrowserClose -> "browser-close"
    is ScriptStep.HttpRequest -> "http-request"
    is ScriptStep.Condition -> "condition"
    is ScriptStep.Loop -> "loop"
    is ScriptStep.ForEach -> "foreach"
    is ScriptStep.UserConfirmation -> "user-confirmation"
}

@Composable
private fun Field(label: String, value: String, onChange: (String) -> Unit) {
    BasicText(text = label, style = TextStyle(fontSize = 12.sp, color = EditorOnSurfaceVariant))
    BasicTextField(
        value = value,
        onValueChange = onChange,
        modifier = Modifier.fillMaxWidth()
            .padding(vertical = 2.dp)
            .background(LocalHubColors.current.codeBackground, RoundedCornerShape(8.dp))
            .padding(10.dp),
        textStyle = TextStyle(fontSize = 14.sp, color = EditorOnSurface)
    )
}

@Suppress("UNUSED_PARAMETER")
private fun buildStep(
    step: ScriptStep,
    fKey: String, fValue: String, fMs: String, fTitle: String, fMessage: String, fPkg: String,
    fMethod: String, fUrl: String, fHeaders: String, fBody: String, fTimeout: String, fRetries: String,
    fStoreResp: String, fStoreStatus: String, fExtract: String, fFailOnError: Boolean,
    fLeft: String, fOp: String, fRight: String, fCount: String, fListVar: String, fItemVar: String, fPrompt: String
): ScriptStep {
    fun variableName(name: String, what: String): String {
        if (!Regex("^[a-zA-Z_][a-zA-Z0-9_]*$").matches(name.trim())) {
            throw IllegalArgumentException("Некорректное имя $what: '$name' (нужно [a-zA-Z_][a-zA-Z0-9_]*)")
        }
        return name.trim()
    }
    fun longOf(text: String, what: String, min: Long, max: Long): Long {
        val v = text.trim().toLongOrNull() ?: throw IllegalArgumentException("$what должно быть целым числом: '$text'")
        if (v < min || v > max) throw IllegalArgumentException("$what должно быть в диапазоне $min..$max")
        return v
    }
    return when (step) {
        is ScriptStep.SetVariable -> ScriptStep.SetVariable(
            key = variableName(fKey, "переменной"),
            value = ScriptValueParser.parseValueText(fValue)
        )
        is ScriptStep.Delay -> ScriptStep.Delay(ms = longOf(fMs, "Задержка", 0, 60_000))
        is ScriptStep.Notification -> ScriptStep.Notification(title = fTitle.trim(), message = fMessage)
        is ScriptStep.LaunchApp -> ScriptStep.LaunchApp(packageName = fPkg.trim())
        is ScriptStep.OpenUrl -> {
            if (fUrl.isBlank()) throw IllegalArgumentException("URL не должен быть пустым")
            ScriptStep.OpenUrl(url = fUrl.trim())
        }
        is ScriptStep.BrowserOpen -> {
            if (fUrl.isBlank()) throw IllegalArgumentException("URL не должен быть пустым")
            ScriptStep.BrowserOpen(url = fUrl.trim(), timeoutMs = longOf(fTimeout, "Таймаут", 1000, 60000))
        }
        is ScriptStep.BrowserWait -> ScriptStep.BrowserWait(
            selector = fHeaders.ifBlank { null }, timeoutMs = longOf(fTimeout, "Таймаут", 1000, 60000))
        is ScriptStep.BrowserClick -> ScriptStep.BrowserClick(selector = fUrl.trim())
        is ScriptStep.BrowserType -> ScriptStep.BrowserType(selector = fUrl.trim(), text = fBody)
        is ScriptStep.BrowserExtractText -> ScriptStep.BrowserExtractText(selector = fUrl.trim(), storeAs = variableName(fStoreResp, "переменной"))
        is ScriptStep.BrowserExists -> ScriptStep.BrowserExists(selector = fUrl.trim(), storeAs = variableName(fStoreStatus, "переменной"))
        is ScriptStep.BrowserClose -> ScriptStep.BrowserClose
        is ScriptStep.HttpRequest -> {
            val method = fMethod.trim().uppercase()
            if (method !in setOf("GET", "POST", "PUT", "PATCH", "DELETE", "HEAD")) {
                throw IllegalArgumentException("Неподдерживаемый метод: $method")
            }
            if (fUrl.isBlank()) throw IllegalArgumentException("URL не должен быть пустым")
            ScriptStep.HttpRequest(
                method = method,
                url = fUrl.trim(),
                headers = ScriptValueParser.parseKeyValueLines(fHeaders),
                query = step.query,
                body = fBody.ifBlank { null },
                timeoutMs = longOf(fTimeout, "Таймаут", 1000, 120_000),
                maxRetries = longOf(fRetries, "Повторы", 0, 5).toInt(),
                retryDelayMs = step.retryDelayMs,
                allowUnsafeRetry = step.allowUnsafeRetry,
                storeResponseAs = fStoreResp.trim().ifBlank { null }?.let { variableName(it, "переменной ответа") },
                storeStatusAs = fStoreStatus.trim().ifBlank { null }?.let { variableName(it, "переменной статуса") },
                extract = ScriptValueParser.parseNamePathLines(fExtract),
                failOnHttpError = fFailOnError
            )
        }
        is ScriptStep.Condition -> ScriptStep.Condition(
            left = ScriptValueParser.parseValueText(fLeft),
            operator = fOp.trim(),
            right = ScriptValueParser.parseValueText(fRight),
            onTrue = step.onTrue,
            onFalse = step.onFalse
        )
        is ScriptStep.Loop -> ScriptStep.Loop(
            count = longOf(fCount, "Количество итераций", 1, 1000).toInt(),
            body = step.body
        )
        is ScriptStep.ForEach -> ScriptStep.ForEach(
            listVariable = variableName(fListVar, "переменной списка"),
            itemVariable = variableName(fItemVar, "переменной элемента"),
            body = step.body
        )
        is ScriptStep.UserConfirmation -> ScriptStep.UserConfirmation(
            prompt = fPrompt,
            onConfirm = step.onConfirm,
            onCancel = step.onCancel
        )
    }
}
