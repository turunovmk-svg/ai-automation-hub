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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.minis.aiautomationhub.script.AppSecrets
import com.minis.aiautomationhub.script.ScriptRepository
import com.minis.aiautomationhub.script.ScriptSecretRequirements
import com.minis.aiautomationhub.script.SecretInventory
import com.minis.aiautomationhub.script.ModelGson
import com.minis.aiautomationhub.backend.BackendClient
import com.minis.aiautomationhub.backend.BackendResponse
import com.minis.aiautomationhub.backend.EncryptedVaultPayload
import com.minis.aiautomationhub.backend.VaultBundle
import com.minis.aiautomationhub.backend.VaultBundleCodec
import com.minis.aiautomationhub.backend.VaultCrypto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.minis.aiautomationhub.ui.hubColors
import com.minis.aiautomationhub.ui.hubTypography


private fun readVaultSettings(context: Context): Map<String, String> {
    val prefs = context.getSharedPreferences("ai_automation_hub_settings", Context.MODE_PRIVATE)
    val aiPrefs = context.getSharedPreferences("ai_automation_hub_ai", Context.MODE_PRIVATE)
    val secure = com.minis.aiautomationhub.backend.SecurePreferences.getInstance(context)
    return mapOf(
        "theme_mode" to (prefs.getString("theme_mode", "system") ?: "system"),
        "notifications_enabled" to prefs.getBoolean("notifications_enabled", true).toString(),
        "language" to (prefs.getString("language", "ru") ?: "ru"),
        "step_timeout_sec" to prefs.getInt("step_timeout_sec", 15).toString(),
        "background_enabled" to prefs.getBoolean("background_enabled", false).toString(),
        "experience_mode" to (prefs.getString("experience_mode", "simple") ?: "simple"),
        "ai_base_url" to (aiPrefs.getString("base_url", "") ?: ""),
        "ai_model" to (aiPrefs.getString("model", "") ?: ""),
        "ai_secret_name" to (aiPrefs.getString("secret_name", "AI_API_KEY") ?: "AI_API_KEY"),
        "backend_base_url" to (secure.getString("backend_base_url", "") ?: ""),
        "x_oauth_client_id" to (secure.getString("x_oauth_client_id", "") ?: ""),
        "x_token_expires_at" to (secure.getString("x_token_expires_at", "") ?: ""),
        "tiktok_token_expires_at" to (secure.getString("tiktok_token_expires_at", "") ?: ""),
        "tiktok_refresh_expires_at" to (secure.getString("tiktok_refresh_expires_at", "") ?: "")
    )
}

private fun applyVaultSettings(context: Context, settings: Map<String, String>) {
    val prefs = context.getSharedPreferences("ai_automation_hub_settings", Context.MODE_PRIVATE)
    val aiPrefs = context.getSharedPreferences("ai_automation_hub_ai", Context.MODE_PRIVATE)
    val secure = com.minis.aiautomationhub.backend.SecurePreferences.getInstance(context)
    val saved = prefs.edit()
        .putString("theme_mode", settings.getValue("theme_mode"))
        .putBoolean("notifications_enabled", settings.getValue("notifications_enabled").toBoolean())
        .putString("language", settings.getValue("language"))
        .putInt("step_timeout_sec", settings.getValue("step_timeout_sec").toInt())
        .putBoolean("background_enabled", settings.getValue("background_enabled").toBoolean())
        .putString("experience_mode", settings.getValue("experience_mode"))
        .commit()
    if (!saved) throw IllegalStateException("Settings could not be committed")
    val aiSaved = aiPrefs.edit()
        .putString("base_url", settings.getValue("ai_base_url"))
        .putString("model", settings.getValue("ai_model"))
        .putString("secret_name", settings.getValue("ai_secret_name"))
        .commit()
    if (!aiSaved) throw IllegalStateException("AI settings could not be committed")
    val backendUrl = settings.getValue("backend_base_url")
    val backendSaved = if (backendUrl.isBlank()) secure.removeSync("backend_base_url")
        else secure.putStringSync("backend_base_url", backendUrl)
    if (!backendSaved) throw IllegalStateException("Backend URL could not be committed")

    val secureMetadata = mapOf(
        "x_oauth_client_id" to settings.getValue("x_oauth_client_id"),
        "x_token_expires_at" to settings.getValue("x_token_expires_at"),
        "tiktok_token_expires_at" to settings.getValue("tiktok_token_expires_at"),
        "tiktok_refresh_expires_at" to settings.getValue("tiktok_refresh_expires_at")
    )
    secureMetadata.forEach { (key, value) ->
        val saved = if (value.isBlank()) secure.removeSync(key) else secure.putStringSync(key, value)
        if (!saved) throw IllegalStateException("OAuth metadata could not be committed")
    }
}

private fun buildVaultBundle(context: Context): VaultBundle? {
    if (AppSecrets.corruptedNames().isNotEmpty()) return null
    val secrets = linkedMapOf<String, String>()
    for (name in AppSecrets.names()) secrets[name] = AppSecrets.get(name) ?: return null
    val bundle = VaultBundle(
        secrets = secrets,
        settings = readVaultSettings(context)
    )
    return if (VaultBundleCodec.isValid(bundle)) bundle else null
}

private fun parseVaultState(response: BackendResponse): Pair<Int, EncryptedVaultPayload?>? {
    return try {
        val root = ModelGson.gson.fromJson(response.body, Map::class.java) ?: return null
        if (root["success"] != true || !root.containsKey("vault")) return null
        val raw = root["vault"] ?: return 0 to null
        val map = raw as? Map<*, *> ?: return null
        val versionLong = (map["version"] as? Number)?.toLong() ?: return null
        if (versionLong !in 1L..Int.MAX_VALUE.toLong()) return null
        val version = versionLong.toInt()
        val salt = map["salt"] as? String ?: return null
        val iv = map["iv"] as? String ?: return null
        val ciphertext = map["ciphertext"] as? String ?: return null
        val aadVersionLong = (map["aadVersion"] as? Number)?.toLong() ?: 0L // old Worker responses are legacy format
        if (aadVersionLong !in 0L..1L) return null
        version to EncryptedVaultPayload(version, salt, iv, ciphertext, aadVersionLong.toInt())
    } catch (_: Exception) { null }
}

/**
 * Экран «Секреты» — управление {{secret:NAME}} для шагов сценариев.
 *
 * Значения не отображаются и не логируются: показываются только имена.
 * Значения сохраняются через AndroidSecretStore (Keystore + AES-GCM) после инициализации приложения.
 */
@Composable
fun SecretsScreen(
    context: Context,
    onBack: () -> Unit = {},
    onSettingsRestored: () -> Unit = {},
) {
    val colors = hubColors()
    val typography = hubTypography()
    val scope = rememberCoroutineScope()
    val backend = remember { BackendClient.getInstance(context) }

    var namesVersion by remember { mutableStateOf(0) }
    val names = remember(namesVersion) { AppSecrets.names().sorted() }
    val corruptedNames = remember(namesVersion) { AppSecrets.corruptedNames() }
    val scripts = remember(namesVersion) { ScriptRepository.getInstance(context).getScripts() }
    val requiredSecretNames = remember(scripts) {
        scripts.flatMap { ScriptSecretRequirements.requiredNames(it) }.toSet()
    }
    val secretInventory = remember(namesVersion, requiredSecretNames) {
        SecretInventory.inspect(requiredSecretNames)
    }

    var newName by remember { mutableStateOf("") }
    var newValue by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    var vaultPassphrase by remember { mutableStateOf("") }
    var vaultBusy by remember { mutableStateOf(false) }
    var vaultMessage by remember { mutableStateOf<String?>(null) }
    var pendingVaultUploadVersion by remember { mutableStateOf<Int?>(null) }
    var pendingVaultRestore by remember { mutableStateOf<EncryptedVaultPayload?>(null) }
    var showVaultUploadConfirm by remember { mutableStateOf(false) }
    var showVaultRestoreConfirm by remember { mutableStateOf(false) }

    suspend fun fetchVaultState(): Pair<Int, EncryptedVaultPayload?>? {
        val response = withContext(Dispatchers.IO) { backend.fetchEncryptedVault() }
        if (!response.success) {
            vaultMessage = "Ошибка: не удалось получить зашифрованную копию. Проверь вход и сервер."
            return null
        }
        val parsed = parseVaultState(response)
        if (parsed == null) vaultMessage = "Ошибка: сервер вернул некорректные данные зашифрованной копии."
        return parsed
    }

    suspend fun uploadVaultForExpectedVersion(expectedVersion: Int) {
        vaultBusy = true
        val passphrase = vaultPassphrase.toCharArray()
        try {
            if (!backend.isAuthenticated()) { vaultMessage = "Ошибка: сначала войдите в аккаунт."; return }
            if (passphrase.size !in 12..256) { vaultMessage = "Ошибка: пароль хранилища должен содержать от 12 до 256 символов."; return }
            val remoteState = fetchVaultState() ?: return
            if (remoteState.first != expectedVersion) {
                vaultMessage = "Ошибка: облачная копия изменилась на другом устройстве. Обновите состояние и повторите."
                return
            }
            if (expectedVersion == Int.MAX_VALUE) { vaultMessage = "Ошибка: исчерпан диапазон версий зашифрованной копии."; return }
            val bundle = buildVaultBundle(context)
            if (bundle == null) {
                vaultMessage = "Ошибка: есть повреждённый секрет или слишком большой набор данных. Исправьте его перед резервным копированием."
                return
            }
            val plaintext = VaultBundleCodec.encode(bundle)
            val encrypted = withContext(Dispatchers.Default) { VaultCrypto.encrypt(plaintext, passphrase, expectedVersion + 1) }
            val response = withContext(Dispatchers.IO) { backend.saveEncryptedVault(encrypted) }
            vaultMessage = if (response.success) {
                "Зашифрованная копия сохранена. Passphrase не хранится — запомните её для восстановления."
            } else if (response.statusCode == 409) {
                "Ошибка: конфликт версии облачной копии. Получите её заново и подтвердите перезапись."
            } else "Ошибка: не удалось сохранить зашифрованную копию. Проверьте соединение и сервер."
        } catch (_: Exception) {
            vaultMessage = "Ошибка: резервную копию не удалось зашифровать или сохранить. Открытые секреты серверу не передаются."
        } finally {
            passphrase.fill(Char.MIN_VALUE)
            vaultPassphrase = ""
            vaultBusy = false
        }
    }

    suspend fun restoreVault(payload: EncryptedVaultPayload) {
        vaultBusy = true
        val passphrase = vaultPassphrase.toCharArray()
        try {
            if (passphrase.size !in 12..256) { vaultMessage = "Ошибка: введите пароль хранилища длиной от 12 до 256 символов."; return }
            val plaintext = withContext(Dispatchers.Default) { VaultCrypto.decrypt(payload, passphrase) }
            val bundle = VaultBundleCodec.decode(plaintext)
            val previousSecrets = AppSecrets.names().mapNotNull { name -> AppSecrets.get(name)?.let { name to it } }.toMap()
            val previousSettings = readVaultSettings(context)
            try {
                withContext(Dispatchers.IO) {
                    // SecretStore implementations with atomic replacement avoid leaving a
                    // partially restored set if encryption or persistence fails mid-loop.
                    AppSecrets.replaceAll(bundle.secrets)
                    applyVaultSettings(context, bundle.settings)
                }
            } catch (restoreError: Exception) {
                // Best-effort rollback if device storage fails mid-restore.
                withContext(Dispatchers.IO) {
                    runCatching { AppSecrets.replaceAll(previousSecrets) }
                    runCatching { applyVaultSettings(context, previousSettings) }
                }
                throw restoreError
            }
            namesVersion++
            val reconciliationFailed = runCatching { onSettingsRestored() }.isFailure
            vaultMessage = if (reconciliationFailed) {
                "Копия восстановлена, но не все настройки интерфейса или расписания удалось применить. Перезапустите приложение и проверьте фоновые расписания."
            } else {
                "Зашифрованная копия восстановлена на этом устройстве."
            }
        } catch (_: Exception) {
            namesVersion++
            // Do not reconcile theme or scheduled jobs when restore failed or was rolled back.
            vaultMessage = "Ошибка: не удалось расшифровать или проверить копию. Проверьте passphrase и целостность данных; если ошибка возникла при записи в хранилище, проверьте локальные секреты."
        } finally {
            passphrase.fill(Char.MIN_VALUE)
            vaultPassphrase = ""
            vaultBusy = false
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {

        // Основное полотно
        commonSheet(scrollable = true) {
            commonMarginalia("ЛИСТ 014 · СЕКРЕТЫ · HUB/07")

            commonMasthead(
                title = "Секреты",
                subtitle = "ЗНАЧЕНИЯ НЕ ОТОБРАЖАЮТСЯ И НЕ ЛОГИРУЮТСЯ"
            )

            // TASK H: предупреждение о повреждённых секретах
            if (corruptedNames.isNotEmpty()) {
                Text(
                    text = "⚠ Секреты не читаются: ${corruptedNames.joinToString(", ")}. " +
                        "Замените их значениями выше — старые не восстановить.",
                    style = typography.monoSmall,
                    color = colors.error,
                    modifier = Modifier
                        .padding(start = HubSpacing.screenPadding, top = 12.dp, end = HubSpacing.screenPadding)
                )
            }

            // PC-16: честное предупреждение о модели хранения (Keystore-backed)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = HubSpacing.screenPadding, top = 12.dp, end = HubSpacing.screenPadding)
                    .background(colors.surfaceElevated, RoundedCornerShape(2.dp))
                    .padding(12.dp)
            ) {
                Text(
                    text = "⚠ Секреты хранятся в зашифрованном виде (Keystore устройства) " +
                        "и НЕ входят в резервные копии Android.",
                    style = typography.monoSmall,
                    color = colors.onSurface
                )
                Text(
                    text = "Удаление данных приложения или переустановка = необходимость " +
                        "заново добавить токены, если вы не сохранили зашифрованную копию ниже. " +
                        "Открытый экспорт секретов в файл отключён.",
                    style = typography.monoSmall,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }


            Column(
                modifier = Modifier.fillMaxWidth()
                    .padding(start = HubSpacing.screenPadding, top = 18.dp, end = HubSpacing.screenPadding)
                    .background(colors.surfaceElevated, RoundedCornerShape(2.dp)).padding(12.dp)
            ) {
                Text("ЗАШИФРОВАННАЯ КОПИЯ МЕЖДУ УСТРОЙСТВАМИ", style = typography.monoMedium, color = colors.plot)
                Text(
                    "Секреты и настройки темы, уведомлений, языка, таймаута и фонового режима шифруются на устройстве. Сервер хранит только шифротекст. Используйте отдельную фразу от 12 до 256 символов, не пароль аккаунта. Если забудете фразу, восстановить копию нельзя.",
                    style = typography.bodySmall, color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp, bottom = 10.dp)
                )
                TextField(
                    value = vaultPassphrase, onValueChange = { vaultPassphrase = it.take(256) },
                    label = { Text("Пароль зашифрованной копии") },
                    visualTransformation = PasswordVisualTransformation(), singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = {
                        scope.launch {
                            vaultBusy = true
                            val state = try { fetchVaultState() } catch (_: Exception) {
                                vaultMessage = "Ошибка: сервер зашифрованной копии недоступен."; null
                            } finally { vaultBusy = false }
                            if (state != null) {
                                if (state.second == null) uploadVaultForExpectedVersion(0)
                                else { pendingVaultUploadVersion = state.first; showVaultUploadConfirm = true }
                            } else {
                                vaultPassphrase = ""
                            }
                        }
                    },
                    enabled = !vaultBusy && backend.isAuthenticated(),
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = colors.plot, contentColor = colors.plotInverse),
                    shape = HubShape.none
                ) { Text(if (vaultBusy) "ОБРАБОТКА…" else "СОХРАНИТЬ ЗАШИФРОВАННУЮ КОПИЮ") }
                Button(
                    onClick = {
                        scope.launch {
                            vaultBusy = true
                            val state = try { fetchVaultState() } catch (_: Exception) {
                                vaultMessage = "Ошибка: сервер зашифрованной копии недоступен."; null
                            } finally { vaultBusy = false }
                            if (state == null) { vaultPassphrase = ""; return@launch }
                            if (state.second == null) {
                                vaultMessage = "Облачной копии ещё нет. Сначала сохраните её с другого устройства."
                                vaultPassphrase = ""
                            } else { pendingVaultRestore = state.second; showVaultRestoreConfirm = true }
                        }
                    },
                    enabled = !vaultBusy && backend.isAuthenticated(),
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = colors.surface, contentColor = colors.onSurface),
                    shape = HubShape.none
                ) { Text("ВОССТАНОВИТЬ НА ЭТОМ УСТРОЙСТВЕ") }
                vaultMessage?.let { msg ->
                    Text(msg, style = typography.monoSmall,
                        color = if (msg.startsWith("Ошибка")) colors.error else colors.plot,
                        modifier = Modifier.padding(top = 8.dp))
                }
            }

            // Форма добавления
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = HubSpacing.screenPadding, top = 20.dp, end = HubSpacing.screenPadding)
            ) {
                Text(
                    text = "Добавить секрет",
                    style = typography.titleLarge,
                    color = colors.onSurface,
                    modifier = Modifier.padding(bottom = 10.dp)
                )
                TextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text("Имя (напр. BOT_TOKEN)", style = typography.monoSmall, color = colors.onSurfaceVariant) },
                    colors = androidx.compose.material3.TextFieldDefaults.textFieldColors(
                        containerColor = colors.surfaceElevated,
                        focusedIndicatorColor = colors.plot,
                        unfocusedIndicatorColor = colors.outlineVariant
                    ),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                )
                TextField(
                    value = newValue,
                    onValueChange = { newValue = it },
                    label = { Text("Значение", style = typography.monoSmall, color = colors.onSurfaceVariant) },
                    visualTransformation = PasswordVisualTransformation(),
                    colors = androidx.compose.material3.TextFieldDefaults.textFieldColors(
                        containerColor = colors.surfaceElevated,
                        focusedIndicatorColor = colors.plot,
                        unfocusedIndicatorColor = colors.outlineVariant
                    ),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)
                )
                Button(
                    onClick = {
                        val name = newName.trim()
                        if (name.isEmpty() || newValue.isEmpty()) {
                            message = "Имя и значение обязательны"
                        } else if (!name.matches(Regex("[A-Za-z_][A-Za-z0-9_]*"))) {
                            message = "Имя: латиница, цифры, _, начинается с буквы"
                        } else {
                            try {
                                AppSecrets.put(name, newValue)
                                newName = ""
                                newValue = ""
                                namesVersion++
                                message = "Секрет сохранён"
                            } catch (_: Exception) {
                                // Keystore/crypto/persistence failures must stay in the UI;
                                // do not crash the Compose screen or claim the secret was saved.
                                message = "Не удалось сохранить секрет. Проверьте защищённое хранилище и повторите попытку"
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(HubComponent.buttonHeight),
                    colors = ButtonDefaults.buttonColors(containerColor = colors.plot, contentColor = colors.plotInverse),
                    shape = HubShape.none
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, tint = colors.plotInverse)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("СОХРАНИТЬ СЕКРЕТ", style = typography.monoMedium, color = colors.plotInverse)
                }

                message?.let { msg ->
                    Text(
                        text = msg,
                        style = typography.monoSmall,
                        color = if (msg.contains("сохранён")) colors.plot else colors.error,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
            }

            if (secretInventory.missingNames.isNotEmpty() ||
                secretInventory.corruptedNames.any(requiredSecretNames::contains) ||
                secretInventory.unusedNames.isNotEmpty()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = HubSpacing.screenPadding,
                            top = 16.dp,
                            end = HubSpacing.screenPadding
                        )
                ) {
                    Text(
                        text = "Инвентаризация секретов",
                        style = typography.titleMedium,
                        color = colors.onSurface
                    )
                    if (secretInventory.missingNames.isNotEmpty()) {
                        Text(
                            text = "Отсутствуют у сценариев: ${secretInventory.missingNames.sorted().joinToString(", ")}",
                            style = typography.monoSmall,
                            color = colors.error,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }
                    val requiredCorrupted = secretInventory.corruptedNames.intersect(requiredSecretNames).sorted()
                    if (requiredCorrupted.isNotEmpty()) {
                        Text(
                            text = "Повреждены и нужны сценариям: ${requiredCorrupted.joinToString(", ")}",
                            style = typography.monoSmall,
                            color = colors.error,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }
                    if (secretInventory.unusedNames.isNotEmpty()) {
                        Text(
                            text = "Не используются сохранёнными сценариями: ${secretInventory.unusedNames.sorted().joinToString(", ")}",
                            style = typography.monoSmall,
                            color = colors.onSurfaceVariant,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }
                }
            }

            // Список секретов
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = HubSpacing.screenPadding, top = 24.dp, end = HubSpacing.screenPadding)
            ) {
                Text(
                    text = "Сохранённые секреты (${names.size})",
                    style = typography.titleLarge,
                    color = colors.onSurface,
                    modifier = Modifier.padding(bottom = 10.dp)
                )
                if (names.isEmpty()) {
                    Text(
                        text = "Секретов нет. Добавьте выше для использования в шагах: {{secret:ИМЯ}}",
                        style = typography.monoSmall,
                        color = colors.onSurfaceVariant
                    )
                }
                names.forEach { name ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .background(colors.plot, RoundedCornerShape(0.dp))
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = name,
                                style = typography.monoMedium,
                                color = colors.onSurface
                            )
                            if (name in corruptedNames) {
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "ПОВРЕЖДЁН — пересоздайте",
                                    style = typography.monoSmall,
                                    color = colors.error
                                )
                            }
                        }
                        IconButton(onClick = {
                            try {
                                AppSecrets.delete(name)
                                namesVersion++
                                message = "Секрет удалён"
                            } catch (_: Exception) {
                                // A Keystore or persistence failure must not crash the screen
                                // or report deletion when the secret may still exist.
                                message = "Не удалось удалить секрет. Проверьте защищённое хранилище и повторите попытку"
                            }
                        }) {
                            Icon(Icons.Filled.Delete, contentDescription = "Удалить", tint = colors.error)
                        }
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(colors.outlineVariant)
                    )
                }
            }
        }

    }

    if (showVaultUploadConfirm) {
        AlertDialog(
            onDismissRequest = { showVaultUploadConfirm = false; vaultPassphrase = "" },
            title = { Text("Заменить облачную копию?") },
            text = { Text("Зашифрованная копия будет заменена снимком секретов, настроек и конфигурации провайдеров этого устройства. Passphrase не хранится в приложении: запишите её в надёжном месте, иначе восстановить копию будет невозможно.") },
            confirmButton = { TextButton(onClick = {
                val expected = pendingVaultUploadVersion
                showVaultUploadConfirm = false
                if (expected != null) scope.launch { uploadVaultForExpectedVersion(expected) }
            }) { Text("ЗАМЕНИТЬ") } },
            dismissButton = { TextButton(onClick = { showVaultUploadConfirm = false; vaultPassphrase = "" }) { Text("Отмена") } }
        )
    }
    if (showVaultRestoreConfirm && pendingVaultRestore != null) {
        AlertDialog(
            onDismissRequest = { showVaultRestoreConfirm = false; vaultPassphrase = "" },
            title = { Text("Перезаписать локальные данные?") },
            text = { Text("Секреты, базовые настройки, AI endpoint/model и HTTPS URL backend на этом устройстве будут заменены содержимым копии. Токен входа не переносится — на этом устройстве потребуется войти отдельно.") },
            confirmButton = { TextButton(onClick = {
                val payload = pendingVaultRestore
                showVaultRestoreConfirm = false
                pendingVaultRestore = null
                if (payload != null) scope.launch { restoreVault(payload) }
            }) { Text("ВОССТАНОВИТЬ") } },
            dismissButton = { TextButton(onClick = { showVaultRestoreConfirm = false; vaultPassphrase = "" }) { Text("Отмена") } }
        )
    }

}