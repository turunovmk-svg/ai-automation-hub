package com.minis.aiautomationhub.ui

import android.content.Context
import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.minis.aiautomationhub.account.AccountApiException
import com.minis.aiautomationhub.account.AccountClient
import com.minis.aiautomationhub.account.SyncPayload
import com.minis.aiautomationhub.script.ScriptRepository
import com.minis.aiautomationhub.script.ScriptJsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Account screen with real HTTPS register/login/logout requests.
 * Sync stays explicitly unavailable until the local SQLite records have a tested
 * export/import and conflict-reconciliation path.
 */
private fun parseUtcTimestamp(value: String): Long? {
    val match = Regex("""^(\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2})(?:\\.(\\d{1,9}))?Z$""")
        .matchEntire(value) ?: return null
    val baseText = "${match.groupValues[1]}Z"
    val parser = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("UTC")
        isLenient = false
    }
    val position = ParsePosition(0)
    val base = parser.parse(baseText, position) ?: return null
    if (position.index != baseText.length) return null
    val fraction = match.groupValues[2]
    val millis = if (fraction.isEmpty()) 0 else fraction.padEnd(3, '0').take(3).toIntOrNull() ?: return null
    return base.time + millis
}

@Composable
fun AccountScreen(
    context: Context,
) {
    val colors = hubColors()
    val typography = hubTypography()
    val prefs = remember(context) {
        context.getSharedPreferences("ai_automation_hub_account", Context.MODE_PRIVATE)
    }
    val client = remember(context) { AccountClient(context) }
    val scope = rememberCoroutineScope()
    var serverUrl by remember { mutableStateOf(prefs.getString("server_url", "") ?: "") }
    var email by remember { mutableStateOf(prefs.getString("userEmail", "") ?: "") }
    var password by remember { mutableStateOf("") }
    var registerMode by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var signedInEmail by remember(serverUrl) {
        mutableStateOf(prefs.getString("userEmail", null)?.takeIf { client.canUseSession(serverUrl) })
    }
    var syncMessage by remember { mutableStateOf("Сценарии можно синхронизировать после входа и настройки backend.") }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Аккаунт и синхронизация", style = typography.headlineSmall, color = colors.onSurface)
        Text(
            "Аккаунт подключается только к явно указанному HTTPS-серверу. Без настроенного и развёрнутого backend облачные функции не работают.",
            style = typography.bodyMedium, color = colors.onSurfaceVariant
        )

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Адрес backend", style = typography.titleMedium, color = colors.onSurface)
                OutlinedTextField(
                    value = serverUrl,
                    onValueChange = { serverUrl = it; message = null },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("https://ваш-сервер.example") },
                    singleLine = true,
                    enabled = !busy
                )
                Text(
                    "Адрес сохраняется на устройстве. Разрешён только HTTPS; не указывайте токены или пароли в URL.",
                    style = typography.bodySmall, color = colors.onSurfaceVariant
                )
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it; message = null },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Email") },
                    singleLine = true,
                    enabled = !busy
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it; message = null },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Пароль (минимум 8 символов)") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    enabled = !busy
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        enabled = !busy && serverUrl.isNotBlank() && email.isNotBlank() && password.length >= 8,
                        onClick = {
                            prefs.edit().putString("server_url", serverUrl.trim().trimEnd('/')).apply()
                            busy = true
                            message = null
                            scope.launch {
                                val result = withContext(Dispatchers.IO) {
                                    try {
                                        if (registerMode) {
                                            val registeredEmail = client.register(serverUrl, email, password)
                                            "Регистрация прошла успешно для $registeredEmail. Теперь переключитесь на «Вход» и войдите."
                                        } else {
                                            val session = client.login(serverUrl, email, password)
                                            prefs.edit().putString("userEmail", session.user.email).apply()
                                            signedInEmail = session.user.email
                                            password = ""
                                            "Вход выполнен. Сессия сохранена в зашифрованном виде."
                                        }
                                    } catch (e: Exception) {
                                        e.message ?: "Не удалось выполнить запрос."
                                    }
                                }
                                message = result
                                busy = false
                            }
                        }
                    ) {
                        if (busy) CircularProgressIndicator()
                        else Text(if (registerMode) "Зарегистрироваться" else "Войти")
                    }
                    OutlinedButton(
                        enabled = !busy,
                        onClick = { registerMode = !registerMode; message = null }
                    ) { Text(if (registerMode) "Ко входу" else "Регистрация") }
                }
                if (busy) Text("Связываемся с сервером…", style = typography.bodySmall, color = colors.onSurfaceVariant)
                message?.let { Text(it, style = typography.bodyMedium, color = colors.onSurface) }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.Person, contentDescription = null, tint = colors.primary)
                    Text("Состояние аккаунта", style = typography.titleMedium, color = colors.onSurface)
                }
                Text(
                    signedInEmail?.let { "Вход выполнен: $it" }
                        ?: "Вход в текущем запуске не подтверждён. Сохранённый токен хранится зашифрованно в Android Keystore.",
                    style = typography.bodyMedium, color = colors.onSurfaceVariant
                )
                OutlinedButton(
                    enabled = !busy && client.canUseSession(serverUrl),
                    onClick = {
                        busy = true
                        scope.launch {
                            val result = withContext(Dispatchers.IO) {
                                try { client.logout(serverUrl); "Выход выполнен." }
                                catch (e: Exception) { e.message ?: "Ошибка выхода." }
                            }
                            signedInEmail = null
                            prefs.edit().remove("userEmail").apply()
                            message = result
                            busy = false
                        }
                    }
                ) { Text("Выйти из аккаунта") }
                HorizontalDivider()
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.CloudSync, contentDescription = null, tint = colors.primary)
                    Text("Синхронизация сценариев", style = typography.titleMedium, color = colors.onSurface)
                }
                Text(syncMessage, style = typography.bodyMedium, color = colors.onSurfaceVariant)
                OutlinedButton(
                    enabled = !busy && client.canUseSession(serverUrl),
                    onClick = {
                        busy = true
                        syncMessage = "Синхронизация выполняется…"
                        scope.launch {
                            val result = withContext(Dispatchers.IO) {
                                try {
                                    val repository = ScriptRepository.getInstance(context)
                                    val local = repository.getScriptsForSync()
                                    require(local.size <= 500) {
                                        "Сейчас за один проход поддерживается до 500 сценариев. Ваши локальные сценарии сохранены."
                                    }
                                    val push = client.pushSyncRecords(
                                        serverUrl,
                                        local.map { record ->
                                            SyncPayload(record.id, record.name, record.payload, record.version,
                                                record.updatedAtMillis, record.deleted)
                                        }
                                    )
                                    val remote = client.pullSyncRecords(serverUrl)
                                    var imported = 0
                                    var deleted = 0
                                    var skipped = 0
                                    val localById = local.associateBy { it.id }
                                    for (record in remote) {
                                        if (record.scenarioId.isBlank()) { skipped++; continue }
                                        val remoteTime = parseUtcTimestamp(record.updatedAt)
                                        if (remoteTime == null) { skipped++; continue }
                                        val localRecord = localById[record.scenarioId]
                                        val localTime = localRecord?.updatedAtMillis ?: Long.MIN_VALUE
                                        val localVersion = localRecord?.version ?: 0
                                        // Timestamps can collide at millisecond precision. Use the
                                        // monotonic record version as a deterministic tie-breaker.
                                        if (remoteTime < localTime ||
                                            (remoteTime == localTime && record.version <= localVersion)
                                        ) continue
                                        if (record.deleted) {
                                            if (repository.deleteSyncedScript(record.scenarioId, remoteTime)) deleted++
                                            continue
                                        }
                                        try {
                                            val script = ScriptJsonParser.parse(record.payload)
                                            if (script.id != record.scenarioId) {
                                                skipped++
                                                continue
                                            }
                                            if (repository.saveSyncedScript(script, remoteTime)) imported++ else skipped++
                                        } catch (_: Exception) {
                                            skipped++
                                        }
                                    }
                                    "Синхронизация завершена: отправлено ${push.accepted.size}, получено ${imported}, удалено ${deleted}, конфликтов/ошибок ${push.rejected.size + skipped}."
                                } catch (e: Exception) {
                                    "Синхронизация не выполнена: ${e.message ?: "проверьте подключение и сервер"}"
                                }
                            }
                            syncMessage = result
                            busy = false
                        }
                    }
                ) { Text(if (busy) "Синхронизация…" else "Синхронизировать сценарии") }
                Text(
                    "Передаются только определения сценариев. История запусков, локальные секреты, токены и расписания не выгружаются. Серверные удаления применяются только если их метка времени новее локальной.",
                    style = typography.bodySmall, color = colors.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}
