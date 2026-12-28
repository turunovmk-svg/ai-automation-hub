package com.minis.aiautomationhub.script

/**
 * Единое хранилище секретов приложения.
 *
 * Дефолтный режим — [AndroidSecretStore] (Android Keystore, AES-256-GCM),
 * инициализируется в MainActivity. До инициализации (и в JVM-тестах)
 * используется in-memory режим ([InMemorySecretStore]).
 *
 * Значения не логируются: в лог попадают только имена.
 */
object AppSecrets : SecretStore {
    @Volatile private var delegate: SecretStore = InMemorySecretStore()

    /** Инициализировать постоянным хранилищем (вызывать один раз из MainActivity). */
    fun init(store: SecretStore) {
        delegate = store
    }

    override fun get(name: String): String? = delegate.get(name)

    override fun put(name: String, value: String) {
        delegate.put(name, value)
    }

    override fun delete(name: String) {
        delegate.delete(name)
    }

    /** Atomically replace the device's secret set when the backing store supports it. */
    fun replaceAll(values: Map<String, String>) {
        delegate.replaceAll(values)
    }

    fun names(): List<String> = delegate.names()

    fun has(name: String): Boolean = delegate.get(name) != null

    /** Имена секретов, которые не удалось прочитать (повреждение/утрата ключа). */
    fun corruptedNames(): Set<String> = delegate.corruptedNames()
}
