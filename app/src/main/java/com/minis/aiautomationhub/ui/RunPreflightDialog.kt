package com.minis.aiautomationhub.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.minis.aiautomationhub.script.ScriptDefinition
import com.minis.aiautomationhub.script.ScriptPreflight
import com.minis.aiautomationhub.script.Severity

/**
 * A real pre-run review. The model was inspected without creating a host or executing
 * any step; the dialog displays only authored labels/effects, validation messages and
 * secret names, never request bodies, credential values, selectors or resolved variables.
 */
@Composable
internal fun RunPreflightDialog(
    script: ScriptDefinition,
    preflight: ScriptPreflight?,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    val colors = hubColors()
    val typography = hubTypography()
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .widthIn(max = 480.dp)
                .fillMaxWidth()
                .background(colors.surfaceElevated, RoundedCornerShape(2.dp))
                .border(1.dp, colors.outlineVariant, RoundedCornerShape(2.dp))
                .padding(20.dp)
        ) {
            Text("ПЕРЕД ЗАПУСКОМ", style = typography.monoMedium, color = colors.plot)
            Text(
                script.name,
                style = typography.titleLarge,
                color = colors.onSurface,
                modifier = Modifier.padding(top = 8.dp)
            )
            Text(
                preflight?.let { "${it.stepCount} шагов · ${it.warningCount} предупреждений" } ?: "ПРОВЕРКА СЦЕНАРИЯ",
                style = typography.monoSmall,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp, bottom = 14.dp)
            )

            if (preflight == null) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(color = colors.plot, strokeWidth = 2.dp)
                    Text(
                        "Проверяем шаги, связи и доступность секретов…",
                        style = typography.bodyMedium,
                        color = colors.onSurface
                    )
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 300.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    Text("ПЛАН ДЕЙСТВИЙ", style = typography.monoSmall, color = colors.onSurfaceVariant)
                    if (preflight.actions.isEmpty()) {
                        Text(
                            "Нет шагов для выполнения.",
                            style = typography.bodySmall,
                            color = colors.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    } else {
                        // Imported workflows can contain thousands of steps. Keep the phone
                        // dialog responsive while still reporting that the complete plan was checked.
                        val displayedActions = preflight.actions.take(50)
                        displayedActions.forEach { action ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 8.dp, bottom = 4.dp)
                                    .border(1.dp, colors.outlineVariant, RoundedCornerShape(2.dp))
                                    .padding(10.dp)
                            ) {
                                Text(
                                    "${action.index.toString().padStart(2, '0')}  ${action.label}",
                                    style = typography.bodyMedium,
                                    color = colors.onSurface
                                )
                                Text(
                                    action.effect,
                                    style = typography.bodySmall,
                                    color = colors.onSurfaceVariant,
                                    modifier = Modifier.padding(top = 2.dp)
                                )
                                if (action.executionPath.isNotBlank()) {
                                    Text(
                                        action.executionPath,
                                        style = typography.monoSmall,
                                        color = colors.plot,
                                        modifier = Modifier.padding(top = 5.dp)
                                    )
                                }
                                if (action.requiresConfirmation) {
                                    Text(
                                        "ВНЕШНЕЕ ДЕЙСТВИЕ · ПРОВЕРЬТЕ",
                                        style = typography.monoSmall,
                                        color = colors.warning,
                                        modifier = Modifier.padding(top = 4.dp)
                                    )
                                }
                            }
                        }
                        if (preflight.actions.size > displayedActions.size) {
                            Text(
                                "Показаны первые ${displayedActions.size} из ${preflight.actions.size} шагов. Полный сценарий прошёл проверку.",
                                style = typography.bodySmall,
                                color = colors.onSurfaceVariant,
                                modifier = Modifier.padding(top = 8.dp)
                            )
                        }
                    }
    
                    if (preflight.missingSecrets.isNotEmpty()) {
                        Text(
                            "НЕДОСТАЮЩИЕ СЕКРЕТЫ",
                            style = typography.monoSmall,
                            color = colors.error,
                            modifier = Modifier.padding(top = 12.dp)
                        )
                        Text(
                            preflight.missingSecrets.joinToString(" · "),
                            style = typography.bodySmall,
                            color = colors.error,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
    
                    val errors = preflight.validationIssues.filter { it.severity == Severity.ERROR }
                    if (errors.isNotEmpty()) {
                        Text(
                            "ЗАПУСК ЗАБЛОКИРОВАН",
                            style = typography.monoSmall,
                            color = colors.error,
                            modifier = Modifier.padding(top = 12.dp)
                        )
                        errors.forEach { issue ->
                            Text(
                                "• ${issue.message}",
                                style = typography.bodySmall,
                                color = colors.error,
                                modifier = Modifier.padding(top = 5.dp)
                            )
                        }
                    }
    
                    val warnings = preflight.validationIssues.filter { it.severity == Severity.WARNING }
                    if (warnings.isNotEmpty()) {
                        Text(
                            "ПРЕДУПРЕЖДЕНИЯ",
                            style = typography.monoSmall,
                            color = colors.warning,
                            modifier = Modifier.padding(top = 12.dp)
                        )
                        warnings.forEach { issue ->
                            Text(
                                "• ${issue.message}",
                                style = typography.bodySmall,
                                color = colors.warning,
                                modifier = Modifier.padding(top = 5.dp)
                            )
                        }
                    }
                }
    
                if (preflight != null && !preflight.canRun) {
                    Text(
                        "Сначала исправьте блокирующие проблемы. Никакие шаги ещё не выполнялись.",
                        style = typography.bodySmall,
                        color = colors.error,
                        modifier = Modifier.padding(top = 12.dp)
                    )
                }
    
    
            }

            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(onClick = onDismiss) {
                    Text("ОТМЕНА", style = typography.monoSmall)
                }
                Button(
                    onClick = onConfirm,
                    enabled = preflight?.canRun == true,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.plot,
                        contentColor = colors.plotInverse
                    ),
                    shape = HubShape.none
                ) {
                    Text("ЗАПУСТИТЬ", style = typography.monoSmall)
                }
            }
        }
    }
}
