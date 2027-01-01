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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.minis.aiautomationhub.workspace.TermuxCommandOutcome
import com.minis.aiautomationhub.workspace.TermuxCommandRequest
import com.minis.aiautomationhub.workspace.TermuxExternalBackend
import kotlinx.coroutines.launch

/** Manual Termux console. Every dispatch requires an explicit, command-specific confirmation. */
@Composable
fun TerminalWorkspaceScreen(context: Context) {
    val backend = remember(context) { TermuxExternalBackend(context.applicationContext) }
    val scope = rememberCoroutineScope()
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
        Text("РАБОЧАЯ ОБЛАСТЬ / TERMUX")
        Text("Команда запускается в установленном Termux, а не в песочнице AI Automation Hub. Перед запуском требуется подтверждение Android для RUN_COMMAND и включённая в Termux настройка allow-external-apps.")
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

    if (showConfirmation) {
        AlertDialog(
            onDismissRequest = { showConfirmation = false },
            title = { Text("Подтвердить выполнение команды?") },
            text = {
                Text(
                    "Исполняемый файл: ${request.executable}\n" +
                        "Аргументы:\n${request.arguments.joinToString("\n").ifEmpty { "(нет)" }}\n" +
                        "Каталог: ${request.workingDirectory}\nПричина: ${request.label}\n\n" +
                        "Команда выполняется с правами Termux и может изменять его файлы или обращаться к сети."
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
