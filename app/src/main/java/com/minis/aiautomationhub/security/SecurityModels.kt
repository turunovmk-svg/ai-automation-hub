package com.minis.aiautomationhub.security

import com.minis.aiautomationhub.mcp.McpTool
import com.minis.aiautomationhub.script.ScriptStep
import java.time.Instant

/**
 * Уровни риска для операций.
 *
 * Используется для определения требуемого уровня защиты и типа подтверждения
 * пользователя перед выполнением операции.
 */
enum class RiskLevel {
    /** Чтение данных — безопасно, не изменяет состояние, не имеет внешних последствий. */
    READ,
    /** Обратимое изменение — может быть отменено или исправлено. */
    REVERSIBLE_CHANGE,
    /** Внешнее действие — выполняется вне устройства (сеть, API, публикация). */
    EXTERNAL_ACTION,
    /** Разрушительное действие — необратимо, может привести к потере данных. */
    DESTRUCTIVE
}

/**
 * Тип разрешения, требуемого для операции.
 */
enum class PermissionType {
    /** Без разрешений — операция может выполняться автоматически. */
    NONE,
    /** Разрешение на чтение — требуется для доступа к данным. */
    READ_DATA,
    /** Разрешение на запись — требуется для изменения состояния. */
    WRITE_DATA,
    /** Разрешение на внешний доступ — требуется для сетевых вызовов. */
    NETWORK_ACCESS,
    /** Разрешение на устройство — требуется для доступа к оборудованию (камера, микрофон, доступность). */
    DEVICE_ACCESS,
    /** Разрешение на аккаунт — требуется для действий от имени пользователя (опубликование, отправка). */
    ACCOUNT_ACCESS,
    /** Критическое разрешение — требует явного одобрения пользователя. */
    CRITICAL
}

/**
 * Требование к разрешению для конкретного инструмента или операции.
 *
 * Каждый инструмент в реестре имеет AssociatedPermissionRequirement, который
 * проверяется перед выполнением.
 */
data class PermissionRequirement(
    val type: PermissionType,
    val riskLevel: RiskLevel,
    val description: String,
    val requiresExplicitConfirmation: Boolean,
    val allowedConnections: Set<String> = emptySet(), // пусто = все подключения
    val maxCallsPerHour: Int = Int.MAX_VALUE,
    val maxDataSizeBytes: Long = Long.MAX_VALUE
)

/**
 * Контекст безопасности для текущей операции.
 *
 * Содержит информацию о пользователе, подключении, инструменте и текущем
 * состоянии сессии. Используется для принятия решений о разрешении операции.
 */
data class SecurityContext(
    val userId: String,
    val sessionId: String,
    val connectionId: String?,
    val toolName: String?,
    val operation: String?,
    val riskLevel: RiskLevel,
    val permissionRequirement: PermissionRequirement,
    val timestamp: Instant = Instant.now(),
    val clientIp: String? = null,
    val userAgent: String? = null
)

/**
 * Решение системы безопасности о выполнении операции.
 */
sealed class SecurityDecision {
    /** Операция разрешена к выполнению. */
    data class Allowed(
        val reason: String = "Операция разрешена",
        val conditions: Map<String, Any> = emptyMap()
    ) : SecurityDecision()

    /** Операция заблокирована из-за отсутствия разрешений. */
    data class Denied(
        val reason: String,
        val requiredPermission: PermissionType?,
        val requiredRiskLevel: RiskLevel?,
        val canRequestConfirmation: Boolean = false
    ) : SecurityDecision()

    /** Операция требует подтверждения пользователя перед выполнением. */
    data class RequiresConfirmation(
        val confirmationId: String,
        val prompt: String,
        val riskLevel: RiskLevel,
        val permissionRequirement: PermissionRequirement,
        val expiresAt: Instant
    ) : SecurityDecision()

    /** Операция частично разрешена с ограничениями. */
    data class Restricted(
        val reason: String,
        val maxCalls: Int,
        val maxDataSizeBytes: Long,
        val timeoutMs: Long
    ) : SecurityDecision()
}

/**
 * Событие безопасности для аудит-лога.
 *
 * Записывается при каждой проверке прав, подтверждении или блокировке.
 * Не содержит секретных значений.
 */
data class SecurityEvent(
    val id: String,
    val timestamp: Instant,
    val userId: String,
    val sessionId: String,
    val connectionId: String?,
    val toolName: String?,
    val operation: String?,
    val riskLevel: RiskLevel,
    val decision: SecurityDecision,
    val details: Map<String, Any> = emptyMap()
) {
    companion object {
        fun create(
            userId: String,
            sessionId: String,
            connectionId: String?,
            toolName: String?,
            operation: String?,
            riskLevel: RiskLevel,
            decision: SecurityDecision,
            details: Map<String, Any> = emptyMap()
        ): SecurityEvent = SecurityEvent(
            id = java.util.UUID.randomUUID().toString(),
            timestamp = Instant.now(),
            userId = userId,
            sessionId = sessionId,
            connectionId = connectionId,
            toolName = toolName,
            operation = operation,
            riskLevel = riskLevel,
            decision = decision,
            details = details
        )
    }
}

/**
 * Правило безопасности для инструмента.
 *
 * Определяет, какие операции допустимы для данного инструмента и при каких
 * условиях. Используется при построении каталога инструментов для AI-провайдера.
 */
data class SecurityRule(
    val toolName: String,
    val allowedOperations: Set<String>,
    val permissionRequirement: PermissionRequirement,
    val blockedPatterns: Set<String> = emptySet(), // шаблоны, которые нельзя выполнять
    val maxCallsPerSession: Int = Int.MAX_VALUE,
    val maxCallsPerHour: Int = Int.MAX_VALUE,
    val maxDataSizeBytes: Long = Long.MAX_VALUE,
    val timeoutMs: Long = 60_000
)

/**
 * Стандартные требования к разрешениям для типичных инструментов.
 */
object StandardPermissionRequirements {

    val READ_DATA = PermissionRequirement(
        type = PermissionType.READ_DATA,
        riskLevel = RiskLevel.READ,
        description = "Чтение данных",
        requiresExplicitConfirmation = false
    val rules: Map<String, SecurityRule> = mapOf(
        HTTP_REQUEST.toolName to HTTP_REQUEST,
        LAUNCH_APP.toolName to LAUNCH_APP,
        ANDROID_ACTION.toolName to ANDROID_ACTION,
        X_PUBLISH.toolName to X_PUBLISH,
        DELAY.toolName to DELAY,
        LOG.toolName to LOG
        LOG.toolName to LOG
    )

    )

    val WRITE_DATA = PermissionRequirement(
        type = PermissionType.WRITE_DATA,
        riskLevel = RiskLevel.REVERSIBLE_CHANGE,
        description = "Изменение данных",
        requiresExplicitConfirmation = true
    val rules: Map<String, SecurityRule> = mapOf(
        HTTP_REQUEST.toolName to HTTP_REQUEST,
        LAUNCH_APP.toolName to LAUNCH_APP,
        ANDROID_ACTION.toolName to ANDROID_ACTION,
        X_PUBLISH.toolName to X_PUBLISH,
        DELAY.toolName to DELAY,
        LOG.toolName to LOG
        LOG.toolName to LOG
    )

    )

    val NETWORK_ACCESS = PermissionRequirement(
        type = PermissionType.NETWORK_ACCESS,
        riskLevel = RiskLevel.EXTERNAL_ACTION,
        description = "Сетевой доступ",
        requiresExplicitConfirmation = true
    val rules: Map<String, SecurityRule> = mapOf(
        HTTP_REQUEST.toolName to HTTP_REQUEST,
        LAUNCH_APP.toolName to LAUNCH_APP,
        ANDROID_ACTION.toolName to ANDROID_ACTION,
        X_PUBLISH.toolName to X_PUBLISH,
        DELAY.toolName to DELAY,
        LOG.toolName to LOG
        LOG.toolName to LOG
    )

    )

    val DEVICE_ACCESS = PermissionRequirement(
        type = PermissionType.DEVICE_ACCESS,
        riskLevel = RiskLevel.EXTERNAL_ACTION,
        description = "Доступ к устройству",
        requiresExplicitConfirmation = true
    val rules: Map<String, SecurityRule> = mapOf(
        HTTP_REQUEST.toolName to HTTP_REQUEST,
        LAUNCH_APP.toolName to LAUNCH_APP,
        ANDROID_ACTION.toolName to ANDROID_ACTION,
        X_PUBLISH.toolName to X_PUBLISH,
        DELAY.toolName to DELAY,
        LOG.toolName to LOG
        LOG.toolName to LOG
    )

    )

    val ACCOUNT_ACCESS = PermissionRequirement(
        type = PermissionType.ACCOUNT_ACCESS,
        riskLevel = RiskLevel.EXTERNAL_ACTION,
        description = "Доступ к аккаунту",
        requiresExplicitConfirmation = true
    val rules: Map<String, SecurityRule> = mapOf(
        HTTP_REQUEST.toolName to HTTP_REQUEST,
        LAUNCH_APP.toolName to LAUNCH_APP,
        ANDROID_ACTION.toolName to ANDROID_ACTION,
        X_PUBLISH.toolName to X_PUBLISH,
        DELAY.toolName to DELAY,
        LOG.toolName to LOG
        LOG.toolName to LOG
    )

    )

    val CRITICAL = PermissionRequirement(
        type = PermissionType.CRITICAL,
        riskLevel = RiskLevel.DESTRUCTIVE,
        description = "Критическое действие",
        requiresExplicitConfirmation = true
    val rules: Map<String, SecurityRule> = mapOf(
        HTTP_REQUEST.toolName to HTTP_REQUEST,
        LAUNCH_APP.toolName to LAUNCH_APP,
        ANDROID_ACTION.toolName to ANDROID_ACTION,
        X_PUBLISH.toolName to X_PUBLISH,
        DELAY.toolName to DELAY,
        LOG.toolName to LOG
        LOG.toolName to LOG
    )

    )
}

/**
 * Предустановленные правила безопасности для известных инструментов.
 */
object StandardSecurityRules {

    val HTTP_REQUEST = SecurityRule(
        toolName = "http.request",
        allowedOperations = setOf("GET", "POST", "PUT", "DELETE", "HEAD", "OPTIONS"),
        permissionRequirement = StandardPermissionRequirements.NETWORK_ACCESS,
        maxCallsPerSession = 100,
        maxCallsPerHour = 1000,
        maxDataSizeBytes = 1_000_000,
        timeoutMs = 30_000
    val rules: Map<String, SecurityRule> = mapOf(
        HTTP_REQUEST.toolName to HTTP_REQUEST,
        LAUNCH_APP.toolName to LAUNCH_APP,
        ANDROID_ACTION.toolName to ANDROID_ACTION,
        X_PUBLISH.toolName to X_PUBLISH,
        DELAY.toolName to DELAY,
        LOG.toolName to LOG
        LOG.toolName to LOG
    )

    )

    val LAUNCH_APP = SecurityRule(
        toolName = "launch.app",
        allowedOperations = setOf("launch"),
        permissionRequirement = StandardPermissionRequirements.DEVICE_ACCESS,
        maxCallsPerSession = 50,
        maxCallsPerHour = 200,
        timeoutMs = 10_000
    val rules: Map<String, SecurityRule> = mapOf(
        HTTP_REQUEST.toolName to HTTP_REQUEST,
        LAUNCH_APP.toolName to LAUNCH_APP,
        ANDROID_ACTION.toolName to ANDROID_ACTION,
        X_PUBLISH.toolName to X_PUBLISH,
        DELAY.toolName to DELAY,
        LOG.toolName to LOG
        LOG.toolName to LOG
    )

    )

    val ANDROID_ACTION = SecurityRule(
        toolName = "android.action",
        allowedOperations = setOf("click-text", "click-view-id", "set-text-by-view-id", "read-text-by-view-id", "wait-for-text", "scroll-forward", "scroll-backward", "press-back"),
        permissionRequirement = StandardPermissionRequirements.DEVICE_ACCESS,
        maxCallsPerSession = 100,
        maxCallsPerHour = 500,
        timeoutMs = 10_000
    val rules: Map<String, SecurityRule> = mapOf(
        HTTP_REQUEST.toolName to HTTP_REQUEST,
        LAUNCH_APP.toolName to LAUNCH_APP,
        ANDROID_ACTION.toolName to ANDROID_ACTION,
        X_PUBLISH.toolName to X_PUBLISH,
        DELAY.toolName to DELAY,
        LOG.toolName to LOG
        LOG.toolName to LOG
    )

    )

    val X_PUBLISH = SecurityRule(
        toolName = "x.publish",
        allowedOperations = setOf("publish"),
        permissionRequirement = StandardPermissionRequirements.ACCOUNT_ACCESS,
        maxCallsPerSession = 10,
        maxCallsPerHour = 50,
        maxDataSizeBytes = 280,
        timeoutMs = 20_000
    val rules: Map<String, SecurityRule> = mapOf(
        HTTP_REQUEST.toolName to HTTP_REQUEST,
        LAUNCH_APP.toolName to LAUNCH_APP,
        ANDROID_ACTION.toolName to ANDROID_ACTION,
        X_PUBLISH.toolName to X_PUBLISH,
        DELAY.toolName to DELAY,
        LOG.toolName to LOG
        LOG.toolName to LOG
    )

    )

    val DELAY = SecurityRule(
        toolName = "delay",
        allowedOperations = setOf("wait"),
        permissionRequirement = StandardPermissionRequirements.READ_DATA,
        maxCallsPerSession = 1000,
        maxCallsPerHour = 10000,
        timeoutMs = 300_000
    val rules: Map<String, SecurityRule> = mapOf(
        HTTP_REQUEST.toolName to HTTP_REQUEST,
        LAUNCH_APP.toolName to LAUNCH_APP,
        ANDROID_ACTION.toolName to ANDROID_ACTION,
        X_PUBLISH.toolName to X_PUBLISH,
        DELAY.toolName to DELAY,
        LOG.toolName to LOG
        LOG.toolName to LOG
    )

    )

    val LOG = SecurityRule(
        toolName = "log",
        allowedOperations = setOf("write"),
        permissionRequirement = StandardPermissionRequirements.READ_DATA,
        maxCallsPerSession = 1000,
        maxCallsPerHour = 10000,
        maxDataSizeBytes = 10_000,
        timeoutMs = 1000
    )
    val rules: Map<String, SecurityRule> = mapOf(
        HTTP_REQUEST.toolName to HTTP_REQUEST,
        LAUNCH_APP.toolName to LAUNCH_APP,
        ANDROID_ACTION.toolName to ANDROID_ACTION,
        X_PUBLISH.toolName to X_PUBLISH,
        DELAY.toolName to DELAY,
        LOG.toolName to LOG
    )

    )
}
