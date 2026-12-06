package com.minis.aiautomationhub.ui

import androidx.compose.runtime.saveable.rememberSaveable

import androidx.compose.runtime.setValue

import androidx.compose.material.icons.filled.*

import androidx.compose.ui.text.font.FontWeight

import androidx.compose.ui.graphics.vector.ImageVector

import androidx.compose.foundation.layout.*

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Button
import androidx.compose.material.Card
import androidx.compose.material.Surface
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.minis.aiautomationhub.script.ScriptDefinition
import com.minis.aiautomationhub.script.ScriptRepository
import com.minis.aiautomationhub.template.BuiltinTemplates
import com.minis.aiautomationhub.template.ScenarioTemplate
import java.util.UUID

@Composable
fun TemplatesScreen(
    context: android.content.Context,
    onTemplateSelected: (ScenarioTemplate) -> Unit = {},
    onCreateFromTemplate: (ScriptDefinition) -> Unit = {},
) {
    val colors = hubColors()
    val typography = hubTypography()
    val repository = ScriptRepository.getInstance(context)

    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp)
    ) {
        Text(
            text = "Шаблоны сценариев",
            style = typography.headlineSmall,
            color = colors.onSurface,
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
        )
        Text(
            text = "Создайте сценарий из готового шаблона. Все параметры можно изменить после создания.",
            style = typography.bodyMedium,
            color = colors.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp)
        )

        LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)
        ) {
            items(
                items = BuiltinTemplates.all,
                key = { template -> template.id }
            ) { template ->
                TemplateCard(
                    template = template,
                    onSelect = { onTemplateSelected(template) },
                    onCreate = {
                        val script = ScriptDefinition(
                            id = "tpl-${template.id}-${UUID.randomUUID().toString().take(8)}",
                            name = "Новый сценарий из ${template.name}",
                            version = 1,
                            steps = template.steps
                        )
                        repository.saveScript(script)
                        onCreateFromTemplate(script)
                    }
                )
            }
        }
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

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onSelect() }
            .padding(vertical = 4.dp),
        shape = HubShape.card
    ) {
        androidx.compose.foundation.layout.Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = template.name,
                    style = typography.titleMedium,
                    color = colors.onSurface,
                    maxLines = 1
                )
                Text(
                    text = template.description,
                    style = typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 2
                )
            }
            androidx.compose.foundation.layout.Spacer(modifier = Modifier.width(8.dp))
            Column(
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "${template.parameters.size} параметр(ов)",
                    style = typography.bodySmall.copy(
                        color = colors.onSurfaceVariant,
                        fontSize = 10.sp
                    )
                )
                androidx.compose.foundation.layout.Spacer(modifier = Modifier.height(4.dp))
                Button(
                    onClick = onCreate
                ) {
                    Text(text = "Создать", style = typography.labelLarge)
                }
            }
        }
    }
}
