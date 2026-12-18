package com.minis.aiautomationhub.script

/**
 * Static, local-only execution preview. It never runs a step, resolves a secret,
 * performs a network request, or includes user data in its findings.
 */
data class WorkflowPreflightReport(
    val totalSteps: Int,
    val networkSteps: Int,
    val browserSteps: Int,
    val androidActions: Int,
    val externalWrites: Int,
    val confirmationSteps: Int,
    val secretReferences: Int,
    val warnings: List<String>
) {
    val hasBlockingIssues: Boolean get() = warnings.any { it.startsWith("ОШИБКА:") }
}

object WorkflowPreflight {
    private val secretReference = Regex("""\{\{secret:[^}]+}}""", RegexOption.IGNORE_CASE)

    fun analyze(script: ScriptDefinition): WorkflowPreflightReport {
        var totalSteps = 0
        var networkSteps = 0
        var browserSteps = 0
        var androidActions = 0
        var externalWrites = 0
        var confirmationSteps = 0
        val warnings = linkedSetOf<String>()

        fun visit(steps: List<ScriptStep>) {
            steps.forEach { step ->
                totalSteps++
                when (step) {
                    is ScriptStep.HttpRequest -> {
                        networkSteps++
                        val method = step.method.trim().uppercase()
                        if (method !in setOf("GET", "HEAD", "OPTIONS")) externalWrites++
                        if (method.isBlank()) warnings += "ОШИБКА: HTTP-шаг содержит пустой метод."
                    }
                    is ScriptStep.BrowserAction -> {
                        browserSteps++
                        if (step.operation != BrowserOperation.READ_TEXT) {
                            externalWrites++
                            confirmationSteps++
                        }
                    }
                    is ScriptStep.AndroidAppAction -> {
                        androidActions++
                        if (step.operation in setOf(
                                AndroidActionOperation.CLICK_TEXT,
                                AndroidActionOperation.CLICK_VIEW_ID,
                                AndroidActionOperation.SET_TEXT_BY_VIEW_ID
                            )
                        ) {
                            externalWrites++
                        }
                        if (step.requireConfirmation) {
                            confirmationSteps++
                        } else {
                            warnings += "ПРЕДУПРЕЖДЕНИЕ: действие Android настроено без дополнительного подтверждения."
                        }
                    }
                    is ScriptStep.XPublishText -> {
                        externalWrites++
                        confirmationSteps++
                    }
                    is ScriptStep.OpenUrl -> {
                        if (step.url.isBlank()) warnings += "ОШИБКА: шаг открытия ссылки не содержит URL."
                    }
                    is ScriptStep.UserConfirmation -> {
                        confirmationSteps++
                        visit(step.onConfirm)
                        visit(step.onCancel)
                    }
                    is ScriptStep.Condition -> {
                        visit(step.onTrue)
                        visit(step.onFalse)
                    }
                    is ScriptStep.Loop -> {
                        if (step.count !in 0..MAX_LOOP_ITERATIONS) {
                            warnings += "ПРЕДУПРЕЖДЕНИЕ: число итераций цикла будет ограничено движком."
                        }
                        visit(step.body)
                    }
                    is ScriptStep.Foreach -> visit(step.body)
                    is ScriptStep.Delay -> {
                        if (step.ms < 0L || step.ms > MAX_DELAY_MS) {
                            warnings += "ПРЕДУПРЕЖДЕНИЕ: задержка будет ограничена допустимым диапазоном."
                        }
                    }
                    else -> Unit
                }
            }
        }

        visit(script.steps)

        if (script.steps.isEmpty()) warnings += "ОШИБКА: сценарий пуст — выполнять нечего."
        if (totalSteps > MAX_STEPS_PER_RUN) {
            warnings += "ПРЕДУПРЕЖДЕНИЕ: количество описанных шагов превышает лимит одного запуска."
        }

        val structuralErrors = runCatching {
            ScriptGraphValidator.validate(script).count { it.severity == Severity.ERROR }
        }.getOrElse {
            warnings += "ОШИБКА: не удалось завершить структурную проверку сценария."
            1
        }
        if (structuralErrors > 0) {
            warnings += "ОШИБКА: структурных проблем сценария: $structuralErrors. Исправь их до запуска."
        }
        if (networkSteps > 0) {
            warnings += "СЕТЬ: сценарий содержит $networkSteps HTTP-шаг(ов); проверка не подтверждает доступность адресов или ответ сервера."
        }
        if (externalWrites > 0) {
            warnings += "ВНЕШНИЕ ИЗМЕНЕНИЯ: обнаружено до $externalWrites потенциально изменяющих состояние действия(й). Проверь получателей и параметры."
        }
        if (confirmationSteps > 0) {
            warnings += "ПОДТВЕРЖДЕНИЯ: в сценарии есть $confirmationSteps явных или встроенных подтверждений."
        }

        // Count placeholders only. Never return placeholder names, values, URLs or request bodies.
        val serialized = runCatching { ModelGson.gson.toJson(script) }.getOrDefault("")
        val secretReferences = secretReference.findAll(serialized).count()
        if (secretReferences > 0) {
            warnings += "СЕКРЕТЫ: обнаружено $secretReferences ссылок на защищённые значения; их содержимое не читается этой проверкой."
        }

        return WorkflowPreflightReport(
            totalSteps = totalSteps,
            networkSteps = networkSteps,
            browserSteps = browserSteps,
            androidActions = androidActions,
            externalWrites = externalWrites,
            confirmationSteps = confirmationSteps,
            secretReferences = secretReferences,
            warnings = warnings.toList()
        )
    }
}
