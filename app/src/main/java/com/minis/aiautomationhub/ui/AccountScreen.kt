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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Account screen with real HTTPS register/login/logout requests.
 * Sync stays explicitly unavailable until the local SQLite records have a tested
 * export/import and conflict-reconciliation path.
 */
@Composable
fun AccountScreen(
    context: Context,
    onLoginClick: () -> Unit = {},
    onSyncClick: () -> Unit = {},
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
    var signedInEmail by remember { mutableStateOf<String?>(null) }
    var syncMessage by remember { mutableStateOf("Синхронизация сценариев ещё не подключена.") }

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
                    enabled = !busy && client.isSignedInLocally() && serverUrl.startsWith("https://"),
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
                    enabled = false,
                    onClick = { onSyncClick() }
                ) { Text("Синхронизация — следующий этап") }
                Text(
                    "Синхронизацию пока не включаю: перед объединением данных нужно реализовать и протестировать сопоставление локальных сценариев с серверными записями, удалениями и конфликтами. Это защищает от потери локальных сценариев.",
                    style = typography.bodySmall, color = colors.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}
