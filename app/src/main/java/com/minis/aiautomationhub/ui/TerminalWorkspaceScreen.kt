package com.minis.aiautomationhub.ui

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.minis.aiautomationhub.workspace.TermuxCommandOutcome
import com.minis.aiautomationhub.workspace.WorkspaceFileEntry
import com.minis.aiautomationhub.workspace.WorkspaceFileService
import com.minis.aiautomationhub.workspace.WorkspaceResult
import com.minis.aiautomationhub.workspace.TermuxCommandRequest
import com.minis.aiautomationhub.workspace.TermuxExternalBackend
import kotlinx.coroutines.launch
import java.io.File

/** Manual Termux console. Every dispatch requires an explicit, command-specific confirmation. */
@Composable
fun TerminalWorkspaceScreen(context: Context) {
    val backend = remember(context) { TermuxExternalBackend(context.applicationContext) }
    val availability = remember(context) { backend.inspectAvailability() }
    val scope = rememberCoroutineScope()
    val workspace = remember(context) {
        WorkspaceFileService(File(context.filesDir, "workspace"))
    }
    var workspaceEntries by remember { mutableStateOf<List<WorkspaceFileEntry>>(emptyList()) }
    var workspacePath by remember { mutableStateOf("README.md") }
    var workspaceContent by remember { mutableStateOf("") }
    var workspaceMessage by remember { mutableStateOf("") }
    var showWorkspaceSaveConfirmation by remember { mutableStateOf(false) }
    var showWorkspaceDeleteConfirmation by remember { mutableStateOf(false) }

    fun refreshWorkspace(): Boolean = when (val listing = workspace.list()) {
        is WorkspaceResult.Success<*> -> {
            workspaceEntries = (listing.value as? List<*>)?.filterIsInstance<WorkspaceFileEntry>().orEmpty()
            true
        }
        is WorkspaceResult.Failure -> {
            workspaceMessage = listing.message
            false
        }
    }

    fun openWorkspaceFile(path: String) {
        workspacePath = path
        when (val read = workspace.read(path)) {
            is WorkspaceResult.Success<*> -> {
                workspaceContent = read.value as? String ?: ""
                workspaceMessage = "Файл открыт"
            }
            is WorkspaceResult.Failure -> {
                workspaceContent = ""
                workspaceMessage = read.message
            }
        }
    }

    LaunchedEffect(workspace) { refreshWorkspace() }

    var executable by remember { mutableStateOf("\$PREFIX/bin/ls") }
    var arguments by remember { mutableStateOf("-la") }
    var workingDirectory by remember { mutableStateOf("~") }
    var label by remember { mutableStateOf("Проверка рабочей области") }
    var showConfirmation by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<TermuxCommandOutcome?>(null) }

    val argumentVector = remember(arguments) { arguments.lineSequence().filter { it.isNotEmpty() }.toList() }
    val request = remember(executable, argumentVector, workingDirectory, label) {
        TermuxCommandRequest(
            executable = executable,
            arguments = argumentVector,
            workingDirectory = workingDirectory,
            timeoutMs = 30_000L,
            maxOutputChars = 8_000,
            label = label
        )
    }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("ТЕРМИНАЛ / TERMUX")
        Text(
            when {
                !availability.installed -> "Termux не установлен. Установите Termux отдельно; команды не выполняются внутри AI Automation Hub."
                !availability.runCommandPermissionGranted -> "Termux найден, но разрешение RUN_COMMAND не предоставлено. Проверьте разрешения Android и настройку allow-external-apps в Termux."
                else -> "Termux и разрешение RUN_COMMAND обнаружены. Настройку allow-external-apps нельзя проверить заранее; если она выключена, запуск вернёт явную ошибку."
            }
        )
        Text("Команда запускается в установленном Termux, а не в песочнице AI Automation Hub. Каждый запуск требует отдельного подтверждения.")
        Text("ФАЙЛЫ ПРОЕКТА / ПРИВАТНАЯ ОБЛАСТЬ")
        Text("Файлы ниже хранятся в приватной области AI Automation Hub. Они не доступны Termux напрямую: у Termux отдельная песочница.")
        OutlinedTextField(
            value = workspacePath,
            onValueChange = { workspacePath = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Относительный путь файла") },
            singleLine = true
        )
        OutlinedTextField(
            value = workspaceContent,
            onValueChange = { workspaceContent = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Содержимое файла") },
            minLines = 4,
            maxLines = 12
        )
        Button(onClick = { openWorkspaceFile(workspacePath) }, modifier = Modifier.fillMaxWidth()) {
            Text("Открыть файл")
        }
        Button(onClick = { showWorkspaceSaveConfirmation = true }, modifier = Modifier.fillMaxWidth()) {
            Text("Сохранить файл")
        }
        Button(
            onClick = { showWorkspaceDeleteConfirmation = true },
            enabled = workspacePath.isNotBlank(),
            modifier = Modifier.fillMaxWidth()
        ) { Text("Удалить файл") }
        if (workspaceMessage.isNotBlank()) Text(workspaceMessage)
        workspaceEntries.filterNot { it.isDirectory }.take(30).forEach { entry ->
            TextButton(onClick = { openWorkspaceFile(entry.path) }) {
                Text("${entry.path} · ${entry.sizeBytes} B")
            }
        }
        Spacer(Modifier.height(8.dp))
        Text("ЗАПУСК КОМАНДЫ")
        OutlinedTextField(
            value = executable,
            onValueChange = { executable = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Исполняемый файл (например, \$PREFIX/bin/ls)") },
            singleLine = true
        )
        OutlinedTextField(
            value = arguments,
            onValueChange = { arguments = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Аргументы — по одному на строку") },
            minLines = 2
        )
        OutlinedTextField(
            value = workingDirectory,
            onValueChange = { workingDirectory = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Рабочий каталог Termux") },
            singleLine = true
        )
        OutlinedTextField(
            value = label,
            onValueChange = { label = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Причина запуска") },
            singleLine = true
        )
        Button(
            onClick = { showConfirmation = true },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth()
        ) { Text("Проверить и запустить") }

        if (busy) CircularProgressIndicator()
        result?.let { outcome ->
            Spacer(Modifier.height(4.dp))
            when (outcome) {
                is TermuxCommandOutcome.Completed -> {
                    Text("Код завершения: ${outcome.exitCode}")
                    if (outcome.outputTruncated) Text("Вывод сокращён до установленного лимита.")
                    if (outcome.stdout.isNotEmpty()) Text("STDOUT\n${outcome.stdout}")
                    if (outcome.stderr.isNotEmpty()) Text("STDERR\n${outcome.stderr}")
                    if (outcome.stdout.isEmpty() && outcome.stderr.isEmpty()) Text("Команда не вернула текстовый вывод.")
                }
                is TermuxCommandOutcome.Failed -> Text("Не выполнено [${outcome.code}]: ${outcome.message}")
                is TermuxCommandOutcome.TimedOutMayStillBeRunning ->
                    Text("Тайм-аут через ${outcome.timeoutMs} мс. Это не подтверждает остановку процесса: Termux может продолжать работу.")
            }
        }
    }

    if (showWorkspaceSaveConfirmation) {
        AlertDialog(
            onDismissRequest = { showWorkspaceSaveConfirmation = false },
            title = { Text("Сохранить файл?") },
            text = { Text("Записать «${workspacePath}» в приватную рабочую область приложения? Замена существующего файла требует отдельного подтверждения.") },
            confirmButton = {
                TextButton(onClick = {
                    showWorkspaceSaveConfirmation = false
                    when (val saved = workspace.write(workspacePath, workspaceContent, overwriteApproved = true)) {
                        is WorkspaceResult.Success<*> -> {
                            if (refreshWorkspace()) workspaceMessage = "Файл сохранён"
                        }
                        is WorkspaceResult.Failure -> workspaceMessage = saved.message
                    }
                }) { Text("Сохранить") }
            },
            dismissButton = { TextButton(onClick = { showWorkspaceSaveConfirmation = false }) { Text("Отмена") } }
        )
    }

    if (showWorkspaceDeleteConfirmation) {
        AlertDialog(
            onDismissRequest = { showWorkspaceDeleteConfirmation = false },
            title = { Text("Удалить файл?") },
            text = { Text("Удалить «${workspacePath}»? Это действие нельзя отменить.") },
            confirmButton = {
                TextButton(onClick = {
                    showWorkspaceDeleteConfirmation = false
                    when (val deleted = workspace.delete(workspacePath, deletionApproved = true)) {
                        is WorkspaceResult.Success<*> -> {
                            workspaceContent = ""
                            if (refreshWorkspace()) workspaceMessage = "Файл удалён"
                        }
                        is WorkspaceResult.Failure -> workspaceMessage = deleted.message
                    }
                }) { Text("Удалить") }
            },
            dismissButton = { TextButton(onClick = { showWorkspaceDeleteConfirmation = false }) { Text("Отмена") } }
        )
    }

    if (showConfirmation) {
        AlertDialog(
            onDismissRequest = { showConfirmation = false },
            title = { Text("Подтвердить выполнение команды?") },
            text = {
                Text(
                    "Исполняемый файл: ${request.executable}\n" +
                        "Аргументы:\n${request.arguments.joinToString("\n").ifEmpty { "(нет)" }}\n" +
                        "Каталог: ${request.workingDirectory}\nПричина: ${request.label}\n\n" +
                        "Команда выполняется с правами Termux и может изменять его файлы или обращаться к сети. Не помещайте пароли и токены в аргументы: они могут попасть в историю или список процессов Termux."
                )
            },
            confirmButton = {
                TextButton(
                    enabled = !busy,
                    onClick = {
                        showConfirmation = false
                        busy = true
                        result = null
                        scope.launch {
                            result = backend.execute(request, approved = true)
                            busy = false
                        }
                    }
                ) { Text("Разрешить запуск") }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmation = false }) { Text("Отмена") }
            }
        )
    }
}
