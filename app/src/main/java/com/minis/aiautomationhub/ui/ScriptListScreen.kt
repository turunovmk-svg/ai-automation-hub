package com.minis.aiautomationhub.ui

import androidx.compose.runtime.saveable.rememberSaveable

import androidx.compose.material.icons.filled.*

import androidx.compose.ui.text.font.FontWeight

import androidx.compose.ui.graphics.vector.ImageVector

import androidx.compose.foundation.layout.*

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.RadioButton
import androidx.compose.material.Checkbox
import androidx.compose.foundation.layout.Box

import androidx.compose.material.Button
import androidx.compose.material.ButtonDefaults
import androidx.compose.material.Text
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.filled.Edit
import androidx.compose.runtime.collectAsState
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.activity.OnBackPressedCallback
import com.minis.aiautomationhub.script.*
import androidx.work.WorkManager
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequest
import androidx.work.PeriodicWorkRequest
import androidx.work.WorkInfo
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import java.util.UUID
import java.util.concurrent.TimeUnit as JavaTimeUnit

private val AppBackground: Color @Composable get() = LocalHubColors.current.background
private val CardBackground: Color @Composable get() = LocalHubColors.current.card
private val PrimaryColor: Color @Composable get() = LocalHubColors.current.primary
private val OnPrimary: Color @Composable get() = LocalHubColors.current.onPrimary
private val SurfaceVariant: Color @Composable get() = LocalHubColors.current.divider
private val OnSurface: Color @Composable get() = LocalHubColors.current.onSurface
private val OnSurfaceVariant: Color @Composable get() = LocalHubColors.current.onSurfaceVariant
private val ErrorColor: Color @Composable get() = LocalHubColors.current.error

/** Tag for a single efficient query of all manually queued background runs. */
const val BACKGROUND_WORK_TAG = "ai-automation-hub-background"

/** Интервал защиты от повторных нажатий кнопки фонового запуска (5 секунд). */
const val DEBOUNCE_MS = 5000L

/** Канал уведомлений. */
const val NOTIFICATION_CHANNEL_ID = "ai_automation_hub_channel"
const val NOTIFICATION_CHANNEL_NAME = "AI Automation Hub"
const val NOTIFICATION_IMPORTANCE = android.app.NotificationManager.IMPORTANCE_DEFAULT

/** Экраны навигации внутри приложения. */
enum class Screen {
    List, Detail, Editor, Schedules, Secrets
}

/** Уникальное имя работы для фонового запуска сценария. */
fun uniqueWorkName(scriptId: String): String = "script-background-$scriptId"

/** Уникальное имя работы для расписания сценария. */
fun uniqueScheduleWorkName(scheduleId: String): String = "schedule-$scheduleId"

/**
 * Проверяет поддержку фонового запуска тем же рекурсивным правилом, что и Worker.
 * Подтверждения пока требуют безопасной модели продолжения, а LaunchApp — foreground.
 */
fun firstUnsupportedBackgroundStep(script: ScriptDefinition): ScriptStep? {
    return findUnsupportedBackgroundStep(script.steps)
}

/** Рендерит шаг сценария в читаемую строку для UI. */
fun renderStep(step: ScriptStep): String = when (step) {
    is ScriptStep.SetVariable -> "${step.key} = ${renderValue(step.value)}"
    is ScriptStep.Delay -> "Delay ${step.ms}ms"
    is ScriptStep.Condition -> "${renderValue(step.left)} ${step.operator} ${renderValue(step.right)}"
    is ScriptStep.Notification -> "Notification: ${step.title}: ${step.message}"
    is ScriptStep.UserConfirmation -> "Confirmation: ${step.prompt}"
    is ScriptStep.LaunchApp -> "Launch app: ${step.packageName}"
    is ScriptStep.OpenUrl -> "Open URL: ${step.url}"
    is ScriptStep.BrowserOpen -> "Browser open: ${step.url}"
    is ScriptStep.BrowserWait -> "Browser wait ${step.selector ?: "load"}"
    is ScriptStep.BrowserClick -> "Browser click ${step.selector}"
    is ScriptStep.BrowserType -> "Browser type ${step.selector}"
    is ScriptStep.BrowserExtractText -> "Browser text ${step.selector} → ${step.storeAs}"
    is ScriptStep.BrowserExists -> "Browser exists ${step.selector} → ${step.storeAs}"
    is ScriptStep.BrowserClose -> "Browser close"
    is ScriptStep.HttpRequest -> "HTTP ${step.method} ${step.url}"
    is ScriptStep.Loop -> "Loop ×${step.count}"
    is ScriptStep.ForEach -> "ForEach ${step.listVariable}"
}

private fun renderValue(value: ScriptValue): String = when (value) {
    is ScriptValue.Null -> "null"
    is ScriptValue.Bool -> value.value.toString()
    is ScriptValue.Num -> value.value.toString()
    is ScriptValue.Str -> value.value
}

private val debounceLock = Any()

/**
 * Атомарно проверяет debounce-окно и регистрирует время принятого запуска.
 * Возвращает зарегистрированное время если запуск разрешён, null если отклонён.
 * Проверка и запись выполняются под одной блокировкой, что исключает гонку
 * при конкурентных вызовах для одного scriptId.
 */
fun attemptDebounce(
    scriptId: String,
    lastEnqueueTimes: MutableMap<String, Long>,
    now: Long,
    debounceMs: Long = DEBOUNCE_MS
): Long? {
    synchronized(debounceLock) {
        val lastTime = lastEnqueueTimes[scriptId]
        if (lastTime != null && now - lastTime < debounceMs) {
            return null
        }
        lastEnqueueTimes[scriptId] = now
        return now
    }
}

/**
 * Загружает историю выполнения сценария из постоянного хранилища.
 * Возвращает пару: список записей истории и готовые строки для отображения в UI.
 */
fun loadExecutionHistory(repository: ScriptRepository, scriptId: String): Pair<List<ScriptRepository.ExecutionRecord>, List<String>> {
    val history = repository.getExecutionHistory(scriptId)
    val latestStepLog = history.firstOrNull()?.executionLog?.filter { it.isNotBlank() }.orEmpty()
    val displayLines = if (latestStepLog.isNotEmpty()) {
        latestStepLog
    } else {
        history.map { record ->
            val time = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault())
                .format(java.util.Date(record.startedAt))
            val statusText = when (record.status) {
                ScriptStatus.COMPLETED -> "COMPLETED"
                ScriptStatus.FAILED -> "FAILED"
                ScriptStatus.CANCELLED -> "CANCELLED"
                ScriptStatus.RUNNING -> "RUNNING"
                ScriptStatus.QUEUED -> "QUEUED"
                ScriptStatus.WAITING_CONFIRMATION -> "WAITING"
            }
            val stepsInfo = if (record.stepsCompleted > 0) " (${record.stepsCompleted} шагов)" else ""
            val errorInfo = if (record.errorMessage != null) " — ${record.errorMessage}" else ""
            "[$time] ${statusText}${stepsInfo}${errorInfo}"
        }
    }
    return history to displayLines
}

@Composable
fun AIAutomationHubApp(
    context: Context,
    startCreateSignal: Int = 0,
    initialScriptId: String? = null,
    initialAiDescription: String? = null,
) {
    val repository = ScriptRepository.getInstance(context)
    val workManager = WorkManager.getInstance(context)
    var screen by remember { mutableStateOf(Screen.List) }
    val scripts = remember { mutableStateListOf<ScriptDefinition>() }
    var selectedScript by remember { mutableStateOf<ScriptDefinition?>(null) }
    var selectedScriptId by remember { mutableStateOf<String?>(null) }
    var isRunning by remember { mutableStateOf(false) }
    var currentStatus by remember { mutableStateOf<ScriptStatus?>(null) }
    var executionLog by remember { mutableStateOf<List<String>>(emptyList()) }
    /** История выполнения выбранного сценария из постоянного хранилища. */
    var executionHistory by remember { mutableStateOf<List<ScriptRepository.ExecutionRecord>>(emptyList()) }
    var editorScript by remember { mutableStateOf<ScriptDefinition?>(null) }
    var showEditor by remember { mutableStateOf(false) }
    var editorScriptName by remember { mutableStateOf("") }
    var backgroundWorkState by remember { mutableStateOf<WorkInfo?>(null) }
    var confirmationPrompt by remember { mutableStateOf("") }
    var showConfirmation by remember { mutableStateOf(false) }
    var confirmationCallback by remember { mutableStateOf<((Boolean) -> Unit)?>(null) }
    var activeEngine by remember { mutableStateOf<ScriptEngine?>(null) }
    var screenAlive by remember { mutableStateOf(true) }
    val workInfoStates = remember { mutableStateMapOf<String, WorkInfo>() }

    // If the scenarios route is removed (for example, by switching bottom tabs),
    // release any foreground confirmation wait and cancel the local run. WorkManager
    // jobs are independent and must continue in the background.
    DisposableEffect(Unit) {
        onDispose {
            screenAlive = false
            confirmationCallback?.invoke(false)
            confirmationCallback = null
            activeEngine?.cancel()
        }
    }

    /** Время последнего принятого запуска фонового сценария по scriptId (для debounce-защиты). */
    val lastEnqueueTimes = remember { mutableStateMapOf<String, Long>() }

    /** Состояние диалога подтверждения удаления. */
    var scriptToDelete by remember { mutableStateOf<ScriptDefinition?>(null) }
    var showDeleteConfirmation by remember { mutableStateOf(false) }

    /** Репозиторий расписаний. */
    LaunchedEffect(startCreateSignal) {
        if (startCreateSignal > 0) {
            editorScript = null
            editorScriptName = ""
            showEditor = true
            screen = Screen.Editor
        }
    }

    LaunchedEffect(initialScriptId) {
        val id = initialScriptId?.takeIf { it.isNotBlank() } ?: return@LaunchedEffect
        val loaded = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val script = repository.getScript(id) ?: return@withContext null
            val (history, lines) = loadExecutionHistory(repository, script.id)
            Triple(script, history, lines)
        } ?: return@LaunchedEffect
        selectedScript = loaded.first
        selectedScriptId = loaded.first.id
        executionHistory = loaded.second
        executionLog = loaded.third
        screen = Screen.Detail
    }

    val scheduleRepository = ScriptSchedulerRepository.getInstance(context)

    /** Список расписаний. */
    val schedules = remember { mutableStateListOf<ScriptSchedule>() }

    /** Выбранное расписание для редактирования. */
    var scheduleToEdit by remember { mutableStateOf<ScriptSchedule?>(null) }
    var showScheduleEditor by remember { mutableStateOf(false) }

    /** Событийные триггеры и ожидающие подтверждения. */
    val eventTriggers = remember { mutableStateListOf<EventTrigger>() }
    val pendingConfirmations = remember { mutableStateListOf<PendingConfirmation>() }
    var showTriggerDialog by remember { mutableStateOf(false) }
    var triggerScriptId by remember { mutableStateOf<String?>(null) }
    var triggerType by remember { mutableStateOf(EventTriggerType.BOOT_COMPLETED) }
    var triggerPackage by remember { mutableStateOf("") }
    var triggerError by remember { mutableStateOf<String?>(null) }

    fun refreshEventTriggers() {
        eventTriggers.clear()
        eventTriggers.addAll(repository.listEventTriggers())
    }

    fun refreshPendingConfirmations() {
        pendingConfirmations.clear()
        pendingConfirmations.addAll(repository.listPendingConfirmations())
    }

    fun createEventTrigger() {
        try {
            EventTrigger.validatePackageFilter(triggerPackage.trim().ifBlank { null })
            val scriptId = triggerScriptId ?: throw IllegalArgumentException("Выберите сценарий")
            val trigger = EventTrigger(
                id = UUID.randomUUID().toString(),
                scriptId = scriptId,
                type = triggerType,
                packageFilter = triggerPackage.trim().ifBlank { null }
            )
            if (repository.createEventTrigger(trigger)) {
                refreshEventTriggers()
                showTriggerDialog = false
                triggerError = null
            } else {
                triggerError = "Не удалось сохранить триггер"
            }
        } catch (e: Exception) {
            triggerError = e.message
        }
    }



    /** Состояние диалога подтверждения удаления расписания. */
    var scheduleToDelete by remember { mutableStateOf<ScriptSchedule?>(null) }
    var showScheduleDeleteConfirmation by remember { mutableStateOf(false) }

    /** Состояние библиотеки шаблонов. */
    var showTemplatePicker by remember { mutableStateOf(false) }
    var selectedTemplate by remember { mutableStateOf<com.minis.aiautomationhub.template.ScenarioTemplate?>(null) }
    var showTemplateForm by remember { mutableStateOf(false) }

    /** Хранилище секретов (значения никогда не отображаются в UI). */
    val secretStore = remember { com.minis.aiautomationhub.android.AndroidSecretStore(context) }
    val secretNames = remember { mutableStateListOf<String>() }
    var showSecretDialog by remember { mutableStateOf(false) }
    var newSecretName by remember { mutableStateOf("") }
    var newSecretValue by remember { mutableStateOf("") }
    var secretError by remember { mutableStateOf<String?>(null) }
    var secretToDelete by remember { mutableStateOf<String?>(null) }

    /** Диалог переименования сценария. */
    var scriptToRename by remember { mutableStateOf<ScriptDefinition?>(null) }
    var renameText by remember { mutableStateOf("") }

    /** Диалог импорта сценариев из буфера обмена. */
    var showImportDialog by remember { mutableStateOf(false) }
    var importText by remember { mutableStateOf("") }
    var importError by remember { mutableStateOf<String?>(null) }
    var importStatus by remember { mutableStateOf<String?>(null) }
    /** Scope for import/export and AI operations; cancelled when this screen leaves composition. */
    val coroutineScope = rememberCoroutineScope()
    val importMutex = remember { kotlinx.coroutines.sync.Mutex() }
    val scriptListRevision = remember { java.util.concurrent.atomic.AtomicInteger(0) }

    fun refreshSecrets() {
        secretNames.clear()
        secretNames.addAll(secretStore.names().filterNot { it.startsWith("integration_") }.sorted())
    }

    /** Создаёт демонстрационный сценарий (без внешних ключей) для первого знакомства с приложением. */
    fun createDemoScript() {
        val demo = ScriptDefinition(
            id = "demo-${UUID.randomUUID().toString().take(6)}",
            name = "Демо: уведомление с условием",
            version = 1,
            steps = listOf(
                ScriptStep.SetVariable("score", ScriptValue.Num(42.0)),
                ScriptStep.Condition(
                    left = ScriptValue.Str("{{score}}"),
                    operator = ">=",
                    right = ScriptValue.Num(30.0),
                    onTrue = listOf(ScriptStep.Notification("Готово", "score = {{score}} — порог пройден")),
                    onFalse = listOf(ScriptStep.Notification("Внимание", "score = {{score}} — ниже порога"))
                ),
                ScriptStep.OpenUrl("https://example.com")
            )
        )
        if (repository.saveScript(demo)) {
            scripts.removeAll { it.id == demo.id }
            scripts.add(0, demo)
        }
    }

    fun copyScript(script: ScriptDefinition) {
        val copy = script.copy(
            id = "copy-${UUID.randomUUID().toString().take(8)}",
            name = "${script.name} (копия)"
        )
        if (repository.saveScript(copy)) {
            scripts.removeAll { it.id == copy.id }
            scripts.add(0, copy)
        }
    }

    fun renameScript(script: ScriptDefinition, newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return
        val renamed = script.copy(name = trimmed)
        if (repository.saveScript(renamed)) {
            scripts.removeAll { it.id == script.id }
            scripts.add(renamed)
            if (selectedScriptId == script.id) selectedScript = renamed
        }
    }

    suspend fun importScripts(json: String): Int {
        importMutex.lock()
        scriptListRevision.incrementAndGet()
        try {
            val parsed = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                ScriptTransfer.parse(json)
            }
            val result = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                // Read IDs from the database, not Compose state: the screen's initial load may still be running.
                val existingIds = repository.listScripts().map { it.id }.toSet()
                val prepared = ScriptTransfer.prepareForImport(parsed, existingIds)
                val saved = prepared.filter { repository.saveScript(it) }
                saved to repository.listScripts()
            }
            scripts.clear()
            scripts.addAll(result.second)
            return result.first.size
        } finally {
            scriptListRevision.incrementAndGet()
            importMutex.unlock()
        }
    }
    fun copyToClipboard(label: String, text: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        clipboard.setPrimaryClip(android.content.ClipData.newPlainText(label, text))
    }

    fun readFromClipboard(): String {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        val clip = clipboard.primaryClip
        if (clip == null || clip.itemCount == 0) return ""
        return clip.getItemAt(0).coerceToText(context).toString()
    }

    val exportFileLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        if (uri != null) {
            val scriptSnapshot = scripts.toList()
            coroutineScope.launch {
                try {
                    val json = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        ScriptTransfer.export(scriptSnapshot)
                    }
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use { it.write(json) }
                            ?: throw IllegalStateException("Не удалось открыть файл для записи")
                    }
                    importStatus = "JSON-файл экспорта сохранён"
                    importError = null
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    importStatus = "Ошибка экспорта: ${e.message ?: "ошибка записи"}"
                    importError = null
                }
            }
        }
    }
    val importFileLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            coroutineScope.launch {
                try {
                    val json = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use {
                            ScriptTransfer.readDocument(it)
                        } ?: throw IllegalStateException("Не удалось открыть выбранный файл")
                    }
                    val count = importScripts(json)
                    importStatus = "Импортировано сценариев: $count"
                    importError = null
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    importStatus = "Ошибка импорта: ${e.message ?: "некорректный файл"}"
                    importError = null
                }
            }
        }
    }
    /** Настройки и состояние AI-генерации (настройки хранятся в SharedPreferences). */
    val aiPrefs = remember { context.getSharedPreferences("ai_settings", Context.MODE_PRIVATE) }
    var aiProviderMode by remember { mutableStateOf(aiPrefs.getString("providerMode", "http") ?: "http") }
    val localModelPrefs = remember { context.getSharedPreferences("llama_diagnostic_settings", Context.MODE_PRIVATE) }
    val localModelPath = localModelPrefs.getString("model_path", null)
    val localModelReady = localModelPath?.let { java.io.File(it).isFile && java.io.File(it).canRead() } == true
    var showAiDialog by remember { mutableStateOf(false) }
    var aiDescription by remember { mutableStateOf("") }
    var aiEndpoint by remember { mutableStateOf(aiPrefs.getString("endpoint", "https://api.openai.com/v1") ?: "") }
    var aiModel by remember { mutableStateOf(aiPrefs.getString("model", "gpt-4o-mini") ?: "") }
    var aiSecretName by remember { mutableStateOf(aiPrefs.getString("secretName", "aiApiKey") ?: "") }
    var aiConsent by remember { mutableStateOf(false) }
    var aiBusy by remember { mutableStateOf(false) }
    var aiGenerationJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var aiError by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(initialAiDescription) {
        if (!initialAiDescription.isNullOrBlank()) {
            aiDescription = initialAiDescription
            aiError = null
            showAiDialog = true
        }
    }
    var aiPreview by remember { mutableStateOf<ScriptDefinition?>(null) }
    var aiPreviewJson by remember { mutableStateOf("") }
    var aiPreviewName by remember { mutableStateOf("") }

    /** Запускает AI-генерацию в фоновом потоке; результат — в превью-диалог. */
    fun generateWithAi() {
        val requestDescription = aiDescription
        val requestEndpoint = aiEndpoint.trim()
        val requestModel = aiModel.trim()
        val requestSecretName = aiSecretName.trim()
        val requestProviderMode = aiProviderMode
        val existingIds = scripts.map { it.id }.toSet()
        aiBusy = true
        aiError = null
        aiPrefs.edit()
            .putString("endpoint", requestEndpoint)
            .putString("model", requestModel)
            .putString("secretName", requestSecretName)
            .putString("providerMode", requestProviderMode)
            .apply()
        aiGenerationJob = coroutineScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val result = try {
                if (requestProviderMode == "local") {
                    com.minis.aiautomationhub.ai.LocalLlamaWorkflowProvider(context)
                        .generate(requestDescription, existingIds)
                } else {
                    com.minis.aiautomationhub.ai.HttpAiProvider(
                        baseUrl = requestEndpoint,
                        model = requestModel,
                        apiKeySecretName = requestSecretName,
                        secretStore = secretStore
                    ).generate(requestDescription, existingIds)
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                com.minis.aiautomationhub.ai.AiResult.Error(
                    e.message ?: "Не удалось выполнить генерацию сценария."
                )
            } catch (e: LinkageError) {
                com.minis.aiautomationhub.ai.AiResult.Error(
                    "Движок локальной модели недоступен: ${e.message ?: "ошибка загрузки библиотеки"}"
                )
            }
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                aiBusy = false
                aiGenerationJob = null
                when (result) {
                    is com.minis.aiautomationhub.ai.AiResult.Success -> {
                        aiPreview = result.script
                        aiPreviewName = result.script.name
                        aiPreviewJson = ScriptJsonParser.serialize(result.script)
                        showAiDialog = false
                        aiConsent = false
                    }
                    is com.minis.aiautomationhub.ai.AiResult.Error -> {
                        aiError = result.message
                    }
                }
            }
        }
    }

    /** Сохраняет отредактированный в превью сценарий в хранилище. */
    fun saveAiPreview() {
        try {
            val parsed = ScriptJsonParser.parse(aiPreviewJson)
            val toSave = parsed.copy(
                id = aiPreview?.id ?: parsed.id,
                name = aiPreviewName.trim().ifBlank { parsed.name }
            )
            if (repository.saveScript(toSave)) {
                scripts.removeAll { it.id == toSave.id }
                scripts.add(0, toSave)
                selectedScript = toSave
                selectedScriptId = toSave.id
                val (hist, lines) = loadExecutionHistory(repository, toSave.id)
                executionHistory = hist
                executionLog = lines
                aiPreview = null
                screen = Screen.Detail
            }
        } catch (e: Exception) {
            aiError = "Некорректный JSON: ${e.message}"
        }
    }

    /** Текущая задача выполнения сценария — для отмены при уходе с экрана. */
    var runJob by remember { mutableStateOf<Job?>(null) }

    /** Демонстрационный сценарий для быстрого запуска. */
    fun firstDemoScript(): ScriptDefinition = ScriptDefinition(
        id = "demo-morning-check",
        name = "Утренняя проверка",
        version = 1,
        steps = listOf(ScriptStep.SetVariable(key = "x", value = ScriptValue.Num(42.0)))
    )

    /** Загружает сценарии из репозитория при старте приложения. */
    LaunchedEffect(repository, scriptListRevision) {
        while (true) {
            val revisionBeforeLoad = scriptListRevision.get()
            val loaded = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                repository.listScripts()
            }
            if (revisionBeforeLoad == scriptListRevision.get()) {
                scripts.clear()
                scripts.addAll(loaded)
                break
            }
        }
    }

    /** Создаёт канал уведомлений и восстанавливает расписания при старте приложения. */
    LaunchedEffect(Unit) {
        createNotificationChannel(context, NOTIFICATION_CHANNEL_ID, NOTIFICATION_CHANNEL_NAME, NOTIFICATION_IMPORTANCE)
        loadSchedules(schedules, scheduleRepository)
        restoreSchedules(schedules, scheduleRepository, repository, workManager)
        refreshEventTriggers()
        refreshPendingConfirmations()
    }

    // Compose BackHandler is lifecycle-aware; the previous code checked the
    // CompositionLocal object instead of its current owner, so the callback was never registered.
    BackHandler(enabled = screen != Screen.List) {
        when (screen) {
            Screen.List -> Unit
            Screen.Detail -> {
                confirmationCallback?.invoke(false)
                confirmationCallback = null
                showConfirmation = false
                runJob?.cancel()
                activeEngine?.cancel()
                screen = Screen.List
            }
            Screen.Editor -> {
                screen = Screen.List
                showEditor = false
                editorScript = null
            }
            Screen.Schedules -> screen = Screen.List
            Screen.Secrets -> screen = Screen.List
        }
    }

    // Observe the selected scenario's unique WorkManager chain so background status
    // is reflected in the detail screen instead of remaining permanently null.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(selectedScriptId, screen, lifecycleOwner) {
        val scriptId = selectedScriptId
        if (screen != Screen.Detail || scriptId.isNullOrBlank()) {
            backgroundWorkState = null
            onDispose { }
        } else {
            val workInfoLiveData = workManager.getWorkInfosForUniqueWorkLiveData(uniqueWorkName(scriptId))
            val observer = androidx.lifecycle.Observer<List<WorkInfo>> { infos ->
                val active = infos.firstOrNull {
                    it.state == WorkInfo.State.ENQUEUED ||
                        it.state == WorkInfo.State.RUNNING ||
                        it.state == WorkInfo.State.BLOCKED
                }
                if (active != null) {
                    workInfoStates[scriptId] = active
                    backgroundWorkState = active
                } else {
                    // Terminal WorkInfo is not the durable source of execution details;
                    // refresh the SQLite history after the worker has finished.
                    workInfoStates.remove(scriptId)
                    backgroundWorkState = null
                    val fallbackStatus = when (infos.lastOrNull()?.state) {
                        WorkInfo.State.SUCCEEDED -> ScriptStatus.COMPLETED
                        WorkInfo.State.FAILED -> ScriptStatus.FAILED
                        WorkInfo.State.CANCELLED -> ScriptStatus.CANCELLED
                        else -> null
                    }
                    coroutineScope.launch(Dispatchers.IO) {
                        val (history, lines) = loadExecutionHistory(repository, scriptId)
                        val resolvedStatus = history.firstOrNull()?.status ?: fallbackStatus
                        withContext(Dispatchers.Main) {
                            if (selectedScriptId == scriptId && screen == Screen.Detail) {
                                executionHistory = history
                                executionLog = lines
                                if (resolvedStatus != null) currentStatus = resolvedStatus
                            }
                        }
                    }
                }
            }
            workInfoLiveData.observe(lifecycleOwner, observer)
            onDispose { workInfoLiveData.removeObserver(observer) }
        }
    }

    fun recordRejectedBackgroundRun(script: ScriptDefinition, reason: String) {
        val now = System.currentTimeMillis()
        val persisted = runCatching {
            repository.saveExecutionRecord(
                ScriptRepository.ExecutionRecord(
                    id = now,
                    scriptId = script.id,
                    startedAt = now,
                    finishedAt = now,
                    status = ScriptStatus.FAILED,
                    stepsCompleted = 0,
                    errorMessage = reason,
                    executionLog = listOf("Background run rejected before execution: $reason")
                )
            )
        }.getOrDefault(false)
        if (!isRunning) {
            currentStatus = ScriptStatus.FAILED
            executionLog = if (persisted) listOf(reason) else listOf(reason, "Не удалось сохранить запись в истории.")
        }
        if (selectedScriptId == script.id) {
            val (history, lines) = loadExecutionHistory(repository, script.id)
            executionHistory = history
            if (persisted && !isRunning) executionLog = lines
        }
    }

    fun runScriptInBackground(scriptId: String) {
        val script = repository.getScript(scriptId)
        if (script == null) {
            if (!isRunning) {
                currentStatus = ScriptStatus.FAILED
                executionLog = listOf("Ошибка: сценарий не найден в базе (id=$scriptId)")
            }
            Toast.makeText(context, "Сценарий не найден в базе.", Toast.LENGTH_SHORT).show()
            return
        }
        val settings = context.getSharedPreferences("ai_automation_hub_settings", Context.MODE_PRIVATE)
        if (!settings.getBoolean("background_runs", true)) {
            recordRejectedBackgroundRun(script, "Фоновые запуски отключены в Настройках.")
            Toast.makeText(context, "Фоновые запуски отключены в Настройках.", Toast.LENGTH_SHORT).show()
            return
        }

        // Проверяем неподдерживаемые шаги ДО захвата блокировки (зеркалит ScriptRunnerWorker.doWork):
        // иначе блокировка осталась бы удерживаться до истечения TTL для сценария,
        // который Worker сразу отклонит с UNSUPPORTED_STEP.
        val unsupported = firstUnsupportedBackgroundStep(script)
        if (unsupported != null) {
            recordRejectedBackgroundRun(
                script,
                "Фоновый запуск не поддерживает шаг ${unsupported::class.simpleName}"
            )
            Toast.makeText(context, "Фоновый запуск не поддерживает этот тип шага.", Toast.LENGTH_SHORT).show()
            return
        }

        // Атомарная debounce-защита: проверка окна и регистрация времени за одну операцию.
        val now = System.currentTimeMillis()
        val recordedTime = attemptDebounce(scriptId, lastEnqueueTimes, now, DEBOUNCE_MS)
        if (recordedTime == null) {
            if (!isRunning) {
                currentStatus = ScriptStatus.FAILED
                executionLog = listOf("Ошибка: повторный запуск слишком быстро (debounce)")
            }
            Toast.makeText(context, "Повторный запуск слишком быстрый. Подождите несколько секунд.", Toast.LENGTH_SHORT).show()
            return
        }

        // ownerId — уникальный идентификатор ЗАПУСКА (не пользователя), генерируется UI
        // в момент постановки задачи. Тот же контракт, что и в ScriptEngine.runAsync():
        // только владелец может продлить и освободить блокировку, Worker получает его
        // через KEY_OWNER_ID и освобождает блокировку в finally при любом исходе.
        val ownerId = UUID.randomUUID().toString()

        // Захватываем блокировку ДО постановки в WorkManager: если сценарий уже выполняется
        // (foreground-запуск или другой фоновый запуск), повторный запуск отклоняется здесь.
        // Вместе с ExistingWorkPolicy.KEEP это исключает параллельные дубликаты.
        if (!repository.acquireScriptLock(scriptId, ownerId, LOCK_TTL_MS)) {
            // Блокировка не получена — отменяем debounce-отметку, так как запуск не состоялся.
            synchronized(debounceLock) {
                val current = lastEnqueueTimes[scriptId]
                if (current != null && current == recordedTime) {
                    lastEnqueueTimes.remove(scriptId)
                }
            }
            if (!isRunning) {
                currentStatus = ScriptStatus.FAILED
                executionLog = listOf("Ошибка: сценарий уже выполняется")
            }
            Toast.makeText(context, "Этот сценарий уже выполняется.", Toast.LENGTH_SHORT).show()
            return
        }

        val request = OneTimeWorkRequest.Builder(ScriptRunnerWorker::class.java)
            .setInputData(Data.Builder()
                .putString(ScriptRunnerWorker.KEY_SCRIPT_ID, scriptId)
                .putString(ScriptRunnerWorker.KEY_OWNER_ID, ownerId)
                .build())
            .addTag(BACKGROUND_WORK_TAG)
            .build()

        try {
            workManager.enqueueUniqueWork(uniqueWorkName(scriptId), ExistingWorkPolicy.KEEP, request)
            if (!isRunning) {
                selectedScript = script
                selectedScriptId = script.id
                val (hist, lines) = loadExecutionHistory(repository, script.id)
                executionHistory = hist
                executionLog = listOf("Фоновый запуск поставлен в очередь")
                currentStatus = ScriptStatus.QUEUED
                screen = Screen.Detail
            }
            Toast.makeText(context, "Фоновый запуск поставлен в очередь", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            // Enqueue не удался до постановки задачи — освобождаем capturENную блокировку.
            // Worker не стартовал, его finally не выполнится.
            repository.releaseScriptLock(scriptId, ownerId)

            // Отменяем debounce-отметку, только если она наша (не перезаписана более новой попыткой).
            synchronized(debounceLock) {
                val current = lastEnqueueTimes[scriptId]
                if (current != null && current == recordedTime) {
                    lastEnqueueTimes.remove(scriptId)
                }
            }

            if (!isRunning) {
                currentStatus = ScriptStatus.FAILED
                executionLog = listOf("Ошибка: не удалось поставить задачу в фоновую очередь")
            }
            Toast.makeText(context, "Не удалось поставить сценарий в фоновую очередь", Toast.LENGTH_LONG).show()
            return
        }
    }

    fun runCurrentScript() {
        // Keep foreground execution single-flight. The UI can be tapped repeatedly,
        // so guard synchronously before constructing an engine or acquiring a lock.
        if (isRunning) {
            Toast.makeText(context, "Сценарий уже выполняется", Toast.LENGTH_SHORT).show()
            return
        }
        val script = selectedScript ?: firstDemoScript()
        val effectiveScript = if (selectedScript != null) {
            repository.getScript(script.id) ?: script
        } else script

        if (effectiveScript.steps.isEmpty()) {
            isRunning = false
            currentStatus = ScriptStatus.FAILED
            executionLog = listOf("Ошибка: сценарий не содержит шагов")
            return
        }

        val runContext = ExecutionContext()
        val runExecutor = StepExecutor(
            runContext,
            host = com.minis.aiautomationhub.android.AndroidScriptHost(
                context,
                com.minis.aiautomationhub.integration.OAuthAwareSecretStore(context)
            ),
            browserHost = com.minis.aiautomationhub.android.WebViewBrowserHost(context)
        )
        var foregroundHeartbeat: LockHeartbeat? = null
        val runEngine = ScriptEngine(
            stepExecutor = runExecutor,
            lockCheck = { foregroundHeartbeat?.isValid == true },
            confirmationHandler = object : UserConfirmationHandler {
                override fun requestConfirmation(prompt: String, callback: (Boolean) -> Unit) {
                    android.os.Handler(android.os.Looper.getMainLooper()).post {
                        if (!screenAlive) {
                            callback(false)
                        } else {
                            confirmationPrompt = prompt
                            showConfirmation = true
                            confirmationCallback = callback
                        }
                    }
                }
            }
        )
        if (repository.getScript(script.id) == null) {
            repository.saveScript(script)
            scripts.add(script)
        }

        // Тот же замок, что и у фонового запуска: исключает параллельное выполнение
        // одного сценария через foreground и background пути. Отдельный механизм
        // foreground-запуска (собственный ScriptEngine, диалог подтверждения) сохранён.
        val foregroundOwnerId = UUID.randomUUID().toString()
        if (!repository.acquireScriptLock(script.id, foregroundOwnerId, LOCK_TTL_MS)) {
            isRunning = false
            currentStatus = ScriptStatus.FAILED
            executionLog = listOf("Ошибка: сценарий уже выполняется")
            return
        }

        // Renew the lease during long foreground runs; without a heartbeat, a run
        // longer than LOCK_TTL_MS could be mistaken for a crashed process.
        foregroundHeartbeat = LockHeartbeat(
            renewLock = { id, owner, ttl -> repository.renewScriptLock(id, owner, ttl) },
            scriptId = script.id,
            ownerId = foregroundOwnerId,
            ttlMs = LOCK_TTL_MS,
            intervalMs = LOCK_HEARTBEAT_INTERVAL_MS
        ).also { it.start() }

        // Mark the run active before dispatching to the background thread, preventing
        // rapid repeated taps from starting a second foreground engine.
        isRunning = true
        currentStatus = ScriptStatus.RUNNING
        executionLog = listOf("Запуск: ${script.name}")
        activeEngine = runEngine
        val runStartedAt = System.currentTimeMillis()
        runJob = coroutineScope.launch(Dispatchers.Default) {
            try {
                val result = runEngine.runSync(effectiveScript)

                withContext(Dispatchers.Main) {
                    isRunning = false
                    currentStatus = result.status
                    // Keep the actual start and finish times, and avoid millisecond ID collisions.
                    val finishedAt = System.currentTimeMillis()
                    val recordId = finishedAt * 1000L + (System.nanoTime() % 1000L)
                    repository.saveExecutionRecord(
                        ScriptRepository.ExecutionRecord(
                            id = recordId,
                            scriptId = script.id,
                            startedAt = runStartedAt,
                            finishedAt = finishedAt,
                            status = result.status,
                            stepsCompleted = (result.completedStepIndex + 1).coerceAtLeast(0),
                            errorMessage = result.errorMessage,
                            executionLog = result.executionLog
                        )
                    )
                    val (hist, lines) = loadExecutionHistory(repository, script.id)
                    executionHistory = hist
                    executionLog = lines
                    activeEngine = null
                }
            } catch (e: CancellationException) {
                withContext(kotlinx.coroutines.NonCancellable + Dispatchers.Main) {
                    val finishedAt = System.currentTimeMillis()
                    val recordId = finishedAt * 1000L + (System.nanoTime() % 1000L)
                    repository.saveExecutionRecord(
                        ScriptRepository.ExecutionRecord(
                            id = recordId,
                            scriptId = script.id,
                            startedAt = runStartedAt,
                            finishedAt = finishedAt,
                            status = ScriptStatus.CANCELLED,
                            stepsCompleted = 0,
                            errorMessage = "Выполнение отменено",
                            executionLog = listOf("Выполнение отменено")
                        )
                    )
                    val (hist, lines) = loadExecutionHistory(repository, script.id)
                    executionHistory = hist
                    executionLog = lines
                    currentStatus = ScriptStatus.CANCELLED
                    isRunning = false
                    activeEngine = null
                }
                throw e
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    isRunning = false
                    currentStatus = ScriptStatus.FAILED
                    // Сохраняем запись о неудачном запуске в историю.
                    val finishedAt = System.currentTimeMillis()
                    val recordId = finishedAt * 1000L + (System.nanoTime() % 1000L)
                    repository.saveExecutionRecord(
                        ScriptRepository.ExecutionRecord(
                            id = recordId,
                            scriptId = script.id,
                            startedAt = runStartedAt,
                            finishedAt = finishedAt,
                            status = ScriptStatus.FAILED,
                            stepsCompleted = 0,
                            errorMessage = e.message,
                            executionLog = listOf("Ошибка выполнения: ${e.message ?: "неизвестная ошибка"}")
                        )
                    )
                    val (hist, lines) = loadExecutionHistory(repository, script.id)
                    executionHistory = hist
                    executionLog = listOf("Ошибка выполнения: ${e.message}")
                    activeEngine = null
                }
            } finally {
                withContext(kotlinx.coroutines.NonCancellable + Dispatchers.Main) {
                    foregroundHeartbeat?.stop()
                    foregroundHeartbeat = null
                    repository.releaseScriptLock(script.id, foregroundOwnerId)
                    if (activeEngine === runEngine) activeEngine = null
                    if (!isRunning) runJob = null
                }
            }
        }
    }

    /**
     * Продолжает выполнение сценария с чекпоинта: выполняются только шаги,
     * начиная с checkpoint.nextStepIndex, с восстановленными переменными.
     * Подтверждения на пути автоматически считаются одобренными (autoConfirm).
     */
    fun resumeFromCheckpoint(script: ScriptDefinition, checkpoint: ExecutionCheckpoint) {
        if (isRunning) {
            Toast.makeText(context, "Сценарий уже выполняется", Toast.LENGTH_SHORT).show()
            return
        }
        val runContext = ExecutionContext()
        val runExecutor = StepExecutor(
            runContext,
            host = com.minis.aiautomationhub.android.AndroidScriptHost(
                context,
                com.minis.aiautomationhub.integration.OAuthAwareSecretStore(context)
            ),
            browserHost = com.minis.aiautomationhub.android.WebViewBrowserHost(context)
        )
        var resumeHeartbeat: LockHeartbeat? = null
        val runEngine = ScriptEngine(
            stepExecutor = runExecutor,
            lockCheck = { resumeHeartbeat?.isValid == true }
        )

        val resumeOwnerId = UUID.randomUUID().toString()
        if (!repository.acquireScriptLock(script.id, resumeOwnerId, LOCK_TTL_MS)) {
            currentStatus = ScriptStatus.FAILED
            executionLog = listOf("Ошибка: сценарий уже выполняется")
            return
        }

        resumeHeartbeat = LockHeartbeat(
            renewLock = { id, owner, ttl -> repository.renewScriptLock(id, owner, ttl) },
            scriptId = script.id,
            ownerId = resumeOwnerId,
            ttlMs = LOCK_TTL_MS,
            intervalMs = LOCK_HEARTBEAT_INTERVAL_MS
        ).also { it.start() }
        isRunning = true
        currentStatus = ScriptStatus.RUNNING
        executionLog = listOf("Продолжение с шага ${checkpoint.nextStepIndex + 1}: ${script.name}")
        activeEngine = runEngine
        val runStartedAt = System.currentTimeMillis()
        runJob = coroutineScope.launch(Dispatchers.Default) {
            try {
                val checkpointStore = SqliteCheckpointStore(repository)
                val result = runEngine.runSync(
                    script = script,
                    checkpointStore = checkpointStore,
                    runId = checkpoint.runId,
                    startIndex = checkpoint.nextStepIndex,
                    initialVariables = checkpoint.variables,
                    autoConfirm = true
                )
                withContext(Dispatchers.Main) {
                    isRunning = false
                    currentStatus = result.status
                    val finishedAt = System.currentTimeMillis()
                    repository.saveExecutionRecord(
                        ScriptRepository.ExecutionRecord(
                            id = finishedAt,
                            scriptId = script.id,
                            startedAt = runStartedAt,
                            finishedAt = finishedAt,
                            status = result.status,
                            stepsCompleted = (result.completedStepIndex + 1).coerceAtLeast(0),
                            errorMessage = result.errorMessage
                        )
                    )
                    val (hist, lines) = loadExecutionHistory(repository, script.id)
                    executionHistory = hist
                    executionLog = lines
                    activeEngine = null
                }
            } catch (e: CancellationException) {
                withContext(kotlinx.coroutines.NonCancellable + Dispatchers.Main) {
                    val finishedAt = System.currentTimeMillis()
                    repository.saveExecutionRecord(
                        ScriptRepository.ExecutionRecord(
                            id = finishedAt,
                            scriptId = script.id,
                            startedAt = runStartedAt,
                            finishedAt = finishedAt,
                            status = ScriptStatus.CANCELLED,
                            stepsCompleted = 0,
                            errorMessage = "Продолжение выполнения отменено",
                            executionLog = listOf("Продолжение выполнения отменено")
                        )
                    )
                    val (hist, lines) = loadExecutionHistory(repository, script.id)
                    executionHistory = hist
                    executionLog = lines
                    currentStatus = ScriptStatus.CANCELLED
                    isRunning = false
                    activeEngine = null
                }
                throw e
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    isRunning = false
                    currentStatus = ScriptStatus.FAILED
                    val finishedAt = System.currentTimeMillis()
                    repository.saveExecutionRecord(
                        ScriptRepository.ExecutionRecord(
                            id = finishedAt,
                            scriptId = script.id,
                            startedAt = runStartedAt,
                            finishedAt = finishedAt,
                            status = ScriptStatus.FAILED,
                            stepsCompleted = 0,
                            errorMessage = e.message,
                            executionLog = listOf("Ошибка продолжения: ${e.message ?: "неизвестная ошибка"}")
                        )
                    )
                    val (hist, lines) = loadExecutionHistory(repository, script.id)
                    executionHistory = hist
                    executionLog = listOf("Ошибка продолжения: ${e.message}")
                    activeEngine = null
                }
            } finally {
                withContext(kotlinx.coroutines.NonCancellable + Dispatchers.Main) {
                    resumeHeartbeat?.stop()
                    resumeHeartbeat = null
                    repository.releaseScriptLock(script.id, resumeOwnerId)
                    if (activeEngine === runEngine) activeEngine = null
                    if (!isRunning) runJob = null
                }
            }
        }
    }

    /** Подтверждение: продолжаем с чекпоинта (без повтора выполненных шагов); если чекпоинта нет — полный запуск. */
    fun approvePending(pc: PendingConfirmation) {
        repository.resolvePendingConfirmation(pc.id, approved = true)
        pendingConfirmations.remove(pc)
        val script = repository.getScript(pc.scriptId)
        if (script != null) {
            selectedScript = script
            selectedScriptId = script.id
            val (hist, lines) = loadExecutionHistory(repository, script.id)
            executionHistory = hist
            executionLog = lines
            screen = Screen.Detail
            val checkpoint = pc.runId.ifBlank { null }?.let { repository.loadCheckpoint(it) }
            if (checkpoint != null) {
                resumeFromCheckpoint(script, checkpoint)
            } else {
                runCurrentScript()
            }
        }
    }

    fun cancelPending(pc: PendingConfirmation) {
        repository.resolvePendingConfirmation(pc.id, approved = false)
        pendingConfirmations.remove(pc)
    }

    fun cancelCurrentScript() {
        activeEngine?.cancel()
        runJob?.cancel()
        confirmationCallback?.invoke(false)
        confirmationCallback = null
        showConfirmation = false
    }

    fun saveNewScript(script: ScriptDefinition): Boolean {
        // New names currently derive stable IDs. Never let a name collision silently
        // replace another saved scenario through SQLite's CONFLICT_REPLACE behavior.
        val existing = repository.getScript(script.id)
        if (existing != null && editorScript?.id != script.id) return false
        if (!repository.saveScript(script)) return false
        scripts.removeAll { it.id == script.id }
        scripts.add(script)
        selectedScriptId = script.id
        selectedScript = script
        showEditor = false
        editorScript = null
        screen = Screen.Detail
        return true
    }

    fun deleteScript(script: ScriptDefinition) {
        if (repository.deleteScript(script.id)) {
            // Удаляем все расписания для этого сценария
            deleteSchedulesForScript(script.id, scheduleRepository, schedules, workManager)
            scripts.removeAll { it.id == script.id }
            if (selectedScriptId == script.id) {
                selectedScript = null
                selectedScriptId = null
                screen = Screen.List
            }
        }
    }

    @Composable
    fun ScriptEditorScreen(
        initialScript: ScriptDefinition?,
        onSave: (ScriptDefinition) -> Boolean,
        onCancel: () -> Unit,
    ) {
        var jsonText by remember {
            mutableStateOf(
                initialScript?.let { ScriptJsonParser.serialize(it) }
                    ?: ScriptJsonParser.serialize(
                        ScriptDefinition(id = "Новая_автоматизация", name = "Новая автоматизация", version = 1, steps = emptyList())
                    )
            )
        }
        var showJsonEditor by rememberSaveable { mutableStateOf(false) }
        var graphMode by remember { mutableStateOf(false) }
        var layoutMap by remember { mutableStateOf(initialScript?.layout ?: emptyMap()) }
        var nameText by remember { mutableStateOf(initialScript?.name ?: "Новая автоматизация") }
        var validationError by remember { mutableStateOf<String?>(null) }
        // Сохраняем оригинальный id для редактирования существующего сценария
        val originalId = initialScript?.id

        Column(
            modifier = Modifier.fillMaxSize()
                .background(AppBackground)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            BasicText(
                text = if (initialScript == null) "Новая автоматизация" else "Редактирование сценария",
                style = TextStyle(fontSize = 24.sp, color = OnSurface, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
            )
            Spacer(modifier = Modifier.height(8.dp))
            BasicText(text = "Название", style = TextStyle(fontSize = 14.sp, color = OnSurfaceVariant))
            BasicTextField(
                value = nameText,
                onValueChange = { nameText = it },
                modifier = Modifier.fillMaxWidth()
                    .background(LocalHubColors.current.surfaceVariant, RoundedCornerShape(12.dp))
                    .padding(12.dp),
                textStyle = TextStyle(fontSize = 16.sp, color = OnSurface)
            )
            Spacer(modifier = Modifier.height(12.dp))
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                BasicText(
                    text = "Редактор шагов",
                    style = TextStyle(fontSize = 16.sp, color = OnSurface, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold),
                    modifier = Modifier.weight(1f)
                )
                Button(onClick = { showJsonEditor = !showJsonEditor }) {
                    Text(if (showJsonEditor) "Скрыть JSON" else "JSON")
                }
            }
            if (showJsonEditor) {
                BasicText(
                    text = "Дополнительный режим: исходный JSON сценария",
                    style = TextStyle(fontSize = 13.sp, color = OnSurfaceVariant)
                )
                Spacer(modifier = Modifier.height(6.dp))
                BasicTextField(
                    value = jsonText,
                    onValueChange = { jsonText = it },
                    modifier = Modifier.fillMaxWidth()
                        .height(220.dp)
                        .background(LocalHubColors.current.codeBackground, RoundedCornerShape(12.dp))
                        .padding(12.dp),
                    textStyle = TextStyle(fontSize = 13.sp, color = OnSurface)
                )
                Spacer(modifier = Modifier.height(8.dp))
            }

            // ---- Визуальный список шагов верхнего уровня ----
            // Источник правды — jsonText; визуальные правки пересериализуются в JSON.
            val parseResult = runCatching {
                if (jsonText.isBlank()) null else ScriptJsonParser.parse(jsonText)
            }
            val parsedSteps = parseResult.getOrNull()?.steps
            val parseError = parseResult.exceptionOrNull()?.message
            if (jsonText.isNotBlank() && parsedSteps == null) {
                BasicText(
                    text = "Не удалось разобрать JSON: ${parseError ?: "проверьте формат"}. Откройте режим JSON, чтобы исправить ошибку.",
                    style = TextStyle(fontSize = 13.sp, color = ErrorColor)
                )
                Spacer(modifier = Modifier.height(8.dp))
            }

            fun applySteps(
                newSteps: List<ScriptStep>,
                newLayout: Map<String, com.minis.aiautomationhub.script.NodePos> = layoutMap
            ) {
                val id = originalId ?: nameText.trim().ifBlank { "script" }.replace(" ", "_")
                val name = nameText.trim().ifBlank { "Новый сценарий" }
                jsonText = ScriptJsonParser.serialize(
                    ScriptDefinition(id = id, name = name, version = 1, steps = newSteps, layout = newLayout)
                )
            }

            parsedSteps?.let { steps ->
                BasicText(text = "Шаги (порядок выполнения, ${steps.size}):", style = TextStyle(fontSize = 14.sp, color = OnSurfaceVariant))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { graphMode = false }) { Text(text = "Список", maxLines = 1) }
                    Button(onClick = { graphMode = true }) { Text(text = "Граф", maxLines = 1) }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Column(modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                    if (graphMode) {
                        // Канвас графа: pan/zoom, drag узлов, связи, undo/redo; layout — в модели сценария.
                        val currentScript = ScriptDefinition(
                            id = originalId ?: "draft",
                            name = nameText.trim().ifBlank { "Новый сценарий" },
                            version = 1,
                            steps = steps,
                            layout = layoutMap
                        )
                        GraphEditorView(
                            script = currentScript,
                            onScriptChange = { newScript ->
                                layoutMap = newScript.layout
                                // Pass the new layout directly: Compose state updates are deferred,
                                // so applySteps(newScript.steps) could serialize the previous layout.
                                applySteps(newScript.steps, newScript.layout)
                            }
                        )
                    } else {
                        // Рекурсивный редактор: вложенные ветки condition/loop/foreach/confirmation
                        // редактируются визуально на любом уровне, правки идут в исполняемый JSON.
                        StepTreeEditor(steps = steps, onChange = { applySteps(it) })
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
            }
            validationError?.let { error ->
                BasicText(text = error, style = TextStyle(fontSize = 14.sp, color = ErrorColor))
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth()) {
                Button(onClick = {
                    jsonText = initialScript?.let { ScriptJsonParser.serialize(it) }
                        ?: ScriptJsonParser.serialize(
                            ScriptDefinition(id = "Новая_автоматизация", name = "Новая автоматизация", version = 1, steps = emptyList())
                        )
                    nameText = initialScript?.name ?: "Новая автоматизация"
                    validationError = null
                    onCancel()
                }) {
                    Text(text = "Отмена")
                }
                Button(onClick = {
                    validationError = null
                    if (nameText.isBlank()) {
                        validationError = "Введите название сценария."
                        return@Button
                    }
                    try {
                        val parsed = ScriptJsonParser.parse(jsonText)
                        // Валидация графа до сохранения: недостижимые узлы, пустые ветки и т.п.
                        val graphErrors = com.minis.aiautomationhub.script.WorkflowGraphBuilder.validate(parsed)
                        if (graphErrors.isNotEmpty()) {
                            validationError = "Ошибки графа: " + graphErrors.joinToString("; ")
                            return@Button
                        }
                        val script = com.minis.aiautomationhub.script.assembleSavedScript(
                            originalId = originalId,
                            name = nameText,
                            parsed = parsed
                        )
                        if (onSave(script)) {
                            editorScriptName = ""
                            jsonText = ""
                            showEditor = false
                        } else {
                            validationError = "Сценарий с таким именем уже существует"
                        }
                    } catch (e: Exception) {
                        validationError = "Некорректный JSON: ${e.message}"
                    }
                }) {
                    Text(text = "Сохранить")
                }
            }
        }
    }

    @Composable
    fun ScriptCard(
        script: ScriptDefinition,
        onScriptClick: (ScriptDefinition) -> Unit,
        onRun: (ScriptDefinition) -> Unit,
        onRunInBackground: (String) -> Unit,
        onEdit: (ScriptDefinition) -> Unit,
        onCopy: (ScriptDefinition) -> Unit = {},
        onRename: (ScriptDefinition) -> Unit = {},
    ) {
        Column(
            modifier = Modifier.fillMaxWidth()
                .padding(vertical = 6.dp)
                .background(CardBackground, RoundedCornerShape(16.dp))
                .border(1.dp, LocalHubColors.current.outlineVariant, RoundedCornerShape(16.dp))
        ) {
            // Only the summary opens details; action controls remain independently clickable.
            Column(
                modifier = Modifier.fillMaxWidth()
                    .clickable { onScriptClick(script) }
                    .padding(16.dp)
            ) {
                BasicText(
                    text = script.name,
                    style = TextStyle(fontSize = 18.sp, color = OnSurface),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(4.dp))
                BasicText(
                    text = "ID: ${script.id}",
                    style = TextStyle(fontSize = 12.sp, color = OnSurfaceVariant),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                BasicText(
                    text = "Шагов: ${script.steps.size}",
                    style = TextStyle(fontSize = 14.sp, color = OnSurfaceVariant)
                )
                BasicText(
                    text = "Нажмите, чтобы открыть сценарий",
                    style = TextStyle(fontSize = 12.sp, color = OnSurfaceVariant)
                )
            }
            Column(
                modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        modifier = Modifier.weight(1f),
                        onClick = {
                            val settings = context.getSharedPreferences("ai_automation_hub_settings", Context.MODE_PRIVATE)
                            if (settings.getBoolean("confirm_delete", true)) {
                                scriptToDelete = script
                                showDeleteConfirmation = true
                            } else {
                                deleteScript(script)
                            }
                        }
                    ) { Text("Удалить", maxLines = 1) }
                    Button(
                        modifier = Modifier.weight(1f),
                        onClick = { onRun(script) }
                    ) { Text("Запуск", maxLines = 1) }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        modifier = Modifier.weight(1f),
                        onClick = { onRunInBackground(script.id) }
                    ) { Text("В фоне", maxLines = 1) }
                    Button(
                        modifier = Modifier.weight(1f),
                        onClick = { onCopy(script) }
                    ) { Text("Копировать", maxLines = 1) }
                }
                Button(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { onRename(script) }
                ) { Text("Переименовать сценарий", maxLines = 1) }
            }
        }
    }

    @Composable
    fun ScriptListScreenContent(
        scripts: List<ScriptDefinition>,
        onScriptSelected: (ScriptDefinition) -> Unit,
        onDemoRun: (ScriptDefinition) -> Unit,
        onRunInBackground: (String) -> Unit,
        onEdit: (ScriptDefinition) -> Unit,
        onCopy: (ScriptDefinition) -> Unit = {},
        onRename: (ScriptDefinition) -> Unit = {},
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            for (script in scripts) {
                ScriptCard(
                    script = script,
                    onScriptClick = { script ->
                        onScriptSelected(script)
                    },
                    onRun = { script ->
                        onDemoRun(script)
                    },
                    onRunInBackground = { scriptId ->
                        runScriptInBackground(scriptId)
                    },
                    onEdit = { script ->
                        onEdit(script)
                    },
                    onCopy = onCopy,
                    onRename = onRename,
                )
            }
        }
    }

    @Composable
    fun DeleteConfirmationDialog(
        script: ScriptDefinition?,
        onConfirm: () -> Unit,
        onCancel: () -> Unit,
    ) {
        if (script == null) return
        androidx.compose.ui.window.Dialog(onDismissRequest = onCancel) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(CardBackground)
                    .clip(RoundedCornerShape(16.dp))
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                BasicText(text = "Удалить сценарий?", style = TextStyle(fontSize = 18.sp, color = OnSurface))
                Spacer(modifier = Modifier.height(8.dp))
                BasicText(text = "${script.name}", style = TextStyle(fontSize = 16.sp, color = OnSurfaceVariant))
                Spacer(modifier = Modifier.height(8.dp))
                BasicText(
                    text = "Также будут удалены история запусков, расписания и триггеры этого сценария. Отменить действие нельзя.",
                    style = TextStyle(fontSize = 13.sp, color = OnSurfaceVariant)
                )
                Spacer(modifier = Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Button(onClick = {
                        onConfirm()
                    }) {
                        Text(text = "Удалить")
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(onClick = {
                        onCancel()
                    }) {
                        Text(text = "Отмена")
                    }
                }
            }
        }
    }

    @Composable
    fun ScriptDetailScreen(
        script: ScriptDefinition,
        executionLog: List<String>,
        onRun: () -> Unit,
        onRunInBackground: (String) -> Unit,
        onEdit: () -> Unit,
        onCancel: () -> Unit,
        isRunning: Boolean,
        currentStatus: ScriptStatus?,
        executionHistory: List<ScriptRepository.ExecutionRecord>,
        backgroundWorkState: WorkInfo?,
        onBack: () -> Unit,
    ) {
        var showJson by remember(script.id) { mutableStateOf(false) }
        var showRunLog by remember(script.id) { mutableStateOf(false) }
        Column(
            modifier = Modifier.fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
        ) {
            BasicText(text = script.name, style = TextStyle(fontSize = 24.sp, color = OnSurface, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold), maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(modifier = Modifier.height(8.dp))
            BasicText(text = "ID: ${script.id}", style = TextStyle(fontSize = 14.sp, color = OnSurfaceVariant), maxLines = 1, overflow = TextOverflow.Ellipsis)
            BasicText(text = "Количество шагов: ${script.steps.size}", style = TextStyle(fontSize = 14.sp, color = OnSurfaceVariant))
            val backgroundStateText = when (backgroundWorkState?.state) {
                WorkInfo.State.ENQUEUED -> "Фоновый запуск в очереди"
                WorkInfo.State.RUNNING -> "Сценарий выполняется в фоне"
                WorkInfo.State.BLOCKED -> "Фоновый запуск ожидает выполнения"
                WorkInfo.State.SUCCEEDED -> "Последний фоновый запуск завершён"
                WorkInfo.State.FAILED -> "Последний фоновый запуск завершился ошибкой"
                WorkInfo.State.CANCELLED -> "Фоновый запуск отменён"
                else -> null
            }
            val visibleStatus = when {
                isRunning -> "Сценарий выполняется на устройстве"
                backgroundStateText != null -> backgroundStateText
                currentStatus == ScriptStatus.QUEUED -> "Фоновый запуск поставлен в очередь"
                currentStatus == ScriptStatus.COMPLETED -> "Последний запуск завершён успешно"
                currentStatus == ScriptStatus.FAILED -> "Последний запуск завершился ошибкой"
                currentStatus == ScriptStatus.CANCELLED -> "Последний запуск отменён"
                currentStatus == ScriptStatus.WAITING_CONFIRMATION -> "Ожидает подтверждения"
                else -> "Готов к запуску"
            }
            val visibleStatusColor = when {
                isRunning || backgroundWorkState?.state == WorkInfo.State.RUNNING -> LocalHubColors.current.activeStatus
                currentStatus == ScriptStatus.FAILED || backgroundWorkState?.state == WorkInfo.State.FAILED -> LocalHubColors.current.error
                currentStatus == ScriptStatus.COMPLETED || backgroundWorkState?.state == WorkInfo.State.SUCCEEDED -> LocalHubColors.current.completedStatus
                else -> LocalHubColors.current.primary
            }
            androidx.compose.material.Surface(
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                color = visibleStatusColor.copy(alpha = 0.10f),
                shape = RoundedCornerShape(12.dp)
            ) {
                BasicText(
                    text = visibleStatus,
                    style = TextStyle(fontSize = 14.sp, color = visibleStatusColor, fontWeight = FontWeight.SemiBold),
                    modifier = Modifier.padding(12.dp)
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BasicText(
                    text = "Исходный JSON",
                    style = TextStyle(fontSize = 14.sp, color = OnSurfaceVariant),
                    modifier = Modifier.weight(1f)
                )
                Button(onClick = { showJson = !showJson }) {
                    Text(if (showJson) "Скрыть" else "Показать")
                }
            }
            if (showJson) {
                Column(
                    modifier = Modifier.fillMaxWidth()
                        .heightIn(max = 260.dp)
                        .background(LocalHubColors.current.codeBackground, RoundedCornerShape(12.dp))
                        .padding(12.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    BasicText(text = ScriptJsonParser.serialize(script), style = TextStyle(fontSize = 12.sp, color = OnSurfaceVariant))
                }
            }
            Spacer(modifier = Modifier.height(20.dp))
            BasicText(text = "Шаги сценария:", style = TextStyle(fontSize = 16.sp, color = OnSurfaceVariant))
            Column(modifier = Modifier.fillMaxWidth()) {
                script.steps.forEachIndexed { index, step ->
                    BasicText(
                        text = "${index + 1}. ${renderStep(step)}",
                        style = TextStyle(fontSize = 14.sp, color = OnSurfaceVariant)
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                }
                if (script.steps.isEmpty()) {
                    BasicText(text = "Шагов пока нет. Нажмите «Редактировать», чтобы добавить первый шаг.", style = TextStyle(fontSize = 13.sp, color = OnSurfaceVariant))
                }
            }
            Spacer(modifier = Modifier.height(24.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BasicText(
                    text = "Лог последнего запуска",
                    style = TextStyle(fontSize = 16.sp, color = OnSurfaceVariant),
                    modifier = Modifier.weight(1f)
                )
                Button(onClick = { showRunLog = !showRunLog }) {
                    Text(if (showRunLog) "Скрыть" else "Показать")
                }
            }
            if (showRunLog) {
                Column(
                    modifier = Modifier.fillMaxWidth()
                        .heightIn(max = 220.dp)
                        .background(LocalHubColors.current.codeBackground, RoundedCornerShape(12.dp))
                        .padding(12.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    if (executionLog.isEmpty()) {
                        BasicText(text = "Запусков пока нет.", style = TextStyle(fontSize = 13.sp, color = OnSurfaceVariant))
                    } else {
                        executionLog.forEachIndexed { index, line ->
                            BasicText(
                                text = "${index + 1}. $line",
                                style = TextStyle(fontSize = 12.sp, color = OnSurfaceVariant)
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            BasicText(text = "История выполнения (${executionHistory.size}):", style = TextStyle(fontSize = 16.sp, color = OnSurfaceVariant))
            Column(
                modifier = Modifier.fillMaxWidth()
                    .heightIn(max = 180.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                executionHistory.forEach { record ->
                    val time = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault())
                        .format(java.util.Date(record.startedAt))
                    val statusText = when (record.status) {
                        ScriptStatus.COMPLETED -> "COMPLETED"
                        ScriptStatus.FAILED -> "FAILED"
                        ScriptStatus.CANCELLED -> "CANCELLED"
                        ScriptStatus.RUNNING -> "RUNNING"
                        ScriptStatus.QUEUED -> "QUEUED"
                        ScriptStatus.WAITING_CONFIRMATION -> "WAITING"
                    }
                    val stepsInfo = if (record.stepsCompleted > 0) " [${record.stepsCompleted} шагов]" else ""
                    val errorInfo = if (record.errorMessage != null) " — ${record.errorMessage}" else ""
                    Column(modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 4.dp)) {
                        BasicText(text = "[$time] $statusText$stepsInfo$errorInfo", style = TextStyle(fontSize = 12.sp, color = OnSurfaceVariant))
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                }
                if (executionHistory.isEmpty()) {
                    BasicText(text = "Запусков ещё не было.", style = TextStyle(fontSize = 12.sp, color = OnSurfaceVariant))
                }
            }
            Spacer(modifier = Modifier.height(24.dp))
            // Сохранённый прогресс выполнения (чекпоинты переживают перезапуск процесса)
            val checkpoints = remember(script.id) { repository.listCheckpointsForScript(script.id) }
            if (checkpoints.isNotEmpty()) {
                BasicText(text = "Есть сохранённый прогресс выполнения:", style = TextStyle(fontSize = 14.sp, color = PrimaryColor))
                checkpoints.forEach { cp ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        BasicText(
                            text = "Запуск ${cp.runId.take(8)}… — продолжить с шага ${cp.nextStepIndex + 1}",
                            style = TextStyle(fontSize = 13.sp, color = OnSurfaceVariant),
                            modifier = Modifier.weight(1f)
                        )
                        Button(onClick = { resumeFromCheckpoint(script, cp) }) {
                            Text(text = "Продолжить")
                        }
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
            }
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(modifier = Modifier.fillMaxWidth(), onClick = onEdit, enabled = !isRunning) {
                    Text(text = if (isRunning) "Редактирование во время запуска недоступно" else "Редактировать сценарий")
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(modifier = Modifier.weight(1f), onClick = onRun) {
                        Text(text = "Запуск", maxLines = 1)
                    }
                    Button(modifier = Modifier.weight(1f), onClick = { onRunInBackground(script.id) }) {
                        Text(text = "В фоне", maxLines = 1)
                    }
                }
            }
        }
    }

    @Composable
    fun ScriptListScreen(
        scripts: List<ScriptDefinition>,
        onScriptSelected: (ScriptDefinition) -> Unit,
        onDemoRun: (ScriptDefinition) -> Unit,
        onRunInBackground: (String) -> Unit,
        onEdit: (ScriptDefinition) -> Unit,
    ) {
        var inputText by remember { mutableStateOf("") }

        Column(
            modifier = Modifier.fillMaxSize()
                .background(AppBackground)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            BasicText(text = "AI Automation Hub", style = TextStyle(fontSize = 24.sp, color = OnSurface, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold))
            Spacer(modifier = Modifier.height(8.dp))
            BasicText(text = "Автоматизация прямо на телефоне", style = TextStyle(fontSize = 14.sp, color = OnSurfaceVariant))
            Spacer(modifier = Modifier.height(16.dp))
            BasicText(text = "Сохранённые сценарии", style = TextStyle(fontSize = 18.sp, color = PrimaryColor))
            if (pendingConfirmations.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                pendingConfirmations.forEach { pc ->
                    val scriptName = repository.getScript(pc.scriptId)?.name ?: pc.scriptId
                    Column(
                        modifier = Modifier.fillMaxWidth()
                            .background(LocalHubColors.current.bannerBackground)
                            .padding(12.dp)
                    ) {
                        BasicText(text = "Ожидает подтверждения: $scriptName", style = TextStyle(fontSize = 14.sp, color = OnSurface))
                        BasicText(text = pc.prompt, style = TextStyle(fontSize = 13.sp, color = OnSurfaceVariant))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { approvePending(pc) }) { Text("Подтвердить") }
                            Button(onClick = { cancelPending(pc) }) { Text("Отклонить") }
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                }
            }
            BasicText(
                text = "Поиск сценариев",
                style = TextStyle(fontSize = 13.sp, color = OnSurfaceVariant)
            )
            BasicTextField(
                value = inputText,
                onValueChange = { inputText = it },
                modifier = Modifier.fillMaxWidth()
                    .background(LocalHubColors.current.surfaceVariant, RoundedCornerShape(12.dp))
                    .padding(12.dp),
                textStyle = TextStyle(fontSize = 16.sp, color = OnSurface),
                singleLine = true
            )
            Spacer(modifier = Modifier.height(12.dp))
            Column(modifier = Modifier.fillMaxWidth()) {
                if (scripts.isEmpty()) {
                    // Онбординг: пустое состояние с демо-сценарием (без API-ключей и сервера)
                    Column(
                        modifier = Modifier.fillMaxWidth()
                            .background(CardBackground)
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        BasicText(text = "Добро пожаловать в AI Automation Hub", style = TextStyle(fontSize = 20.sp, color = OnSurface))
                        Spacer(modifier = Modifier.height(8.dp))
                        BasicText(
                            text = "Создавайте и запускайте сценарии автоматизации прямо на телефоне — без обязательного AI и сервера. Начните с демо или создайте свой сценарий.",
                            style = TextStyle(fontSize = 14.sp, color = OnSurfaceVariant)
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { createDemoScript() }) { Text(text = "Создать демо-сценарий") }
                            Button(onClick = { editorScript = null; showEditor = true; screen = Screen.Editor }) { Text(text = "Новый сценарий") }
                        }
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                }
                ScriptListScreenContent(
                    scripts = scripts.filter { script ->
                        inputText.isEmpty() || script.name.lowercase().contains(inputText.lowercase())
                    },
                    onScriptSelected = { script ->
                        selectedScript = script
                        selectedScriptId = script.id
                        val (hist, lines) = loadExecutionHistory(repository, script.id)
                        executionHistory = hist
                        executionLog = lines
                        screen = Screen.Detail
                    },
                    onDemoRun = { script ->
                        selectedScript = script
                        selectedScriptId = script.id
                        val (hist, lines) = loadExecutionHistory(repository, script.id)
                        executionHistory = hist
                        executionLog = lines
                        screen = Screen.Detail
                        runCurrentScript()
                    },
                    onRunInBackground = { scriptId ->
                        runScriptInBackground(scriptId)
                    },
                    onEdit = { script ->
                        selectedScript = script
                        selectedScriptId = script.id
                        editorScript = script
                        editorScriptName = script.name
                        showEditor = true
                        screen = Screen.Editor
                    },
                    onCopy = { script -> copyScript(script) },
                    onRename = { script ->
                        scriptToRename = script
                        renameText = script.name
                    },
                )
            }
            Spacer(modifier = Modifier.height(24.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(onClick = { editorScript = null; showEditor = true; screen = Screen.Editor }) {
                    Text(text = "Новый сценарий", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Button(onClick = { screen = Screen.Schedules }) {
                    Text(text = "Расписания")
                }
                Button(onClick = { showTemplatePicker = true }) {
                    Text(text = "Шаблоны")
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(onClick = {
                    val scriptSnapshot = scripts.toList()
                    coroutineScope.launch {
                        try {
                            val json = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                ScriptTransfer.export(scriptSnapshot)
                            }
                            copyToClipboard("AI Automation Hub export", json)
                            importStatus = "Экспортировано сценариев: ${scriptSnapshot.size} (JSON в буфере обмена)"
                            importError = null
                        } catch (e: kotlinx.coroutines.CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            importStatus = "Ошибка экспорта: ${e.message ?: "ошибка подготовки JSON"}"
                        }
                    }
                }) {
                    Text(text = "Экспорт", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Button(onClick = {
                    importText = readFromClipboard()
                    importError = null
                    showImportDialog = true
                }) {
                    Text(text = "Импорт")
                }
                Button(onClick = {
                    exportFileLauncher.launch("ai-automation-hub-export.json")
                }) {
                    Text(text = "JSON-файл")
                }
                Button(onClick = {
                    importFileLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                }) {
                    Text(text = "Импорт файла")
                }
                Button(onClick = {
                    refreshSecrets()
                    screen = Screen.Secrets
                }) {
                    Text(text = "Секреты")
                }
                Button(onClick = {
                    aiError = null
                    showAiDialog = true
                }) {
                    Text(text = "✨ AI")
                }
            }
            importStatus?.let { status ->
                Spacer(modifier = Modifier.height(4.dp))
                BasicText(text = status, style = TextStyle(fontSize = 12.sp, color = PrimaryColor))
            }
        }
    }

    @Composable
    fun ScheduleEditorDialog(
        initialSchedule: ScriptSchedule?,
        availableScripts: List<ScriptDefinition>,
        onSave: (ScriptSchedule) -> Unit,
        onCancel: () -> Unit,
    ) {
        var schedule by remember {
            mutableStateOf(
                initialSchedule ?: ScriptSchedule(
                    id = java.util.UUID.randomUUID().toString(),
                    scriptId = availableScripts.firstOrNull()?.id ?: "",
                    triggerType = ScheduleTriggerType.INTERVAL,
                    intervalMs = MIN_INTERVAL_MS,
                    triggerTime = null,
                    enabled = true,
                    createdAt = System.currentTimeMillis(),
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
        var intervalText by remember { mutableStateOf(schedule.intervalMs?.let { (it / 60000).toString() } ?: "") }
        var triggerTimeText by remember { mutableStateOf(schedule.triggerTime ?: "") }
        var enabled by remember { mutableStateOf(schedule.enabled) }
        var validationError by remember { mutableStateOf<String?>(null) }

        androidx.compose.ui.window.Dialog(onDismissRequest = onCancel) {
        Column(
            modifier = Modifier.fillMaxWidth()
                .heightIn(max = 600.dp)
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
        ) {
            BasicText(text = if (initialSchedule == null) "Новое расписание" else "Редактирование расписания", style = TextStyle(fontSize = 24.sp, color = OnSurface))
            Spacer(modifier = Modifier.height(8.dp))
            BasicText(text = "Сценарий:", style = TextStyle(fontSize = 14.sp, color = OnSurfaceVariant))
            var selectedScriptId by remember { mutableStateOf(schedule.scriptId) }
            Column(modifier = Modifier.fillMaxWidth()) {
                availableScripts.forEach { script ->
                    Row(modifier = Modifier.clickable { selectedScriptId = script.id }) {
                        RadioButton(
                            selected = selectedScriptId == script.id,
                            onClick = { selectedScriptId = script.id }
                        )
                        Text(text = script.name, style = TextStyle(fontSize = 14.sp, color = OnSurface))
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            BasicText(text = "Тип триггера:", style = TextStyle(fontSize = 14.sp, color = OnSurfaceVariant))
            var triggerType by remember { mutableStateOf(schedule.triggerType) }
            Row(modifier = Modifier.fillMaxWidth()) {
                RadioButton(
                    selected = triggerType == ScheduleTriggerType.INTERVAL,
                    onClick = { triggerType = ScheduleTriggerType.INTERVAL }
                )
                Text(text = "Интервал", style = TextStyle(fontSize = 14.sp, color = OnSurface))
                Spacer(modifier = Modifier.width(16.dp))
                RadioButton(
                    selected = triggerType == ScheduleTriggerType.DAILY,
                    onClick = { triggerType = ScheduleTriggerType.DAILY }
                )
                Text(text = "Ежедневно", style = TextStyle(fontSize = 14.sp, color = OnSurface))
            }
            Spacer(modifier = Modifier.height(8.dp))
            if (triggerType == ScheduleTriggerType.INTERVAL) {
                BasicText(text = "Интервал (минуты, минимум 15):", style = TextStyle(fontSize = 14.sp, color = OnSurfaceVariant))
                BasicTextField(
                    value = intervalText,
                    onValueChange = { intervalText = it.filter { it.isDigit() }.take(7) },
                    modifier = Modifier.fillMaxWidth()
                        .background(LocalHubColors.current.surfaceVariant, RoundedCornerShape(12.dp))
                        .padding(12.dp),
                    textStyle = TextStyle(fontSize = 16.sp, color = OnSurface),
                    singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                        keyboardType = androidx.compose.ui.text.input.KeyboardType.Number
                    )
                )
            } else {
                BasicText(text = "Время (ЧЧ:ММ):", style = TextStyle(fontSize = 14.sp, color = OnSurfaceVariant))
                BasicTextField(
                    value = triggerTimeText,
                    onValueChange = { triggerTimeText = it.take(5) },
                    modifier = Modifier.fillMaxWidth()
                        .background(LocalHubColors.current.surfaceVariant, RoundedCornerShape(12.dp))
                        .padding(12.dp),
                    textStyle = TextStyle(fontSize = 16.sp, color = OnSurface),
                    singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                        keyboardType = androidx.compose.ui.text.input.KeyboardType.Ascii
                    )
                )
            }
            var enabledCheckbox by remember { mutableStateOf(schedule.enabled) }
            Row(modifier = Modifier.fillMaxWidth()) {
                Checkbox(
                    checked = enabledCheckbox,
                    onCheckedChange = { enabledCheckbox = it }
                )
                Text(text = "Включено", style = TextStyle(fontSize = 14.sp, color = OnSurface))
            }
            validationError?.let { error ->
                BasicText(text = error, style = TextStyle(fontSize = 12.sp, color = ErrorColor))
            }
            Spacer(modifier = Modifier.height(16.dp))
            Row(modifier = Modifier.fillMaxWidth()) {
                Button(onClick = { onCancel() }) {
                    Text(text = "Отмена")
                }
                Spacer(modifier = Modifier.width(8.dp))
                Button(onClick = {
                    validationError = null
                    try {
                        val scriptId = selectedScriptId
                        val intervalMs = if (triggerType == ScheduleTriggerType.INTERVAL) {
                            intervalText.toLongOrNull()?.let { it * 60000 }
                        } else null
                        val triggerTime = if (triggerType == ScheduleTriggerType.DAILY) {
                            triggerTimeText
                        } else null
                        val newSchedule = ScriptSchedule(
                            id = schedule.id,
                            scriptId = scriptId,
                            triggerType = triggerType,
                            intervalMs = intervalMs,
                            triggerTime = triggerTime,
                            enabled = enabledCheckbox,
                            createdAt = schedule.createdAt,
                            updatedAt = System.currentTimeMillis()
                        )
                        ScriptSchedule.validate(newSchedule)
                        onSave(newSchedule)
                        showScheduleEditor = false
                    } catch (e: Exception) {
                        validationError = e.message ?: "Некорректные данные"
                    }
                }) {
                    Text(text = "Сохранить")
                }
            }
        }
        }
    }

    @Composable
    fun ScheduleDeleteConfirmationDialog(
        schedule: ScriptSchedule?,
        onConfirm: () -> Unit,
        onCancel: () -> Unit,
    ) {
        if (schedule == null) return
        androidx.compose.ui.window.Dialog(onDismissRequest = onCancel) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp)
                    .background(CardBackground)
                    .clip(RoundedCornerShape(16.dp)),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                BasicText(text = "Удалить расписание?", style = TextStyle(fontSize = 18.sp, color = OnSurface))
                Spacer(modifier = Modifier.height(8.dp))
                BasicText(text = "Расписание для сценария: ${schedule.scriptId}", style = TextStyle(fontSize = 16.sp, color = OnSurfaceVariant))
                Spacer(modifier = Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Button(onClick = {
                        onConfirm()
                    }) {
                        Text(text = "Удалить")
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(onClick = {
                        onCancel()
                    }) {
                        Text(text = "Отмена")
                    }
                }
            }
        }
    }

    @Composable
    fun ScheduleListScreen(
        onScriptSelected: (ScriptDefinition) -> Unit,
        onBack: () -> Unit,
    ) {
        Column(
            modifier = Modifier.fillMaxSize()
                .background(AppBackground)
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
        ) {
            BasicText(text = "Расписания", style = TextStyle(fontSize = 24.sp, color = OnSurface))
            Spacer(modifier = Modifier.height(8.dp))
            BasicText(text = "Настройте автоматический запуск сценариев по расписанию", style = TextStyle(fontSize = 14.sp, color = OnSurfaceVariant))
            Spacer(modifier = Modifier.height(24.dp))
            if (schedules.isEmpty()) {
                BasicText(text = "Расписаний пока нет.", style = TextStyle(fontSize = 16.sp, color = OnSurfaceVariant))
            } else {
                BasicText(text = "Ваши расписания:", style = TextStyle(fontSize = 16.sp, color = OnSurfaceVariant))
                Spacer(modifier = Modifier.height(8.dp))
                Column(modifier = Modifier.fillMaxWidth()) {
                    schedules.forEach { schedule ->
                        val script = repository.getScript(schedule.scriptId)
                        Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                            Row(modifier = Modifier.fillMaxWidth()) {
                                Text(text = script?.name ?: schedule.scriptId, style = TextStyle(fontSize = 16.sp, color = OnSurface))
                                Spacer(modifier = Modifier.width(8.dp))
                                if (schedule.enabled) {
                                    BasicText(text = "● Активно", style = TextStyle(fontSize = 12.sp, color = LocalHubColors.current.activeStatus))
                                } else {
                                    BasicText(text = "● Отключено", style = TextStyle(fontSize = 12.sp, color = LocalHubColors.current.onSurfaceVariant))
                                }
                            }
                            Row(modifier = Modifier.fillMaxWidth()) {
                                when (schedule.triggerType) {
                                    ScheduleTriggerType.INTERVAL -> {
                                        Text(text = "Интервал: ${schedule.intervalMs?.let { it / 60000 }} мин", style = TextStyle(fontSize = 14.sp, color = OnSurfaceVariant))
                                    }
                                    ScheduleTriggerType.DAILY -> {
                                        Text(text = "Ежедневно в ${schedule.triggerTime}", style = TextStyle(fontSize = 14.sp, color = OnSurfaceVariant))
                                    }
                                }
                                Spacer(modifier = Modifier.width(16.dp))
                                Text(text = "ID: ${schedule.id}", style = TextStyle(fontSize = 12.sp, color = OnSurfaceVariant))
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        scheduleToEdit = schedule
                                        showScheduleEditor = true
                                    }
                                ) { Text(text = "Изменить", maxLines = 1) }
                                Button(
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        setScheduleEnabled(schedule.id, !schedule.enabled, scheduleRepository, schedules, workManager, MIN_INTERVAL_MS, repository)
                                    }
                                ) { Text(text = if (schedule.enabled) "Отключить" else "Включить", maxLines = 1) }
                            }
                            Button(
                                modifier = Modifier.fillMaxWidth(),
                                onClick = {
                                    scheduleToDelete = schedule
                                    showScheduleDeleteConfirmation = true
                                }
                            ) { Text(text = "Удалить расписание") }
                            Spacer(modifier = Modifier.height(8.dp))
                            Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(LocalHubColors.current.divider))
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(24.dp))

            // ---- Событийные триггеры ----
            BasicText(text = "Событийные триггеры", style = TextStyle(fontSize = 18.sp, color = PrimaryColor))
            Spacer(modifier = Modifier.height(8.dp))
            if (eventTriggers.isEmpty()) {
                BasicText(text = "Событийных триггеров пока нет.", style = TextStyle(fontSize = 14.sp, color = OnSurfaceVariant))
            } else {
                Column(modifier = Modifier.fillMaxWidth()) {
                    eventTriggers.forEach { trigger ->
                        val scriptName = repository.getScript(trigger.scriptId)?.name ?: trigger.scriptId
                        Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                BasicText(
                                    text = "${trigger.type.label} → $scriptName" +
                                        (trigger.packageFilter?.let { " ($it)" } ?: ""),
                                    style = TextStyle(fontSize = 14.sp, color = OnSurface),
                                    modifier = Modifier.weight(1f)
                                )
                                if (trigger.enabled) {
                                    BasicText(text = "● Активен", style = TextStyle(fontSize = 12.sp, color = LocalHubColors.current.activeStatus))
                                } else {
                                    BasicText(text = "● Отключён", style = TextStyle(fontSize = 12.sp, color = LocalHubColors.current.onSurfaceVariant))
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        repository.setEventTriggerEnabled(trigger.id, !trigger.enabled)
                                        refreshEventTriggers()
                                    }
                                ) { Text(text = if (trigger.enabled) "Отключить" else "Включить", maxLines = 1) }
                                Button(
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        repository.deleteEventTrigger(trigger.id)
                                        refreshEventTriggers()
                                    }
                                ) { Text(text = "Удалить", maxLines = 1) }
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        if (scripts.isEmpty()) {
                            importStatus = "Сначала создайте хотя бы один сценарий"
                        } else {
                            showScheduleEditor = true
                        }
                    }
                ) { Text(text = "Создать расписание") }
                Button(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        if (scripts.isEmpty()) {
                            importStatus = "Сначала создайте хотя бы один сценарий"
                        } else {
                            triggerScriptId = scripts.first().id
                            triggerType = EventTriggerType.BOOT_COMPLETED
                            triggerPackage = ""
                            triggerError = null
                            showTriggerDialog = true
                        }
                    }
                ) { Text(text = "Добавить событийный триггер") }
                Button(modifier = Modifier.fillMaxWidth(), onClick = onBack) {
                    Text(text = "Назад")
                }
            }
        }
    }

    @Composable
    fun TemplatePickerDialog(
        onSelect: (com.minis.aiautomationhub.template.ScenarioTemplate) -> Unit,
        onCancel: () -> Unit,
    ) {
        val templates = com.minis.aiautomationhub.template.BuiltinTemplates.all
        // Keep the template chooser modal and bounded on compact screens.
        androidx.compose.ui.window.Dialog(onDismissRequest = onCancel) {
        Column(modifier = Modifier.fillMaxWidth().heightIn(max = 600.dp).padding(16.dp)) {
            BasicText(text = "Шаблоны сценариев", style = TextStyle(fontSize = 24.sp, color = OnSurface))
            Spacer(modifier = Modifier.height(8.dp))
            BasicText(text = "Выберите шаблон, чтобы создать из него новый сценарий", style = TextStyle(fontSize = 14.sp, color = OnSurfaceVariant))
            Spacer(modifier = Modifier.height(16.dp))
            if (templates.isEmpty()) {
                BasicText(text = "Каталог шаблонов пока пуст.", style = TextStyle(fontSize = 16.sp, color = OnSurfaceVariant))
            } else {
                // LazyColumn as the root scrollable container - no parent verticalScroll
                LazyColumn(
                    modifier = Modifier.fillMaxSize().weight(1f),
                    contentPadding = PaddingValues(vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(templates) { t ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelect(t) }
                                .padding(16.dp)
                                .background(CardBackground, RoundedCornerShape(12.dp))
                        ) {
                            Text(text = t.name, style = TextStyle(fontSize = 18.sp, color = PrimaryColor))
                            Spacer(modifier = Modifier.height(4.dp))
                            BasicText(text = t.description, style = TextStyle(fontSize = 14.sp, color = OnSurfaceVariant))
                            Spacer(modifier = Modifier.height(4.dp))
                            BasicText(text = "Назначение: ${t.purpose}", style = TextStyle(fontSize = 12.sp, color = OnSurfaceVariant))
                            BasicText(text = "Пример: ${t.example}", style = TextStyle(fontSize = 12.sp, color = OnSurfaceVariant))
                            BasicText(text = "Параметры: ${t.parameters.joinToString { it.name + " (" + it.type + ")" }}", style = TextStyle(fontSize = 12.sp, color = OnSurfaceVariant))
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
            Button(onClick = onCancel) { Text(text = "Отмена") }
        }
        }
    }

    @Composable
    fun TemplateFormDialog(
        template: com.minis.aiautomationhub.template.ScenarioTemplate,
        onSave: (ScriptDefinition) -> Unit,
        onCancel: () -> Unit,
    ) {
        var nameText by remember(template.id) { mutableStateOf(template.name) }
        val paramValues = remember(template.id) {
            mutableStateOf(template.parameters.associate { it.name to "" }.toMutableMap())
        }
        var preview by remember(template.id) { mutableStateOf<String?>(null) }
        var error by remember(template.id) { mutableStateOf<String?>(null) }

        androidx.compose.ui.window.Dialog(onDismissRequest = onCancel) {
        Column(
            modifier = Modifier.fillMaxWidth()
                .heightIn(max = 600.dp)
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
        ) {
            BasicText(
                text = "Новый сценарий из шаблона: ${template.name}",
                style = TextStyle(fontSize = 20.sp, color = OnSurface),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(8.dp))
            BasicText(text = template.description, style = TextStyle(fontSize = 14.sp, color = OnSurfaceVariant))
            Spacer(modifier = Modifier.height(12.dp))
            BasicText(text = "Название сценария:", style = TextStyle(fontSize = 14.sp, color = OnSurfaceVariant))
            BasicTextField(
                value = nameText,
                onValueChange = { nameText = it },
                modifier = Modifier.fillMaxWidth()
                    .background(LocalHubColors.current.surfaceVariant, RoundedCornerShape(8.dp))
                    .padding(10.dp),
                textStyle = TextStyle(fontSize = 14.sp, color = OnSurface),
                singleLine = true
            )
            Spacer(modifier = Modifier.height(12.dp))
            template.parameters.forEach { p ->
                BasicText(text = "${p.name} (${p.type}${if (p.required) ", обязателен" else ""}) — ${p.description}", style = TextStyle(fontSize = 13.sp, color = OnSurfaceVariant))
                var paramValue by remember(template.id, p.name) { mutableStateOf("") }
                BasicTextField(
                    value = paramValue,
                    onValueChange = { newValue ->
                        paramValue = newValue
                        paramValues.value = paramValues.value.toMutableMap().also { it[p.name] = newValue }
                    },
                    modifier = Modifier.fillMaxWidth()
                        .background(LocalHubColors.current.surfaceVariant, RoundedCornerShape(8.dp))
                        .padding(10.dp),
                    textStyle = TextStyle(fontSize = 14.sp, color = OnSurface)
                )
                Spacer(modifier = Modifier.height(4.dp))
            }
            error?.let { BasicText(text = it, style = TextStyle(fontSize = 13.sp, color = ErrorColor)) }
            Spacer(modifier = Modifier.height(8.dp))
            preview?.let {
                BasicText(text = "Предпросмотр JSON:", style = TextStyle(fontSize = 13.sp, color = OnSurfaceVariant))
                BasicText(text = it, style = TextStyle(fontSize = 11.sp, color = OnSurfaceVariant), modifier = Modifier.fillMaxWidth().background(LocalHubColors.current.codeBackground).padding(8.dp))
            }
            Spacer(modifier = Modifier.height(12.dp))
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        error = null
                        preview = null
                        if (nameText.isBlank()) {
                            error = "Введите название сценария."
                        } else {
                            try {
                                val params = com.minis.aiautomationhub.template.TemplateRenderer.validateParameters(template, paramValues.value.toMap().filterValues { it.isNotBlank() })
                                preview = com.minis.aiautomationhub.template.TemplateRenderer.previewJson(template, params, nameText)
                            } catch (e: Exception) {
                                error = e.message
                            }
                        }
                    }
                ) { Text(text = "Предпросмотр JSON") }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(modifier = Modifier.weight(1f), onClick = onCancel) { Text(text = "Отмена") }
                    Button(
                        modifier = Modifier.weight(1f),
                        onClick = {
                            error = null
                            if (nameText.isBlank()) {
                                error = "Введите название сценария."
                            } else {
                                try {
                                    val params = com.minis.aiautomationhub.template.TemplateRenderer.validateParameters(template, paramValues.value.toMap().filterValues { it.isNotBlank() })
                                    val def = com.minis.aiautomationhub.template.TemplateRenderer.render(template, params, nameText)
                                    onSave(def)
                                } catch (e: Exception) {
                                    error = e.message
                                }
                            }
                        }
                    ) { Text(text = "Сохранить") }
                }
            }
        }
        }
    }

    when (screen) {
        Screen.List -> ScriptListScreen(
            scripts = scripts,
            onScriptSelected = { script ->
                selectedScript = script
                selectedScriptId = script.id
                val (hist, lines) = loadExecutionHistory(repository, script.id)
                executionHistory = hist
                executionLog = lines
                screen = Screen.Detail
            },
            onDemoRun = { script ->
                selectedScript = script
                selectedScriptId = script.id
                val (hist, lines) = loadExecutionHistory(repository, script.id)
                executionHistory = hist
                executionLog = lines
                screen = Screen.Detail
                runCurrentScript()
            },
            onRunInBackground = { scriptId ->
                runScriptInBackground(scriptId)
            },
            onEdit = { script ->
                selectedScript = script
                selectedScriptId = script.id
                editorScript = script
                editorScriptName = script.name
                showEditor = true
                screen = Screen.Editor
            },
        )
        Screen.Detail -> ScriptDetailScreen(
            script = selectedScript ?: firstDemoScript(),
            executionLog = executionLog,
            onRun = {
                runCurrentScript()
            },
            onRunInBackground = { scriptId ->
                runScriptInBackground(scriptId)
            },
            onEdit = {
                editorScript = selectedScript
                editorScriptName = selectedScript?.name ?: ""
                showEditor = true
                screen = Screen.Editor
            },
            onCancel = {
                cancelCurrentScript()
            },
            isRunning = isRunning,
            currentStatus = currentStatus,
            executionHistory = executionHistory,
            backgroundWorkState = selectedScriptId?.let { workInfoStates[it] },
            onBack = {
                confirmationCallback?.invoke(false)
                confirmationCallback = null
                showConfirmation = false
                runJob?.cancel()
                activeEngine?.cancel()
                screen = Screen.List
            },
        )
        Screen.Editor -> ScriptEditorScreen(
            initialScript = editorScript,
            onSave = ::saveNewScript,
            onCancel = {
                runJob?.cancel()
                activeEngine?.cancel()
                screen = Screen.List
                showEditor = false
                editorScript = null
            },
        )
        Screen.Schedules -> ScheduleListScreen(
            onScriptSelected = { script ->
                selectedScript = script
                selectedScriptId = script.id
                val (hist, lines) = loadExecutionHistory(repository, script.id)
                executionHistory = hist
                executionLog = lines
                screen = Screen.Detail
            },
            onBack = {
                screen = Screen.List
            },
        )
        Screen.Secrets -> SecretsScreen(
            secretNames = secretNames,
            onAdd = {
                newSecretName = ""
                newSecretValue = ""
                secretError = null
                showSecretDialog = true
            },
            onDelete = { name -> secretToDelete = name },
            onBack = { screen = Screen.List },
        )
        else -> {}
    }

    if (showDeleteConfirmation) {
        DeleteConfirmationDialog(
            script = scriptToDelete,
            onConfirm = {
                scriptToDelete?.let { deleteScript(it) }
                showDeleteConfirmation = false
                scriptToDelete = null
            },
            onCancel = {
                showDeleteConfirmation = false
                scriptToDelete = null
            },
        )
    }

    if (showScheduleEditor) {
        ScheduleEditorDialog(
            initialSchedule = scheduleToEdit,
            availableScripts = scripts,
            onSave = { schedule ->
                createSchedule(schedule, scheduleRepository, schedules, workManager, MIN_INTERVAL_MS, repository)
                showScheduleEditor = false
                scheduleToEdit = null
            },
            onCancel = {
                showScheduleEditor = false
                scheduleToEdit = null
            },
        )
    }

    if (showScheduleDeleteConfirmation) {
        ScheduleDeleteConfirmationDialog(
            schedule = scheduleToDelete,
            onConfirm = {
                scheduleToDelete?.let { deleteSchedule(it, scheduleRepository, schedules, workManager) }
                showScheduleDeleteConfirmation = false
                scheduleToDelete = null
            },
            onCancel = {
                showScheduleDeleteConfirmation = false
                scheduleToDelete = null
            },
        )
    }

    if (showTemplatePicker) {
        TemplatePickerDialog(
            onSelect = { t ->
                selectedTemplate = t
                showTemplatePicker = false
                showTemplateForm = true
            },
            onCancel = { showTemplatePicker = false },
        )
    }

    if (showTemplateForm && selectedTemplate != null) {
        TemplateFormDialog(
            template = selectedTemplate!!,
            onSave = { def ->
                // Сохраняем через существующий репозиторий; новый id уже сгенерирован рендером
                if (repository.saveScript(def)) {
                    scripts.removeAll { it.id == def.id }
                    scripts.add(def)
                    selectedScript = def
                    selectedScriptId = def.id
                    val (hist, lines) = loadExecutionHistory(repository, def.id)
                    executionHistory = hist
                    executionLog = lines
                    screen = Screen.Detail
                }
                showTemplateForm = false
                selectedTemplate = null
            },
            onCancel = {
                // Отмена без сохранения — существующие сценарии не тронуты
                showTemplateForm = false
                selectedTemplate = null
            },
        )
    }

    if (showSecretDialog) {
        SecretAddDialog(
            name = newSecretName,
            value = newSecretValue,
            error = secretError,
            onNameChange = { newSecretName = it; secretError = null },
            onValueChange = { newSecretValue = it; secretError = null },
            onSave = {
                val name = newSecretName.trim()
                if (!Regex("^[a-zA-Z_][a-zA-Z0-9_]*$").matches(name)) {
                    secretError = "Имя секрета: латиница, цифры и _, не начинается с цифры"
                } else if (newSecretValue.isEmpty()) {
                    secretError = "Значение не должно быть пустым"
                } else {
                    try {
                        secretStore.put(name, newSecretValue)
                        refreshSecrets()
                        showSecretDialog = false
                        newSecretName = ""
                        newSecretValue = ""
                        secretError = null
                    } catch (e: Exception) {
                        secretError = "Не удалось сохранить: ${e.message}"
                    }
                }
            },
            onCancel = {
                showSecretDialog = false
                newSecretName = ""
                newSecretValue = ""
                secretError = null
            },
        )
    }

    if (secretToDelete != null) {
        DeleteSecretDialog(
            name = secretToDelete!!,
            onConfirm = {
                secretStore.delete(secretToDelete!!)
                refreshSecrets()
                secretToDelete = null
            },
            onCancel = { secretToDelete = null },
        )
    }

    if (scriptToRename != null) {
        RenameScriptDialog(
            script = scriptToRename!!,
            newName = renameText,
            onNameChange = { renameText = it },
            onSave = {
                renameScript(scriptToRename!!, renameText)
                scriptToRename = null
            },
            onCancel = { scriptToRename = null },
        )
    }

    if (showImportDialog) {
        ImportDialog(
            text = importText,
            error = importError,
            onTextChange = { importText = it },
            onImport = {
                val json = importText
                coroutineScope.launch {
                    try {
                        val count = importScripts(json)
                        importStatus = "Импортировано сценариев: $count"
                        importError = null
                        showImportDialog = false
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        importError = "Некорректные данные: ${e.message}"
                    }
                }
            },
            onCancel = { showImportDialog = false },
        )
    }

    if (showAiDialog) {
        AiGenerateDialog(
            description = aiDescription,
            endpoint = aiEndpoint,
            model = aiModel,
            secretName = aiSecretName,
            providerMode = aiProviderMode,
            localModelReady = localModelReady,
            consent = aiConsent,
            busy = aiBusy,
            error = aiError,
            onDescriptionChange = {
                aiDescription = it
                aiConsent = false
            },
            onEndpointChange = {
                aiEndpoint = it
                aiConsent = false
            },
            onModelChange = { aiModel = it },
            onSecretNameChange = { aiSecretName = it },
            onProviderModeChange = {
                aiProviderMode = it
                aiConsent = false
                aiPrefs.edit().putString("providerMode", it).apply()
            },
            onConsentChange = { aiConsent = it },
            onGenerate = { generateWithAi() },
            onCancel = {
                aiGenerationJob?.cancel()
                aiGenerationJob = null
                aiBusy = false
                showAiDialog = false
                aiConsent = false
            },
        )
    }

    if (aiPreview != null) {
        AiPreviewDialog(
            script = aiPreview!!,
            jsonText = aiPreviewJson,
            nameText = aiPreviewName,
            error = aiError,
            onJsonChange = { aiPreviewJson = it },
            onNameChange = { aiPreviewName = it },
            onSave = { saveAiPreview() },
            onCancel = { aiPreview = null },
        )
    }

    if (showTriggerDialog) {
        EventTriggerDialog(
            scripts = scripts,
            selectedScriptId = triggerScriptId,
            onScriptChange = { triggerScriptId = it },
            selectedType = triggerType,
            onTypeChange = { triggerType = it },
            packageFilter = triggerPackage,
            onPackageChange = { triggerPackage = it },
            error = triggerError,
            onSave = { createEventTrigger() },
            onCancel = { showTriggerDialog = false },
        )
    }

    if (showConfirmation) {
        androidx.compose.ui.window.Dialog(
            onDismissRequest = {
                confirmationCallback?.invoke(false)
                confirmationCallback = null
                showConfirmation = false
            }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(CardBackground)
                    .clip(RoundedCornerShape(16.dp))
                    .padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                BasicText(text = "Требуется подтверждение", style = TextStyle(fontSize = 18.sp, color = OnSurface))
                Spacer(modifier = Modifier.height(8.dp))
                BasicText(text = confirmationPrompt, style = TextStyle(fontSize = 15.sp, color = OnSurfaceVariant))
                Spacer(modifier = Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.Center) {
                    Button(onClick = {
                        confirmationCallback?.invoke(true)
                        confirmationCallback = null
                        showConfirmation = false
                    }) { Text(text = "Подтвердить") }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(onClick = {
                        confirmationCallback?.invoke(false)
                        confirmationCallback = null
                        showConfirmation = false
                    }) { Text(text = "Отклонить") }
                }
            }
        }
    }
}
/** Создаёт канал уведомлений (Android 8.0+ требует канал для любого уведомления). */
fun createNotificationChannel(
    context: Context,
    channelId: String,
    channelName: String,
    importance: Int
) {
    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
        val channel = android.app.NotificationChannel(channelId, channelName, importance)
        channel.description = "Уведомления о выполнении сценариев AI Automation Hub"
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
        notificationManager.createNotificationChannel(channel)
    }
}

/** Показывает уведомление о результате выполнения сценария. */
fun showExecutionNotification(
    context: Context,
    scriptName: String,
    status: ScriptStatus,
    errorMessage: String?
) {
    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
        if (ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.POST_NOTIFICATIONS
            ) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
    }
    val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
    val title = when (status) {
        ScriptStatus.COMPLETED -> "Сценарий выполнен: $scriptName"
        ScriptStatus.FAILED -> "Ошибка сценария: $scriptName"
        ScriptStatus.CANCELLED -> "Сценарий отменён: $scriptName"
        else -> "Сценарий: $scriptName"
    }
    val text = when {
        errorMessage != null -> errorMessage
        status == ScriptStatus.COMPLETED -> "Успешно завершён"
        else -> ""
    }
    val builder = NotificationCompat.Builder(context, NOTIFICATION_CHANNEL_ID)
        .setSmallIcon(android.R.drawable.ic_dialog_info)
        .setContentTitle(title)
        .setContentText(text)
        .setPriority(NotificationCompat.PRIORITY_DEFAULT)
        .setAutoCancel(true)
        .setWhen(System.currentTimeMillis())
    notificationManager.notify(scriptName.hashCode(), builder.build())
}

/** Восстанавливает все включённые расписания в WorkManager при старте приложения. */
fun restoreSchedules(
    schedules: MutableList<ScriptSchedule>,
    scheduleRepository: ScriptSchedulerRepository,
    scriptRepository: ScriptRepository,
    workManager: WorkManager
) {
    val enabledSchedules = schedules.filter { it.enabled }
    for (schedule in enabledSchedules) {
        // Restoring an existing schedule must not reset its initial delay on every screen entry.
        enqueueScheduleWork(
            schedule, scriptRepository, workManager, MIN_INTERVAL_MS,
            ExistingPeriodicWorkPolicy.KEEP
        )
    }
}

/** Ставит задачу расписания в WorkManager (PeriodicWorkRequest). */
fun enqueueScheduleWork(
    schedule: ScriptSchedule,
    scriptRepository: ScriptRepository,
    workManager: WorkManager,
    minIntervalMs: Long,
    existingPolicy: ExistingPeriodicWorkPolicy = ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE
) {
    val script = scriptRepository.getScript(schedule.scriptId)
    if (script == null) return

    val ownerId = UUID.randomUUID().toString()
    val inputData = Data.Builder()
        .putString(ScriptRunnerWorker.KEY_SCRIPT_ID, schedule.scriptId)
        .putString(ScriptRunnerWorker.KEY_OWNER_ID, ownerId)
        .build()

    val request = when (schedule.triggerType) {
        ScheduleTriggerType.INTERVAL -> {
            val intervalMs = schedule.intervalMs ?: minIntervalMs
            PeriodicWorkRequest.Builder(
                ScriptRunnerWorker::class.java,
                intervalMs,
                JavaTimeUnit.MILLISECONDS
            )
                .setInputData(inputData)
                .build()
        }
        ScheduleTriggerType.DAILY -> {
            val triggerTime = schedule.triggerTime ?: "00:00"
            val initialDelayMs = calculateInitialDelayMs(triggerTime)
            PeriodicWorkRequest.Builder(
                ScriptRunnerWorker::class.java,
                24L,
                JavaTimeUnit.HOURS
            )
                .setInitialDelay(initialDelayMs, JavaTimeUnit.MILLISECONDS)
                .setInputData(inputData)
                .build()
        }
        else -> return
    }

    workManager.enqueueUniquePeriodicWork(
        uniqueScheduleWorkName(schedule.id),
        existingPolicy,
        request
    )
}

/** Вычисляет задержку до следующего времени triggerTime в мс. */
fun calculateInitialDelayMs(triggerTime: String): Long {
    val parts = triggerTime.split(":")
    val hour = parts[0].toInt()
    val minute = parts[1].toInt()
    val now = java.util.Calendar.getInstance()
    val target = java.util.Calendar.getInstance()
    target.set(java.util.Calendar.HOUR_OF_DAY, hour)
    target.set(java.util.Calendar.MINUTE, minute)
    target.set(java.util.Calendar.SECOND, 0)
    target.set(java.util.Calendar.MILLISECOND, 0)
    if (target.timeInMillis <= now.timeInMillis) {
        target.add(java.util.Calendar.DAY_OF_YEAR, 1)
    }
    return target.timeInMillis - now.timeInMillis
}

/** Отменяет задачу расписания в WorkManager. */
fun cancelScheduleWork(scheduleId: String, workManager: WorkManager) {
    workManager.cancelUniqueWork(uniqueScheduleWorkName(scheduleId))
}

/** Загружает расписания из репозитория. */
fun loadSchedules(schedules: MutableList<ScriptSchedule>, scheduleRepository: ScriptSchedulerRepository) {
    val loaded = scheduleRepository.listSchedules()
    schedules.clear()
    schedules.addAll(loaded)
}

/** Создаёт расписание и ставит задачу в WorkManager. */
fun createSchedule(
    schedule: ScriptSchedule,
    scheduleRepository: ScriptSchedulerRepository,
    schedules: MutableList<ScriptSchedule>,
    workManager: WorkManager,
    minIntervalMs: Long,
    scriptRepository: ScriptRepository
) {
    val id = scheduleRepository.createSchedule(schedule)
    if (id != null) {
        val saved = scheduleRepository.getSchedule(id)
        if (saved != null) {
            // Disabled schedules are still persisted and must immediately appear in the UI.
            schedules.removeAll { it.id == saved.id }
            schedules.add(saved)
            if (saved.enabled) {
                enqueueScheduleWork(saved, scriptRepository, workManager, minIntervalMs)
            }
        }
    }
}

/** Обновляет расписание и пересоздаёт задачу в WorkManager. */
fun updateSchedule(
    schedule: ScriptSchedule,
    scheduleRepository: ScriptSchedulerRepository,
    schedules: MutableList<ScriptSchedule>,
    workManager: WorkManager,
    minIntervalMs: Long,
    scriptRepository: ScriptRepository
) {
    val success = scheduleRepository.updateSchedule(schedule)
    if (success) {
        cancelScheduleWork(schedule.id, workManager)
        if (schedule.enabled) {
            val saved = scheduleRepository.getSchedule(schedule.id)
            if (saved != null) {
                enqueueScheduleWork(saved, scriptRepository, workManager, minIntervalMs)
            }
        }
        val index = schedules.indexOfFirst { it.id == schedule.id }
        if (index >= 0) {
            schedules[index] = scheduleRepository.getSchedule(schedule.id) ?: schedule
        }
    }
}

/** Включает/выключает расписание и соответствующую задачу WorkManager. */
fun setScheduleEnabled(
    id: String,
    enabled: Boolean,
    scheduleRepository: ScriptSchedulerRepository,
    schedules: MutableList<ScriptSchedule>,
    workManager: WorkManager,
    minIntervalMs: Long,
    scriptRepository: ScriptRepository
) {
    val schedule = scheduleRepository.getSchedule(id)
    if (schedule == null) return
    val updated = schedule.copy(enabled = enabled, updatedAt = System.currentTimeMillis())
    val success = scheduleRepository.setEnabled(id, enabled, updated.updatedAt)
    if (success) {
        if (enabled) {
            enqueueScheduleWork(updated, scriptRepository, workManager, minIntervalMs)
        } else {
            cancelScheduleWork(id, workManager)
        }
        val index = schedules.indexOfFirst { it.id == id }
        if (index >= 0) {
            schedules[index] = scheduleRepository.getSchedule(id) ?: updated
        }
    }
}

/** Удаляет расписание и отменяет задачу WorkManager. */
fun deleteSchedule(
    schedule: ScriptSchedule,
    scheduleRepository: ScriptSchedulerRepository,
    schedules: MutableList<ScriptSchedule>,
    workManager: WorkManager
) {
    cancelScheduleWork(schedule.id, workManager)
    scheduleRepository.deleteSchedule(schedule.id)
    schedules.removeAll { it.id == schedule.id }
}

/** Удаляет все расписания для сценария. */
fun deleteSchedulesForScript(
    scriptId: String,
    scheduleRepository: ScriptSchedulerRepository,
    schedules: MutableList<ScriptSchedule>,
    workManager: WorkManager
) {
    val schedulesForScript = schedules.filter { it.scriptId == scriptId }
    for (schedule in schedulesForScript) {
        cancelScheduleWork(schedule.id, workManager)
    }
    scheduleRepository.deleteSchedulesForScript(scriptId)
    schedules.removeAll { it.scriptId == scriptId }
}

/** Возвращает расписания для конкретного сценария. */
fun getSchedulesForScript(scriptId: String, schedules: MutableList<ScriptSchedule>): List<ScriptSchedule> {
    return schedules.filter { it.scriptId == scriptId }
}