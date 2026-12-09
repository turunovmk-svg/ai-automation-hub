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
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.minis.aiautomationhub.script.AppSecrets
import com.minis.aiautomationhub.ui.hubColors
import com.minis.aiautomationhub.ui.hubTypography

/**
 * Экран «Секреты» — управление {{secret:NAME}} для шагов сценариев.
 *
 * Значения не отображаются и не логируются: показываются только имена.
 * Значения сохраняются через AndroidSecretStore (Keystore + AES-GCM) после инициализации приложения.
 */
@Composable
fun SecretsScreen(
    onBack: () -> Unit = {},
) {
    val colors = hubColors()
    val typography = hubTypography()

    var namesVersion by remember { mutableStateOf(0) }
    val names = remember(namesVersion) { AppSecrets.names().sorted() }
    val corruptedNames = remember(namesVersion) { AppSecrets.corruptedNames() }

    var newName by remember { mutableStateOf("") }
    var newValue by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }

    Column(modifier = Modifier.fillMaxSize()) {
        commonStatusBar()

        // Основное полотно
        commonSheet {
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
                        "заново добавить токены. Экспорт секретов не реализован — " +
                        "небезопасный экспорт сознательно не добавлен.",
                    style = typography.monoSmall,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp)
                )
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
                            AppSecrets.put(name, newValue)
                            newName = ""
                            newValue = ""
                            namesVersion++
                            message = "Секрет сохранён"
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
                            AppSecrets.delete(name)
                            namesVersion++
                            message = "Секрет удалён"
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

        commonDock(
            items = listOf(
                DockItem(icon = commonIcons.dockPulse, label = "Пульс", active = false),
                DockItem(icon = commonIcons.dockRoutes, label = "Маршруты", active = false),
                DockItem(icon = commonIcons.dockJournal, label = "Журнал", active = false),
                DockItem(icon = commonIcons.dockIntegrations, label = "Интеграции", active = false),
                DockItem(icon = commonIcons.dockSettings, label = "Настройки", active = true)
            )
        )
    }
}