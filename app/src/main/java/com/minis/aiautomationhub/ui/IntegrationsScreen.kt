package com.minis.aiautomationhub.ui

import android.content.Context
import android.net.Uri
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.minis.aiautomationhub.ui.hubColors
import com.minis.aiautomationhub.script.ScriptRepository
import com.minis.aiautomationhub.ui.hubTypography
import com.minis.aiautomationhub.backend.BackendClient
import com.minis.aiautomationhub.backend.isCompatibleBackendHealth
import com.minis.aiautomationhub.backend.SecurePreferences
import com.minis.aiautomationhub.integration.IntegrationChecker
import com.minis.aiautomationhub.integration.XOAuthManager
import com.minis.aiautomationhub.integration.TikTokOAuthManager
import com.minis.aiautomationhub.integration.TikTokPublisher
import com.minis.aiautomationhub.script.AppSecrets
import com.minis.aiautomationhub.script.ModelGson
import com.minis.aiautomationhub.ui.IndexStatus
import com.minis.aiautomationhub.ui.RouteStep
import com.minis.aiautomationhub.ui.CommonIcons

/**
 * Экран «Интеграции».
 *
 * Статус интеграции определяется реальным состоянием:
 * - «настроено» — секрет/конфигурация присутствует в защищённом хранилище
 * - «не настроено» — требуется добавить секрет
 * - «ошибка» — проверка не удалась
 *
 * Интеграция НЕ показывается подключённой, если отсутствует
 * требуемый секрет или токен.
 */
@Composable
fun IntegrationsScreen(
    context: Context,
    onAddIntegration: () -> Unit = {},
    onOpenBrowser: () -> Unit = {},
) {
    val colors = hubColors()
    val typography = hubTypography()
    // Реальные проверки состояния
    val secure = SecurePreferences.getInstance(context)

    var backendUrl by remember { mutableStateOf(secure.getString("backend_base_url", "") ?: "") }
    var savedBackendUrl by remember { mutableStateOf(backendUrl.trim().trimEnd('/')) }
    var backendMessage by remember { mutableStateOf<String?>(null) }
    var checkingBackend by remember { mutableStateOf(false) }
    var backendState by remember {
        mutableStateOf(if (backendUrl.isBlank()) IntegrationChecker.State.NOT_CONFIGURED else IntegrationChecker.State.NOT_VERIFIED)
    }
    // PC-15: хранение состояний, а не мгновенных «есть/нет»
    val checker = remember { IntegrationChecker(AppSecretsStoreAdapter) }
    val repository = remember { ScriptRepository.getInstance(context) }
    val scope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences("ai_automation_hub_ai", Context.MODE_PRIVATE) }
    var aiSecretName by remember {
        mutableStateOf(prefs.getString("secret_name", "AI_API_KEY") ?: "AI_API_KEY")
    }
    var checkingTelegram by remember { mutableStateOf(false) }
    var checkingAi by remember { mutableStateOf(false) }
    var checkingX by remember { mutableStateOf(false) }
    var checkingTikTok by remember { mutableStateOf(false) }
    var xState by remember { mutableStateOf(if (AppSecrets.has("X_ACCESS_TOKEN") || AppSecrets.has("X_REFRESH_TOKEN")) IntegrationChecker.State.NOT_VERIFIED else IntegrationChecker.State.NOT_CONFIGURED) }
    var tikTokState by remember { mutableStateOf(if (AppSecrets.has("TIKTOK_ACCESS_TOKEN") || AppSecrets.has("TIKTOK_REFRESH_TOKEN")) IntegrationChecker.State.NOT_VERIFIED else IntegrationChecker.State.NOT_CONFIGURED) }
    var xDetail by remember { mutableStateOf("") }
    var tikTokDetail by remember { mutableStateOf("") }
    var integrationMessage by remember { mutableStateOf<String?>(null) }
    var xClientId by remember { mutableStateOf(secure.getString("x_oauth_client_id", "") ?: "") }
    var savedXClientId by remember { mutableStateOf(secure.getString("x_oauth_client_id", "") ?: "") }
    var xPostText by remember { mutableStateOf("") }
    var showXPublishConfirmation by remember { mutableStateOf(false) }
    var showXDisconnectConfirmation by remember { mutableStateOf(false) }
    var showTikTokDisconnectConfirmation by remember { mutableStateOf(false) }
    var xPublishing by remember { mutableStateOf(false) }
    var xPublishJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var startingTikTokOAuth by remember { mutableStateOf(false) }
    var tikTokOAuthMessage by remember { mutableStateOf<String?>(null) }
    var tikTokVideoUri by remember { mutableStateOf<Uri?>(null) }
    var tikTokVideoTitle by remember { mutableStateOf("") }
    var tikTokCreatorNickname by remember { mutableStateOf("") }
    var tikTokPrivacyOptions by remember { mutableStateOf(emptyList<String>()) }
    var selectedTikTokPrivacy by remember { mutableStateOf("") }
    var tikTokPrivacyMenuExpanded by remember { mutableStateOf(false) }
    var loadingTikTokCreator by remember { mutableStateOf(false) }
    var publishingTikTokVideo by remember { mutableStateOf(false) }
    var tikTokPublishJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var showTikTokPublishConfirmation by remember { mutableStateOf(false) }
    var tikTokPublishMessage by remember { mutableStateOf<String?>(null) }
    var tikTokAiGenerated by remember { mutableStateOf(false) }
    val videoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            tikTokVideoUri = uri
            tikTokPublishMessage = null
        }
    }
    var xPublishMessage by remember { mutableStateOf<String?>(null) }
    var telegramState by remember {
        mutableStateOf(
            if (AppSecrets.has("BOT_TOKEN")) IntegrationChecker.State.NOT_VERIFIED
            else IntegrationChecker.State.NOT_CONFIGURED
        )
    }
    var aiState by remember { mutableStateOf(if (AppSecrets.has(aiSecretName)) IntegrationChecker.State.NOT_VERIFIED else IntegrationChecker.State.NOT_CONFIGURED) }
    var telegramDetail by remember { mutableStateOf("") }
    var aiDetail by remember { mutableStateOf("") }
    var chatId by remember { mutableStateOf(AppSecrets.has("CHAT_ID")) }
    var telegramToken by remember { mutableStateOf(AppSecrets.has("BOT_TOKEN")) }
    val aiKey = AppSecrets.has(aiSecretName)
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                // Refresh persisted integration settings without discarding unsaved edits.
                if (backendUrl.trim().trimEnd('/') == savedBackendUrl) {
                    val refreshedBackendUrl = (secure.getString("backend_base_url", "") ?: "").trim().trimEnd('/')
                    if (refreshedBackendUrl != savedBackendUrl) {
                        backendUrl = refreshedBackendUrl
                        savedBackendUrl = refreshedBackendUrl
                        backendState = if (refreshedBackendUrl.isBlank()) {
                            IntegrationChecker.State.NOT_CONFIGURED
                        } else {
                            IntegrationChecker.State.NOT_VERIFIED
                        }
                        backendMessage = null
                    }
                }
                val persistedXClientId = secure.getString("x_oauth_client_id", "") ?: ""
                if (xClientId == savedXClientId) xClientId = persistedXClientId
                savedXClientId = persistedXClientId

                // Re-read the configured AI secret alias as well as secret presence.
                val refreshedAiSecretName =
                    prefs.getString("secret_name", "AI_API_KEY") ?: "AI_API_KEY"
                aiSecretName = refreshedAiSecretName
                // Reconcile presence and absence after returning from account/vault/settings.
                xState = if (AppSecrets.has("X_ACCESS_TOKEN") || AppSecrets.has("X_REFRESH_TOKEN")) {
                    xDetail = "OAuth-токен сохранён; проверьте подключение"
                    IntegrationChecker.State.NOT_VERIFIED
                } else {
                    xDetail = ""
                    IntegrationChecker.State.NOT_CONFIGURED
                }
                tikTokState = if (AppSecrets.has("TIKTOK_ACCESS_TOKEN") || AppSecrets.has("TIKTOK_REFRESH_TOKEN")) {
                    tikTokDetail = "OAuth-токен сохранён; проверьте подключение"
                    IntegrationChecker.State.NOT_VERIFIED
                } else {
                    tikTokDetail = ""
                    IntegrationChecker.State.NOT_CONFIGURED
                }
                telegramToken = AppSecrets.has("BOT_TOKEN")
                chatId = AppSecrets.has("CHAT_ID")
                telegramState = when {
                    !telegramToken -> IntegrationChecker.State.NOT_CONFIGURED
                    else -> IntegrationChecker.State.NOT_VERIFIED
                }
                aiState = if (AppSecrets.has(refreshedAiSecretName)) {
                    IntegrationChecker.State.NOT_VERIFIED
                } else {
                    IntegrationChecker.State.NOT_CONFIGURED
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val tikTokCallbackUri = backendUrl.trim().trimEnd('/').takeIf { it.startsWith("https://") }
        ?.plus("/oauth/tiktok/callback")

    fun telegramStatusText(): String = when (telegramState) {
        IntegrationChecker.State.NOT_CONFIGURED -> "нужен BOT_TOKEN"
        IntegrationChecker.State.NOT_VERIFIED -> if (chatId) "секрет сохранён, не проверено" else "нужен BOT_TOKEN и CHAT_ID"
        IntegrationChecker.State.CONNECTED -> if (chatId) "бот активен (getMe ok)" else "бот активен, нет CHAT_ID"
        IntegrationChecker.State.FAILED -> "ошибка: $telegramDetail"
    }


    Column(modifier = Modifier.fillMaxSize()) {
        // Статус-бар
        commonStatusBar()

        // Основное полотно
        commonSheet(scrollable = true) {
            commonMarginalia("ЛИСТ 014 · ИНТЕГРАЦИИ · HUB/07")

            commonMasthead(
                title = "Интеграции",
                subtitle = "АВТОРИЗАЦИЯ · СЕКРЕТЫ · ВЕБХУКИ"
            )

            Button(
                onClick = onOpenBrowser,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = HubSpacing.screenPadding, vertical = 12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = colors.plot, contentColor = colors.plotInverse),
                shape = HubShape.none
            ) {
                Text("ОТКРЫТЬ BROWSER MANAGER →", style = typography.monoMedium)
            }

            SectionHeader("Backend API · HTTPS")

            Text(
                "Адрес сервера синхронизации. Нужен собственный совместимый backend; пример api.example.com не является готовым сервером.",
                style = typography.bodySmall,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = HubSpacing.screenPadding, vertical = 8.dp)
            )
            TextField(
                value = backendUrl,
                onValueChange = {
                    backendUrl = it
                    backendState = if (it.isBlank()) IntegrationChecker.State.NOT_CONFIGURED else IntegrationChecker.State.NOT_VERIFIED
                    backendMessage = null
                },
                modifier = Modifier.fillMaxWidth().padding(horizontal = HubSpacing.screenPadding),
                singleLine = true,
                label = { Text("https://ваш-сервер.example") }
            )
            Button(
                onClick = {
                    try {
                        BackendClient.getInstance(context).setBaseUrl(backendUrl)
                        backendUrl = backendUrl.trim().trimEnd('/')
                        savedBackendUrl = backendUrl
                        backendState = IntegrationChecker.State.NOT_VERIFIED
                        backendMessage = "HTTPS-адрес сохранён; доступность сервера ещё не проверена"
                    } catch (_: IllegalArgumentException) {
                        backendMessage = "Укажите корректный HTTPS URL без логина, пароля, query и fragment"
                    } catch (_: IllegalStateException) {
                        backendMessage = "Не удалось безопасно сохранить адрес. Проверьте защищённое хранилище и повторите попытку."
                        backendState = IntegrationChecker.State.NOT_VERIFIED
                    } catch (_: Exception) {
                        backendMessage = "Не удалось сохранить адрес из-за внутренней ошибки. Проверьте настройки и повторите попытку."
                        backendState = IntegrationChecker.State.NOT_VERIFIED
                    }
                },
                modifier = Modifier.fillMaxWidth().padding(horizontal = HubSpacing.screenPadding, vertical = 8.dp),
                colors = ButtonDefaults.buttonColors(containerColor = colors.plot, contentColor = colors.plotInverse),
                shape = HubShape.none
            ) { Text("СОХРАНИТЬ BACKEND URL") }
            backendMessage?.let {
                Text(
                    it,
                    style = typography.monoSmall,
                    color = when {
                        it.startsWith("Ошибка") -> colors.error
                        it.startsWith("Backend доступен") -> colors.plot
                        else -> colors.onSurfaceVariant
                    },
                    modifier = Modifier.padding(horizontal = HubSpacing.screenPadding, vertical = 4.dp)
                )
            }

            // --- Сервисы (реальные статусы) ---
            SectionHeader("Сервисы")

            IntegrationRow(
                label = "Telegram Bot",
                value = telegramStatusText(),
                status = when (telegramState) { IntegrationChecker.State.CONNECTED -> IndexStatus.Ok; IntegrationChecker.State.FAILED -> IndexStatus.Error; else -> IndexStatus.Warn },
                icon = commonIcons.routeTg
            )
            Button(
                onClick = {
                    if (!checkingBackend) {
                        val testedUrl = backendUrl.trim().trimEnd('/')
                        if (testedUrl != savedBackendUrl || testedUrl.isBlank()) {
                            backendMessage = "Сначала сохраните текущий HTTPS URL."
                        } else {
                            checkingBackend = true
                            scope.launch {
                                try {
                                    val response = withContext(Dispatchers.IO) {
                                        BackendClient.getInstance(context).checkHealth()
                                    }
                                    val service = try {
                                        (ModelGson.gson.fromJson(response.body, Map::class.java)?.get("service") as? String)
                                    } catch (_: Exception) { null }
                                    val healthy = isCompatibleBackendHealth(response)
                                    if (backendUrl.trim().trimEnd('/') != testedUrl) {
                                        backendState = IntegrationChecker.State.NOT_VERIFIED
                                        backendMessage = "URL изменился во время проверки. Сохраните адрес и повторите."
                                    } else {
                                        backendState = if (healthy) IntegrationChecker.State.CONNECTED else IntegrationChecker.State.FAILED
                                        backendMessage = when {
                                            healthy -> "Backend и формат API совместимы с приложением"
                                            response.success && service == "ai-automation-hub-backend" ->
                                                "Worker отвечает, но контракт /health отличается от ожидаемого API приложения. Версия backend несовместима; проверьте серверный код и схему D1."
                                            else -> "Проверка не пройдена. Проверьте URL, Worker и D1-конфигурацию."
                                        }
                                    }
                                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                                    throw cancelled
                                } catch (_: Exception) {
                                    backendState = IntegrationChecker.State.FAILED
                                    backendMessage = "Проверка не пройдена. Проверьте URL, Worker и подключение."
                                } finally {
                                    checkingBackend = false
                                }
                            }
                        }
                    }
                },
                enabled = !checkingBackend && backendUrl.trim().trimEnd('/') == savedBackendUrl && savedBackendUrl.isNotBlank(),
                modifier = Modifier.fillMaxWidth().padding(horizontal = HubSpacing.screenPadding, vertical = 6.dp),
                colors = ButtonDefaults.buttonColors(containerColor = colors.surface, contentColor = colors.onSurface),
                shape = HubShape.none
            ) { Text(if (checkingBackend) "ПРОВЕРКА BACKEND…" else "ПРОВЕРИТЬ BACKEND") }
            IntegrationRow(
                label = "HTTP API",
                value = when (backendState) {
                    IntegrationChecker.State.NOT_CONFIGURED -> "HTTPS URL не задан"
                    IntegrationChecker.State.NOT_VERIFIED -> "URL задан, соединение не проверено"
                    IntegrationChecker.State.CONNECTED -> "health endpoint отвечает"
                    IntegrationChecker.State.FAILED -> "сервер недоступен или вернул неверный ответ"
                },
                status = when (backendState) {
                    IntegrationChecker.State.CONNECTED -> IndexStatus.Ok
                    IntegrationChecker.State.FAILED -> IndexStatus.Error
                    else -> IndexStatus.Warn
                },
                icon = commonIcons.routeApi
            )
            IntegrationRow(
                label = "AI Provider",
                value = when (aiState) {
                    IntegrationChecker.State.NOT_CONFIGURED -> "нужен AI_API_KEY"
                    IntegrationChecker.State.NOT_VERIFIED -> when {
                        aiDetail.isNotBlank() -> aiDetail
                        aiKey -> "не проверено"
                        else -> "нужен AI_API_KEY"
                    }
                    IntegrationChecker.State.CONNECTED -> "соединение проверено"
                    IntegrationChecker.State.FAILED -> "ошибка: $aiDetail"
                },
                status = when (aiState) { IntegrationChecker.State.CONNECTED -> IndexStatus.Ok; IntegrationChecker.State.FAILED -> IndexStatus.Error; else -> IndexStatus.Warn },
                icon = commonIcons.routeAi
            )
            IntegrationRow(
                label = "X / Twitter API",
                value = when (xState) {
                    IntegrationChecker.State.NOT_CONFIGURED -> "нужен X_ACCESS_TOKEN"
                    IntegrationChecker.State.NOT_VERIFIED -> "токен сохранён · не проверен"
                    IntegrationChecker.State.CONNECTED -> "пользовательский токен подтверждён"
                    IntegrationChecker.State.FAILED -> "ошибка: $xDetail"
                },
                status = when (xState) { IntegrationChecker.State.CONNECTED -> IndexStatus.Ok; IntegrationChecker.State.FAILED -> IndexStatus.Error; else -> IndexStatus.Warn },
                icon = commonIcons.routeApi
            )
            IntegrationRow(
                label = "TikTok API",
                value = when (tikTokState) {
                    IntegrationChecker.State.NOT_CONFIGURED -> "нужен TIKTOK_ACCESS_TOKEN"
                    IntegrationChecker.State.NOT_VERIFIED -> "токен сохранён · не проверен"
                    IntegrationChecker.State.CONNECTED -> "OAuth-токен подтверждён"
                    IntegrationChecker.State.FAILED -> "ошибка: $tikTokDetail"
                },
                status = when (tikTokState) { IntegrationChecker.State.CONNECTED -> IndexStatus.Ok; IntegrationChecker.State.FAILED -> IndexStatus.Error; else -> IndexStatus.Warn },
                icon = commonIcons.routeApi
            )
            IntegrationRow(
                label = "HTTP API / Webhook",
                value = "HTTP-шаги доступны; endpoint не проверялся",
                // This row describes a capability, not a connected external service.
                // Do not show a green/healthy state without a configured target and probe.
                status = IndexStatus.Warn,
                icon = commonIcons.routeApi
            )
            Text(
                "X: вход OAuth 2.0 с PKCE и публикация текста доступны после регистрации приложения в X Developer Portal. TikTok: официальный OAuth/OpenSDK и публикация видео требуют настроенного HTTPS backend, D1 и одобренных TikTok разрешений. Остальные интеграции подключаются через свои секреты или HTTP-шаги; наличие токена само по себе не означает, что публикация разрешена.",
                style = typography.bodySmall,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = HubSpacing.screenPadding, vertical = 8.dp)
            )

            val eventTriggerCount = repository.listEventTriggers().size
            IntegrationRow(
                label = "Событийные триггеры",
                value = if (eventTriggerCount > 0) "триггеров: $eventTriggerCount" else "не настроены",
                status = if (eventTriggerCount > 0) IndexStatus.Ok else IndexStatus.Warn,
                icon = commonIcons.routeCheck
            )

            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = HubSpacing.screenPadding, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        checkingTelegram = true
                        integrationMessage = null
                        scope.launch {
                            val result = withContext(Dispatchers.IO) { checker.checkTelegram() }
                            telegramState = result.state
                            telegramDetail = result.detail
                            checkingTelegram = false
                            integrationMessage = "Telegram: ${result.detail}"
                        }
                    },
                    enabled = !checkingTelegram,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = colors.plot, contentColor = colors.plotInverse)
                ) { Text(if (checkingTelegram) "ПРОВЕРКА…" else "ПРОВЕРИТЬ TELEGRAM") }
                Button(
                    onClick = {
                        checkingAi = true
                        integrationMessage = null
                        scope.launch {
                            val result = withContext(Dispatchers.IO) {
                                checker.checkAiEndpoint(
                                    prefs.getString("base_url", "") ?: "",
                                    prefs.getString("secret_name", "AI_API_KEY") ?: "AI_API_KEY"
                                )
                            }
                            aiState = result.state
                            aiDetail = result.detail
                            checkingAi = false
                            integrationMessage = "AI endpoint: ${result.detail}"
                        }
                    },
                    enabled = !checkingAi,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = colors.surfaceElevated, contentColor = colors.onSurface)
                ) { Text(if (checkingAi) "ПРОВЕРКА…" else "ПРОВЕРИТЬ AI") }
            }
            SectionHeader("X OAuth 2.0 · публикация текста")
            Text(
                "Для входа зарегистрируйте X OAuth 2.0 public/native app и укажите callback: ${XOAuthManager.REDIRECT_URI}. Нужны разрешения tweet.read, tweet.write, users.read и offline.access.",
                style = typography.bodySmall,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = HubSpacing.screenPadding, vertical = 6.dp)
            )
            TextField(
                value = xClientId,
                onValueChange = { xClientId = it; xPublishMessage = null },
                modifier = Modifier.fillMaxWidth().padding(horizontal = HubSpacing.screenPadding),
                singleLine = true,
                label = { Text("X OAuth Client ID") }
            )
            Button(
                onClick = {
                    try {
                        xPublishMessage = XOAuthManager.beginAuthorization(context, xClientId)
                        savedXClientId = secure.getString("x_oauth_client_id", "") ?: xClientId
                    } catch (_: Exception) {
                        xPublishMessage = "Не удалось начать OAuth X. Проверьте Client ID и настройки приложения."
                    }
                },
                modifier = Modifier.fillMaxWidth().padding(horizontal = HubSpacing.screenPadding, vertical = 8.dp),
                colors = ButtonDefaults.buttonColors(containerColor = colors.plot, contentColor = colors.plotInverse),
                shape = HubShape.none
            ) { Text("ВОЙТИ ЧЕРЕЗ X →") }
            TextField(
                value = xPostText,
                onValueChange = { xPostText = it; xPublishMessage = null },
                modifier = Modifier.fillMaxWidth().padding(horizontal = HubSpacing.screenPadding),
                label = { Text("Текст публикации (до 280 символов)") },
                minLines = 2
            )
            Button(
                onClick = { showXPublishConfirmation = true },
                enabled = AppSecrets.has("X_ACCESS_TOKEN") && xPostText.isNotBlank() &&
                    xPostText.codePointCount(0, xPostText.length) <= 280 && !xPublishing,
                modifier = Modifier.fillMaxWidth().padding(horizontal = HubSpacing.screenPadding, vertical = 8.dp),
                colors = ButtonDefaults.buttonColors(containerColor = colors.surfaceElevated, contentColor = colors.onSurface),
                shape = HubShape.none
            ) { Text(if (xPublishing) "ПУБЛИКАЦИЯ…" else "ОПУБЛИКОВАТЬ В X") }
            xPublishMessage?.let {
                Text(it, style = typography.monoSmall,
                    color = if (it.startsWith("Публикация создана")) colors.plot else colors.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = HubSpacing.screenPadding, vertical = 4.dp))
            }
            if (xPublishing) {
                TextButton(
                    onClick = {
                        xPublishMessage = "Отмена запрошена. Проверьте профиль X: если сервер уже принял запрос, запись могла быть опубликована."
                        xPublishJob?.cancel()
                    },
                    modifier = Modifier.padding(horizontal = HubSpacing.screenPadding),
                    enabled = xPublishJob?.isActive == true
                ) { Text("ОТМЕНИТЬ ПУБЛИКАЦИЮ") }
            }
            if (AppSecrets.has("X_ACCESS_TOKEN") || AppSecrets.has("X_REFRESH_TOKEN")) {
                TextButton(
                    onClick = { showXDisconnectConfirmation = true },
                    modifier = Modifier.padding(horizontal = HubSpacing.screenPadding),
                    enabled = !xPublishing
                ) { Text("УДАЛИТЬ ТОКЕНЫ X С ЭТОГО УСТРОЙСТВА") }
            }

            SectionHeader("TikTok OAuth · подключение")
            Text(
                if (tikTokCallbackUri == null) {
                    "Для входа нужен HTTPS backend и секреты TIKTOK_CLIENT_KEY / TIKTOK_CLIENT_SECRET в Worker."
                } else {
                    "Зарегистрируйте в TikTok Developer Portal этот HTTPS callback и задайте его как TIKTOK_REDIRECT_URI в Worker: $tikTokCallbackUri. Секрет TikTok хранится только на сервере."
                },
                style = typography.bodySmall,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = HubSpacing.screenPadding, vertical = 6.dp)
            )
            Button(
                onClick = {
                    startingTikTokOAuth = true
                    tikTokOAuthMessage = null
                    scope.launch {
                        try {
                            val config = withContext(Dispatchers.IO) {
                                TikTokOAuthManager.prepareAuthorization(context)
                            }
                            val activity = context as? android.app.Activity
                                ?: throw IllegalStateException("TikTok OpenSDK requires an Activity context.")
                            val launched = TikTokOAuthManager.authorize(activity, config)
                            if (!launched) {
                                TikTokOAuthManager.clearPending(context)
                                tikTokOAuthMessage = "Не удалось открыть TikTok. Установите приложение и проверьте регистрацию Client Key, redirect URI и подписи APK."
                            } else {
                                tikTokOAuthMessage = "Подтвердите доступ в TikTok. Вернитесь сюда после завершения."
                            }
                        } catch (cancelled: kotlinx.coroutines.CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            tikTokOAuthMessage = "Не удалось начать вход TikTok. Проверьте HTTPS backend, аккаунт Hub и секреты Worker."
                        } finally {
                            startingTikTokOAuth = false
                        }
                    }
                },
                enabled = !startingTikTokOAuth,
                modifier = Modifier.fillMaxWidth().padding(horizontal = HubSpacing.screenPadding, vertical = 8.dp),
                colors = ButtonDefaults.buttonColors(containerColor = colors.surfaceElevated, contentColor = colors.onSurface),
                shape = HubShape.none
            ) { Text(if (startingTikTokOAuth) "ПОДГОТОВКА…" else "ВОЙТИ ЧЕРЕЗ TIKTOK →") }
            tikTokOAuthMessage?.let {
                Text(it, style = typography.monoSmall, color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = HubSpacing.screenPadding, vertical = 4.dp))
            }

            Text(
                "Публикация видео · требуется разрешение video.publish. Неаудированные приложения могут публиковать только в приватном режиме.",
                style = typography.bodySmall,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = HubSpacing.screenPadding, vertical = 6.dp)
            )
            Button(
                onClick = { videoPicker.launch(arrayOf("video/mp4", "video/quicktime", "video/webm")) },
                enabled = AppSecrets.has("TIKTOK_ACCESS_TOKEN") && !publishingTikTokVideo,
                modifier = Modifier.fillMaxWidth().padding(horizontal = HubSpacing.screenPadding, vertical = 4.dp),
                colors = ButtonDefaults.buttonColors(containerColor = colors.surfaceElevated, contentColor = colors.onSurface),
                shape = HubShape.none
            ) { Text(if (tikTokVideoUri == null) "ВЫБРАТЬ ВИДЕО →" else "ВИДЕО ВЫБРАНО · ИЗМЕНИТЬ") }
            tikTokVideoUri?.let { uri ->
                Text(
                    uri.lastPathSegment?.take(100) ?: "Видео выбрано",
                    style = typography.monoSmall,
                    color = colors.plot,
                    modifier = Modifier.padding(horizontal = HubSpacing.screenPadding, vertical = 4.dp)
                )
            }
            TextField(
                value = tikTokVideoTitle,
                onValueChange = { tikTokVideoTitle = it; tikTokPublishMessage = null },
                modifier = Modifier.fillMaxWidth().padding(horizontal = HubSpacing.screenPadding, vertical = 4.dp),
                label = { Text("Подпись к видео") },
                minLines = 2
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = HubSpacing.screenPadding),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(checked = tikTokAiGenerated, onCheckedChange = { tikTokAiGenerated = it })
                Text("Видео создано ИИ (метка TikTok)", style = typography.bodySmall, color = colors.onSurfaceVariant)
            }
            Button(
                onClick = {
                    loadingTikTokCreator = true
                    tikTokPublishMessage = null
                    scope.launch {
                        try {
                            val creator = withContext(Dispatchers.IO) { TikTokPublisher.loadCreatorInfo(context) }
                            tikTokCreatorNickname = creator.nickname
                            tikTokPrivacyOptions = creator.privacyOptions
                            selectedTikTokPrivacy = when {
                                "SELF_ONLY" in creator.privacyOptions -> "SELF_ONLY"
                                creator.privacyOptions.isNotEmpty() -> creator.privacyOptions.first()
                                else -> ""
                            }
                            tikTokPublishMessage = if (creator.nickname.isNotBlank()) {
                                "Аккаунт: ${creator.nickname}. Выберите уровень приватности перед публикацией."
                            } else {
                                "Настройки автора загружены. Выберите уровень приватности."
                            }
                        } catch (cancelled: kotlinx.coroutines.CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            tikTokPublishMessage = "Не удалось загрузить настройки автора. Проверьте токен и разрешение video.publish."
                        } finally {
                            loadingTikTokCreator = false
                        }
                    }
                },
                enabled = AppSecrets.has("TIKTOK_ACCESS_TOKEN") && !loadingTikTokCreator && !publishingTikTokVideo,
                modifier = Modifier.fillMaxWidth().padding(horizontal = HubSpacing.screenPadding, vertical = 4.dp),
                colors = ButtonDefaults.buttonColors(containerColor = colors.surfaceElevated, contentColor = colors.onSurface),
                shape = HubShape.none
            ) { Text(if (loadingTikTokCreator) "ЗАГРУЗКА…" else "ЗАГРУЗИТЬ НАСТРОЙКИ АВТОРА") }
            if (tikTokPrivacyOptions.isNotEmpty()) {
                Box(modifier = Modifier.fillMaxWidth().padding(horizontal = HubSpacing.screenPadding)) {
                    Button(
                        onClick = { tikTokPrivacyMenuExpanded = true },
                        colors = ButtonDefaults.buttonColors(containerColor = colors.surfaceElevated, contentColor = colors.onSurface),
                        shape = HubShape.none
                    ) { Text("ПРИВАТНОСТЬ: ${selectedTikTokPrivacy.ifBlank { "ВЫБРАТЬ" }}") }
                    DropdownMenu(
                        expanded = tikTokPrivacyMenuExpanded,
                        onDismissRequest = { tikTokPrivacyMenuExpanded = false }
                    ) {
                        tikTokPrivacyOptions.forEach { option ->
                            DropdownMenuItem(
                                text = { Text(option) },
                                onClick = {
                                    selectedTikTokPrivacy = option
                                    tikTokPrivacyMenuExpanded = false
                                }
                            )
                        }
                    }
                }
            }
            Button(
                onClick = { showTikTokPublishConfirmation = true },
                enabled = AppSecrets.has("TIKTOK_ACCESS_TOKEN") && tikTokVideoUri != null &&
                    tikTokVideoTitle.isNotBlank() && selectedTikTokPrivacy in tikTokPrivacyOptions &&
                    !publishingTikTokVideo && !loadingTikTokCreator,
                modifier = Modifier.fillMaxWidth().padding(horizontal = HubSpacing.screenPadding, vertical = 8.dp),
                colors = ButtonDefaults.buttonColors(containerColor = colors.plot, contentColor = colors.plotInverse),
                shape = HubShape.none
            ) { Text(if (publishingTikTokVideo) "ЗАГРУЗКА В TIKTOK…" else "ОПУБЛИКОВАТЬ В TIKTOK") }
            tikTokPublishMessage?.let {
                Text(it, style = typography.monoSmall,
                    color = if (it.startsWith("Видео опубликовано")) colors.plot else colors.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = HubSpacing.screenPadding, vertical = 4.dp))
            }
            if (publishingTikTokVideo) {
                TextButton(
                    onClick = {
                        tikTokPublishMessage = "Отмена запрошена. Если TikTok уже принял публикацию, проверьте её состояние в TikTok."
                        tikTokPublishJob?.cancel()
                    },
                    modifier = Modifier.padding(horizontal = HubSpacing.screenPadding),
                    enabled = tikTokPublishJob?.isActive == true
                ) { Text("ОТМЕНИТЬ ЗАГРУЗКУ") }
            }
            if (AppSecrets.has("TIKTOK_ACCESS_TOKEN") || AppSecrets.has("TIKTOK_REFRESH_TOKEN")) {
                TextButton(
                    onClick = { showTikTokDisconnectConfirmation = true },
                    modifier = Modifier.padding(horizontal = HubSpacing.screenPadding),
                    enabled = !publishingTikTokVideo
                ) { Text("УДАЛИТЬ ТОКЕНЫ TIKTOK С ЭТОГО УСТРОЙСТВА") }
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = HubSpacing.screenPadding, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        checkingX = true
                        scope.launch {
                            try {
                                val result = withContext(Dispatchers.IO) {
                                    if (AppSecrets.has("X_REFRESH_TOKEN")) XOAuthManager.refreshIfNeeded(context)
                                    checker.checkX()
                                }
                                xState = result.state
                                xDetail = result.detail
                                integrationMessage = "X: ${result.detail}"
                            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                xState = IntegrationChecker.State.FAILED
                                xDetail = "Проверка не выполнена; проверьте сеть и OAuth-настройки"
                                integrationMessage = "X: проверка не выполнена; проверьте сеть и OAuth-настройки"
                            } finally {
                                checkingX = false
                            }
                        }
                    },
                    enabled = !checkingX,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = colors.surfaceElevated, contentColor = colors.onSurface)
                ) { Text(if (checkingX) "ПРОВЕРКА X…" else "ПРОВЕРИТЬ X") }
                Button(
                    onClick = {
                        checkingTikTok = true
                        scope.launch {
                            try {
                                val result = withContext(Dispatchers.IO) {
                                    if (AppSecrets.has("TIKTOK_REFRESH_TOKEN")) TikTokOAuthManager.refreshIfNeeded(context)
                                    checker.checkTikTok()
                                }
                                tikTokState = result.state
                                tikTokDetail = result.detail
                                integrationMessage = "TikTok: ${result.detail}"
                            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                tikTokState = IntegrationChecker.State.FAILED
                                tikTokDetail = "Проверка не выполнена; проверьте сеть и OAuth-настройки"
                                integrationMessage = "TikTok: проверка не выполнена; проверьте сеть и OAuth-настройки"
                            } finally {
                                checkingTikTok = false
                            }
                        }
                    },
                    enabled = !checkingTikTok,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = colors.surfaceElevated, contentColor = colors.onSurface)
                ) { Text(if (checkingTikTok) "ПРОВЕРКА TIKTOK…" else "ПРОВЕРИТЬ TIKTOK") }
            }
            integrationMessage?.let {
                Text(it, style = typography.monoSmall, color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = HubSpacing.screenPadding, vertical = 4.dp))
            }

            // --- Безопасность секретов ---
            SectionHeader("Безопасность")

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = HubSpacing.m, vertical = HubSpacing.s)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Хранилище секретов", style = typography.bodyLarge, color = colors.onSurface)
                    Text("AES-256", style = typography.monoSmall, color = colors.plot)
                }
                Text(
                    "Значения хранятся локально с использованием Android Keystore и AES-GCM. Секреты не синхронизируются в облако.",
                    style = typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp)
                )
                Button(
                    onClick = onAddIntegration,
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = colors.surfaceElevated, contentColor = colors.onSurface),
                    shape = HubShape.none
                ) {
                    Text("УПРАВЛЯТЬ СЕКРЕТАМИ →", style = typography.monoMedium)
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Button(
                onClick = onAddIntegration,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(HubComponent.ghostButtonHeight),
                colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent),
                shape = HubShape.none
            ) {
                Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    Spacer(modifier = Modifier.size(24.dp))
                    Text(text = "ДОБАВИТЬ УЧЁТНЫЕ ДАННЫЕ →", style = typography.monoMedium, color = colors.onSurface)
                }
            }
        }

    }
    if (showTikTokPublishConfirmation) {
        AlertDialog(
            onDismissRequest = { if (!publishingTikTokVideo) showTikTokPublishConfirmation = false },
            title = { Text("Опубликовать видео в TikTok?") },
            text = {
                Text(
                    "Подпись: ${tikTokVideoTitle.trim()}\nПриватность: $selectedTikTokPrivacy\nАккаунт: ${tikTokCreatorNickname.ifBlank { "TikTok" }}\n\nВидео будет передано TikTok для публикации."
                )
            },
            confirmButton = {
                TextButton(
                    enabled = !publishingTikTokVideo,
                    onClick = {
                        showTikTokPublishConfirmation = false
                        val uri = tikTokVideoUri ?: return@TextButton
                        publishingTikTokVideo = true
                        scope.launch {
                            val publishJob = kotlinx.coroutines.currentCoroutineContext()[kotlinx.coroutines.Job]
                            tikTokPublishJob = publishJob
                            tikTokPublishMessage = try {
                                withContext(Dispatchers.IO) {
                                    TikTokPublisher.publishVideo(
                                        context, uri, tikTokVideoTitle, selectedTikTokPrivacy, tikTokAiGenerated,
                                        isCancelled = { publishJob?.isActive == false }
                                    )
                                }
                            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                "Публикация TikTok не подтверждена. Проверьте разрешения и состояние в TikTok."
                            } finally {
                                tikTokPublishJob = null
                                publishingTikTokVideo = false
                            }
                        }
                    }
                ) { Text("Опубликовать") }
            },
            dismissButton = {
                TextButton(
                    enabled = !publishingTikTokVideo,
                    onClick = { showTikTokPublishConfirmation = false }
                ) { Text("Отмена") }
            }
        )
    }

    if (showXDisconnectConfirmation) {
        AlertDialog(
            onDismissRequest = { showXDisconnectConfirmation = false },
            title = { Text("Удалить подключение X?") },
            text = { Text("Токены X и срок действия будут удалены из защищённого хранилища этого устройства. Разрешение приложения в аккаунте X этим действием не отзывается. После удаления для публикации потребуется войти снова.") },
            confirmButton = {
                TextButton(onClick = {
                    try {
                        AppSecrets.delete("X_ACCESS_TOKEN")
                        AppSecrets.delete("X_REFRESH_TOKEN")
                        check(secure.removeSync("x_token_expires_at")) { "Failed to remove OAuth metadata: x_token_expires_at" }
                        check(secure.removeSync("x_oauth_state")) { "Failed to remove OAuth metadata: x_oauth_state" }
                        check(secure.removeSync("x_oauth_verifier")) { "Failed to remove OAuth metadata: x_oauth_verifier" }
                        if (AppSecrets.has("X_ACCESS_TOKEN") || AppSecrets.has("X_REFRESH_TOKEN")) {
                            throw IllegalStateException("X token remains in secret store")
                        }
                        xState = IntegrationChecker.State.NOT_CONFIGURED
                        xDetail = ""
                        xPublishMessage = "Локальные токены X удалены. Для полного отзыва доступа используйте настройки безопасности X."
                        showXDisconnectConfirmation = false
                    } catch (_: Exception) {
                        xState = IntegrationChecker.State.FAILED
                        xDetail = "Не удалось подтвердить удаление токенов. Проверьте защищённое хранилище."
                        xPublishMessage = xDetail
                    }
                }) { Text("Удалить токены") }
            },
            dismissButton = {
                TextButton(onClick = { showXDisconnectConfirmation = false }) { Text("Отмена") }
            }
        )
    }

    if (showTikTokDisconnectConfirmation) {
        AlertDialog(
            onDismissRequest = { showTikTokDisconnectConfirmation = false },
            title = { Text("Удалить подключение TikTok?") },
            text = { Text("Токены TikTok и данные OAuth будут удалены из защищённого хранилища этого устройства. Разрешение в аккаунте TikTok этим действием не отзывается. Выбранное видео и черновик подписи останутся на экране.") },
            confirmButton = {
                TextButton(onClick = {
                    try {
                        AppSecrets.delete("TIKTOK_ACCESS_TOKEN")
                        AppSecrets.delete("TIKTOK_REFRESH_TOKEN")
                        check(secure.removeSync("tiktok_token_expires_at")) { "Failed to remove OAuth metadata: tiktok_token_expires_at" }
                        check(secure.removeSync("tiktok_refresh_expires_at")) { "Failed to remove OAuth metadata: tiktok_refresh_expires_at" }
                        check(secure.removeSync("tiktok_open_id")) { "Failed to remove OAuth metadata: tiktok_open_id" }
                        check(secure.removeSync("tiktok_granted_scopes")) { "Failed to remove OAuth metadata: tiktok_granted_scopes" }
                        check(secure.removeSync("tiktok_oauth_state")) { "Failed to remove OAuth metadata: tiktok_oauth_state" }
                        check(secure.removeSync("tiktok_oauth_verifier")) { "Failed to remove OAuth metadata: tiktok_oauth_verifier" }
                        check(secure.removeSync("tiktok_oauth_redirect_uri")) { "Failed to remove OAuth metadata: tiktok_oauth_redirect_uri" }
                        if (AppSecrets.has("TIKTOK_ACCESS_TOKEN") || AppSecrets.has("TIKTOK_REFRESH_TOKEN")) {
                            throw IllegalStateException("TikTok token remains in secret store")
                        }
                        tikTokState = IntegrationChecker.State.NOT_CONFIGURED
                        tikTokDetail = ""
                        tikTokCreatorNickname = ""
                        tikTokPrivacyOptions = emptyList()
                        selectedTikTokPrivacy = ""
                        tikTokPublishMessage = "Локальные токены TikTok удалены. Для полного отзыва доступа используйте настройки TikTok."
                        showTikTokDisconnectConfirmation = false
                    } catch (_: Exception) {
                        tikTokState = IntegrationChecker.State.FAILED
                        tikTokDetail = "Не удалось подтвердить удаление токенов. Проверьте защищённое хранилище."
                        tikTokPublishMessage = tikTokDetail
                    }
                }) { Text("Удалить токены") }
            },
            dismissButton = {
                TextButton(onClick = { showTikTokDisconnectConfirmation = false }) { Text("Отмена") }
            }
        )
    }

    if (showXPublishConfirmation) {
        AlertDialog(
            onDismissRequest = { if (!xPublishing) showXPublishConfirmation = false },
            title = { Text("Опубликовать запись в X?") },
            text = { Text(xPostText.trim()) },
            confirmButton = {
                TextButton(
                    enabled = !xPublishing,
                    onClick = {
                        showXPublishConfirmation = false
                        xPublishing = true
                        scope.launch {
                            val publishJob = kotlinx.coroutines.currentCoroutineContext()[kotlinx.coroutines.Job]
                            xPublishJob = publishJob
                            xPublishMessage = try {
                                withContext(Dispatchers.IO) {
                                    XOAuthManager.publishText(
                                        context, xPostText, isCancelled = { publishJob?.isActive == false }
                                    )
                                }
                            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                "Публикация не подтверждена. Проверьте токен, разрешения и сеть."
                            } finally {
                                xPublishJob = null
                                xPublishing = false
                            }
                            if (xPublishMessage?.startsWith("Публикация создана") == true) xPostText = ""
                        }
                    }
                ) { Text("Опубликовать") }
            },
            dismissButton = {
                TextButton(
                    enabled = !xPublishing,
                    onClick = { showXPublishConfirmation = false }
                ) { Text("Отмена") }
            }
        )
    }
}

/** Заголовок секции. */
@Composable
private fun SectionHeader(title: String) {
    val colors = hubColors()
    val typography = hubTypography()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = HubSpacing.screenPadding, top = 20.dp, end = HubSpacing.screenPadding)
    ) {
        Text(
            text = title.uppercase(),
            style = typography.monoMedium,
            color = colors.plot,
            modifier = Modifier.padding(bottom = 6.dp)
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(colors.outlineVariant)
        )
    }
}

/** Строка интеграции с реальным статусом. */
@Composable
private fun IntegrationRow(
    label: String,
    value: String,
    status: IndexStatus,
    icon: ImageVector
) {
    val colors = hubColors()
    val typography = hubTypography()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = HubSpacing.screenPadding, top = 14.dp, end = HubSpacing.screenPadding, bottom = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
            Spacer(modifier = Modifier.size(24.dp))
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = label,
                style = typography.bodyLarge,
                color = colors.onSurface,
                modifier = Modifier.weight(1f)
            )
        }
        val stateColor = when (status) {
            IndexStatus.Ok -> colors.plot
            IndexStatus.Warn -> colors.warning
            IndexStatus.Error -> colors.error
        }
        Box(
            modifier = Modifier
                .size(7.dp)
                .background(stateColor, RoundedCornerShape(4.dp))
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = value,
            style = typography.monoSmall,
            color = stateColor
        )
    }
}

/**
 * PC-15: адаптер [AppSecrets] к интерфейсу [com.minis.aiautomationhub.script.SecretStore].
 * Значения секретов не извлекаются в вызывающий код — только через checker.
 */
private object AppSecretsStoreAdapter : com.minis.aiautomationhub.script.SecretStore {
    override fun get(name: String): String? = AppSecrets.get(name)
    override fun put(name: String, value: String) = AppSecrets.put(name, value)
    override fun delete(name: String) = AppSecrets.delete(name)
    override fun names(): List<String> = AppSecrets.names()
    override fun replaceAll(values: Map<String, String>) = AppSecrets.replaceAll(values)
}
