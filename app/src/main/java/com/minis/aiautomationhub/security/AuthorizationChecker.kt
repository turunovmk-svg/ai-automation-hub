package com.minis.aiautomationhub.security

import com.minis.aiautomationhub.mcp.McpClient
import com.minis.aiautomationhub.mcp.McpConnectionState
import com.minis.aiautomationhub.integration.connectors.ConnectorRegistry
import com.minis.aiautomationhub.integration.connectors.ConnectorAuthState
import com.minis.aiautomationhub.secret.CredentialStore
import com.minis.aiautomationhub.secret.SecretMasker
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap

/**
 * Проверка прав доступа перед выполнением операций.
 *
 * Выполняет предварительную проверку:
 * 1. Наличие требуемых разрешений для инструмента/операции
 * 2. Состояние подключения (подключен, авторизован, ошибка)
 * 3. Наличие необходимых секретов (токены, API-ключи)
 * 4. Лимиты ресурсов (количество вызовов, размер данных)
 * 5. Изоляция конфигураций разных подключений
 *
 * Все проверки выполняются на уровне исполнения, а не только скрывают
 * элементы в интерфейсе. Неразрешённые действия блокируются.
 */
class AuthorizationChecker(
    private val credentialStore: CredentialStore,
    private val mcpClient: McpClient?,
    private val connectorRegistry: ConnectorRegistry?,
    private val securityRules: Map<String, SecurityRule> = StandardSecurityRules.rules
) {

    private val securityEvents = ConcurrentHashMap<String, SecurityEvent>()
    private val callCounters = ConcurrentHashMap<String, MutableList<Long>>()
    private val sessionCounters = ConcurrentHashMap<String, MutableList<Long>>()
    private val pendingConfirmations = PendingConfirmationRegistry()

    companion object {
        val rules: Map<String, SecurityRule> = mapOf(
            StandardSecurityRules.HTTP_REQUEST.toolName to StandardSecurityRules.HTTP_REQUEST,
            StandardSecurityRules.LAUNCH_APP.toolName to StandardSecurityRules.LAUNCH_APP,
            StandardSecurityRules.ANDROID_ACTION.toolName to StandardSecurityRules.ANDROID_ACTION,
            StandardSecurityRules.X_PUBLISH.toolName to StandardSecurityRules.X_PUBLISH,
            StandardSecurityRules.DELAY.toolName to StandardSecurityRules.DELAY,
            StandardSecurityRules.LOG.toolName to StandardSecurityRules.LOG
        )
    }

    /**
     * Проверяет, разрешена ли операция перед выполнением.
     *
     * @param context контекст безопасности операции
     * @return решение системы безопасности (разрешено, требует подтверждения, заблокировано)
     */
    fun checkPermission(context: SecurityContext): SecurityDecision {
        // Записываем событие безопасности
        val eventId = java.util.UUID.randomUUID().toString()

        // 1. Проверяем правило безопасности для инструмента
        val rule = securityRules[context.toolName ?: ""]
        if (rule == null) {
            val decision = SecurityDecision.Denied(
                reason = "Инструмент '${context.toolName}' не зарегистрирован в правилах безопасности",
                requiredPermission = null,
                requiredRiskLevel = null
            )
            recordEvent(SecurityEvent.create(
                userId = context.userId,
                sessionId = context.sessionId,
                connectionId = context.connectionId,
                toolName = context.toolName,
                operation = context.operation,
                riskLevel = context.riskLevel,
                decision = decision
            ))
            return decision
        }

        // 2. Проверяем, разрешена ли операция для этого инструмента
        if (context.operation != null && !rule.allowedOperations.contains(context.operation!!)) {
            val decision = SecurityDecision.Denied(
                reason = "Операция '${context.operation}' не разрешена для инструмента '${context.toolName}'",
                requiredPermission = rule.permissionRequirement.type,
                requiredRiskLevel = rule.permissionRequirement.riskLevel
            )
            recordEvent(SecurityEvent.create(
                userId = context.userId,
                sessionId = context.sessionId,
                connectionId = context.connectionId,
                toolName = context.toolName,
                operation = context.operation,
                riskLevel = context.riskLevel,
                decision = decision
            ))
            return decision
        }

        // 3. Проверяем лимиты вызовов
        val callLimitCheck = checkCallLimits(context, rule)
        if (callLimitCheck is SecurityDecision.Denied) {
            recordEvent(SecurityEvent.create(
                userId = context.userId,
                sessionId = context.sessionId,
                connectionId = context.connectionId,
                toolName = context.toolName,
                operation = context.operation,
                riskLevel = context.riskLevel,
                decision = callLimitCheck
            ))
            return callLimitCheck
        }

        // 4. Проверяем состояние подключения
        val connectionCheck = checkConnectionState(context)
        if (connectionCheck is SecurityDecision.Denied) {
            recordEvent(SecurityEvent.create(
                userId = context.userId,
                sessionId = context.sessionId,
                connectionId = context.connectionId,
                toolName = context.toolName,
                operation = context.operation,
                riskLevel = context.riskLevel,
                decision = connectionCheck
            ))
            return connectionCheck
        }

        // 5. Проверяем наличие необходимых секретов
        val secretCheck = checkSecretAvailability(context, rule)
        if (secretCheck is SecurityDecision.Denied) {
            recordEvent(SecurityEvent.create(
                userId = context.userId,
                sessionId = context.sessionId,
                connectionId = context.connectionId,
                toolName = context.toolName,
                operation = context.operation,
                riskLevel = context.riskLevel,
                decision = secretCheck
            ))
            return secretCheck
        }

        // 6. Определяем, требуется ли подтверждение
        if (rule.permissionRequirement.requiresExplicitConfirmation ||
            context.riskLevel == RiskLevel.DESTRUCTIVE ||
            context.riskLevel == RiskLevel.EXTERNAL_ACTION
        ) {
            val confirmationId = java.util.UUID.randomUUID().toString()
            val expiresAt = Instant.now().plusSeconds(300) // 5 минут на подтверждение
            pendingConfirmations.register(confirmationId, expiresAt)
            val decision = SecurityDecision.RequiresConfirmation(
                confirmationId = confirmationId,
                prompt = rule.permissionRequirement.description,
                riskLevel = rule.permissionRequirement.riskLevel,
                permissionRequirement = rule.permissionRequirement,
                expiresAt = expiresAt
            )
            recordEvent(SecurityEvent.create(
                userId = context.userId,
                sessionId = context.sessionId,
                connectionId = context.connectionId,
                toolName = context.toolName,
                operation = context.operation,
                riskLevel = context.riskLevel,
                decision = decision
            ))
            return decision
        }

        // 7. Операция разрешена
        val decision = SecurityDecision.Allowed(
            reason = "Операция разрешена",
            conditions = mapOf(
                "maxCallsPerSession" to rule.maxCallsPerSession,
                "maxCallsPerHour" to rule.maxCallsPerHour,
                "maxDataSizeBytes" to rule.maxDataSizeBytes,
                "timeoutMs" to rule.timeoutMs
            )
        )
        recordEvent(SecurityEvent.create(
            userId = context.userId,
            sessionId = context.sessionId,
            connectionId = context.connectionId,
            toolName = context.toolName,
            operation = context.operation,
            riskLevel = context.riskLevel,
            decision = decision
        ))

        // Регистрируем вызов для лимитов
        recordCall(context)

        return decision
    }

    /**
     * Подтверждает операцию пользователем.
     *
     * @param confirmationId идентификатор подтверждения из SecurityDecision.RequiresConfirmation
     * @param userApproved решение пользователя
     * @return обновлённое решение (разрешено или отклонено)
     */
    fun confirmOperation(confirmationId: String, userApproved: Boolean): SecurityDecision {
        // A confirmation is a short-lived, single-use capability. A guessed, replayed or
        // expired identifier must never turn an arbitrary request into an allowed action.
        val validTicket = pendingConfirmations.consume(confirmationId, Instant.now())
        if (userApproved && validTicket) {
            return SecurityDecision.Allowed(
                reason = "Операция подтверждена пользователем",
                conditions = mapOf("confirmedByUser" to true)
            )
        }
        return SecurityDecision.Denied(
            reason = when {
                !userApproved -> "Операция отклонена пользователем"
                else -> "Подтверждение недействительно, истекло или уже использовано"
            },
            requiredPermission = null,
            requiredRiskLevel = null,
            canRequestConfirmation = false
        )
    }

    /**
     * Проверяет, заблокирована ли операция по шаблонам (prompt injection,dangerous patterns).
     */
    fun checkBlockedPatterns(
        toolName: String,
        operation: String?,
        parameters: Map<String, Any>
    ): SecurityDecision? {
        val rule = securityRules[toolName] ?: return null

        // Проверяем параметры на заблокированные паттерны
        for (pattern in rule.blockedPatterns) {
            val patternRegex = java.util.regex.Pattern.compile(pattern, java.util.regex.Pattern.CASE_INSENSITIVE)
            for ((key, value) in parameters) {
                val valueStr = value.toString()
                if (patternRegex.matcher(valueStr).find()) {
                    return SecurityDecision.Denied(
                        reason = "Параметр '$key' содержит запрещённый паттерн: $pattern",
                        requiredPermission = rule.permissionRequirement.type,
                        requiredRiskLevel = rule.permissionRequirement.riskLevel
                    )
                }
            }
        }
        return null
    }

    /**
     * Маскирует секреты в параметрах перед передачей в инструмент.
     *
     * Гарантирует, что секреты не попадают в логи или внешние запросы.
     */
    fun sanitizeParameters(
        parameters: Map<String, Any>,
        secretNames: Set<String>
    ): Map<String, Any> {
        val sanitized = mutableMapOf<String, Any>()
        for ((key, value) in parameters) {
            val valueStr = value.toString()
            val sanitizedValue = SecretMasker.mask(valueStr, secretNames.associate { it to "" })
            sanitized[key] = sanitizedValue
        }
        return sanitized
    }

    /**
     * Проверяет изоляцию конфигураций разных подключений.
     *
     * Возвращает true, если подключение изолировано и не может получить
     * доступ к данным другого подключения.
     */
    fun checkConnectionIsolation(
        connectionId: String,
        requestedConnectionId: String?
    ): Boolean {
        if (requestedConnectionId == null) return true
        return connectionId == requestedConnectionId
    }

    /**
     * Возвращает историю событий безопасности для аудита.
     */
    fun getSecurityEvents(userId: String, limit: Int = 100): List<SecurityEvent> {
        return securityEvents.values
            .filter { it.userId == userId }
            .sortedByDescending { it.timestamp.toEpochMilli() }
            .take(limit)
    }

    /**
     * Возвращает все события безопасности (для администратора).
     */
    fun getAllSecurityEvents(limit: Int = 100): List<SecurityEvent> {
        return securityEvents.values
            .sortedByDescending { it.timestamp.toEpochMilli() }
            .take(limit)
    }

    // ==================== PRIVATE ====================

    private fun checkCallLimits(context: SecurityContext, rule: SecurityRule): SecurityDecision? {
        val now = System.currentTimeMillis()
        val hourAgo = now - 3_600_000L

        // Проверяем лимит сессии
        val sessionCalls = sessionCounters.getOrPut(context.sessionId) { mutableListOf() }
        val recentSessionCalls = sessionCalls.filter { it > hourAgo }
        if (recentSessionCalls.size >= rule.maxCallsPerSession) {
            return SecurityDecision.Denied(
                reason = "Достигнут лимит вызовов в сессии (${rule.maxCallsPerSession})",
                requiredPermission = rule.permissionRequirement.type,
                requiredRiskLevel = rule.permissionRequirement.riskLevel
            )
        }

        // Проверяем лимит часа
        val hourCalls = callCounters.getOrPut(context.connectionId ?: "global") { mutableListOf() }
        val recentHourCalls = hourCalls.filter { it > hourAgo }
        if (recentHourCalls.size >= rule.maxCallsPerHour) {
            return SecurityDecision.Denied(
                reason = "Достигнут лимит вызовов в час (${rule.maxCallsPerHour})",
                requiredPermission = rule.permissionRequirement.type,
                requiredRiskLevel = rule.permissionRequirement.riskLevel
            )
        }

        return null
    }

    private fun checkConnectionState(context: SecurityContext): SecurityDecision? {
        context.connectionId?.let { connId ->
            // Проверяем MCP-подключение
            mcpClient?.let { mcp ->
                val state = mcp.getConnectionState(connId)
                if (state == McpConnectionState.DISCONNECTED) {
                    return SecurityDecision.Denied(
                        reason = "MCP-подключение '$connId' не установлено",
                        requiredPermission = context.permissionRequirement.type,
                        requiredRiskLevel = context.riskLevel
                    )
                }
                if (state == McpConnectionState.AUTH_FAILED) {
                    return SecurityDecision.Denied(
                        reason = "MCP-подключение '$connId': авторизация не пройдена",
                        requiredPermission = context.permissionRequirement.type,
                        requiredRiskLevel = context.riskLevel
                    )
                }
            }

            // Проверяем REST-коннектор
            connectorRegistry?.let { registry ->
                val connector = registry.get(connId)
                if (connector != null) {
                    val authState = connector.authState
                    if (authState == ConnectorAuthState.NOT_CONFIGURED) {
                        return SecurityDecision.Denied(
                            reason = "Коннектор '$connId' не настроен",
                            requiredPermission = context.permissionRequirement.type,
                            requiredRiskLevel = context.riskLevel
                        )
                    }
                    if (authState == ConnectorAuthState.FAILED || authState == ConnectorAuthState.DENIED) {
                        return SecurityDecision.Denied(
                            reason = "Коннектор '$connId': авторизация не удалась (${authState})",
                            requiredPermission = context.permissionRequirement.type,
                            requiredRiskLevel = context.riskLevel
                        )
                    }
                }
            }
        }
        return null
    }

    private fun checkSecretAvailability(context: SecurityContext, rule: SecurityRule): SecurityDecision? {
        // Для операций, требующих ACCOUNT_ACCESS или CRITICAL, проверяем наличие секретов
        when (rule.permissionRequirement.type) {
            PermissionType.ACCOUNT_ACCESS, PermissionType.CRITICAL -> {
                // Проверяем, что есть хоть один настроенный секрет
                val secretNames = credentialStore.secretNames()
                if (secretNames.isEmpty()) {
                    return SecurityDecision.Denied(
                        reason = "Нет настроенных секретов для операции '${context.toolName}'",
                        requiredPermission = rule.permissionRequirement.type,
                        requiredRiskLevel = rule.permissionRequirement.riskLevel
                    )
                }
            }
            else -> Unit
        }
        return null
    }

    private fun recordCall(context: SecurityContext) {
        val now = System.currentTimeMillis()
        val connKey = context.connectionId ?: "global"
        callCounters.getOrPut(connKey) { mutableListOf() }.add(now)
        sessionCounters.getOrPut(context.sessionId) { mutableListOf() }.add(now)
    }

    private fun recordEvent(event: SecurityEvent) {
        securityEvents[event.id] = event
        // Ограничиваем размер хранилища событий
        if (securityEvents.size > 10000) {
            val oldest = securityEvents.values
                .sortedBy { it.timestamp.toEpochMilli() }
                .take(1000)
            oldest.forEach { securityEvents.remove(it.id) }
        }
    }
}

/**
 * Résultat проверки权限 для отображения в интерфейсе.
 */
data class PermissionCheckResult(
    val allowed: Boolean,
    val requiresConfirmation: Boolean,
    val confirmationId: String?,
    val prompt: String?,
    val reason: String?,
    val riskLevel: RiskLevel
)

/**
 * Создаёт SecurityContext для операции инструмента.
 */
fun SecurityContext.create(
    userId: String,
    sessionId: String,
    connectionId: String?,
    toolName: String,
    operation: String?,
    riskLevel: RiskLevel,
    permissionRequirement: PermissionRequirement
): SecurityContext = SecurityContext(
    userId = userId,
    sessionId = sessionId,
    connectionId = connectionId,
    toolName = toolName,
    operation = operation,
    riskLevel = riskLevel,
    permissionRequirement = permissionRequirement
)


/**
 * Process-local single-use confirmation tickets. Ticket IDs are random capabilities;
 * they expire quickly and are removed on the first decision to prevent replay.
 */
internal class PendingConfirmationRegistry {
    private val tickets = ConcurrentHashMap<String, Instant>()

    fun register(id: String, expiresAt: Instant) {
        if (id.isBlank()) return
        val now = Instant.now()
        tickets.entries.removeIf { !now.isBefore(it.value) }
        tickets[id] = expiresAt
    }

    fun consume(id: String, now: Instant): Boolean {
        if (id.isBlank()) return false
        val expiry = tickets.remove(id) ?: return false
        return now.isBefore(expiry)
    }
}
