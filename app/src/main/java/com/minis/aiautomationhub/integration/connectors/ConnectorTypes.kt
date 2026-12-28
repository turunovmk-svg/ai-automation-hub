package com.minis.aiautomationhub.integration.connectors

import java.time.Instant

enum class ConnectorType {
    MCP,
    REST_API,
    ANDROID_ACTION
}

enum class ConnectorCapability {
    READ,
    WRITE,
    REQUIRES_PERMISSION,
    UNAVAILABLE
}

enum class ConnectorAuthState {
    NOT_CONFIGURED,
    NOT_VERIFIED,
    CONNECTED,
    FAILED,
    DENIED,
    UNAVAILABLE
}

enum class AuthMethod {
    NONE,
    BEARER_TOKEN,
    API_KEY,
    BASIC_AUTH,
    OAUTH2_BEARER
}

data class ConnectorConfig(
    val id: String,
    val name: String,
    val description: String? = null,
    val type: ConnectorType,
    val baseUrl: String? = null,
    val authMethod: AuthMethod = AuthMethod.NONE,
    val secretName: String? = null,
    val allowedHeaders: Map<String, String> = emptyMap(),
    val connectTimeoutMs: Long = 10_000,
    val readTimeoutMs: Long = 15_000,
    val maxRequestBytes: Long = 100_000,
    val maxResponseBytes: Long = 1_000_000,
    val rateLimitPerMinute: Int = 0,
    val enabled: Boolean = true,
    val boundServer: String? = null,
    val updatedAt: Instant = Instant.now()
)

sealed class ConnectorResult {
    data class Success(
        val data: Any?,
        val metadata: Map<String, Any> = emptyMap()
    ) : ConnectorResult()
    data class Error(
        val message: String,
        val statusCode: Int? = null,
        val retryable: Boolean = false
    ) : ConnectorResult()
    data class RequiresConfirmation(
        val message: String,
        val action: String,
        val metadata: Map<String, Any> = emptyMap()
    ) : ConnectorResult()
    data class AccessDenied(
        val message: String,
        val requiredPermission: String?
    ) : ConnectorResult()
}

data class ConnectorInfo(
    val id: String,
    val name: String,
    val description: String?,
    val type: ConnectorType,
    val authState: ConnectorAuthState,
    val capabilities: List<ConnectorCapability>,
    val availableActions: List<String>,
    val requiresPermission: Boolean,
    val lastCheckedAt: Instant? = null,
    val lastError: String? = null
)

data class ConnectorTestResult(
    val success: Boolean,
    val detail: String,
    val latencyMs: Long? = null,
    val testedAt: Instant = Instant.now()
)

/** Human-readable result message for generic connector callers. */
val ConnectorResult.message: String
    get() = when (this) {
        is ConnectorResult.Success -> ""
        is ConnectorResult.Error -> message
        is ConnectorResult.RequiresConfirmation -> message
        is ConnectorResult.AccessDenied -> message
    }
