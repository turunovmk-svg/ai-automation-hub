package com.minis.aiautomationhub.ui

import android.content.Context
import androidx.compose.foundation.background
import com.minis.aiautomationhub.ui.hubColors
import com.minis.aiautomationhub.ui.hubTypography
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.minis.aiautomationhub.script.ScriptDefinition
import com.minis.aiautomationhub.script.ScriptRepository

/**
 * Экран ожидающих подтверждений.
 *
 * Показывает сценарии, приостановленные на шаге user-confirmation в фоне.
 * Подтвердить/Отклонить возобновляет сценарий в foreground
 * (resume с чекпоинта, подтверждение не запрашивается повторно).
 */
@Composable
fun ConfirmationsScreen(
    context: Context,
    onApprove: (ScriptDefinition) -> Unit = {},
    onReject: (ScriptDefinition) -> Unit = {},
) {
    val colors = hubColors()
    val typography = hubTypography()
    val repository = ScriptRepository.getInstance(context)

    var refreshKey by remember { mutableStateOf(0) }
    val pending = remember(refreshKey) { repository.listPendingConfirmations() }
    val scripts = remember(refreshKey) {
        repository.getScripts().associateBy { it.id }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        commonStatusBar()

        commonSheet(scrollable = true) {
            commonMarginalia("ЛИСТ 014 · ПОДТВЕРЖДЕНИЯ · HUB/07")

            commonMasthead(
                title = "Подтверждения",
                subtitle = if (pending.isEmpty()) "ОЖИДАЮЩИХ НЕТ" else "ОЖИДАЮТ: ${pending.size}"
            )

            if (pending.isEmpty()) {
                commonEmptyState(
                    title = "Нет ожидающих действий",
                    subtitle = "Сценарии с шагом «подтверждение» в фоне появятся здесь."
                )
            }

            pending.forEach { item ->
                val script = scripts[item.scriptId]
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = HubSpacing.screenPadding, top = 16.dp, end = HubSpacing.screenPadding)
                ) {
                    Text(
                        text = script?.name ?: item.scriptId,
                        style = typography.bodyLarge,
                        color = colors.onSurface
                    )
                    Text(
                        text = item.prompt,
                        style = typography.monoMedium,
                        color = colors.warning,
                        modifier = Modifier.padding(vertical = 6.dp)
                    )
                    Text(
                        text = "создано: ${item.createdAt}",
                        style = typography.monoSmall,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 10.dp)
                    )
                    if (script == null) {
                        Text(
                            text = "Сценарий больше не существует. Это подтверждение устарело и не может быть выполнено.",
                            style = typography.bodySmall,
                            color = colors.error,
                            modifier = Modifier.padding(bottom = 8.dp)
                        )
                        Button(
                            onClick = {
                                if (repository.deletePendingConfirmation(item.id)) refreshKey++
                            },
                            modifier = Modifier.fillMaxWidth().height(HubComponent.ghostButtonHeight),
                            colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent),
                            shape = HubShape.none
                        ) {
                            Text("УДАЛИТЬ УСТАРЕВШЕЕ ПОДТВЕРЖДЕНИЕ", style = typography.monoSmall, color = colors.error)
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = {
                                    onApprove(script)
                                    refreshKey++
                                },
                                modifier = Modifier.weight(1f).height(HubComponent.ghostButtonHeight),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = colors.plot,
                                    contentColor = colors.plotInverse
                                ),
                                shape = HubShape.none
                            ) {
                                Text("ПОДТВЕРДИТЬ", style = typography.monoMedium, color = colors.plotInverse)
                            }
                            Button(
                                onClick = {
                                    onReject(script)
                                    refreshKey++
                                },
                                modifier = Modifier.weight(1f).height(HubComponent.ghostButtonHeight),
                                colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent),
                                shape = HubShape.none
                            ) {
                                Text("ОТКЛОНИТЬ", style = typography.monoMedium, color = colors.error)
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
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
}