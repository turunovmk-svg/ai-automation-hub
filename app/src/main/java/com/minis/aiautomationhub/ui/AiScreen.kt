@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi::class)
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import com.minis.aiautomationhub.ai.AiMessage
import com.minis.aiautomationhub.ai.AiRole
import com.minis.aiautomationhub.ai.AiTask
import com.minis.aiautomationhub.mcp.McpClientImpl
import com.minis.aiautomationhub.mcp.bridge.McpAiOrchestrator
import com.minis.aiautomationhub.mcp.bridge.McpToolCatalog
import com.minis.aiautomationhub.ai.SubAgentOrchestrator
import com.minis.aiautomationhub.ai.SubAgentRunStatus
import com.minis.aiautomationhub.script.ScriptRunner
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.minis.aiautomationhub.ai.AiResult
import com.minis.aiautomationhub.ui.HubSpacing
import com.minis.aiautomationhub.ai.HttpAiProvider
import com.minis.aiautomationhub.ai.NoAiProvider
import com.minis.aiautomationhub.script.AppSecrets
import com.minis.aiautomationhub.script.ScriptDefinition
import com.minis.aiautomationhub.script.ScriptRepository
import com.minis.aiautomationhub.script.ScriptStep

/**
 * Экран «AI-генерация» — text→workflow с предпросмотром.
 *
 * Провайдер — OpenAI-совместимый /chat/completions: endpoint, модель и имя
 * секрета с API-ключом настраиваются здесь (не выдумываются).
 * Исполнение сохранённых сценариев не требует AI.
 */
@Composable
fun AiScreen(
    onDraftSaved: (ScriptDefinition) -> Unit = {},
) {
    val colors = hubColors()
    val typography = hubTypography()
    val context = androidx.compose.ui.platform.LocalContext.current
    val repository = ScriptRepository.getInstance(context)
    val prefs = remember { context.getSharedPreferences("ai_automation_hub_ai", Context.MODE_PRIVATE) }
    val scope = rememberCoroutineScope()
    var activeJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    val lifecycleOwner = LocalLifecycleOwner.current
    var busy by remember { mutableStateOf(false) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                activeJob?.cancel()
                activeJob = null
                busy = false
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var description by remember { mutableStateOf("") }
    var baseUrl by remember { mutableStateOf(prefs.getString("base_url", "") ?: "") }
    var model by remember { mutableStateOf(prefs.getString("model", "") ?: "") }
    var secretName by remember { mutableStateOf(prefs.getString("secret_name", "AI_API_KEY") ?: "AI_API_KEY") }
    var draft by remember { mutableStateOf<ScriptDefinition?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var agentBusy by remember { mutableStateOf(false) }
    var agentResult by remember { mutableStateOf<String?>(null) }
    var teamBusy by remember { mutableStateOf(false) }
    var teamResult by remember { mutableStateOf<String?>(null) }
    var pendingMcpApproval by remember { mutableStateOf<PendingMcpToolApproval?>(null) }
    var pendingMcpDecision by remember { mutableStateOf<CompletableDeferred<Boolean>?>(null) }
    val experienceMode = remember {
        context.getSharedPreferences("ai_automation_hub_settings", Context.MODE_PRIVATE)
            .getString("experience_mode", "simple") ?: "simple"
    }
    var showProviderSettings by remember { mutableStateOf(experienceMode != "simple") }
    val aiConfigured = baseUrl.isNotBlank() && model.isNotBlank() && AppSecrets.has(secretName.trim())


    Column(modifier = Modifier
        .fillMaxSize()
        .verticalScroll(rememberScrollState())) {

        commonSheet(fillAvailableHeight = false) {
            commonMarginalia("ЛИСТ 014 · AI-ГЕНЕРАЦИЯ · HUB/07")

            commonMasthead(
                title = "AI-генерация",
                subtitle = "ТЕКСТ → СЦЕНАРИЙ · ПРЕДПРОСМОТР ПЕРЕД СОХРАНЕНИЕМ"
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = HubSpacing.screenPadding, top = 20.dp, end = HubSpacing.screenPadding)
            ) {
                Text("Описание сценария", style = typography.titleLarge, color = colors.onSurface)
                TextField(
                    value = description,
                    onValueChange = { description = it },
                    placeholder = { Text("например: каждый день запрашивать API и присылать уведомление в Telegram", style = typography.monoSmall, color = colors.onSurfaceVariant) },
                    colors = androidx.compose.material3.TextFieldDefaults.textFieldColors(
                        containerColor = colors.surfaceElevated,
                        focusedIndicatorColor = colors.plot,
                        unfocusedIndicatorColor = colors.outlineVariant
                    ),
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 14.dp)
                )

                if (experienceMode == "simple" && !showProviderSettings) {
                    Text(
                        "Сначала опиши задачу. Для генерации нужен настроенный ИИ-провайдер и ключ; без ИИ можно запускать локальные сценарии и использовать шаблоны.",
                        style = typography.bodyMedium,
                        color = colors.onSurfaceVariant
                    )
                    Button(
                        onClick = { showProviderSettings = true },
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent, contentColor = colors.onSurface),
                        shape = HubShape.none
                    ) {
                        Text("НАСТРОИТЬ ИИ-ПРОВАЙДЕР", style = typography.monoMedium)
                    }
                }
                if (showProviderSettings) {
                Text("Провайдер (OpenAI-совместимый)", style = typography.titleLarge, color = colors.onSurface)
                TextField(
                    value = baseUrl,
                    onValueChange = { baseUrl = it },
                    placeholder = { Text("https://api.openai.com/v1", style = typography.monoSmall, color = colors.onSurfaceVariant) },
                    colors = androidx.compose.material3.TextFieldDefaults.textFieldColors(
                        containerColor = colors.surfaceElevated,
                        focusedIndicatorColor = colors.plot,
                        unfocusedIndicatorColor = colors.outlineVariant
                    ),
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 8.dp)
                )
                TextField(
                    value = model,
                    onValueChange = { model = it },
                    placeholder = { Text("gpt-4o-mini", style = typography.monoSmall, color = colors.onSurfaceVariant) },
                    colors = androidx.compose.material3.TextFieldDefaults.textFieldColors(
                        containerColor = colors.surfaceElevated,
                        focusedIndicatorColor = colors.plot,
                        unfocusedIndicatorColor = colors.outlineVariant
                    ),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                )
                TextField(
                    value = secretName,
                    onValueChange = { secretName = it },
                    placeholder = { Text("AI_API_KEY", style = typography.monoSmall, color = colors.onSurfaceVariant) },
                    colors = androidx.compose.material3.TextFieldDefaults.textFieldColors(
                        containerColor = colors.surfaceElevated,
                        focusedIndicatorColor = colors.plot,
                        unfocusedIndicatorColor = colors.outlineVariant
                    ),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp)
                )
                Text(
                    text = "Ключ берётся из экрана «Секреты» по имени; в промпт отправляется только описание.",
                    style = typography.monoSmall,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 14.dp)
                )

                }
                Button(
                    onClick = {
                        if (description.isBlank()) {
                            error = "Введите описание сценария"
                            return@Button
                        }
                        // TASK I: валидация endpoint и модели до сетевого запроса
                        if (baseUrl.isBlank() || model.isBlank() || !AppSecrets.has(secretName.trim())) {
                            showProviderSettings = true
                            error = "Настройте endpoint, модель и секрет API-ключа. Встроенный локальный движок модели пока не подключён."
                            return@Button
                        }
                        val trimmedBase = baseUrl.trim()
                        val validationError = validateAiEndpointConfiguration(trimmedBase, model, secretName)
                        if (validationError != null) {
                            error = validationError
                            return@Button
                        }
                        prefs.edit()
                            .putString("base_url", trimmedBase)
                            .putString("model", model.trim())
                            .putString("secret_name", secretName.trim())
                            .apply()
                        busy = true
                        error = null
                        val provider: com.minis.aiautomationhub.ai.AiWorkflowProvider =
                            if (AppSecrets.has(secretName.trim())) {
                                HttpAiProvider(
                                    baseUrl = baseUrl,
                                    model = model,
                                    apiKeySecretName = secretName.trim(),
                                    secretStore = object : com.minis.aiautomationhub.script.SecretStore {
                                        override fun get(name: String) = AppSecrets.get(name)
                                        override fun put(name: String, value: String) = AppSecrets.put(name, value)
                                        override fun delete(name: String) = AppSecrets.delete(name)
                                        override fun names() = AppSecrets.names()
                                        override fun replaceAll(values: Map<String, String>) = AppSecrets.replaceAll(values)
                                    }
                                )
                            } else {
                                NoAiProvider()
                            }
                        // Сеть на IO-диспетчере; отмена — при уходе с экрана
                        val job = scope.launch {
                            val result = try {
                                withContext(Dispatchers.IO) {
                                    val generationJob = currentCoroutineContext()[Job]
                                    provider.generate(
                                        description,
                                        repository.getScripts().map { it.id }.toSet(),
                                        isCancelled = { generationJob?.isActive == false }
                                    )
                                }
                            } catch (e: kotlin.coroutines.cancellation.CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                AiResult.Error("Сбой генерации. Проверьте endpoint, модель, ключ и подключение к сети.")
                            }
                            busy = false
                            when (result) {
                                is AiResult.Success -> draft = result.script
                                is AiResult.Error -> error = result.message
                            }
                        }
                        activeJob = job
                    },
                    modifier = Modifier.fillMaxWidth().height(HubComponent.buttonHeight),
                    enabled = !busy && !agentBusy && !teamBusy && (experienceMode != "simple" || aiConfigured),
                    colors = ButtonDefaults.buttonColors(containerColor = colors.plot, contentColor = colors.plotInverse),
                    shape = HubShape.none
                ) {
                    Text(if (busy) "ГЕНЕРАЦИЯ…" else "СГЕНЕРИРОВАТЬ ЧЕРНОВИК", style = typography.monoMedium, color = colors.plotInverse)
                }

                Button(
                    onClick = {
                        if (description.isBlank()) {
                            error = "Введите задачу для AI-агента"
                            return@Button
                        }
                        if (!aiConfigured) {
                            showProviderSettings = true
                            error = "Сначала настройте endpoint, модель и API-ключ"
                            return@Button
                        }
                        val endpointError = validateAiEndpointConfiguration(baseUrl.trim(), model, secretName)
                        if (endpointError != null) {
                            error = endpointError
                            return@Button
                        }
                        agentBusy = true
                        agentResult = null
                        error = null
                        val agentProvider = createConfiguredAiProvider(baseUrl.trim(), model.trim(), secretName.trim())
                        val mcpClient = McpClientImpl.getInstance()
                        val orchestrator = McpAiOrchestrator.create(
                            provider = agentProvider,
                            mcpClient = mcpClient,
                            toolCatalog = McpToolCatalog(mcpClient),
                            scriptExecutor = ScriptRunner(context)
                        )
                        val taskText = description.trim()
                        val job = scope.launch {
                            try {
                                val result = withContext(Dispatchers.IO) {
                                    orchestrator.orchestrate(
                                        task = AiTask(
                                            description = taskText,
                                            context = listOf(AiMessage(AiRole.User, taskText)),
                                            maxSteps = 10,
                                            timeoutMs = 120_000
                                        ),
                                        userConfirmed = { toolName, arguments ->
                                            val decision = CompletableDeferred<Boolean>()
                                            withContext(Dispatchers.Main.immediate) {
                                                pendingMcpApproval = PendingMcpToolApproval(
                                                    toolName = toolName,
                                                    argumentNames = arguments.keys.sorted()
                                                )
                                                pendingMcpDecision = decision
                                            }
                                            try {
                                                decision.await()
                                            } finally {
                                                withContext(NonCancellable + Dispatchers.Main.immediate) {
                                                    if (pendingMcpDecision === decision) {
                                                        pendingMcpDecision = null
                                                        pendingMcpApproval = null
                                                    }
                                                }
                                            }
                                        }
                                    )
                                }
                                agentResult = result.finalAnswer ?: result.error ?: "Агент завершил работу без текстового результата."
                            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                agentResult = "Не удалось выполнить задачу. Проверьте настройки AI и подключения MCP."
                            } finally {
                                agentBusy = false
                            }
                        }
                        activeJob = job
                    },
                    modifier = Modifier.fillMaxWidth().height(HubComponent.buttonHeight),
                    enabled = !busy && !agentBusy && description.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = colors.surfaceElevated, contentColor = colors.onSurface),
                    shape = HubShape.none
                ) {
                    Text(if (agentBusy) "АГЕНТ ВЫПОЛНЯЕТ…" else "ВЫПОЛНИТЬ КАК AI-АГЕНТ →", style = typography.monoMedium)
                }

                Button(
                    onClick = {
                        if (description.isBlank()) {
                            error = "Введите задачу для команды агентов"
                            return@Button
                        }
                        if (!aiConfigured) {
                            showProviderSettings = true
                            error = "Сначала настройте endpoint, модель и API-ключ"
                            return@Button
                        }
                        val endpointError = validateAiEndpointConfiguration(baseUrl.trim(), model, secretName)
                        if (endpointError != null) {
                            error = endpointError
                            return@Button
                        }
                        teamBusy = true
                        teamResult = null
                        error = null
                        val teamProvider = createConfiguredAiProvider(baseUrl.trim(), model.trim(), secretName.trim())
                        val team = SubAgentOrchestrator(providerForRole = { teamProvider })
                        val taskText = description.trim()
                        val job = scope.launch {
                            try {
                                val result = withContext(Dispatchers.IO) { team.run(taskText) }
                                teamResult = when (result.status) {
                                    SubAgentRunStatus.COMPLETED -> result.synthesis ?: "Команда завершила анализ без итогового текста."
                                    SubAgentRunStatus.PARTIAL -> (result.synthesis ?: "Итоговый синтез не получен.") +
                                        (result.error?.let { "\n\nПримечание: " + it } ?: "")
                                    SubAgentRunStatus.FAILED -> result.error ?: "Подагенты не смогли выполнить анализ."
                                }
                            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                teamResult = "Командный анализ не завершён. Проверьте endpoint, модель и подключение."
                            } finally {
                                teamBusy = false
                            }
                        }
                        activeJob = job
                    },
                    modifier = Modifier.fillMaxWidth().height(HubComponent.buttonHeight).padding(top = 4.dp),
                    enabled = !busy && !agentBusy && !teamBusy && description.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent, contentColor = colors.plot),
                    shape = HubShape.none
                ) {
                    Text(if (teamBusy) "КОМАНДА АНАЛИЗИРУЕТ…" else "АНАЛИЗ КОМАНДОЙ ИЗ 3 АГЕНТОВ", style = typography.monoMedium)
                }

                teamResult?.let { resultText ->
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(top = 10.dp)
                            .background(colors.surfaceElevated, RoundedCornerShape(2.dp)).padding(12.dp)
                    ) {
                        Text("ИТОГ КОМАНДЫ", style = typography.monoSmall, color = colors.plot)
                        Text(resultText, style = typography.bodyMedium, color = colors.onSurface, modifier = Modifier.padding(top = 6.dp))
                        Text("Исследователь · Планировщик · Критик · Координатор", style = typography.monoSmall, color = colors.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
                    }
                }

                agentResult?.let { resultText ->
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(top = 10.dp)
                            .background(colors.surfaceElevated, RoundedCornerShape(2.dp)).padding(12.dp)
                    ) {
                        Text("РЕЗУЛЬТАТ AI-АГЕНТА", style = typography.monoSmall, color = colors.plot)
                        Text(resultText, style = typography.bodyMedium, color = colors.onSurface, modifier = Modifier.padding(top = 6.dp))
                    }
                }

    pendingMcpApproval?.let { approval ->
        AlertDialog(
            onDismissRequest = {
                pendingMcpDecision?.complete(false)
                pendingMcpDecision = null
                pendingMcpApproval = null
            },
            title = { Text("Подтвердить действие MCP?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Инструмент: " + approval.toolName)
                    Text("Имена аргументов: " + (approval.argumentNames.takeIf { it.isNotEmpty() }?.joinToString(", ") ?: "нет"))
                    Text("Значения аргументов скрыты. Внешнее действие не начнётся без подтверждения.")
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingMcpDecision?.complete(true)
                    pendingMcpDecision = null
                    pendingMcpApproval = null
                }) { Text("РАЗРЕШИТЬ") }
            },
            dismissButton = {
                TextButton(onClick = {
                    pendingMcpDecision?.complete(false)
                    pendingMcpDecision = null
                    pendingMcpApproval = null
                }) { Text("ОТКЛОНИТЬ") }
            }
        )
    }

                error?.let { msg ->
                    Text(
                        text = msg,
                        style = typography.monoSmall,
                        color = colors.error,
                        modifier = Modifier.padding(top = 10.dp)
                    )
                }

                // Предпросмотр черновика
                draft?.let { script ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 16.dp)
                            .background(colors.surfaceElevated, RoundedCornerShape(2.dp))
                            .padding(14.dp)
                    ) {
                        Text(
                            text = "ЧЕРНОВИК: ${script.name}",
                            style = typography.titleLarge,
                            color = colors.onSurface,
                            modifier = Modifier.padding(bottom = 8.dp)
                        )
                        script.steps.forEachIndexed { index, step ->
                            Text(
                                text = "${index + 1}. ${stepLabel(step)}",
                                style = typography.monoSmall,
                                color = colors.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 2.dp)
                            )
                        }
                        Row(
                            modifier = Modifier.padding(top = 14.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = {
                                    if (repository.saveScript(script, overwrite = false)) {
                                        onDraftSaved(script)
                                        draft = null
                                        description = ""
                                    } else {
                                        error = "Сценарий с таким id уже существует"
                                    }
                                },
                                modifier = Modifier.weight(1f).height(HubComponent.buttonHeight),
                                colors = ButtonDefaults.buttonColors(containerColor = colors.plot, contentColor = colors.plotInverse),
                                shape = HubShape.none
                            ) {
                                Text("СОХРАНИТЬ", style = typography.monoMedium, color = colors.plotInverse)
                            }
                            Button(
                                onClick = { draft = null },
                                modifier = Modifier.weight(1f).height(HubComponent.buttonHeight),
                                colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent),
                                shape = HubShape.none
                            ) {
                                Text("ОТМЕНА", style = typography.monoMedium, color = colors.onSurface)
                            }
                        }
                    }
                }
            }
        }

    }
}

private data class PendingMcpToolApproval(
    val toolName: String,
    val argumentNames: List<String>
)

private fun createConfiguredAiProvider(
    baseUrl: String,
    model: String,
    secretName: String
): HttpAiProvider = HttpAiProvider(
    baseUrl = baseUrl,
    model = model,
    apiKeySecretName = secretName,
    secretStore = object : com.minis.aiautomationhub.script.SecretStore {
        override fun get(name: String) = AppSecrets.get(name)
        override fun put(name: String, value: String) = AppSecrets.put(name, value)
        override fun delete(name: String) = AppSecrets.delete(name)
        override fun names() = AppSecrets.names()
        override fun replaceAll(values: Map<String, String>) = AppSecrets.replaceAll(values)
    }
)

/** Короткая подпись шага для предпросмотра. */
internal fun stepLabel(step: ScriptStep): String = when (step) {
    is ScriptStep.SetVariable -> "Переменная: ${step.name}"
    is ScriptStep.Notification -> "Уведомление: ${step.title}"
    is ScriptStep.Delay -> "Задержка ${step.ms} мс"
    is ScriptStep.Condition -> "Условие (TRUE/FALSE)"
    is ScriptStep.UserConfirmation -> "Подтверждение: ${step.prompt}"
    is ScriptStep.Loop -> "Цикл ×${step.count}"
    is ScriptStep.Foreach -> "Цикл по ${step.collectionVariable}"
    is ScriptStep.HttpRequest -> "${step.method} ${step.url.take(40)}"
    is ScriptStep.LaunchApp -> "Запуск: ${step.packageName}"
    is ScriptStep.TermuxCommand -> "Termux: ${step.label}"
    is ScriptStep.XPublishText -> "Публикация в X: ${step.text.take(30)}"
    is ScriptStep.AndroidAppAction -> "Android: ${step.operation.wireName} · ${step.targetPackage}"
    is ScriptStep.BrowserAction -> "Действие браузера"
    is ScriptStep.OpenUrl -> "URL: ${step.url.take(40)}"
    is ScriptStep.Log -> "Лог: ${step.message.take(30)}"
}

/** Validate user-configured OpenAI-compatible endpoint settings before persisting or sending a key. */
internal fun validateAiEndpointConfiguration(baseUrl: String, model: String, secretName: String): String? {
    if (baseUrl.isBlank() || baseUrl.length > 2048) return "Укажите endpoint длиной до 2048 символов"
    val uri = try { java.net.URI(baseUrl) } catch (_: Exception) { null }
        ?: return "Некорректный endpoint URL"
    if (!uri.scheme.equals("http", true) && !uri.scheme.equals("https", true)) {
        return "Endpoint должен использовать HTTP или HTTPS"
    }
    if (!uri.scheme.equals("https", true)) {
        return "Endpoint должен использовать HTTPS: HTTP передаёт API-ключ незашифрованным"
    }
    if (uri.host.isNullOrBlank() || uri.userInfo != null || uri.query != null || uri.fragment != null ||
        (uri.port != -1 && uri.port !in 1..65535)) {
        return "Endpoint должен содержать корректный хост и порт без логина, пароля, query и fragment"
    }
    if (model.isBlank() || model.trim().length > 256 || model.any { it.code < 0x20 }) {
        return "Укажите модель длиной до 256 символов без управляющих символов"
    }
    if (!Regex("""[A-Za-z_][A-Za-z0-9_]{0,127}""").matches(secretName.trim())) {
        return "Имя секрета: латинские буквы, цифры и _ (до 128 символов)"
    }
    return null
}
