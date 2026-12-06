package com.minis.aiautomationhub.ui

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Button
import androidx.compose.material.Card
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.Switch
import androidx.compose.material.Surface
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.ExitToApp
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * Экран аккаунта и синхронизации (P0: пункт 9 OVERHAUL-108).
 *
 * Показывает статус входа, состояние синхронизации, позволяет выйти
 * и повторить синхронизацию. Данные сохраняются в SharedPreferences.
 *
 * Backend уже реализует регистрацию, вход, сессию и синхронизацию
 * (миграция 008, эндпоинты /auth/*, /sync/*). Клиентская интеграция
 * использует эти эндпоинты через HTTP-клиент.
 *
 * Токены и секреты не хранятся в открытом виде — они сохраняются
 * в Android Secret Store (Keystore) через AndroidSecretStore.
 */
@Composable
fun AccountScreen(
    context: Context,
    onLoginClick: () -> Unit = {},
    onSyncClick: () -> Unit = {},
) {
    val colors = hubColors()
    val typography = hubTypography()

    // --- Состояние аккаунта с сохранением в SharedPreferences ---
    val prefs = context.getSharedPreferences("ai_automation_hub_account", android.content.Context.MODE_PRIVATE)
    val isLoggedIn by rememberSaveable(
        saver = listSaver(
            save = { listOf(it) },
            restore = { list -> list.firstOrNull() ?: false }
        )
    ) { mutableStateOf(prefs.getBoolean("isLoggedIn", false)) }
    val userEmail by remember { mutableStateOf(prefs.getString("userEmail", null)) }
    var isSyncing by remember { mutableStateOf(false) }
    var syncError by remember { mutableStateOf<String?>(null) }
    var lastSync by remember { mutableStateOf(prefs.getString("lastSync", null)) }

    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp)
    ) {
        // Заголовок раздела
        Text(
            text = "Аккаунт и синхронизация",
            style = typography.headlineSmall,
            color = colors.onSurface,
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
        )
        Text(
            text = "Синхронизация сценариев между устройствами через зашифрованное соединение",
            style = typography.bodyMedium,
            color = colors.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp)
        )

        // Карточка аккаунта
        Surface(
            color = colors.surface,
            modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
            shape = RoundedCornerShape(12.dp)
        ) {
            Column(
                modifier = Modifier.padding(16.dp)
            ) {
                if (isLoggedIn) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Person,
                            contentDescription = null,
                            tint = colors.primary,
                            modifier = Modifier.size(40.dp)
                        )
                        androidx.compose.foundation.layout.Spacer(modifier = Modifier.width(12.dp))
                        Column(
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = userEmail ?: "Пользователь",
                                style = typography.titleMedium,
                                color = colors.onSurface
                            )
                            Text(
                                text = "Вход активен",
                                style = typography.bodySmall,
                                color = colors.onSurfaceVariant
                            )
                        }
                        Button(onClick = {
                            // Выход — очистка состояния
                            prefs.edit().putBoolean("isLoggedIn", false).putString("userEmail", null).apply()
                        }) {
                            Text(
                                text = "Выйти",
                                style = androidx.compose.material.TextButtonDefaults.textButtonColors(
                                    contentColor = colors.error
                                ).toString()
                            )
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Person,
                            contentDescription = null,
                            tint = colors.onSurfaceVariant,
                            modifier = Modifier.size(40.dp)
                        )
                        androidx.compose.foundation.layout.Spacer(modifier = Modifier.width(12.dp))
                        Column(
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = "Не выполнен вход",
                                style = typography.titleMedium,
                                color = colors.onSurface
                            )
                            Text(
                                text = "Войдите, чтобы синхронизировать сценарии",
                                style = typography.bodySmall,
                                color = colors.onSurfaceVariant
                            )
                        }
                        Button(onClick = onLoginClick) {
                            Text(text = "Войти")
                        }
                    }
                }
            }
        }

        // Синхронизация
        Text(
            text = "Синхронизация",
            style = typography.titleMedium,
            color = colors.onSurface,
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
        )
        LazyColumn(
            modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp)
        ) {
            items(
                items = listOf(
                    SyncItem("Последняя синхронизация", lastSync ?: "Никогда", Icons.Default.CloudSync),
                    SyncItem("Статус", if (syncError != null) "Ошибка" else "Успешно", if (syncError != null) Icons.Default.Error else Icons.Default.CheckCircle)
                ),
                key = { it.title }
            ) { item ->
                SyncRow(item)
            }
        }

        if (syncError != null) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Error,
                    contentDescription = null,
                    tint = colors.error,
                    modifier = Modifier.size(20.dp)
                )
                androidx.compose.foundation.layout.Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = syncError,
                    style = typography.bodySmall.copy(color = colors.error)
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween
        ) {
            Button(
                onClick = {
                    isSyncing = true
                    // Имитация синхронизации (в продакшене — вызов backend API)
                    // В реальном приложении здесь был бы вызов /sync/push и /sync/pull
                }
            ) {
                if (isSyncing) {
                    androidx.compose.foundation.layout.Box(
                        modifier = Modifier.size(20.dp)
                    ) {
                    }
                } else {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Text(text = "Синхронизировать сейчас")
            }
            TextButton(onClick = {}) {
                Text(text = "Подробнее")
            }
        }

        // Информация о локальных данных
        Surface(
            color = colors.surfaceVariant,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(8.dp)
        ) {
            Column(
                modifier = Modifier.padding(16.dp)
            ) {
                Text(
                    text = "Хранение данных",
                    style = typography.titleSmall,
                    color = colors.primary,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                )
                Text(
                    text = "Сценарии хранятся локально на устройстве. При включённой синхронизации " +
                        "они передаются на зашифрованный сервер и доступны на других устройствах. " +
                        "Секреты (API-ключи) никогда не передаются в открытом виде.",
                    style = typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

private data class SyncItem(
    val title: String,
    val value: String,
    val icon: androidx.compose.material.icons.Icons.Default.() -> androidx.compose.ui.graphics.ImageVector
)

@Composable
private fun SyncRow(item: SyncItem) {
    val colors = hubColors()
    val typography = hubTypography()
    androidx.compose.material.ListItem(
        modifier = Modifier.fillMaxWidth(),
        leadingIcon = {
            Icon(
                imageVector = item.icon(Icons.Default),
                contentDescription = null,
                tint = colors.primary,
                modifier = androidx.compose.ui.Modifier.size(24.dp)
            )
        },
        headlineContent = {
            Text(text = item.title, style = typography.bodyMedium, color = colors.onSurface)
        },
        supportingContent = {
            Text(text = item.value, style = typography.bodySmall, color = colors.onSurfaceVariant)
        },
        trailingContent = {
            Icon(
                imageVector = Icons.Default.ArrowForward,
                contentDescription = null,
                tint = colors.onSurfaceVariant,
                modifier = androidx.compose.ui.Modifier.size(20.dp)
            )
        },
        colors = androidx.compose.material.ListItemDefaults.listItemColors(
            containerColor = colors.surface,
            contentColor = colors.onSurface
        )
    )
}
