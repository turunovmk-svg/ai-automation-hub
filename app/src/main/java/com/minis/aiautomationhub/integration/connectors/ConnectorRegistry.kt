package com.minis.aiautomationhub.integration.connectors

import java.time.Instant
import java.util.concurrent.ConcurrentHashMap

/**
 * Реестр коннекторов — каталог подключений и инструментария.
 *
 * Хранит зарегистрированные коннекторы, позволяет:
 * - искать по имени, типу, состоянию авторизации;
 * - фильтровать по возможностям (READ, WRITE, REQUIRES_PERMISSION, UNAVAILABLE);
 * - получать информацию о доступности действий для агента;
 * - тестировать подключение каждого коннектора.
 */
class ConnectorRegistry {

    private val connectors = ConcurrentHashMap<String, Connector>()
    private val authStates = ConcurrentHashMap<String, ConnectorAuthState>()

    /**
     * Зарегистрировать коннектор.
     */
    fun register(connector: Connector) {
        connectors[connector.id] = connector
        authStates[connector.id] = connector.authState
    }

    /**
     * Отменить регистрацию коннектора.
     */
    fun unregister(id: String) {
        connectors.remove(id)
        authStates.remove(id)
    }

    /**
     * Получить коннектор по id.
     */
    fun get(id: String): Connector? = connectors[id]

    /**
     * Все коннекторы.
     */
    fun all(): List<Connector> = connectors.values.toList()

    /**
     * Информация о всех коннекторах для каталога UI (без секретов).
     */
    fun catalog(): List<ConnectorInfo> = connectors.values.map { it.info() }

    /**
     * Поиск коннекторов по подстроке в имени или описании.
     */
    fun search(query: String): List<ConnectorInfo> {
        val q = query.lowercase()
        return catalog().filter { info ->
            info.name.lowercase().contains(q) ||
                (info.description ?: "").lowercase().contains(q) ||
                info.id.lowercase().contains(q)
        }
    }

    /**
     * Фильтр по типу коннектора.
     */
    fun filterByType(type: ConnectorType): List<ConnectorInfo> =
        catalog().filter { it.type == type }

    /**
     * Фильтр по состоянию авторизации.
     */
    fun filterByAuthState(state: ConnectorAuthState): List<ConnectorInfo> =
        catalog().filter { it.authState == state }

    /**
     * Фильтр по возможностям (все перечисленные должны присутствовать).
     */
    fun filterByCapabilities(vararg capabilities: ConnectorCapability): List<ConnectorInfo> {
        val required = capabilities.toSet()
        return catalog().filter { info -> required.all { it in info.capabilities.toSet() } }
    }

    /**
     * Коннекторы, доступные для агента (не UNAVAILABLE, не DENIED).
     */
    fun availableForAgent(): List<ConnectorInfo> =
        catalog().filter { info ->
            info.authState != ConnectorAuthState.UNAVAILABLE &&
                info.authState != ConnectorAuthState.DENIED
        }

    /**
     * Коннекторы, требующие подтверждения пользователя.
     */
    fun requiringPermission(): List<ConnectorInfo> =
        catalog().filter { it.requiresPermission }

    /**
     * Коннекторы, которые могут выполняться автоматически (только READ, без REQUIRES_PERMISSION).
     */
    fun autoExecutable(): List<ConnectorInfo> =
        catalog().filter { info ->
            info.capabilities.contains(ConnectorCapability.READ) &&
                !info.capabilities.contains(ConnectorCapability.REQUIRES_PERMISSION) &&
                info.authState == ConnectorAuthState.CONNECTED
        }

    /**
     * Обновить состояние авторизации коннектора.
     */
    fun updateAuthState(id: String, state: ConnectorAuthState) {
        authStates[id] = state
    }

    /**
     * Проверить соединение всех коннекторов (read-only).
     * Возвращает результаты по каждому коннектору.
     */
    suspend fun testAllConnections(): Map<String, ConnectorTestResult> {
        val results = mutableMapOf<String, ConnectorTestResult>()
        for ((id, connector) in connectors) {
            results[id] = connector.testConnection()
            authStates[id] = if (results[id].success) ConnectorAuthState.CONNECTED else ConnectorAuthState.FAILED
        }
        return results
    }

    /**
     * Очистить все коннекторы.
     */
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
