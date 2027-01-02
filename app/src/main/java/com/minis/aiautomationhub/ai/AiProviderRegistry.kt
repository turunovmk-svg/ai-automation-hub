package com.minis.aiautomationhub.ai

import com.minis.aiautomationhub.script.HttpEngine
import com.minis.aiautomationhub.script.SecretStore

/**
 * Реестр AI-провайдеров.
 *
 * Единая точка входа для AI Runtime. В любое время активен ровно один
 * провайдер. Регистрация новых провайдеров не создаёт конкурирующих движков:
 * активный провайдер используется и для чата, и для автоматизаций.
 *
 * Registry calls may come from UI, workers, and configuration callbacks on
 * different threads. Guard both the provider map and active-provider pointer
 * with one lock so readers never observe a torn update.
 */
object AiProviderRegistry {

    private val lock = Any()
    private var active: AiProvider? = null
    private val providers = mutableMapOf<String, AiProvider>()

    fun register(name: String, provider: AiProvider) = synchronized(lock) {
        require(name.isNotBlank()) { "Имя AI-провайдера не может быть пустым" }
        require(provider.name == name) { "Имя регистрации должно совпадать с именем провайдера" }
        providers[name] = provider
        // Replacing the active provider must switch the pointer to the new instance,
        // otherwise updated endpoint/model/secret configuration silently stays stale.
        if (active == null || active?.name == name) {
            active = provider
        }
    }

    fun unregister(name: String) = synchronized(lock) {
        providers.remove(name)
        if (active?.name == name) {
            active = providers.values.firstOrNull()
        }
    }

    fun setActive(name: String): Boolean = synchronized(lock) {
        val provider = providers[name] ?: return@synchronized false
        active = provider
        true
    }

    fun active(): AiProvider? = synchronized(lock) { active }

    /** Returns a detached snapshot; callers cannot mutate the registry through it. */
    fun all(): List<AiProvider> = synchronized(lock) { providers.values.toList() }

    fun activeName(): String? = synchronized(lock) { active?.name }

    /** Atomically installs the honest no-AI provider only when no provider exists. */
    fun ensureDefault() = synchronized(lock) {
        if (providers.isEmpty()) {
            val provider = NoAiProvider()
            providers[provider.name] = provider
            active = provider
        } else if (active == null) {
            active = providers.values.firstOrNull()
        }
    }
}

/**
 * Провайдер по умолчанию: честно сообщает, что AI не настроен.
 * Регистрируется автоматически при первом доступе к реестру, если нет других.
 */
fun ensureDefaultProvider() {
    AiProviderRegistry.ensureDefault()
}

/**
 * Создаёт OpenAI-совместимый HTTP-провайдер.
 *
 * Требует явной передачи SecretStore (для чтения API-ключа) и HttpEngine.
 * Секрет не попадает в промпт, логи или тело запроса, только в Authorization-заголовок.
 */
fun httpAiProvider(
    baseUrl: String,
    model: String,
    secretName: String,
    secretStore: SecretStore,
    httpEngine: HttpEngine = HttpEngine()
): AiProvider = HttpAiProvider(baseUrl, model, secretName, secretStore, httpEngine)
