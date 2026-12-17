@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi::class)
package com.minis.aiautomationhub.ui



import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.filled.GridView
import androidx.compose.ui.graphics.vector.ImageVector

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextButton
import androidx.compose.ui.text.input.PasswordVisualTransformation
import com.minis.aiautomationhub.script.ScriptDefinition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.minis.aiautomationhub.script.ScriptRepository
import com.minis.aiautomationhub.script.ScriptStatus
import com.minis.aiautomationhub.ui.HubSpacing
import com.minis.aiautomationhub.ui.IndexStatus

@Composable
fun AccountScreen(
    context: Context,
    onLogin: () -> Unit = {},
    onContinueLocal: () -> Unit = {},
    onClearCache: () -> Boolean = { false },
    onOpenSettings: () -> Unit = {},
    onOpenSecrets: () -> Unit = {},
) {
    val colors = hubColors()
    val typography = hubTypography()
    val repository = ScriptRepository.getInstance(context)
    val scope = rememberCoroutineScope()

    val scripts by remember { mutableStateOf(repository.getScripts()) }
    var isAuthenticated by remember { mutableStateOf(repository.isBackendAuthenticated()) }

    // Состояние входа
    var loginUsername by remember { mutableStateOf("") }
    var loginPassword by remember { mutableStateOf("") }
    var isLoggingIn by remember { mutableStateOf(false) }
    var isRegisterMode by remember { mutableStateOf(false) }
    var loginMessage by remember { mutableStateOf<String?>(null) }

    // Состояние синхронизации
    var isSyncing by remember { mutableStateOf(false) }
    var syncMessage by remember { mutableStateOf<String?>(null) }
    var conflictRemoteScript by remember { mutableStateOf<ScriptDefinition?>(null) }
    var conflictLocalScript by remember { mutableStateOf<ScriptDefinition?>(null) }
    var showConflictDialog by remember { mutableStateOf(false) }
    var showClearHistoryConfirm by remember { mutableStateOf(false) }
    var historyMessage by remember { mutableStateOf<String?>(null) }

    // Keep the account badge and available actions in sync when returning from
    // another screen or after an external auth flow changes the stored session.
    val lifecycleOwner = androidx.compose.ui.platform.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, repository) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                isAuthenticated = repository.isBackendAuthenticated()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Статус-бар
        commonStatusBar()

        // Основное полотно
        commonSheet(scrollable = true) {
            commonMarginalia("ЛИСТ 014 · АККАУНТ · HUB/07")

            commonMasthead(
                title = "Аккаунт",
                subtitle = "ВХОД · СИНХРОНИЗАЦИЯ · ВЫХОД"
            )

            // Сессия
            commonIndexBlock(
                title = "Сессия",
                linkLabel = "",
                scripts = listOf(
                    scriptRow("01", "Пользователь", if (isAuthenticated) "авторизован" else "не авторизован · локальный режим", if (isAuthenticated) IndexStatus.Ok else IndexStatus.Warn, commonIcons.theme, active = false),
                    scriptRow("02", "Синхронизация", if (isAuthenticated) "аккаунт подключён" else "нужен вход", if (isAuthenticated) IndexStatus.Ok else IndexStatus.Warn, commonIcons.sync, active = false),
                    scriptRow(
                        "03", "Backend API",
                        if (repository.isBackendConfigured()) "HTTPS endpoint настроен" else "не настроен · локально",
                        if (repository.isBackendConfigured()) IndexStatus.Ok else IndexStatus.Warn,
                        commonIcons.routeApi, active = true
                    ),
                ),
                onScriptClick = { onOpenSettings() }
            )

            // Поля входа
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = HubSpacing.screenPadding, top = 20.dp, end = HubSpacing.screenPadding)
            ) {
                Text(
                    text = if (isRegisterMode) "Создать аккаунт" else "Вход в аккаунт",
                    style = typography.titleLarge,
                    color = colors.onSurface,
                    modifier = Modifier.padding(bottom = 12.dp)
                )
                TextField(
                    value = loginUsername,
                    onValueChange = { loginUsername = it },
                    label = { Text(text = "Логин", style = typography.monoSmall, color = colors.onSurfaceVariant) },
                    colors = androidx.compose.material3.TextFieldDefaults.textFieldColors(
                        containerColor = colors.surfaceElevated,
                        focusedIndicatorColor = colors.plot,
                        unfocusedIndicatorColor = colors.outlineVariant
                    ),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                )
                TextField(
                    value = loginPassword,
                    onValueChange = { loginPassword = it },
                    label = { Text(text = "Пароль", style = typography.monoSmall, color = colors.onSurfaceVariant) },
                    visualTransformation = PasswordVisualTransformation(),
                    colors = androidx.compose.material3.TextFieldDefaults.textFieldColors(
                        containerColor = colors.surfaceElevated,
                        focusedIndicatorColor = colors.plot,
                        unfocusedIndicatorColor = colors.outlineVariant
                    ),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp)
                )
                loginMessage?.let { msg ->
                    Text(
                        text = msg,
                        style = typography.monoSmall,
                        color = if (msg.startsWith("Ошибка") || msg.startsWith("Не")) colors.error else colors.plot,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                }
                Button(
                    onClick = {
                        if (loginUsername.isBlank() || loginPassword.isBlank()) {
                            loginMessage = "Введите логин и пароль"
                        } else if (isRegisterMode &&
                            (!Regex("^[A-Za-z0-9_.-]{3,64}$").matches(loginUsername.trim()) || loginPassword.length < 12)
                        ) {
                            loginMessage = "Для регистрации: логин 3–64 символа, пароль не короче 12 символов"
                        } else {
                            isLoggingIn = true
                            loginMessage = null
                            scope.launch {
                                try {
                                    val response = withContext(Dispatchers.IO) {
                                        if (isRegisterMode) repository.registerWithBackend(loginUsername.trim(), loginPassword)
                                        else repository.loginToBackend(loginUsername.trim(), loginPassword)
                                    }
                                    if (response.success) {
                                        isAuthenticated = true
                                        loginMessage = if (isRegisterMode) "Аккаунт создан, вход выполнен" else "Вход выполнен успешно"
                                        loginPassword = ""
                                        onLogin()
                                    } else {
                                        loginMessage = when {
                                            isRegisterMode && response.statusCode == 401 ->
                                                "Ошибка регистрации: сервер требует авторизацию для создания аккаунта. Вероятно, Worker несовместим с API приложения; проверьте backend."
                                            isRegisterMode ->
                                                "Ошибка регистрации: ${response.error ?: response.statusCode}"
                                            else ->
                                                "Ошибка входа: ${response.error ?: response.statusCode}"
                                        }
                                    }
                                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                                    throw cancelled
                                } catch (e: Exception) {
                                    loginMessage = "Не удалось выполнить вход. Проверьте сеть и настройки сервера."
                                } finally {
                                    isLoggingIn = false
                                }
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(HubComponent.buttonHeight),
                    enabled = isLoggingIn.not(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.plot,
                        contentColor = colors.plotInverse
                    ),
                    shape = HubShape.none
                ) {
                    if (isLoggingIn) {
                        Text(text = if (isRegisterMode) "СОЗДАНИЕ…" else "ВХОД…", style = typography.monoMedium, color = colors.plotInverse)
                    } else {
                        Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                            androidx.compose.material3.Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = colors.plotInverse)
                            Text(text = if (isRegisterMode) "СОЗДАТЬ АККАУНТ" else "ВОЙТИ", style = typography.monoMedium, color = colors.plotInverse)
                        }
                    }
                }
                TextButton(
                    onClick = {
                        isRegisterMode = !isRegisterMode
                        loginMessage = null
                    },
                    enabled = !isLoggingIn,
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp)
                ) {
                    Text(
                        if (isRegisterMode) "Уже есть аккаунт? Войти" else "Нет аккаунта? Создать",
                        color = colors.plot
                    )
                }
            }

            accountEmptyState()

            Button(
                onClick = onContinueLocal,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(HubComponent.ghostButtonHeight)
                    .padding(top = 10.dp),
                colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                    containerColor = Color.Transparent
                ),
                shape = HubShape.none
            ) {
                Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    Text(text = "ПРОДОЛЖИТЬ ЛОКАЛЬНО →", style = typography.monoMedium, color = colors.onSurface)
                }
            }

            // Кнопка синхронизации
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = HubSpacing.screenPadding, top = 20.dp, end = HubSpacing.screenPadding)
            ) {
                syncMessage?.let { msg ->
                    Text(
                        text = msg,
                        style = typography.monoSmall,
                        color = if (msg.startsWith("Ошибка") || msg.startsWith("Не")) colors.error else colors.plot,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                }
                Button(
                    onClick = {
                        isSyncing = true
                        syncMessage = null
                        scope.launch {
                            try {
                                val response = withContext(Dispatchers.IO) {
                                    repository.syncWithBackend()
                                }
                                if (response.statusCode == 401) {
                                    isAuthenticated = false
                                    syncMessage = "Сессия истекла. Войдите снова; локальные сценарии сохранены."
                                } else {
                                    syncMessage = if (response.success) {
                                        "Синхронизация завершена"
                                    } else {
                                        val remote = response.conflictScript
                                        val local = remote?.let { repository.getScriptById(it.id) }
                                        if (response.statusCode == 409 && remote != null && local != null) {
                                            conflictRemoteScript = remote
                                            conflictLocalScript = local
                                            showConflictDialog = true
                                            "Конфликт сценария «${local.name}»: выбери, какую версию оставить"
                                        } else {
                                            "Ошибка синхронизации: ${response.error ?: response.statusCode}"
                                        }
                                    }
                                }
                            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                                throw cancelled
                            } catch (e: Exception) {
                                syncMessage = "Не удалось выполнить синхронизацию. Проверьте сеть и настройки сервера."
                            } finally {
                                isSyncing = false
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(HubComponent.ghostButtonHeight),
                    enabled = isSyncing.not() && isAuthenticated,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.Transparent
                    ),
                    shape = HubShape.none
                ) {
                    Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                        if (isSyncing) {
                            Text(text = "СИНХРОНИЗАЦИЯ…", style = typography.monoMedium, color = colors.onSurface)
                        } else {
                            androidx.compose.material3.Icon(Icons.Filled.Save, contentDescription = null, tint = colors.onSurface)
                            Text(text = "СИНХРОНИЗИРОВАТЬ С БЭКЕНДОМ →", style = typography.monoMedium, color = colors.onSurface)
                        }
                    }
                }
            }

            if (isAuthenticated) {
                Button(
                    onClick = {
                        repository.logoutFromBackend()
                        isAuthenticated = false
                        syncMessage = "Сессия завершена. Локальные сценарии сохранены."
                    },
                    modifier = Modifier.fillMaxWidth().padding(
                        start = HubSpacing.screenPadding, top = 12.dp,
                        end = HubSpacing.screenPadding, bottom = 8.dp
                    ),
                    colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent),
                    shape = HubShape.none
                ) {
                    Text("ВЫЙТИ ИЗ АККАУНТА", style = typography.monoMedium, color = colors.error)
                }
            }

            // Безопасность
            commonIndexBlock(
                title = "Безопасность",
                linkLabel = "",
                scripts = listOf(
                    scriptRow("04", "Хранилище секретов", "AES-GCM · KeyStore устройства", IndexStatus.Ok, commonIcons.routeCheck, active = true),
                    scriptRow("05", "Очистить историю выполнения", "удалить записи запусков · сценарии сохранятся", IndexStatus.Warn, commonIcons.trash, active = true),
                ),
                onScriptClick = { item ->
                    when (item.id) {
                        "04" -> onOpenSecrets()
                        "05" -> showClearHistoryConfirm = true
                    }
                }
            )
            historyMessage?.let { message ->
                Text(
                    text = message,
                    style = typography.monoSmall,
                    color = if (message.startsWith("Ошибка")) colors.error else colors.plot,
                    modifier = Modifier.padding(horizontal = HubSpacing.screenPadding, vertical = 8.dp)
                )
            }
            Button(
                onClick = onOpenSecrets,
                modifier = Modifier.fillMaxWidth().padding(
                    start = HubSpacing.screenPadding, top = 8.dp,
                    end = HubSpacing.screenPadding, bottom = 12.dp
                ),
                colors = ButtonDefaults.buttonColors(containerColor = colors.surfaceElevated, contentColor = colors.onSurface),
                shape = HubShape.none
            ) {
                Text("ЗАШИФРОВАННЫЙ ПЕРЕНОС НАСТРОЕК И КЛЮЧЕЙ →", style = typography.monoMedium)
            }
            Text(
                "Сценарии синхронизируются отдельно. Настройки и секреты переносятся в зашифрованном vault с отдельной фразой-паролем.",
                style = typography.bodySmall,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = HubSpacing.screenPadding, vertical = 4.dp)
            )
        }

        if (showConflictDialog && conflictRemoteScript != null && conflictLocalScript != null) {
            val remote = conflictRemoteScript!!
            val local = conflictLocalScript!!
            AlertDialog(
                onDismissRequest = { showConflictDialog = false },
                containerColor = colors.surface,
                title = { Text("Конфликт синхронизации", color = colors.onSurface, style = typography.titleLarge) },
                text = {
                    Text(
                        "Сценарий «${local.name}» изменён на двух устройствах. Обе копии существуют: локальная версия ${local.version}, серверная версия ${remote.version}. Выбери одну. Локальный выбор получит новую версию, чтобы безопасно заменить серверную копию.",
                        color = colors.onSurfaceVariant,
                        style = typography.bodyMedium
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        val maxVersion = maxOf(local.version, remote.version)
                        if (maxVersion == Int.MAX_VALUE) {
                            syncMessage = "Ошибка: исчерпан диапазон версий. Сохрани экспорт сценария перед созданием копии."
                        } else {
                            val resolved = local.copy(version = maxVersion + 1)
                            val saved = repository.saveScript(resolved, overwrite = true)
                            syncMessage = if (saved) {
                                "Локальная версия сохранена как версия ${resolved.version}. Нажми «Синхронизировать» ещё раз."
                            } else {
                                "Ошибка: не удалось сохранить локальную версию"
                            }
                            showConflictDialog = false
                            conflictRemoteScript = null
                            conflictLocalScript = null
                        }
                    }) { Text("ОСТАВИТЬ ЛОКАЛЬНУЮ", color = colors.plot) }
                },
                dismissButton = {
                    Column {
                        TextButton(onClick = {
                            val saved = repository.saveScript(remote, overwrite = true)
                            syncMessage = if (saved) {
                                "Серверная версия сохранена локально. Повтори синхронизацию."
                            } else {
                                "Ошибка: не удалось сохранить серверную версию"
                            }
                            showConflictDialog = false
                            conflictRemoteScript = null
                            conflictLocalScript = null
                        }) { Text("ОСТАВИТЬ СЕРВЕРНУЮ", color = colors.onSurface) }
                        TextButton(onClick = { showConflictDialog = false }) {
                            Text("ПОЗЖЕ", color = colors.onSurfaceVariant)
                        }
                    }
                }
            )
        }

        if (showClearHistoryConfirm) {
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { showClearHistoryConfirm = false },
                containerColor = colors.surface,
                title = {
                    Text("Очистить историю?", color = colors.onSurface, style = typography.titleLarge)
                },
                text = {
                    Text(
                        "Будут удалены только записи запусков. Сценарии, секреты и настройки останутся на устройстве.",
                        color = colors.onSurfaceVariant,
                        style = typography.bodyMedium
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        val cleared = runCatching { onClearCache() }.getOrDefault(false)
                        historyMessage = if (cleared) {
                            "История выполнения очищена. Сценарии и секреты сохранены."
                        } else {
                            "Ошибка: не удалось подтвердить очистку истории. Повторите попытку."
                        }
                        showClearHistoryConfirm = false
                    }) {
                        Text("ОЧИСТИТЬ", color = colors.error, style = typography.monoMedium)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showClearHistoryConfirm = false }) {
                        Text("ОТМЕНА", color = colors.onSurfaceVariant, style = typography.monoMedium)
                    }
                }
            )
        }

    }
}

// =============================================================================
// Вспомогательные компоненты для AccountScreen
// =============================================================================

@Composable
private fun accountEmptyState() {
    val colors = hubColors()
    val typography = hubTypography()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 20.dp, start = HubSpacing.screenPadding, end = HubSpacing.screenPadding)
    ) {
        androidx.compose.material3.Icon(
            imageVector = Icons.Filled.GridView,
            contentDescription = null,
            tint = colors.onSurfaceVariant,
            modifier = Modifier.size(26.dp)
        )
        androidx.compose.foundation.layout.Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = "Вход не выполнен",
            style = typography.headlineLarge.copy(
                fontSize = 14.sp,
                fontWeight = androidx.compose.ui.text.font.FontWeight.W600
            ),
            color = colors.onSurfaceVariant
        )
        androidx.compose.foundation.layout.Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "В локальном режиме все данные хранятся на устройстве. Синхронизация с сервером недоступна.",
            style = typography.monoSmall,
            color = colors.onSurfaceVariant,
            lineHeight = 1.6.sp
        )
    }
}

// =============================================================================
// Вспомогательные модели
// =============================================================================

private fun scriptRow(
    num: String,
    name: String,
    meta: String,
    status: IndexStatus,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    active: Boolean = false
): ScriptDefinition {
    return ScriptDefinition(
        id = num,
        name = name,
        steps = emptyList(),
        status = when (status) {
            IndexStatus.Ok -> ScriptStatus.RUNNING
            IndexStatus.Error -> ScriptStatus.FAILED
            IndexStatus.Warn -> ScriptStatus.QUEUED
            else -> ScriptStatus.QUEUED
        },
        version = 1,
        layout = null
    )
}
