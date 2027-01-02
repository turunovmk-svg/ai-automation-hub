package com.minis.aiautomationhub.integration.connectors

import com.minis.aiautomationhub.script.SecretStore
import kotlinx.coroutines.CancellationException

interface Connector {
    val id: String
    val name: String
    val type: ConnectorType
    val description: String?
    val config: ConnectorConfig
    val authState: ConnectorAuthState
    val capabilities: List<ConnectorCapability>
    val availableActions: List<String>
    val requiresPermission: Boolean

    suspend fun testConnection(): ConnectorTestResult

    suspend fun call(
        action: String,
        params: Map<String, Any>,
        isCancelled: () -> Boolean = { false }
    ): ConnectorResult

    fun info(): ConnectorInfo
}

class RateLimiter private constructor(
    private val maxRequestsPerMinute: Int,
    private val timestamps: MutableList<Long> = mutableListOf()
) {
    companion object {
        fun create(rateLimitPerMinute: Int): RateLimiter {
            return if (rateLimitPerMinute <= 0) {
                RateLimiter(0)
            } else {
                RateLimiter(rateLimitPerMinute)
            }
        }
    }

    @Synchronized fun canProceed(): Boolean {
        if (maxRequestsPerMinute <= 0) return true
        val now = System.currentTimeMillis()
        val oneMinuteAgo = now - 60_000L
        timestamps.removeAll { it < oneMinuteAgo }
        return timestamps.size < maxRequestsPerMinute
    }

    @Synchronized fun recordRequest() {
        if (maxRequestsPerMinute <= 0) return
        timestamps.add(System.currentTimeMillis())
    }

    @Synchronized fun waitTimeMs(): Long {
        if (maxRequestsPerMinute <= 0) return 0
        val now = System.currentTimeMillis()
        val oneMinuteAgo = now - 60_000L
        timestamps.removeAll { it < oneMinuteAgo }
        if (timestamps.size < maxRequestsPerMinute) return 0
        val oldest = timestamps.minOrNull() ?: 0L
        return (oldest + 60_000L - now).coerceAtLeast(0)
    }
}

class ConnectorNotInitializedException(message: String) : IllegalStateException(message)
class ConnectorActionNotSupportedException(action: String) :
    IllegalStateException("Действие '$action' не поддерживается коннектором")
