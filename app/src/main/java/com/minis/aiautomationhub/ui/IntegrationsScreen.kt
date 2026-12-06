package com.minis.aiautomationhub.ui

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.minis.aiautomationhub.integration.IntegrationCredentials
import com.minis.aiautomationhub.integration.IntegrationSecretStore
import com.minis.aiautomationhub.script.HttpEngine
import com.minis.aiautomationhub.script.HttpRequestSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.URI

private data class IntegrationDefinition(
    val id: String,
    val name: String,
    val description: String,
    val details: String,
    val configurable: Boolean
)

private val integrationDefinitions = listOf(
    IntegrationDefinition(
        id = "ai_provider",
        name = "AI-провайдер",
        description = "OpenAI-совместимый API",
        details = "Ключ используется генератором сценариев из текста; endpoint сохраняется в настройках AI. Проверка через /models.",
        configurable = true
    ),
    IntegrationDefinition(
        id = "telegram",
        name = "Telegram Bot",
        description = "Подключение бота по токену",
        details = "Проверка токена через getMe API. В HTTP-шаге сценария используйте секрет {{secret:telegramBotToken}}.",
        configurable = true
    ),
    IntegrationDefinition(
        id = "http_api",
        name = "HTTP API",
        description = "Веб-запросы из сценариев",
        details = "Настройка адреса и правил запроса выполняется в соответствующем шаге сценария.",
        configurable = false
    ),
    IntegrationDefinition(
        id = "twitter",
        name = "X (Twitter)",
        description = "Публикация и чтение данных",
        details = "Подключение требует отдельной реализации OAuth и разрешений API.",
        configurable = false
    )
)

@Composable
fun IntegrationsScreen(context: Context) {
    val colors = hubColors()
    val typography = hubTypography()
    val store = remember(context) { IntegrationSecretStore(context) }
    val scope = rememberCoroutineScope()
    var refreshKey by remember { mutableStateOf(0) }
    var editingId by remember { mutableStateOf<String?>(null) }
    var disconnectId by remember { mutableStateOf<String?>(null) }
    var endpoint by remember { mutableStateOf("") }
    var secret by remember { mutableStateOf("") }
    var dialogError by remember { mutableStateOf<String?>(null) }
    var busyId by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    val statuses = remember { mutableStateMapOf<String, String>() }
    val configured = remember(refreshKey) {
        integrationDefinitions.associate { it.id to store.isConfigured(it.id) }
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 16.dp)
    ) {
        Text(
            text = "Интеграции",
            style = typography.headlineSmall,
            color = colors.onSurface,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "Подключения и проверка доступа к внешним сервисам.",
            style = typography.bodyMedium,
            color = colors.onSurfaceVariant,
            modifier = Modifier.padding(top = 5.dp, bottom = 16.dp)
        )

        Surface(
            color = colors.primaryContainer,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp)
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.Link, contentDescription = null, tint = colors.primary, modifier = Modifier.size(22.dp))
                Column(modifier = Modifier.weight(1f).padding(start = 10.dp)) {
                    Text("Локальное защищённое хранилище", style = typography.titleSmall, color = colors.onPrimaryContainer)
                    Text(
                        "Ключи AI и Telegram шифруются через Android Keystore и доступны движку через секреты сценариев. Используйте только доверенные HTTPS-адреса.",
                        style = typography.bodySmall,
                        color = colors.onPrimaryContainer
                    )
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(integrationDefinitions, key = { it.id }) { item ->
                val isConfigured = configured[item.id] == true
                val status = statuses[item.id]
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = colors.surface)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Surface(
                                color = colors.primaryContainer,
                                shape = RoundedCornerShape(13.dp),
                                modifier = Modifier.size(44.dp)
                            ) {
                                Icon(
                                    imageVector = when (item.id) {
                                        "ai_provider" -> Icons.Default.AutoAwesome
                                        "telegram" -> Icons.Default.Send
                                        "http_api" -> Icons.Default.Extension
                                        else -> Icons.Default.Link
                                    },
                                    contentDescription = null,
                                    tint = colors.primary,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f).padding(start = 12.dp)) {
                                Text(item.name, style = typography.titleMedium, color = colors.onSurface, fontWeight = FontWeight.SemiBold)
                                Text(item.description, style = typography.bodySmall, color = colors.onSurfaceVariant)
                            }
                            if (isConfigured) {
                                Icon(Icons.Default.CheckCircle, contentDescription = "Настроено", tint = colors.completedStatus)
                            }
                        }
                        Text(
                            item.details,
                            style = typography.bodySmall,
                            color = colors.onSurfaceVariant,
                            modifier = Modifier.padding(top = 12.dp)
                        )
                        Text(
                            text = status ?: when {
                                isConfigured -> "Сохранено на устройстве · соединение не проверено"
                                item.configurable -> "Не настроено"
                                else -> "Требует отдельной реализации"
                            },
                            style = typography.labelMedium,
                            color = when {
                                status?.startsWith("Ошибка") == true -> colors.error
                                status?.startsWith("Подключение успешно") == true -> colors.completedStatus
                                isConfigured -> colors.primary
                                else -> colors.onSurfaceVariant
                            },
                            modifier = Modifier.padding(top = 10.dp)
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (item.configurable) {
                                Button(
                                    onClick = {
                                        val saved = store.load(item.id)
                                        endpoint = saved?.endpoint ?: if (item.id == "ai_provider") "https://api.openai.com/v1" else ""
                                        secret = saved?.secret.orEmpty()
                                        dialogError = null
                                        editingId = item.id
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = colors.primary, contentColor = colors.onPrimary)
                                ) { Text(if (isConfigured) "Изменить" else "Настроить") }
                                if (isConfigured) {
                                    TextButton(onClick = {
                                        val credentials = store.load(item.id)
                                        if (credentials == null) {
                                            statuses[item.id] = "Ошибка: сохранённые данные недоступны."
                                        } else {
                                            busyId = item.id
                                            scope.launch {
                                                statuses[item.id] = testIntegration(item.id, credentials)
                                                busyId = null
                                            }
                                        }
                                    }, enabled = busyId == null) {
                                        if (busyId == item.id) {
                                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                        } else {
                                            Text("Проверить")
                                        }
                                    }
                                    TextButton(onClick = { disconnectId = item.id }) {
                                        Text("Отключить", color = colors.error)
                                    }
                                }
                            } else {
                                TextButton(onClick = {
                                    notice = when (item.id) {
                                        "http_api" -> "HTTP API доступен через поддерживаемые шаги сценария. Отдельный профиль подключения пока не нужен."
                                        else -> "OAuth-подключение X ещё не реализовано. Приложение не будет показывать его как рабочее."
                                    }
                                }) { Text("Подробнее") }
                            }
                        }
                    }
                }
            }
        }
    }

    editingId?.let { id ->
        val definition = integrationDefinitions.first { it.id == id }
        AlertDialog(
            onDismissRequest = { editingId = null; secret = ""; dialogError = null },
            title = { Text("Настроить: ${definition.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (id == "ai_provider") {
                        OutlinedTextField(
                            value = endpoint,
                            onValueChange = { endpoint = it; dialogError = null },
                            label = { Text("HTTPS endpoint") },
                            placeholder = { Text("https://api.openai.com/v1") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        Text(
                            "Создайте бота через официальный BotFather и используйте токен только в доверенной среде.",
                            style = typography.bodySmall,
                            color = colors.onSurfaceVariant
                        )
                    }
                    OutlinedTextField(
                        value = secret,
                        onValueChange = { secret = it; dialogError = null },
                        label = { Text(if (id == "telegram") "Токен бота" else "API-ключ") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    dialogError?.let {
                        Text(it, color = colors.error, style = typography.bodySmall)
                    }
                    Text(
                        "Секрет не выводится в журналы. При отключении сохранённые данные удаляются.",
                        style = typography.bodySmall,
                        color = colors.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    val trimmedSecret = secret.trim()
                    try {
                        require(trimmedSecret.isNotBlank()) { "Введите секрет." }
                        if (id == "ai_provider") {
                            val uri = URI(endpoint.trim().trimEnd('/'))
                            require(uri.scheme.equals("https", true) && !uri.host.isNullOrBlank() &&
                                uri.userInfo == null && uri.rawQuery == null && uri.rawFragment == null) {
                                "Укажите корректный HTTPS endpoint без логина, query и fragment."
                            }
                        } else {
                            require(!trimmedSecret.contains('/') && !trimmedSecret.contains('?') &&
                                !trimmedSecret.contains('#') && !trimmedSecret.any { it.isWhitespace() }) {
                                "Токен содержит недопустимые символы."
                            }
                        }
                        store.save(id, IntegrationCredentials(endpoint.trim().trimEnd('/'), trimmedSecret))
                        statuses[id] = "Сохранено · нажмите «Проверить»"
                        refreshKey++
                        editingId = null
                        secret = ""
                        dialogError = null
                    } catch (e: Exception) {
                        dialogError = e.message ?: "Не удалось сохранить настройки."
                    }
                }) { Text("Сохранить") }
            },
            dismissButton = {
                TextButton(onClick = { editingId = null; secret = ""; dialogError = null }) { Text("Отмена") }
            }
        )
    }

    notice?.let {
        AlertDialog(
            onDismissRequest = { notice = null },
            title = { Text("Информация") },
            text = { Text(it) },
            confirmButton = { TextButton(onClick = { notice = null }) { Text("Понятно") } }
        )
    }

    disconnectId?.let { id ->
        val definition = integrationDefinitions.first { it.id == id }
        AlertDialog(
            onDismissRequest = { disconnectId = null },
            title = { Text("Отключить ${definition.name}?") },
            text = {
                Text("Зашифрованные учётные данные будут удалены с этого устройства. Это не удаляет бота или ключ у самого провайдера.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        store.clear(id)
                        statuses.remove(id)
                        refreshKey++
                        disconnectId = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = colors.error, contentColor = colors.onError)
                ) { Text("Удалить данные") }
            },
            dismissButton = {
                TextButton(onClick = { disconnectId = null }) { Text("Отмена") }
            }
        )
    }
}

private suspend fun testIntegration(id: String, credentials: IntegrationCredentials): String = withContext(Dispatchers.IO) {
    try {
        val request = when (id) {
            "ai_provider" -> {
                val uri = URI(credentials.endpoint.trim().trimEnd('/'))
                require(uri.scheme.equals("https", true) && !uri.host.isNullOrBlank() &&
                    uri.userInfo == null && uri.rawQuery == null && uri.rawFragment == null) {
                    "Укажите корректный HTTPS endpoint."
                }
                HttpRequestSpec(
                    method = "GET",
                    url = credentials.endpoint.trim().trimEnd('/') + "/models",
                    headers = mapOf(
                        "Accept" to "application/json",
                        "Authorization" to "Bearer ${credentials.secret}"
                    ),
                    body = null,
                    timeoutMs = 10_000
                )
            }
            "telegram" -> {
                require(credentials.secret.isNotBlank() && !credentials.secret.any { it.isWhitespace() } &&
                    !credentials.secret.contains('/') && !credentials.secret.contains('?') && !credentials.secret.contains('#')) {
                    "Токен Telegram имеет некорректный формат."
                }
                HttpRequestSpec(
                    method = "GET",
                    url = "https://api.telegram.org/bot${credentials.secret}/getMe",
                    headers = mapOf("Accept" to "application/json"),
                    body = null,
                    timeoutMs = 10_000
                )
            }
            else -> return@withContext "Ошибка: проверка для этого сервиса не поддерживается."
        }
        val response = HttpEngine().execute(request)
        if (!response.success || response.statusCode !in 200..299) {
            return@withContext "Ошибка: соединение не подтверждено (HTTP ${response.statusCode}). Проверьте endpoint, ключ и доступ."
        }
        if (id == "telegram") {
            val ok = try { JSONObject(response.body).optBoolean("ok", false) } catch (_: Exception) { false }
            if (!ok) return@withContext "Ошибка: Telegram не подтвердил токен."
        } else {
            try { JSONObject(response.body) } catch (_: Exception) {
                return@withContext "Ошибка: endpoint вернул не JSON-ответ."
            }
        }
        "Подключение успешно · HTTP ${response.statusCode}"
    } catch (e: Exception) {
        val message = e.message.orEmpty()
        if (message.startsWith("Укажите") || message.startsWith("Токен")) {
            "Ошибка: $message"
        } else {
            "Ошибка: соединение не установлено. Проверьте интернет, HTTPS endpoint и учётные данные."
        }
    }
}
