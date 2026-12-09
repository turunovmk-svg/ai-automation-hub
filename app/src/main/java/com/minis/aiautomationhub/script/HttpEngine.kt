package com.minis.aiautomationhub.script

import okhttp3.Dns
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.InetAddress
import java.net.URI
import java.net.URLEncoder
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

/**
 * HTTP-движок с SSRF-защитой.
 *
 * DNS-адреса проверяются до соединения, а OkHttp получает ровно этот проверенный
 * список через Dns. Это исключает повторный независимый DNS lookup между проверкой
 * и соединением, сохраняя исходное имя хоста для TLS/SNI и проверки сертификата.
 * Перенаправления обрабатываются вручную и проходят полную проверку заново.
 */
class HttpEngine(
    private val addressChecker: (host: String, addresses: List<InetAddress>) -> String? =
        { host, addresses -> UrlGuard.checkResolvedAddresses(host, addresses) },
    private val dnsResolver: (String) -> List<InetAddress> = { host ->
        InetAddress.getAllByName(host).toList()
    },
    private val maxResponseBytes: Int = 2 * 1024 * 1024,
    private val maxRedirects: Int = 3
) {
    fun execute(request: HttpRequestSpec, isCancelled: () -> Boolean = { false }): HttpResult {
        var currentUrl = appendQuery(request.url, request.query)
        var redirects = 0

        while (true) {
            if (isCancelled()) return HttpResult(false, 0, "", "Request cancelled")

            val syntax = UrlGuard.checkSyntax(currentUrl)
            if (!syntax.valid) return HttpResult(false, 0, "", syntax.error)

            val host = syntax.host!!
            val checkedAddresses = try {
                dnsResolver(host)
            } catch (e: Exception) {
                return HttpResult(false, 0, "", sanitize("DNS resolution failed for host", currentUrl, e))
            }
            addressChecker(host, checkedAddresses)?.let { error ->
                return HttpResult(false, 0, "", error)
            }
            if (checkedAddresses.isEmpty()) {
                return HttpResult(false, 0, "", "Host could not be resolved")
            }

            try {
                // For this hop, the connection layer can only use the exact IPs
                // already validated above. Redirects create a new client after revalidation.
                val pinnedDns = Dns { requestedHost ->
                    if (requestedHost.equals(host, ignoreCase = true)) {
                        checkedAddresses
                    } else {
                        val resolved = dnsResolver(requestedHost)
                        addressChecker(requestedHost, resolved)?.let { throw UnknownHostException(it) }
                        if (resolved.isEmpty()) throw UnknownHostException("Host could not be resolved")
                        resolved
                    }
                }
                val client = OkHttpClient.Builder()
                    .dns(pinnedDns)
                    .followRedirects(false)
                    .followSslRedirects(false)
                    .connectTimeout(request.timeoutMs.toLong(), TimeUnit.MILLISECONDS)
                    .readTimeout(request.timeoutMs.toLong(), TimeUnit.MILLISECONDS)
                    .callTimeout(request.timeoutMs.toLong(), TimeUnit.MILLISECONDS)
                    .build()

                val builder = Request.Builder().url(currentUrl)
                request.headers.forEach { (key, value) -> builder.header(key, value) }

                val body: RequestBody? = request.body?.toRequestBody(
                    (request.headers.entries.firstOrNull {
                        it.key.equals("Content-Type", ignoreCase = true)
                    }?.value ?: "application/json; charset=utf-8").toMediaTypeOrNull()
                )
                if (request.body != null &&
                    request.headers.keys.none { it.equals("Content-Type", ignoreCase = true) }
                ) {
                    builder.header("Content-Type", "application/json; charset=utf-8")
                }
                builder.method(request.method, body)

                client.newCall(builder.build()).execute().use { response ->
                    val code = response.code
                    val responseBody = response.body
                    val bodyText = responseBody?.byteStream()?.use {
                        readLimited(it, maxResponseBytes, currentUrl)
                    } ?: ""
                    val location = response.header("Location")

                    if (code in 301..303 || code == 307 || code == 308) {
                        if (location == null) return HttpResult(true, code, bodyText)
                        if (++redirects > maxRedirects) {
                            return HttpResult(false, code, bodyText, "Too many redirects (max $maxRedirects)")
                        }
                        currentUrl = URI(currentUrl).resolve(location).toString()
                        continue
                    }
                    return HttpResult(success = true, statusCode = code, body = bodyText)
                }
            } catch (e: ResponseTooLargeException) {
                return HttpResult(false, 0, "", e.message ?: "Response too large")
            } catch (e: Exception) {
                return HttpResult(false, 0, "", sanitize("Network error", currentUrl, e))
            }
        }
    }

    private fun sanitize(prefix: String, url: String, cause: Throwable?): String {
        var message = prefix
        message = message.replace(url, "<url>")
        if (cause != null) {
            val causeMsg = cause.message ?: ""
            if (causeMsg.isNotEmpty()) message = message.replace(causeMsg, "<detail>")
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
            if (total > maxBytes) throw ResponseTooLargeException(maxBytes, url)
            out.write(buffer, 0, read)
        }
        return out.toString("UTF-8")
    }

    private class ResponseTooLargeException(maxBytes: Int, url: String) :
        IOException("Response exceeds maximum size of $maxBytes bytes")
}
