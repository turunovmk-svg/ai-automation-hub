package com.minis.aiautomationhub.script

/**
 * Единое хранилище секретов приложения (in-memory поверх [InMemorySecretStore]).
 *
 * Значения доступны:
 * - движку — через [ScriptHost.resolveSecret] (AndroidScriptHost)
 * - UI экрану «Секреты» — через этот singleton
 * - подстановкам {{secret:NAME}} в шагах
 *
 * Значения не логируются: в лог попадают только имена.
 *
 * Ограничение: in-memory — секреты теряются при перезапуске процесса.
 * Для персистентности требуется Keystore-backed реализация
 * (зафиксировано как известное ограничение).
 */
object AppSecrets {
    private val store = InMemorySecretStore()

    fun get(name: String): String? = store.get(name)

    fun put(name: String, value: String) {
        store.put(name, value)
    }

    fun delete(name: String) {
        store.delete(name)
    }

    fun names(): List<String> = store.names()

    fun has(name: String): Boolean = store.get(name) != null
}