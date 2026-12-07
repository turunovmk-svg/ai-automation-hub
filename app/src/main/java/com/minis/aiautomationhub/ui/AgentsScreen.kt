package com.minis.aiautomationhub.ui

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.util.UUID

private data class AgentProfile(
    val id: String,
    val name: String,
    val description: String,
    val builtIn: Boolean
)

private enum class AgentFilter { All, Active, My }

private val builtInAgents = listOf(
    AgentProfile("web", "Web Agent", "Подготовка сценариев для безопасной работы с сайтами и браузерными шагами.", true),
    AgentProfile("analyst", "Analyst", "Получение данных через HTTP API, разбор JSON и проверка условий.", true),
    AgentProfile("assistant", "Assistant", "Повседневные задачи, планы, уведомления и последовательности действий.", true),
    AgentProfile("developer", "Developer", "Помощь с API, JSON, репозиториями и техническими автоматизациями.", true)
)

/**
 * These are persistent local prompt profiles, not autonomous background agents.
 * They hand off to the existing workflow generator and deterministic scenario engine.
 */
@Composable
fun AgentsScreen(context: Context, onUseAgent: (String) -> Unit) {
    val colors = hubColors()
    val typography = hubTypography()
    val prefs = remember(context) {
        context.getSharedPreferences("ai_agent_profiles", Context.MODE_PRIVATE)
    }
    var customAgents by remember {
        mutableStateOf(loadCustomAgents(prefs.getString("custom_agents", "[]").orEmpty()))
    }
    var activeIds by remember {
        mutableStateOf(prefs.getStringSet("active_ids", setOf("assistant"))?.toSet() ?: setOf("assistant"))
    }
    var filter by remember { mutableStateOf(AgentFilter.All) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var pendingDeleteAgent by remember { mutableStateOf<AgentProfile?>(null) }
    var newName by remember { mutableStateOf("") }
    var newDescription by remember { mutableStateOf("") }
    val allAgents = builtInAgents + customAgents
    val visibleAgents = when (filter) {
        AgentFilter.All -> allAgents
        AgentFilter.Active -> allAgents.filter { it.id in activeIds }
        AgentFilter.My -> customAgents
    }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text("AI Agents", style = typography.headlineSmall, color = colors.onSurface)
        Text(
            "Локальные профили задач. Профиль формирует запрос к генератору сценариев; действия выполняются только после проверки и запуска сценария.",
            style = typography.bodySmall, color = colors.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp, bottom = 12.dp)
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(AgentFilter.All to "Все", AgentFilter.Active to "Активные", AgentFilter.My to "Мои").forEach { (value, label) ->
                if (filter == value) Button(onClick = { filter = value }) { Text(label) }
                else OutlinedButton(onClick = { filter = value }) { Text(label) }
            }
        }
        Button(
            onClick = { newName = ""; newDescription = ""; showCreateDialog = true },
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 8.dp)
        ) { Text("+ Новый профиль") }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(visibleAgents, key = { it.id }) { agent ->
                Card(colors = CardDefaults.cardColors(containerColor = colors.surface), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(agent.name, style = typography.titleMedium, color = colors.onSurface)
                                Text(if (agent.builtIn) "Встроенный профиль" else "Мой профиль", style = typography.labelSmall, color = colors.onSurfaceVariant)
                            }
                            Switch(
                                checked = agent.id in activeIds,
                                onCheckedChange = { enabled ->
                                    activeIds = if (enabled) activeIds + agent.id else activeIds - agent.id
                                    prefs.edit().putStringSet("active_ids", activeIds.toMutableSet()).apply()
                                }
                            )
                        }
                        Text(agent.description, style = typography.bodyMedium, color = colors.onSurfaceVariant)
                        Button(
                            onClick = {
                                onUseAgent(
                                    "Создай один проверяемый сценарий автоматизации для профиля «${agent.name}». " +
                                        "Роль и задача: ${agent.description} " +
                                        "Используй только поддерживаемые шаги, не выдумывай секреты и внешние доступы. " +
                                        "Если для действия нужны API-ключи или разрешения, явно укажи это в описании сценария. " +
                                        "Предпочитай детерминированные шаги и безопасный предпросмотр."
                                )
                            },
                            enabled = agent.id in activeIds,
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(if (agent.id in activeIds) "Создать сценарий с профилем" else "Включите профиль для использования") }
                        if (!agent.builtIn) {
                            TextButton(onClick = { pendingDeleteAgent = agent }) { Text("Удалить профиль") }
                        }
                    }
                }
            }
            if (visibleAgents.isEmpty()) item { Text("Пока нет профилей в этой категории.", color = colors.onSurfaceVariant) }
        }
    }

    pendingDeleteAgent?.let { agent ->
        AlertDialog(
            onDismissRequest = { pendingDeleteAgent = null },
            title = { Text("Удалить профиль?") },
            text = { Text("Профиль «${agent.name}» будет удалён с этого устройства. Уже созданные сценарии останутся.") },
            confirmButton = {
                TextButton(onClick = {
                    customAgents = customAgents.filterNot { it.id == agent.id }
                    activeIds = activeIds - agent.id
                    prefs.edit().putString("custom_agents", saveCustomAgents(customAgents))
                        .putStringSet("active_ids", activeIds.toMutableSet()).apply()
                    pendingDeleteAgent = null
                }) { Text("Удалить") }
            },
            dismissButton = { TextButton(onClick = { pendingDeleteAgent = null }) { Text("Отмена") } }
        )
    }

    if (showCreateDialog) {
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("Новый профиль агента") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = newName, onValueChange = { newName = it.take(60) }, label = { Text("Название") }, singleLine = true)
                    OutlinedTextField(value = newDescription, onValueChange = { newDescription = it.take(1000) }, label = { Text("Задача и инструкции") }, minLines = 3, maxLines = 5)
                }
            },
            confirmButton = {
                TextButton(
                    enabled = newName.isNotBlank() && newDescription.isNotBlank(),
                    onClick = {
                        val profile = AgentProfile("custom-${UUID.randomUUID()}", newName.trim(), newDescription.trim(), false)
                        customAgents = customAgents + profile
                        activeIds = activeIds + profile.id
                        prefs.edit().putString("custom_agents", saveCustomAgents(customAgents))
                            .putStringSet("active_ids", activeIds.toMutableSet()).apply()
                        filter = AgentFilter.My
                        showCreateDialog = false
                    }
                ) { Text("Сохранить") }
            },
            dismissButton = { TextButton(onClick = { showCreateDialog = false }) { Text("Отмена") } }
        )
    }
}

private fun loadCustomAgents(raw: String): List<AgentProfile> = runCatching {
    val array = JSONArray(raw)
    (0 until array.length()).mapNotNull { index ->
        val obj = array.optJSONObject(index) ?: return@mapNotNull null
        val id = obj.optString("id").takeIf { it.startsWith("custom-") } ?: return@mapNotNull null
        val name = obj.optString("name").trim().takeIf { it.isNotBlank() } ?: return@mapNotNull null
        val description = obj.optString("description").trim().takeIf { it.isNotBlank() } ?: return@mapNotNull null
        AgentProfile(id, name, description, false)
    }.take(100)
}.getOrDefault(emptyList())

private fun saveCustomAgents(agents: List<AgentProfile>): String {
    val array = JSONArray()
    agents.take(100).forEach { agent ->
        array.put(JSONObject().put("id", agent.id).put("name", agent.name).put("description", agent.description))
    }
    return array.toString()
}
