package com.minis.aiautomationhub.ui

import androidx.compose.runtime.saveable.rememberSaveable

import androidx.compose.runtime.setValue

import androidx.compose.material.icons.filled.*

import androidx.compose.ui.text.font.FontWeight

import androidx.compose.ui.graphics.vector.ImageVector

import androidx.compose.foundation.layout.*

import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * Экран интеграций и подключений (P0: пункт 10 OVERHAUL-108).
 *
 * Позволяет подключать внешние сервисы для использования в сценариях:
 * - AI-провайдеры (OpenAI-совместимый endpoint)
 * - Telegram (бот API)
 * - HTTP API (произвольные вебхуки)
 *
 * Для каждого подключения отображается:
 * - название и состояние
 * - необходимые разрешения
 * - способ настройки
 * - безопасная проверка соединения
 * - ошибки и способ их исправить
 * - отключение и удаление секрета
 *
 * Текущая версия — каталог-заготовка: реальные подключения, тест соединения
 * и защищённое сохранение ключей ещё не реализованы. Не вводите реальные секреты.
 */
@Composable
fun IntegrationsScreen(
    onTestConnection: ((Integration) -> Unit)? = null,
    onDisconnect: ((Integration) -> Unit)? = null,
    onConfigure: ((Integration) -> Unit)? = null,
) {
    val colors = hubColors()
    val typography = hubTypography()
    var actionNotice by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp)
    ) {
        Text(
            text = "Интеграции и подключения",
            style = typography.headlineSmall,
            color = colors.onSurface,
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
        )
        Text(
            text = "Это пока каталог доступных направлений. Реальные подключения и защищённое хранение ключей ещё не подключены.",
            style = typography.bodyMedium,
            color = colors.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp)
        )

        LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)
        ) {
            items(
                items = integrations,
                key = { it.id }
            ) { integration ->
                IntegrationItem(
                    integration = integration,
                    onTestConnection = { item ->
                        if (onTestConnection != null) onTestConnection(item)
                        else actionNotice = "Проверка соединения для «${item.name}» пока не реализована."
                    },
                    onDisconnect = { item ->
                        if (onDisconnect != null) onDisconnect(item)
                        else actionNotice = "Отключение «${item.name}» недоступно: реальное подключение ещё не реализовано."
                    },
                    onConfigure = { item ->
                        if (onConfigure != null) onConfigure(item)
                        else actionNotice = "Настройка «${item.name}» пока не реализована. Не вводите реальные API-ключи в этой версии."
                    }
                )
            }
        }

        androidx.compose.foundation.layout.Spacer(modifier = Modifier.height(16.dp))

        // Предупреждение о безопасности
        Surface(
            color = colors.warningContainer,
            modifier = Modifier.fillMaxWidth(),
            shape = androidx.compose.foundation.shape.RoundedCornerShape(8.dp)
        ) {
            Column(
                modifier = Modifier.padding(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Error,
                        contentDescription = null,
                        tint = colors.warning,
                        modifier = Modifier.size(20.dp)
                    )
                    androidx.compose.foundation.layout.Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Безопасность",
                        style = typography.labelLarge.copy(
                            color = colors.onWarning,
                            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
                        )
                    )
                }
                androidx.compose.foundation.layout.Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Не вводите реальные API-ключи: защищённое хранилище и реальные подключения ещё не реализованы. " +
                        "Передача данных внешним сервисам пока недоступна.",
                    style = typography.bodySmall,
                    color = colors.onWarning,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }

    if (actionNotice != null) {
        AlertDialog(
            onDismissRequest = { actionNotice = null },
            title = { Text("Интеграция пока недоступна") },
            text = { Text(actionNotice.orEmpty()) },
            confirmButton = {
                TextButton(onClick = { actionNotice = null }) { Text("Понятно") }
            }
        )
    }
}

data class Integration(
    val id: String,
    val name: String,
    val subtitle: String,
    val status: IntegrationStatus,
    val icon: ImageVector,
    val error: String? = null,
    val requiresAuth: Boolean = true
)

enum class IntegrationStatus {
    Connected, Disconnected, Error
}

private val integrations = listOf(
    Integration(
        id = "ai_provider",
        name = "AI-провайдер",
        subtitle = "Генерация сценариев из текста",
        status = IntegrationStatus.Disconnected,
        icon = Icons.Default.AutoAwesome,
        requiresAuth = true
    ),
    Integration(
        id = "telegram",
        name = "Telegram",
        subtitle = "Отправка сообщений ботом",
        status = IntegrationStatus.Disconnected,
        icon = Icons.Default.Send,
        requiresAuth = true
    ),
    Integration(
        id = "http_api",
        name = "HTTP API",
        subtitle = "Произвольные веб-запросы из сценариев",
        status = IntegrationStatus.Disconnected,
        icon = Icons.Default.Extension,
        error = null,
        requiresAuth = false
    ),
    Integration(
        id = "twitter",
        name = "X (Twitter)",
        subtitle = "Публикация твитов (ограничено API)",
        status = IntegrationStatus.Disconnected,
        icon = Icons.Default.Send,
        requiresAuth = true
    )
)

@Composable
private fun IntegrationItem(
    integration: Integration,
    onTestConnection: (Integration) -> Unit,
    onDisconnect: (Integration) -> Unit,
    onConfigure: (Integration) -> Unit
) {
    val colors = hubColors()
    val typography = hubTypography()

    Card(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        shape = RoundedCornerShape(12.dp),
        colors = androidx.compose.material3.CardDefaults.cardColors(
            containerColor = colors.surface
        )
    ) {
        androidx.compose.foundation.layout.Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = integration.icon,
                        contentDescription = null,
                        tint = when (integration.status) {
                            IntegrationStatus.Connected -> colors.completedStatus
                            IntegrationStatus.Error -> colors.error
                            IntegrationStatus.Disconnected -> colors.onSurfaceVariant
                        },
                        modifier = Modifier.size(24.dp)
                    )
                    androidx.compose.foundation.layout.Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = integration.name,
                        style = typography.titleMedium,
                        color = colors.onSurface,
                        maxLines = 1
                    )
                    if (integration.status == IntegrationStatus.Error) {
                        Icon(
                            imageVector = Icons.Default.Error,
                            contentDescription = "Ошибка подключения",
                            tint = colors.error,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
                Text(
                    text = integration.subtitle,
                    style = typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 2
                )
            }
            Column(
                modifier = Modifier.width(112.dp),
                horizontalAlignment = Alignment.End,
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(4.dp)
            ) {
                // Статус
                Text(
                    text = when (integration.status) {
                        IntegrationStatus.Connected -> "Подключено"
                        IntegrationStatus.Error -> "Ошибка"
                        IntegrationStatus.Disconnected -> "Не подключено"
                    },
                    style = typography.labelSmall.copy(
                        color = when (integration.status) {
                            IntegrationStatus.Connected -> colors.completedStatus
                            IntegrationStatus.Error -> colors.error
                            IntegrationStatus.Disconnected -> colors.onSurfaceVariant
                        },
                        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
                    )
                )
                androidx.compose.foundation.layout.Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = androidx.compose.foundation.layout.Arrangement.End
                ) {
                    if (integration.status == IntegrationStatus.Connected) {
                        TextButton(
                            onClick = { onTestConnection(integration) },
                        ) {
                            Text(text = "Проверить")
                        }
                        TextButton(
                            onClick = { onDisconnect(integration) },
                        ) {
                            Text(text = "Отключить")
                        }
                    } else {
                        Button(
                            onClick = { onConfigure(integration) },
                            colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                                containerColor = colors.primary,
                                contentColor = colors.onPrimary
                            )
                        ) {
                            Text(
                                text = if (integration.status == IntegrationStatus.Error) "Повторно" else "Настроить"
                            )
                        }
                    }
                }
            }
        }
    }
    // Ошибка подключения (если есть)
    if (integration.error != null) {
        androidx.compose.foundation.layout.Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.Error,
                contentDescription = null,
                tint = colors.error,
                modifier = Modifier.size(16.dp)
            )
            androidx.compose.foundation.layout.Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = integration.error,
                style = typography.bodySmall.copy(color = colors.error),
                maxLines = 2
            )
        }
    }
}
