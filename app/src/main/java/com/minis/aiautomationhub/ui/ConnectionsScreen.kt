package com.minis.aiautomationhub.ui

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.minis.aiautomationhub.mcp.McpClient
import com.minis.aiautomationhub.mcp.McpConnectionResult
import com.minis.aiautomationhub.mcp.McpConnectionState
import com.minis.aiautomationhub.mcp.McpServerConfig
import com.minis.aiautomationhub.mcp.McpTransportType
import com.minis.aiautomationhub.mcp.McpServerConfigRepository
import com.minis.aiautomationhub.mcp.McpConfigStoreResult
import com.minis.aiautomationhub.mcp.McpExtraHeadersResult
import com.minis.aiautomationhub.mcp.McpValidator
import com.minis.aiautomationhub.mcp.parseMcpExtraHeaders
import com.minis.aiautomationhub.ui.hubColors
import com.minis.aiautomationhub.ui.hubTypography

/**
 * Экран «Подключения» — управление MCP-серверами, API и авторизацией.
 *
 * Пользователь может:
 * - подключать/редактировать/удалять MCP-серверы (только HTTP-транспорт)
 * - вводить Bearer-токен (хранится в зашифрованном хранилище)
 * - тестировать подключение в реальном времени
 * - видеть состояние каждого подключения (отключён/подключение/подключён/ошибка/авторизация не пройдена)
 *
 * Значения секретов не отображаются и не логируются.
 */
@Composable
fun ConnectionsScreen(
    context: Context,
    mcpClient: McpClient,
    onTestConnection: suspend (McpServerConfig) -> McpConnectionResult = { config -> mcpClient.connect(config) },
) {
    val colors = hubColors()
    val typography = hubTypography()
    val scope = rememberCoroutineScope()

    var newServerName by remember { mutableStateOf("") }
    var newServerUrl by remember { mutableStateOf("") }
    var newBearerToken by remember { mutableStateOf("") }
    var newExtraHeaders by remember { mutableStateOf("") }
    var connectionRevision by remember { mutableStateOf(0) }
    val configRepository = remember(context) { McpServerConfigRepository.from(context) }
    var showAddDialog by remember { mutableStateOf(false) }
    var addingServer by remember { mutableStateOf(false) }
    var addError by remember { mutableStateOf<String?>(null) }
    var testingServerId by remember { mutableStateOf<String?>(null) }

    val connections = remember(connectionRevision) { mcpClient.listConnections() }

    LaunchedEffect(configRepository, mcpClient) {
        when (val stored = configRepository.list()) {
            is McpConfigStoreResult.Failure -> addError = stored.message
            is McpConfigStoreResult.Success -> stored.configs.filter { it.enabled }.forEach { config ->
                if (mcpClient.getServerConfig(config.id) == null) {
                    when (val result = mcpClient.connect(config)) {
                        is McpConnectionResult.Success -> Unit
                        is McpConnectionResult.AuthFailed -> addError = "Ошибка авторизации MCP-сервера: " + McpValidator.redactSensitiveText(result.message)
                        is McpConnectionResult.Error -> addError = McpValidator.redactSensitiveText(result.message)
                    }
                }
            }
        }
        connectionRevision++
    }

    suspend fun testServer(config: McpServerConfig) {
        testingServerId = config.id
        addError = null
        try {
            when (val result = onTestConnection(config)) {
                is McpConnectionResult.Success -> addError = null
                is McpConnectionResult.AuthFailed -> addError = "Ошибка авторизации MCP-сервера. Проверьте токен и заголовки."
                is McpConnectionResult.Error -> addError = McpValidator.redactSensitiveText(result.message)
            }
        } catch (_: Exception) {
            addError = "Не удалось проверить MCP-подключение. Проверьте URL, сеть и авторизацию."
        } finally {
            testingServerId = null
            connectionRevision++
        }
    }

    suspend fun addServer() {
        if (newServerName.isBlank() || newServerUrl.isBlank()) {
            addError = "Укажите имя и URL сервера"
            return
        }
        addingServer = true
        addError = null
        try {
            val config = McpServerConfig(
                id = "mcp_${newServerName.lowercase().replace(" ", "_")}",
                name = newServerName,
                transport = McpTransportType.HTTP,
                url = newServerUrl.trim(),
                bearerToken = newBearerToken.takeIf { it.isNotBlank() },
            )
            val headers = when (val parsed = parseMcpExtraHeaders(newExtraHeaders)) {
                is McpExtraHeadersResult.Success -> parsed.headers
                is McpExtraHeadersResult.Failure -> { addError = parsed.message; return }
            }
            val fullConfig = config.copy(extraHeaders = headers)
            when (val saved = configRepository.save(fullConfig)) {
                is McpConfigStoreResult.Failure -> { addError = saved.message; return }
                is McpConfigStoreResult.Success -> Unit
            }
            when (val result = mcpClient.connect(fullConfig)) {
                is McpConnectionResult.Success -> {
                    newServerName = ""
                    newServerUrl = ""
                    newBearerToken = ""
                    newExtraHeaders = ""
                    showAddDialog = false
                    connectionRevision++
                }
                is McpConnectionResult.AuthFailed -> { addError = "Ошибка авторизации: " + McpValidator.redactSensitiveText(result.message); connectionRevision++ }
                is McpConnectionResult.Error -> { addError = McpValidator.redactSensitiveText(result.message); connectionRevision++ }
            }
        } catch (e: Exception) {
            addError = "Не удалось подключить MCP-сервер. Проверьте URL, сеть и авторизацию."
        } finally {
            addingServer = false
        }
    }

    suspend fun removeServer(serverId: String) {
        when (val deleted = configRepository.delete(serverId)) {
            is McpConfigStoreResult.Failure -> {
                addError = deleted.message
                return
            }
            is McpConfigStoreResult.Success -> Unit
        }
        mcpClient.removeServer(serverId)
        connectionRevision++
    }

    Column(modifier = Modifier.fillMaxSize()) {
        commonStatusBar()

        commonSheet(scrollable = true) {
            commonMarginalia("ЛИСТ 014 · ПОДКЛЮЧЕНИЯ · HUB/07")

            commonMasthead(
                title = "Подключения",
                subtitle = "МСР · API · АВТОРИЗАЦИЯ · ТОКЕНЫ"
            )

            // Кнопка добавления сервера
            Button(
                onClick = { showAddDialog = true },
                modifier = Modifier.fillMaxWidth().padding(horizontal = HubSpacing.screenPadding, vertical = 8.dp),
                colors = ButtonDefaults.buttonColors(containerColor = colors.plot, contentColor = colors.plotInverse),
                shape = HubShape.none
            ) {
                Text("ДОБАВИТЬ МСР-СЕРВЕР →", style = typography.monoMedium, color = colors.plotInverse)
            }

            addError?.let { msg ->
                Text(
                    text = msg,
                    style = typography.monoSmall,
                    color = colors.error,
                    modifier = Modifier.padding(horizontal = HubSpacing.screenPadding, vertical = 8.dp)
                )
            }

            // Список подключений
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = HubSpacing.screenPadding, top = 12.dp, end = HubSpacing.screenPadding)
            ) {
                if (connections.isEmpty()) {
                    Text(
                        text = "Подключений не найдено. Добавьте MCP-сервер, чтобы начать использовать инструменты.",
                        style = typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 20.dp)
                    )
                } else {
                    Text(
                        text = "ПОДКЛЮЧЕНИЯ: ${connections.size}",
                        style = typography.monoSmall,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 6.dp)
                    )
                    LazyColumn(modifier = Modifier.fillMaxWidth()) {
                        items(items = connections, key = { it.serverId }) { conn ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp)
                                    .background(colors.surfaceElevated, RoundedCornerShape(2.dp))
                                    .padding(12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = conn.name,
                                            style = typography.bodyLarge,
                                            color = colors.onSurface
                                        )
                                        Text(
                                            text = McpValidator.redactUrl(conn.url),
                                            style = typography.bodySmall,
                                            color = colors.onSurfaceVariant,
                                            modifier = Modifier.padding(top = 2.dp)
                                        )
                                        // Статус подключения
                                        val (statusText, statusColor) = when (conn.state) {
                                            McpConnectionState.DISCONNECTED -> "ОТКЛЮЧЁН" to colors.onSurfaceVariant
                                            McpConnectionState.CONNECTING -> "ПОДКЛЮЧЕНИЕ…" to colors.plot
                                            McpConnectionState.CONNECTED -> "ПОДКЛЮЧЁН · ${conn.toolCount} инструментов" to colors.plot
                                            McpConnectionState.AUTH_FAILED -> "ОШИБКА АВТОРИЗАЦИИ" to colors.error
                                            McpConnectionState.ERROR -> "ОШИБКА: ${McpValidator.redactSensitiveText(conn.lastError ?: "неизвестно")}" to colors.error
                                        }
                                        Text(
                                            text = statusText,
                                            style = typography.monoSmall,
                                            color = statusColor,
                                            modifier = Modifier.padding(top = 2.dp)
                                        )
                                    }
                                    Column(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalAlignment = Alignment.End
                                    ) {
                                        if (conn.state == McpConnectionState.CONNECTED) {
                                            Button(
                                                onClick = { scope.launch { removeServer(conn.serverId) } },
                                                modifier = Modifier.height(HubComponent.ghostButtonHeight),
                                                colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent),
                                                shape = HubShape.none
                                            ) {
                                                Text("УДАЛИТЬ", style = typography.monoSmall, color = colors.error)
                                            }
                                        } else if (conn.state != McpConnectionState.CONNECTING) {
                                            Button(
                                                onClick = {
                                                    val config = mcpClient.getServerConfig(conn.serverId)
                                                        ?: McpServerConfig(conn.serverId, conn.name, transport = McpTransportType.HTTP, url = conn.url)
                                                    scope.launch { testServer(config) }
                                                },
                                                modifier = Modifier.height(HubComponent.ghostButtonHeight),
                                                enabled = testingServerId != conn.serverId,
                                                colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent),
                                                shape = HubShape.none
                                            ) {
                                                Text(if (testingServerId == conn.serverId) "ПРОВЕРКА…" else "ПРОВЕРИТЬ", style = typography.monoSmall, color = colors.plot)
                                            }
                                        }
                                        if (testingServerId == conn.serverId) {
                                            Text(
                                                text = "проверка…",
                                                style = typography.monoSmall,
                                                color = colors.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Диалог добавления сервера
        if (showAddDialog) {
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { showAddDialog = false },
                title = { Text("Новый MCP-сервер", style = typography.titleMedium) },
                text = {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TextField(
                            value = newServerName,
                            onValueChange = { newServerName = it },
                            label = { Text("Имя сервера") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                        )
                        TextField(
                            value = newServerUrl,
                            onValueChange = { newServerUrl = it },
                            label = { Text("URL (HTTPS; HTTP — только localhost/локальная сеть)") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                        )
                        TextField(
                            value = newBearerToken,
                            onValueChange = { newBearerToken = it },
                            label = { Text("Bearer-токен (опционально)") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                        )
                        TextField(
                            value = newExtraHeaders,
                            onValueChange = { newExtraHeaders = it },
                            label = { Text("Дополнительные HTTP-заголовки") },
                            placeholder = { Text("X-Workspace: staging") },
                            modifier = Modifier.fillMaxWidth(),
                            minLines = 2,
                            maxLines = 4,
                        )
                        Text(
                            text = "Токен и значения заголовков сохраняются в зашифрованном хранилище Android Keystore. Не добавляйте Authorization вручную.",
                            style = typography.monoSmall,
                            color = colors.onSurfaceVariant,
                        )
                    }
                },
                confirmButton = {
                    if (addingServer) {
                        Box(
                            modifier = Modifier.size(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            androidx.compose.material3.CircularProgressIndicator()
                        }
                    } else {
                        Button(
                            onClick = { scope.launch { addServer() } },
                            colors = ButtonDefaults.buttonColors(containerColor = colors.plot, contentColor = colors.plotInverse),
                        ) {
                            Text("ДОБАВИТЬ")
                        }
                    }
                },
                dismissButton = {
                    Button(
                        onClick = { showAddDialog = false },
                    ) {
                        Text("ОТМЕНА")
                    }
                },
            )
        }

        commonDock(
            items = listOf(
                DockItem(icon = commonIcons.dockPulse, label = "Пульс", active = false),
                DockItem(icon = commonIcons.dockRoutes, label = "Маршруты", active = false),
                DockItem(icon = commonIcons.dockJournal, label = "Журнал", active = false),
                DockItem(icon = commonIcons.dockIntegrations, label = "Интеграции", active = false),
                DockItem(icon = commonIcons.dockSettings, label = "Настройки", active = false)
            )
        )
    }
}
