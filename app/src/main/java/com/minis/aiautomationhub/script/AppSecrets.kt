package com.minis.aiautomationhub.script

object AppSecrets : SecretStore {

    @Volatile private var delegate: SecretStore = InMemorySecretStore()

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

    override fun replaceAll(values: Map<String, String>) {
        delegate.replaceAll(values)
    }

    override fun names(): List<String> = delegate.names()

    fun has(name: String): Boolean = delegate.get(name) != null

    override fun corruptedNames(): Set<String> = delegate.corruptedNames()
}
