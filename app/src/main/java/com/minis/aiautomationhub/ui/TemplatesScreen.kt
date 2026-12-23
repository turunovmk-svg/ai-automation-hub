@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi::class)
package com.minis.aiautomationhub.ui



import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.minis.aiautomationhub.script.ScriptDefinition
import com.minis.aiautomationhub.script.ScriptRepository
import com.minis.aiautomationhub.template.BuiltinTemplates
import com.minis.aiautomationhub.ui.hubColors
import com.minis.aiautomationhub.ui.hubTypography
import com.minis.aiautomationhub.template.ScenarioTemplate
import com.minis.aiautomationhub.template.TemplateAudience

/**
 * Экран «Шаблоны»: выбор шаблона → ввод параметров → создание сценария.
 *
 * Единый фактический путь: [BuiltinTemplates.createScenario] с картой
 * параметров → [ScriptRepository.saveScript]. Без молчаливых значений
 * по умолчанию вместо пользовательских.
 */
@Composable
fun TemplatesScreen(
    context: Context,
    onTemplateSelected: (ScenarioTemplate) -> Unit = {},
    onCreateFromTemplate: (ScriptDefinition) -> Unit = {},
) {
    val colors = hubColors()
    val typography = hubTypography()
    val repository = ScriptRepository.getInstance(context)

    var searchQuery by remember { mutableStateOf("") }
    var audienceFilter by remember { mutableStateOf<TemplateAudience?>(null) }
    var dialogTemplate by remember { mutableStateOf<ScenarioTemplate?>(null) }
    var templateSaveError by remember { mutableStateOf<String?>(null) }

    Column(modifier = Modifier.fillMaxSize()) {
        commonStatusBar()

        commonSheet {
            commonMarginalia("ЛИСТ 014 · ШАБЛОНЫ · HUB/07")

            commonMasthead(
                title = "Шаблоны",
                subtitle = "ПАРАМЕТРЫ → СЦЕНАРИЙ"
            )

            TextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                label = { Text("Поиск шаблонов") },
                singleLine = true
            )
            Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
                TextButton(onClick = { audienceFilter = null }) { Text("Все") }
                TextButton(onClick = { audienceFilter = TemplateAudience.BEGINNER }) { Text("Новичкам") }
                TextButton(onClick = { audienceFilter = TemplateAudience.ADVANCED }) { Text("Профи") }
            }
            val filteredTemplates = BuiltinTemplates.filter(searchQuery, audienceFilter)
            if (filteredTemplates.isEmpty()) {
                Text("Ничего не найдено. Измените запрос или выберите «Все».", modifier = Modifier.padding(16.dp))
            } else LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f)) {
                items(
                    items = filteredTemplates,
                    key = { template -> template.id }
                ) { template ->
                    TemplateCard(
                        template = template,
                        onSelect = { onTemplateSelected(template) },
                        onCreate = {
                            templateSaveError = null
                            dialogTemplate = template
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
                DockItem(icon = commonIcons.dockSettings, label = "Настройки", active = true)
            )
        )
    }

    // Диалог ввода параметров выбранного шаблона
    dialogTemplate?.let { template ->
        TemplateParametersDialog(
            template = template,
            onDismiss = {
                dialogTemplate = null
                templateSaveError = null
            },
            saveError = templateSaveError,
            onConfirm = { params ->
                val script = try {
                    BuiltinTemplates.createScenarioWithParams(template.id, params)
                } catch (error: IllegalArgumentException) {
                    templateSaveError = error.message ?: "Проверьте параметры шаблона."
                    return@TemplateParametersDialog
                }
                if (repository.saveScript(script)) {
                    dialogTemplate = null
                    templateSaveError = null
                    onCreateFromTemplate(script)
                } else {
                    templateSaveError = "Не удалось сохранить сценарий. Проверьте свободное место и повторите попытку. Ваши параметры сохранены в форме."
                }
            }
        )
    }
}

@Composable
private fun TemplateCard(
    template: ScenarioTemplate,
    onSelect: () -> Unit,
    onCreate: () -> Unit
) {
    val colors = hubColors()
    val typography = hubTypography()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onSelect() }
            .padding(vertical = 10.dp),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = template.name,
                style = typography.bodyLarge,
                color = colors.onSurface,
                maxLines = 1
            )
            Text(
                text = template.description,
                style = typography.bodySmall,
                color = colors.onSurfaceVariant,
                maxLines = 2,
                fontSize = 12.sp
            )
        }
        Spacer(modifier = Modifier.width(10.dp))
        Column {
            Text(
                text = "${template.parameters.size} параметр(ов)",
                style = typography.bodySmall,
                color = colors.onSurfaceVariant,
                fontSize = 10.sp
            )
            Spacer(modifier = Modifier.height(4.dp))
            Button(
                onClick = onCreate,
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.plot,
                    contentColor = colors.plotInverse
                )
            ) {
                Text(text = "Создать", style = typography.labelLarge)
            }
        }
    }
}

/** Диалог ввода параметров шаблона. */
@kotlin.OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun TemplateParametersDialog(
    template: ScenarioTemplate,
    onDismiss: () -> Unit,
    saveError: String?,
    onConfirm: (Map<String, String>) -> Unit
) {
    val colors = hubColors()
    val typography = hubTypography()
    val values = remember(template.id) {
        mutableStateOf(template.parameters.associate { it.id to it.default })
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        titleContentColor = colors.onSurface,
        textContentColor = colors.onSurface,
        title = { Text(template.name, style = typography.titleLarge, color = colors.onSurface) },
        text = {
            Column {
                template.parameters.forEach { param ->
                    TextField(
                        value = values.value[param.id] ?: "",
                        onValueChange = { new ->
                            values.value = values.value + (param.id to new)
                        },
                        label = {
                            Text(
                                "${param.label} (${param.type})",
                                style = typography.monoSmall,
                                color = colors.onSurfaceVariant
                            )
                        },
                        colors = androidx.compose.material3.TextFieldDefaults.textFieldColors(
                            containerColor = colors.surfaceElevated,
                            focusedIndicatorColor = colors.plot,
                            unfocusedIndicatorColor = colors.outlineVariant
                        ),
                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                    )
                }
                if (saveError != null) {
                    Text(
                        text = saveError,
                        style = typography.bodySmall,
                        color = colors.error,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(values.value) }) {
                Text("СОЗДАТЬ", style = typography.monoMedium, color = colors.plot)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("ОТМЕНА", style = typography.monoMedium, color = colors.onSurfaceVariant)
            }
        }
    )
}