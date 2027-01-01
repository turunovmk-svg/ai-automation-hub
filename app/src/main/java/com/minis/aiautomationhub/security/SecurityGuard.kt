package com.minis.aiautomationhub.security

import com.minis.aiautomationhub.mcp.McpClient
import com.minis.aiautomationhub.mcp.McpToolCallResult
import com.minis.aiautomationhub.mcp.McpToolsResult
import com.minis.aiautomationhub.integration.connectors.ConnectorRegistry
import com.minis.aiautomationhub.secret.CredentialStore
import com.minis.aiautomationhub.secret.SecretMasker
import kotlinx.coroutines.CancellationException
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap

class SecurityGuard(
    private val authorizationChecker: AuthorizationChecker,
    private val promptInjectionGuard: PromptInjectionGuard = PromptInjectionGuard,
    private val secretMasker: SecretMasker = SecretMasker,
    private val resourceLimiter: ResourceLimiter = ResourceLimiter(),
    private val connectionIsolation: ConnectionIsolation = ConnectionIsolation()
) {

    private val activeOperations = ConcurrentHashMap<String, ActiveOperation>()

    suspend fun authorizeAndSanitize(
        context: SecurityContext,
        parameters: Map<String, Any>,
        userConfirmationResolver: (ConfirmationRequest) -> Boolean = { _ -> false }
    ): SecurityAuthorizationResult {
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

        val injectionCheck = checkParametersForInjection(parameters)
        if (injectionCheck is InjectionCheckResult.Dangerous) {
            return SecurityAuthorizationResult.Blocked(
                reason = "Обнаружены опасные паттерны в параметрах: ${injectionCheck.detectedPatterns.size}",
                decision = SecurityDecision.Denied(
                    reason = "Prompt injection detected",
                    requiredPermission = null,
                    requiredRiskLevel = null
                )
            )
        }

        val sanitizedParams = maskSecretsInParameters(parameters, context)

        val resourceCheck = resourceLimiter.checkLimits(context, parameters.size)
        if (!resourceCheck.allowed) {
            return SecurityAuthorizationResult.Blocked(
                reason = resourceCheck.reason ?: "Превышен лимит ресурсов",
                decision = SecurityDecision.Denied(
                    reason = resourceCheck.reason ?: "Превышен лимит ресурсов",
                    requiredPermission = null,
                    requiredRiskLevel = null
                )
            )
        }

        val isolationCheck = connectionIsolation.checkIsolation(
            context.connectionId,
            parameters
        )
        if (!isolationCheck.isolated) {
            return SecurityAuthorizationResult.Blocked(
                reason = isolationCheck.reason ?: "Проверка изоляции соединения не пройдена",
                decision = SecurityDecision.Denied(
                    reason = isolationCheck.reason ?: "Проверка изоляции соединения не пройдена",
                    requiredPermission = null,
                    requiredRiskLevel = null
                )
            )
        }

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

    fun sanitizeResult(
        operationId: String,
        result: Any?
    ): SecuritySanitizedResult {
        val activeOp = activeOperations.remove(operationId)

        val sanitizedText = if (result != null) {
            val text = result.toString()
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

    fun cancelOperation(operationId: String, reason: String = "Отменено пользователем"): Boolean {
        val activeOp = activeOperations[operationId] ?: return false
        synchronized(activeOp) {
            // Serialize concurrent cancellation attempts for this exact operation. Keep the
            // operation registered if the adapter refuses/throws, so callers can retry and
            // status reporting never loses track of work that may still be running.
            if (activeOperations[operationId] !== activeOp) return false
            val cancellationHandler = activeOp.cancellationHandler ?: return false
            val cancelled = runCatching { cancellationHandler.invoke() }.isSuccess
            if (!cancelled) return false
            return activeOperations.remove(operationId, activeOp)
        }
    }

    fun checkTimeout(operationId: String, maxTimeoutMs: Long): Boolean {
        val activeOp = activeOperations[operationId] ?: return false
        val elapsed = System.currentTimeMillis() - activeOp.startedAt.toEpochMilli()
        return elapsed > maxTimeoutMs
    }

    fun getActiveOperations(): List<ActiveOperation> {
        return activeOperations.values.toList()
    }

    private fun checkParametersForInjection(parameters: Map<String, Any>): InjectionCheckResult {
        val allText = parameters.values.joinToString("\n") { it.toString() }
        return promptInjectionGuard.checkForInjection(allText, "tool_parameters")
    }

    private fun maskSecretsInParameters(
        parameters: Map<String, Any>,
        context: SecurityContext
    ): Map<String, Any> {
        val secretNames = mutableSetOf<String>()
        for ((key, value) in parameters) {
            val valueStr = value.toString()
            val secretPattern = java.util.regex.Pattern.compile("""\{\{\s*secret:([A-Za-z0-9_.-]+)\s*}}""")
            val matcher = secretPattern.matcher(valueStr)
            while (matcher.find()) {
                secretNames.add(matcher.group(1) ?: continue)
            }
        }
        return authorizationChecker.sanitizeParameters(parameters, secretNames)
    }

    fun registerCancellable(
        operationId: String,
        context: SecurityContext,
        cancellationHandler: () -> Unit
    ) {
        activeOperations[operationId] = ActiveOperation(
            id = operationId,
            context = context,
            startedAt = Instant.now(),
            parameters = emptyMap(),
            cancellationHandler = cancellationHandler
        )
    }

    data class ActiveOperation(
        val id: String,
        val context: SecurityContext,
        val startedAt: Instant,
        val parameters: Map<String, Any>,
        val cancellationHandler: (() -> Unit)? = null
    )
}

sealed class SecurityAuthorizationResult {
    data class Authorized(
        val operationId: String,
        val parameters: Map<String, Any>,
        val resourceLimits: ResourceLimitCheck,
        val context: SecurityContext
    ) : SecurityAuthorizationResult()

    data class Blocked(
        val reason: String,
        val decision: SecurityDecision
    ) : SecurityAuthorizationResult()

    data class Restricted(
        val maxCalls: Int,
        val maxDataSizeBytes: Long,
        val timeoutMs: Long,
        val reason: String
    ) : SecurityAuthorizationResult()
}

data class ResourceLimitCheck(
    val allowed: Boolean,
    val reason: String? = null,
    val maxCalls: Int = Int.MAX_VALUE,
    val maxDataSizeBytes: Long = Long.MAX_VALUE,
    val timeoutMs: Long = 60_000
)

data class SecuritySanitizedResult(
    val operationId: String,
    val sanitizedResult: String,
    val secretsMasked: Boolean,
    val injectionDetected: Boolean
)

data class ConfirmationRequest(
    val confirmationId: String,
    val prompt: String,
    val riskLevel: RiskLevel,
    val permissionRequirement: PermissionRequirement
)

class ResourceLimiter {
    private val maxCallsPerOperation: Int = 1000
    private val maxDataSizeBytes: Long = 10_000_000
    private val defaultTimeoutMs: Long = 60_000

    fun checkLimits(context: SecurityContext, parameterCount: Int): ResourceLimitCheck {
        val rule = StandardSecurityRules.rules[context.toolName ?: ""]
        val maxCalls = rule?.maxCallsPerSession ?: maxCallsPerOperation
        val maxDataSize = rule?.maxDataSizeBytes ?: maxDataSizeBytes
        val timeoutMs = rule?.timeoutMs ?: defaultTimeoutMs

        if (parameterCount > maxDataSize / 100) {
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

class ConnectionIsolation {
    private val connectionData = ConcurrentHashMap<String, MutableMap<String, Any>>()

    fun checkIsolation(
        currentConnectionId: String?,
        parameters: Map<String, Any>
    ): IsolationResult {
        for ((key, value) in parameters) {
            val valueStr = value.toString()
            val connPattern = java.util.regex.Pattern.compile("""connection[_-]?id["']?\s*[:=]\s*["']([^"']+)["']""", java.util.regex.Pattern.CASE_INSENSITIVE)
            val matcher = connPattern.matcher(valueStr)
            while (matcher.find()) {
                val referencedConnId = matcher.group(1) ?: continue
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

    fun storeConnectionData(connectionId: String, key: String, value: Any) {
        connectionData.getOrPut(connectionId) { mutableMapOf() }[key] = value
    }

    fun getConnectionData(connectionId: String, key: String): Any? {
        return connectionData[connectionId]?.get(key)
    }

    fun removeConnectionData(connectionId: String) {
        connectionData.remove(connectionId)
    }
}

data class IsolationResult(
    val isolated: Boolean,
    val reason: String? = null
)

class SecurityCancellationException(message: String) : CancellationException(message)

