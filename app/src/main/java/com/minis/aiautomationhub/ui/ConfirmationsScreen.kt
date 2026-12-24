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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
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
import com.minis.aiautomationhub.script.ScriptRunner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Keep decision failures visible to the operator instead of silently refreshing a stale queue.
 * Error codes are safe diagnostics; execution logs may contain user-authored content.
 */
internal fun confirmationDecisionError(
    approved: Boolean,
    result: com.minis.aiautomationhub.script.ExecutionResult? = null,
    rejectionSaved: Boolean = false
): String? = if (approved) {
    when {
        result == null -> "Не удалось получить результат подтверждения. Обновите экран и проверьте состояние сценария."
        result.status == com.minis.aiautomationhub.script.ScriptStatus.FAILED ->
            "Не удалось продолжить сценарий (${result.error ?: result.status.name}). Подтверждение не повторяйте автоматически."
        else -> null
    }
} else {
    if (rejectionSaved) null else "Не удалось сохранить отклонение. Подтверждение осталось без изменений."
}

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
    onApprove: (ScriptDefinition, String, (String?) -> Unit) -> Unit = { _, _, done -> done(null) },
    onReject: (ScriptDefinition, String, (String?) -> Unit) -> Unit = { _, _, done -> done(null) },
) {
    val colors = hubColors()
    val typography = hubTypography()
    val repository = ScriptRepository.getInstance(context)

    var refreshKey by remember { mutableStateOf(0) }
    var busyConfirmationIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var decisionFeedback by remember { mutableStateOf<String?>(null) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    // Background workers can create confirmations while this screen is stopped.
    // Refresh at the lifecycle boundary instead of polling continuously or showing stale actions.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, repository) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refreshKey++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val pending = remember(refreshKey) { repository.listPendingConfirmations() }
    val scripts = remember(refreshKey) {
        repository.getScripts().associateBy { it.id }
    }

    Column(modifier = Modifier.fillMaxSize()) {

        commonSheet(scrollable = true) {
            commonMarginalia("ЛИСТ 014 · ПОДТВЕРЖДЕНИЯ · HUB/07")

            commonMasthead(
                title = "Подтверждения",
                subtitle = if (pending.isEmpty()) "ОЖИДАЮЩИХ НЕТ" else "ОЖИДАЮТ: ${pending.size}"
            )

            decisionFeedback?.let { message ->
                Text(
                    text = message,
                    style = typography.bodySmall,
                    color = colors.error,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = HubSpacing.screenPadding, vertical = 10.dp)
                )
            }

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
                            text = "СЦЕНАРИЙ УДАЛЁН · ДЕЙСТВИЕ НЕДОСТУПНО",
                            style = typography.monoSmall,
                            color = colors.error,
                            modifier = Modifier.padding(bottom = 8.dp)
                        )
                        Button(
                            onClick = {
                                if (item.id !in busyConfirmationIds) {
                                    busyConfirmationIds = busyConfirmationIds + item.id
                                    decisionFeedback = null
                                    scope.launch {
                                        val removed = withContext(Dispatchers.IO) {
                                            ScriptRunner(context).discardOrphanedPendingConfirmation(item.id, item.scriptId)
                                        }
                                        busyConfirmationIds = busyConfirmationIds - item.id
                                        decisionFeedback = if (removed) null else
                                            "Не удалось безопасно очистить устаревшее подтверждение. Контрольная точка не была признана безопасной."
                                        refreshKey++
                                    }
                                }
                            },
                            enabled = item.id !in busyConfirmationIds,
                            modifier = Modifier.fillMaxWidth().height(HubComponent.ghostButtonHeight),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color.Transparent,
                                contentColor = colors.error
                            ),
                            shape = HubShape.none
                        ) {
                            Text(
                                if (item.id in busyConfirmationIds) "ОЧИСТКА…" else "ОЧИСТИТЬ УСТАРЕВШЕЕ",
                                style = typography.monoMedium,
                                color = colors.error
                            )
                        }
                    } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                val target = script ?: return@Button
                                if (item.id !in busyConfirmationIds) {
                                    busyConfirmationIds = busyConfirmationIds + item.id
                                    decisionFeedback = null
                                    onApprove(target, item.id) { error ->
                                        busyConfirmationIds = busyConfirmationIds - item.id
                                        decisionFeedback = error
                                        refreshKey++
                                    }
                                }
                            },
                            enabled = script != null && item.id !in busyConfirmationIds,
                            modifier = Modifier.weight(1f).height(HubComponent.ghostButtonHeight),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.plot,
                                contentColor = colors.plotInverse
                            ),
                            shape = HubShape.none
                        ) {
                            Text(if (script != null && item.id in busyConfirmationIds) "ОБРАБОТКА…" else "ПОДТВЕРДИТЬ", style = typography.monoMedium, color = colors.plotInverse)
                        }
                        Button(
                            onClick = {
                                val target = script ?: return@Button
                                if (item.id !in busyConfirmationIds) {
                                    busyConfirmationIds = busyConfirmationIds + item.id
                                    decisionFeedback = null
                                    onReject(target, item.id) { error ->
                                        busyConfirmationIds = busyConfirmationIds - item.id
                                        decisionFeedback = error
                                        refreshKey++
                                    }
                                }
                            },
                            enabled = script != null && item.id !in busyConfirmationIds,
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