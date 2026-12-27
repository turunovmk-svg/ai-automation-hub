package com.minis.aiautomationhub.security

import com.minis.aiautomationhub.mcp.McpClient
import com.minis.aiautomationhub.mcp.McpToolCallResult
import com.minis.aiautomationhub.mcp.McpToolsResult
import com.minis.aiautomationhub.integration.connectors.ConnectorRegistry
import com.minis.aiautomationhub.secret.CredentialStore
import com.minis.aiautomationhub.secret.SecretMasker
import kotlinx.coroutines.CancellationException
import java.time.Instant

/**
 * Главный страж безопасности агента.
 *
 * Объединяет все механизмы безопасности:
 * 1. Проверка прав доступа (AuthorizationChecker)
 * 2. Защита от инъекции подсказок (PromptInjectionGuard)
 * 3. Маскирование секретов (SecretMasker, SecretSanitizer)
 * 4. Ограничения ресурсов (ResourceLimiter)
 * 5. Изоляция подключений (ConnectionIsolation)
 *
 * Все проверки выполняются на уровне исполнения. Неразрешённые действия
 * блокируются, даже если AI предлагает их выполнить.
 */
class SecurityGuard(
    private val authorizationChecker: AuthorizationChecker,
    private val promptInjectionGuard: PromptInjectionGuard = PromptInjectionGuard,
    private val secretMasker: SecretMasker = SecretMasker,
    private val resourceLimiter: ResourceLimiter = ResourceLimiter(),
    private val connectionIsolation: ConnectionIsolation = ConnectionIsolation()
) {

    private val activeOperations = ConcurrentHashMap<String, ActiveOperation>()

    /**
     * Выполняет полную проверку безопасности перед вызовом инструмента.
     *
     * @param context контекст безопасности
     * @param parameters параметры вызова (будут маскированы если содержат секреты)
     * @param userConfirmationResolver функция для получения подтверждения пользователя
     * @return результат проверки с параметрами, безопасными для передачи
     */
    suspend fun authorizeAndSanitize(
        context: SecurityContext,
        parameters: Map<String, Any>,
        userConfirmationResolver: (ConfirmationRequest) -> Boolean = { _ -> false }
    ): SecurityAuthorizationResult {
        // 1. Проверка прав доступа
        val decision = authorizationChecker.checkPermission(context)

        when (decision) {
            is SecurityDecision.Denied -> {
                return SecurityAuthorizationResult.Blocked(
                    reason = decision.reason,
                    decision = decision
                )
            }
            is SecurityDecision.RequiresConfirmation -> {
                val confirmationRequest = ConfirmationRequest(
                    confirmationId = decision.confirmationId,
                    prompt = decision.prompt,
                    riskLevel = decision.riskLevel,
                    permissionRequirement = decision.permissionRequirement
                )
                val userApproved = userConfirmationResolver(confirmationRequest)
                val confirmDecision = authorizationChecker.confirmOperation(
                    confirmationId = decision.confirmationId,
                    userApproved = userApproved
                )
                if (confirmDecision is SecurityDecision.Denied) {
                    return SecurityAuthorizationResult.Blocked(
                        reason = confirmDecision.reason,
                        decision = confirmDecision
                    )
                }
                // Подтверждено - продолжаем
            }
            is SecurityDecision.Restricted -> {
                return SecurityAuthorizationResult.Restricted(
                    maxCalls = decision.maxCalls,
                    maxDataSizeBytes = decision.maxDataSizeBytes,
                    timeoutMs = decision.timeoutMs,
                    reason = decision.reason
                )
            }
            is SecurityDecision.Allowed -> Unit
        }

        // 2. Проверка паттернов инъекции в параметрах
        val injectionCheck = checkParametersForInjection(parameters)
        if (injectionCheck is InjectionCheckResult.Dangerous) {
            return SecurityAuthorizationResult.Blocked(
                reason = "Обнаружены опасные паттерны в параметрах: ${injectionCheck.detectedPatterns.size}",
                decision = SecurityDecision.Denied(
                    reason = "Prompt injection detected",
                    requiredPermission = null,
                    requiredRiskLevel = null
                )
            }
        }

        // 3. Маскирование секретов в параметрах
        val sanitizedParams = maskSecretsInParameters(parameters, context)

        // 4. Проверка ограничений ресурсов
        val resourceCheck = resourceLimiter.checkLimits(context, parameters.size)
        if (!resourceCheck.allowed) {
            return SecurityAuthorizationResult.Blocked(
                reason = resourceCheck.reason,
                decision = SecurityDecision.Denied(
                    reason = resourceCheck.reason,
                    requiredPermission = null,
                    requiredRiskLevel = null
                )
            )
        }

        // 5. Проверка изоляции подключений
        val isolationCheck = connectionIsolation.checkIsolation(
            context.connectionId,
            parameters
        )
        if (!isolationCheck.isolated) {
            return SecurityAuthorizationResult.Blocked(
                reason = isolationCheck.reason,
                decision = SecurityDecision.Denied(
                    reason = isolationCheck.reason,
                    requiredPermission = null,
                    requiredRiskLevel = null
                )
            )
        }

        // 6. Регистрируем активную операцию
        val operationId = java.util.UUID.randomUUID().toString()
        val activeOp = ActiveOperation(
            id = operationId,
            context = context,
            startedAt = Instant.now(),
            parameters = sanitizedParams
        )
        activeOperations[operationId] = activeOp

        return SecurityAuthorizationResult.Authorized(
            operationId = operationId,
            parameters = sanitizedParams,
            resourceLimits = resourceCheck,
            context = context
        )
    }

    /**
     * Проверяет результат выполнения инструмента на утечки секретов и инъекции.
     *
     * @param operationId идентификатор операции (из authorizeAndSanitize)
     * @param result результат выполнения инструмента
     * @return безопасный результат с маскированными секретами
     */
    fun sanitizeResult(
        operationId: String,
        result: Any?
    ): SecuritySanitizedResult {
        val activeOp = activeOperations.remove(operationId)

        val sanitizedText = if (result != null) {
            val text = result.toString()
            // Проверяем на инъекцию в результате
            val injectionCheck = promptInjectionGuard.checkForInjection(text, "tool_result")
            val masked = SecretMasker.mask(text)
            when (injectionCheck) {
                is InjectionCheckResult.Dangerous -> {
                    "Результат заблокирован: обнаружены опасные паттерны (${injectionCheck.detectedPatterns.size})"
                }
                else -> masked
            }
        } else {
            ""
        }

        return SecuritySanitizedResult(
            operationId = operationId,
            sanitizedResult = sanitizedText,
            secretsMasked = secretMasker.containsUnmaskedSecret(result?.toString() ?: "", emptyMap()),
            injectionDetected = result != null &&
                promptInjectionGuard.checkForInjection(result.toString(), "tool_result") is InjectionCheckResult.Dangerous
        )
    }

    /**
     * Отменяет активную операцию.
     *
     * @param operationId идентификатор операции
     * @param reason причина отмены
     */
    fun cancelOperation(operationId: String, reason: String = "Отменено пользователем"): Boolean {
        val activeOp = activeOperations.remove(operationId)
        return activeOp != null
    }

    /**
     * Проверяет, не превышено ли время выполнения операции.
     */
    fun checkTimeout(operationId: String, maxTimeoutMs: Long): Boolean {
        val activeOp = activeOperations[operationId] ?: return false
        val elapsed = System.currentTimeMillis() - activeOp.startedAt.toEpochMilli()
        return elapsed > maxTimeoutMs
    }

    /**
     * Возвращает все активные операции (для мониторинга).
     */
    fun getActiveOperations(): List<ActiveOperation> {
        return activeOperations.values.toList()
    }

    // ==================== PRIVATE ====================

    private fun checkParametersForInjection(parameters: Map<String, Any>): InjectionCheckResult {
        val allText = parameters.values.joinToString("\n") { it.toString() }
        return promptInjectionGuard.checkForInjection(allText, "tool_parameters")
    }

    private fun maskSecretsInParameters(
        parameters: Map<String, Any>,
        context: SecurityContext
    ): Map<String, Any> {
        val secretNames = mutableSetOf<String>()
        // Собираем известные имена секретов из контекста и параметров
        for ((key, value) in parameters) {
            val valueStr = value.toString()
            val secretPattern = java.util.regex.Pattern.compile("""\{\{\s*secret:([A-Za-z0-9_.-]+)\s*}}""")
            val matcher = secretPattern.matcher(valueStr)
            while (matcher.find()) {
                secretNames.add(matcher.groupValues[1])
            }
        }
        return authorizationChecker.sanitizeParameters(parameters, secretNames)
    }

    /**
     * Активная операция в системе безопасности.
     */
    data class ActiveOperation(
        val id: String,
        val context: SecurityContext,
        val startedAt: Instant,
        val parameters: Map<String, Any>
    )
}

/**
 * Résultat авторизации безопасности.
 */
sealed class SecurityAuthorizationResult {
    /** Операция разрешена, параметры безопасны для передачи. */
    data class Authorized(
        val operationId: String,
        val parameters: Map<String, Any>,
        val resourceLimits: ResourceLimitCheck,
        val context: SecurityContext
    ) : SecurityAuthorizationResult()

    /** Операция заблокирована. */
    data class Blocked(
        val reason: String,
        val decision: SecurityDecision
    ) : SecurityAuthorizationResult()

    /** Операция ограничена (ограничения ресурсов). */
    data class Restricted(
        val maxCalls: Int,
        val maxDataSizeBytes: Long,
        val timeoutMs: Long,
        val reason: String
    ) : SecurityAuthorizationResult()
}

/**
 * Résultat проверки ограничений ресурсов.
 */
data class ResourceLimitCheck(
    val allowed: Boolean,
    val reason: String? = null,
    val maxCalls: Int = Int.MAX_VALUE,
    val maxDataSizeBytes: Long = Long.MAX_VALUE,
    val timeoutMs: Long = 60_000
)

/**
 * Результат санитизации результата инструмента.
 */
data class SecuritySanitizedResult(
    val operationId: String,
    val sanitizedResult: String,
    val secretsMasked: Boolean,
    val injectionDetected: Boolean
)

/**
 * Запрос на подтверждение операции.
 */
data class ConfirmationRequest(
    val confirmationId: String,
    val prompt: String,
    val riskLevel: RiskLevel,
    val permissionRequirement: PermissionRequirement
)

/**
 * Ограничитель ресурсов: количество вызовов, время выполнения, размер данных.
 */
class ResourceLimiter {

    private val maxCallsPerOperation: Int = 1000
    private val maxDataSizeBytes: Long = 10_000_000 // 10 MB
    private val defaultTimeoutMs: Long = 60_000 // 1 минута

    /**
     * Проверяет ограничения ресурсов для операции.
     */
    fun checkLimits(context: SecurityContext, parameterCount: Int): ResourceLimitCheck {
        val rule = StandardSecurityRules.rules[context.toolName ?: ""]
        val maxCalls = rule?.maxCallsPerSession ?: maxCallsPerOperation
        val maxDataSize = rule?.maxDataSizeBytes ?: maxDataSizeBytes
        val timeoutMs = rule?.timeoutMs ?: defaultTimeoutMs

        // Проверяем размер параметров
        if (parameterCount > maxDataSize / 100) { // грубая оценка
            return ResourceLimitCheck(
                allowed = false,
                reason = "Размер параметров превышает допустимый лимит",
                maxCalls = maxCalls,
                maxDataSizeBytes = maxDataSize,
                timeoutMs = timeoutMs
            )
        }

        return ResourceLimitCheck(
            allowed = true,
            maxCalls = maxCalls,
            maxDataSizeBytes = maxDataSize,
            timeoutMs = timeoutMs
        )
    }
}

/**
 * Изоляция конфигураций разных подключений.
 *
 * Гарантирует, что одно подключение не может получить доступ к данным
 * другого подключения.
 */
class ConnectionIsolation {

    private val connectionData = ConcurrentHashMap<String, MutableMap<String, Any>>()

    /**
     * Проверяет изоляцию для операции.
     */
    fun checkIsolation(
        currentConnectionId: String?,
        parameters: Map<String, Any>
    ): IsolationResult {
        // Проверяем, нет ли в параметрах ссылок на другие подключения
        for ((key, value) in parameters) {
            val valueStr = value.toString()
            // Поиск ссылок на connection_id в параметрах
            val connPattern = java.util.regex.Pattern.compile("""connection[_-]?id["']?\s*[:=]\s*["']([^"']+)["']""", java.util.regex.Pattern.CASE_INSENSITIVE)
            val matcher = connPattern.matcher(valueStr)
            while (matcher.find()) {
                val referencedConnId = matcher.groupValues[1]
                if (currentConnectionId != null && referencedConnId != currentConnectionId) {
                    return IsolationResult(
                        isolated = false,
                        reason = "Попытка доступа к другому подключению: $referencedConnId"
                    )
                }
            }
        }
        return IsolationResult(isolated = true)
    }

    /**
     * Сохраняет данные подключения (изолированно).
     */
    fun storeConnectionData(connectionId: String, key: String, value: Any) {
        connectionData.getOrPut(connectionId) { mutableMapOf() }[key] = value
    }

    /**
     * Получает данные подключения (только для своего подключения).
     */
    fun getConnectionData(connectionId: String, key: String): Any? {
        return connectionData[connectionId]?.get(key)
    }

    /**
     * Удаляет данные подключения.
     */
    fun removeConnectionData(connectionId: String) {
        connectionData.remove(connectionId)
    }
}

/**
 * Результат проверки изоляции.
 */
data class IsolationResult(
    val isolated: Boolean,
    val reason: String? = null
)

/**
 * Сохраняет активную операцию для отмены.
 */
fun SecurityGuard.registerCancellable(
    operationId: String,
    context: SecurityContext,
    cancellationHandler: () -> Unit
) {
    val activeOp = ActiveOperation(
        id = operationId,
        context = context,
        startedAt = Instant.now(),
        parameters = emptyMap()
    )
    // Сохраняем обработчик отмены (в реальной реализации через корутины)
    activeOperations[operationId] = activeOp
}

/**
 * Исключение отмены операции по соображениям безопасности.
 */
class SecurityCancellationException(message: String) : CancellationException(message)
