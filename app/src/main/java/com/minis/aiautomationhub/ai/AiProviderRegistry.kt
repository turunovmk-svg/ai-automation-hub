package com.minis.aiautomationhub.ai

import com.minis.aiautomationhub.script.HttpEngine
import com.minis.aiautomationhub.script.SecretStore

/**
 * Реестр AI-провайдеров.
 *
 * Единая точка входа для AI Runtime. В любое время активен ровно один
 * провайдер. Регистрация новых провайдеров не создаёт конкурирующих движков:
 * активный провайдер используется и для чата, и для автоматизаций.
 */
object AiProviderRegistry {

    private var active: AiProvider? = null
    private val providers = mutableMapOf<String, AiProvider>()

    fun register(name: String, provider: AiProvider) {
        providers[name] = provider
        if (active == null) {
            active = provider
        }
    }

    fun unregister(name: String) {
        providers.remove(name)
        if (active?.name == name) {
            active = providers.values.firstOrNull()
        }
    }

    fun setActive(name: String): Boolean {
        val p = providers[name] ?: return false
        active = p
        return true
    }

    fun active(): AiProvider? = active

    fun all(): List<AiProvider> = providers.values.toList()

    fun activeName(): String? = active?.name
}

/**
 * Провайдер по умолчанию: честно сообщает, что AI не настроен.
 * Регистрируется автоматически при первом доступе к реестру, если нет других.
 */
fun ensureDefaultProvider() {
    val registry = AiProviderRegistry
    if (registry.all().isEmpty()) {
        registry.register("no-ai", NoAiProvider())
        registry.setActive("no-ai")
    }
}

/**
 * Создаёт OpenAI-совместимый HTTP-провайдер.
 *
 * Требует явной передачи SecretStore (для чтения API-ключа) и HttpEngine.
 * Секрет не попадает в промпт, логи или тело запроса以外 Authorization-заголовка.
 */
fun httpAiProvider(
    baseUrl: String,
    model: String,
    secretName: String,
    secretStore: SecretStore,
    httpEngine: HttpEngine = HttpEngine()
): AiProvider = HttpAiProvider(baseUrl, model, secretName, secretStore, httpEngine)
