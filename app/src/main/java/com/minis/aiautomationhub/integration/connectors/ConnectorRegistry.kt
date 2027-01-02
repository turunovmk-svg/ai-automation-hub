package com.minis.aiautomationhub.integration.connectors

import java.time.Instant
import java.util.concurrent.ConcurrentHashMap

class ConnectorRegistry {

    private val connectors = ConcurrentHashMap<String, Connector>()
    private val authStates = ConcurrentHashMap<String, ConnectorAuthState>()

    fun register(connector: Connector) {
        connectors[connector.id] = connector
        authStates[connector.id] = connector.authState
    }

    fun unregister(id: String) {
        connectors.remove(id)
        authStates.remove(id)
    }

    fun get(id: String): Connector? = connectors[id]

    fun all(): List<Connector> = connectors.values.toList()

    fun catalog(): List<ConnectorInfo> = connectors.values.map { it.info() }

    fun search(query: String): List<ConnectorInfo> {
        val q = query.lowercase()
        return catalog().filter { info ->
            info.name.lowercase().contains(q) ||
                (info.description ?: "").lowercase().contains(q) ||
                info.id.lowercase().contains(q)
        }
    }

    fun filterByType(type: ConnectorType): List<ConnectorInfo> =
        catalog().filter { it.type == type }

    fun filterByAuthState(state: ConnectorAuthState): List<ConnectorInfo> =
        catalog().filter { it.authState == state }

    fun filterByCapabilities(vararg capabilities: ConnectorCapability): List<ConnectorInfo> {
        val required = capabilities.toSet()
        return catalog().filter { info -> required.all { it in info.capabilities.toSet() } }
    }

    fun availableForAgent(): List<ConnectorInfo> =
        catalog().filter { info ->
            info.authState != ConnectorAuthState.UNAVAILABLE &&
                info.authState != ConnectorAuthState.DENIED
        }

    fun requiringPermission(): List<ConnectorInfo> =
        catalog().filter { it.requiresPermission }

    fun autoExecutable(): List<ConnectorInfo> =
        catalog().filter { info ->
            info.capabilities.contains(ConnectorCapability.READ) &&
                !info.capabilities.contains(ConnectorCapability.REQUIRES_PERMISSION) &&
                info.authState == ConnectorAuthState.CONNECTED
        }

    fun updateAuthState(id: String, state: ConnectorAuthState) {
        authStates[id] = state
    }

    suspend fun testAllConnections(): Map<String, ConnectorTestResult> {
        val results = mutableMapOf<String, ConnectorTestResult>()
        for ((id, connector) in connectors) {
            val result = connector.testConnection()
            results[id] = result
            authStates[id] = if (result.success) ConnectorAuthState.CONNECTED else ConnectorAuthState.FAILED
        }
        return results
    }

    fun clear() {
        connectors.clear()
        authStates.clear()
    }

    companion object {
        @Volatile private var instance: ConnectorRegistry? = null

        fun getInstance(): ConnectorRegistry {
            return instance ?: synchronized(this) {
                instance ?: ConnectorRegistry().also { instance = it }
            }
        }
    }
}
