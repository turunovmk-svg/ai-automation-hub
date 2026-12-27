package com.minis.aiautomationhub.secret

import java.net.URI

/**
 * Привязка авторизационных заголовков к ожидаемому серверу.
 *
 * Гарантирует, что Authorization/Bearer-заголовки отправляются только
 * на доверенный хост и не пересылаются при редиректах на произвольные
 * сторонние серверы.
 */
object ServerBinding {

    /**
     * Проверяет, разрешено ли отправлять авторизационный заголовок на указанный хост.
     *
     * @param targetHost хост целевого запроса
     * @param authorisedServers список доверенных хостов (из AppConfig)
     * @return true, если заголовок можно отправить
     */
    fun isAuthorised(targetHost: String, authorisedServers: List<String>): Boolean {
        if (targetHost.isBlank() || authorisedServers.isEmpty()) return false
        val lower = targetHost.lowercase()
        return authorisedServers.any { server ->
            server.isNotBlank() && (
                lower.equals(server.lowercase(), ignoreCase = true) ||
                    lower.endsWith("." + server.lowercase().removePrefix("."))
            )
        }
    }

    /**
     * Извлекает хост из URL. Возвращает null при некорректном URL.
     * Не логирует сам URL (может содержать токены в пути).
     */
    fun extractHost(url: String): String? {
        return runCatching { URI(url).host }.getOrNull()?.lowercase()
    }

    /**
     * Фильтрует заголовки запроса: убирает Authorization, если целевой сервер
     * не авторизован для получения секретных заголовков.
     *
     * Возвращает пару (отфильтрованные заголовки, был ли удалён Authorization).
     */
    fun filterAuthHeaders(
        headers: Map<String, String>,
        targetHost: String,
        authorisedServers: List<String>
    ): Pair<Map<String, String>, Boolean> {
        if (isAuthorised(targetHost, authorisedServers)) {
            return headers to false
        }
        val filtered = headers.filterKeys { !it.equals("authorization", ignoreCase = true) }
        return filtered to true
    }

    /**
     * Проверяет, не ведёт ли редирект на посторонний сервер с сохранением auth-заголовка.
     *
     * @return true — редирект безопасен для передачи auth-заголовков
     */
    fun isRedirectSafe(
        originalHost: String,
        redirectUrl: String,
        authorisedServers: List<String>
    ): Boolean {
        val redirectHost = extractHost(redirectUrl) ?: return false
        // Редирект на тот же хост или поддомен доверенного сервера — безопасен
        if (isAuthorised(redirectHost, authorisedServers)) return true
        // Редирект на совершенно другой сервер — убираем auth-заголовки
        return false
    }
}

/**
 * Результат привязки заголовков к серверу.
 */
data class HeaderBindingResult(
    val headers: Map<String, String>,
    val authStripped: Boolean,
    val reason: String? = null
)
