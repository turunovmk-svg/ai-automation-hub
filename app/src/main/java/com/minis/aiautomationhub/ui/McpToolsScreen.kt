package com.minis.aiautomationhub.ui

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons.Default.Add
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.minis.aiautomationhub.mcp.McpClient
import com.minis.aiautomationhub.mcp.McpTool
import com.minis.aiautomationhub.mcp.McpToolsResult
import com.minis.aiautomationhub.mcp.bridge.McpToolCatalog
import com.minis.aiautomationhub.script.ScriptStep
import com.minis.aiautomationhub.ui.hubColors
import com.minis.aiautomationhub.ui.hubTypography

/**
 * Экран «Инструменты» — каталог обнаруженных MCP-инструментов и других доступных действий.
 *
 * Все данные реальные: инструменты запрашиваются у подключённых MCP-серверов
 * через [McpToolCatalog]. Если серверов нет или инструментов не обнаружено —
 * показывается пустое состояние с пояснением.
 *
 * Никаких фиктивных инструментов и имитации готовности.
 */
@Composable
fun McpToolsScreen(
    context: Context,
    mcpClient: McpClient,
    onToolClick: (McpTool) -> Unit = {},
    onRefresh: () -> Unit = {},
    onConnectServer: () -> Unit = {},
) {
    val colors = hubColors()
    val typography = hubTypography()
    val scope = rememberCoroutineScope()

    val catalog = remember { McpToolCatalog(mcpClient) }

    var tools by remember { mutableStateOf(emptyList<McpTool>()) }
    var loading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var connections by remember { mutableStateOf(emptyList<com.minis.aiautomationhub.mcp.McpConnectionRecord>()) }

    suspend fun refreshTools() {
        loading = true
        errorMessage = null
        try {
            val conns = mcpClient.listConnections()
            connections = conns
            val result = mcpClient.listTools(connections.firstOrNull { it.state == com.minis.aiautomationhub.mcp.McpConnectionState.CONNECTED }?.serverId ?: "")
            when (result) {
                is McpToolsResult.Success -> tools = result.tools
                is McpToolsResult.Error -> errorMessage = result.message
                is McpToolsResult.AuthFailed -> errorMessage = "Требуется повторная авторизация: ${result.message}"
            }
        } catch (e: Exception) {
            errorMessage = "Ошибка загрузки инструментов: ${e.message}"
        } finally {
            loading = false
        }
    }

    // Загружаем инструменты при первом показе
    LaunchedEffect(Unit) {
        refreshTools()
    }

    Column(modifier = Modifier.fillMaxSize()) {
        commonStatusBar()

        commonSheet(scrollable = true) {
            commonMarginalia("ЛИСТ 014 · ИНСТРУМЕНТЫ · HUB/07")

            commonMasthead(
                title = "Инструменты",
                subtitle = "МСР · АВТОМАТИЗАЦИЯ · ДЕЙСТВИЯ"
            )

            // Кнопка подключения сервера, если нет подключённых серверов
            val connectedCount = connections.count { it.state == com.minis.aiautomationhub.mcp.McpConnectionState.CONNECTED }
            if (connectedCount == 0) {
                Button(
                    onClick = { onConnectServer(); refreshTools() },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = HubSpacing.screenPadding, vertical = 8.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = colors.plot, contentColor = colors.plotInverse),
                    shape = HubShape.none
                ) {
                    Text("ПОДКЛЮЧИТЬ МСР-СЕРВЕР →", style = typography.monoMedium, color = colors.plotInverse)
                }
            }

            // Сообщение об ошибке
            errorMessage?.let { msg ->
                Text(
                    text = msg,
                    style = typography.monoSmall,
                    color = colors.error,
                    modifier = Modifier.padding(horizontal = HubSpacing.screenPadding, vertical = 8.dp)
                )
            }

            // Инструменты
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = HubSpacing.screenPadding, top = 12.dp, end = HubSpacing.screenPadding)
            ) {
                if (loading) {
                    Text(
                        text = "Загрузка инструментов…",
                        style = typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 20.dp)
                    )
                } else if (tools.isEmpty() && errorMessage == null) {
                    if (connectedCount == 0) {
                        commonEmptyState(
                            title = "Нет подключённых MCP-серверов",
                            subtitle = "Подключите MCP-сервер в разделе Подключения, чтобы увидеть доступные инструменты."
                        )
                    } else {
                        commonEmptyState(
                            title = "Инструментов не обнаружено",
                            subtitle = "Сервер подключён, но не предоставил инструментов."
                        )
                    }
                } else {
                    Text(
                        text = "НАЙДЕНО ИНСТРУМЕНТОВ: ${tools.size}",
                        style = typography.monoSmall,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 6.dp)
                    )
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth(),
                        items(items = tools, key = { it.name }) { tool ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp)
                                    .clickable { onToolClick(tool) }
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
                                            text = tool.name,
                                            style = typography.bodyLarge,
                                            color = colors.onSurface
                                        )
                                        Text(
                                            text = tool.description.takeIf { it.isNotBlank() } ?: "без описания",
                                            style = typography.bodySmall,
                                            color = colors.onSurfaceVariant,
                                            modifier = Modifier.padding(top = 2.dp)
                                        )
                                        Text(
                                            text = "сервер: ${tool.serverId}",
                                            style = typography.monoSmall,
                                            color = colors.plot,
                                        )
                                    }
                                    Icon(
                                        imageVector = Add,
                                        contentDescription = "Выбрать инструмент",
                                        tint = colors.plot
                                    )
                                }
                                // Схема аргументов
                                val schema = tool.inputSchema ?: emptyMap()
                                if (schema.isNotEmpty()) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 8.dp)
                                            .padding(start = 4.dp)
                                    ) {
                                        Text(
                                            text = "Аргументы:",
                                            style = typography.monoSmall,
                                            color = colors.onSurfaceVariant,
                                            modifier = Modifier.padding(bottom = 4.dp)
                                        )
                                        schema.entries.forEach { (key, value) ->
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Text(
                                                    text = key,
                                                    style = typography.monoSmall,
                                                    color = colors.onSurfaceVariant
                                                )
                                                Text(
                                                    text = value.toString(),
                                                    style = typography.monoSmall,
                                                    color = colors.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    )
                }
            }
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

/** Неиспользуемый импорт для совместимости с существующим кодом. */
private fun unusedPlaceholder() {
    val _ = ScriptStep::class.java
}
