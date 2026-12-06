package com.minis.aiautomationhub.script

import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URI
import java.net.URL
import java.net.URLEncoder

/**
 * HTTP-движок: выполняет запросы с полной защитой.
 *
 * - SSRF: синтаксическая проверка URL + проверка всех резолвящихся адресов
 *   (блокировка loopback/private/link-local/CGNAT/metadata) **после каждого
 *   DNS-резолвинга и каждого перенаправления**;
 * - перенаправления: ручная обработка 3xx с лимитом и повторной проверкой цели;
 * - лимит размера ответа (при превышении — явная ошибка, не тихая обрезка);
 * - таймауты connect/read;
 * - маскирование URL в сообщениях об ошибках (секреты не утекают в логи);
 * - поддержка отмены между попытками и перенаправлениями.
 *
 * Класс не зависит от Android и полностью покрывается JVM-тестами
 * с локальным mock-сервером. [AndroidScriptHost] использует экземпляр
 * с дефолтной SSRF-проверкой [UrlGuard].
 */
class HttpEngine(
    private val addressChecker: (host: String, addresses: List<InetAddress>) -> String? =
        { host, addresses -> UrlGuard.checkResolvedAddresses(host, addresses) },
    private val dnsResolver: (String) -> List<InetAddress> = { host ->
        InetAddress.getAllByName(host).toList()
    },
    private val maxResponseBytes: Int = 2 * 1024 * 1024,
    private val maxRedirects: Int = 3,
    private val syntaxChecker: (String) -> UrlGuard.UrlCheck = { url -> UrlGuard.checkSyntax(url) }
) {

    /**
     * Выполняет HTTP-запрос. [isCancelled] проверяется между перенаправлениями
     * и попытками — при отмене возвращается результат с ошибкой.
     */
    fun execute(request: HttpRequestSpec, isCancelled: () -> Boolean = { false }): HttpResult {
        var currentUrl = appendQuery(request.url, request.query)
        var redirects = 0

        while (true) {
            if (isCancelled()) {
                return HttpResult(false, 0, "", "Request cancelled")
            }

            val syntax = syntaxChecker(currentUrl)
            if (!syntax.valid) {
                return HttpResult(false, 0, "", syntax.error)
            }

            val addresses = try {
                dnsResolver(syntax.host!!)
            } catch (e: Exception) {
                return HttpResult(false, 0, "", sanitize("DNS resolution failed for host", currentUrl, e))
            }
            addressChecker(syntax.host!!, addresses)?.let { error ->
                return HttpResult(false, 0, "", error)
            }

            try {
                val connection = URL(currentUrl).openConnection() as HttpURLConnection
                connection.requestMethod = request.method
                connection.connectTimeout = request.timeoutMs.toInt()
                connection.readTimeout = request.timeoutMs.toInt()
                connection.instanceFollowRedirects = false
                request.headers.forEach { (key, value) ->
                    connection.setRequestProperty(key, value)
                }
                if (request.body != null) {
                    connection.doOutput = true
                    if (request.headers.keys.none { it.equals("Content-Type", ignoreCase = true) }) {
                        connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    }
                    connection.outputStream.use { it.write(request.body.toByteArray(Charsets.UTF_8)) }
                }

                val code = connection.responseCode
                val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                // Для ответов без тела (204, 3xx с Content-Length: 0) stream == null — это нормально.
                val body = stream?.use { readLimited(it, maxResponseBytes, currentUrl) } ?: ""
                val location = connection.getHeaderField("Location")
                connection.disconnect()

                if (code in 301..303 || code == 307 || code == 308) {
                    if (location == null) {
                        return HttpResult(true, code, body)
                    }
                    if (++redirects > maxRedirects) {
                        return HttpResult(false, code, body, "Too many redirects (max $maxRedirects)")
                    }
                    // Каждый редирект проходит повторную SSRF-проверку на следующей итерации.
                    currentUrl = URI(currentUrl).resolve(location).toString()
                    continue
                }

                return HttpResult(success = true, statusCode = code, body = body)
            } catch (e: ResponseTooLargeException) {
                return HttpResult(false, 0, "", e.message ?: "Response too large")
            } catch (e: Exception) {
                return HttpResult(false, 0, "", sanitize("Network error: ${e.message}", currentUrl, e))
            }
        }
    }

    /**
     * Убирает URL из сообщения об ошибке, чтобы потенциальные секреты
     * (например, токен в пути) не попадали в логи.
     */
    private fun sanitize(prefix: String, url: String, cause: Throwable?): String {
        var message = prefix
        // Удаляем любые вхождения полного URL из текста ошибки.
        message = message.replace(url, "<url>")
        if (cause != null) {
            val causeMsg = cause.message ?: ""
            message = message.replace(causeMsg, "<detail>")
        }
        return message
    }

    private fun appendQuery(url: String, query: Map<String, String>): String {
        if (query.isEmpty()) return url
        val sb = StringBuilder(url)
        sb.append(if (url.contains('?')) '&' else '?')
        query.forEach { (k, v) ->
            sb.append(URLEncoder.encode(k, "UTF-8"))
            sb.append('=')
            sb.append(URLEncoder.encode(v, "UTF-8"))
            sb.append('&')
        }
        return sb.removeSuffix("&").toString()
    }

    private fun readLimited(stream: java.io.InputStream, maxBytes: Int, url: String): String {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0
        while (true) {
            val read = stream.read(buffer)
            if (read == -1) break
            total += read
            if (total > maxBytes) {
                throw ResponseTooLargeException(maxBytes, url)
            }
            out.write(buffer, 0, read)
        }
        return out.toString("UTF-8")
    }

    private class ResponseTooLargeException(val maxBytes: Int, url: String) :
        Exception("Response exceeds maximum size of $maxBytes bytes")
}
