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
import java.util.concurrent.atomic.AtomicBoolean

/**
 * HTTP-движок с SSRF-защитой.
 *
 * DNS-адреса проверяются до соединения, а OkHttp получает ровно этот проверенный
 * список через Dns. Это исключает повторный независимый DNS lookup между проверкой
 * и соединением, сохраняя исходное имя хоста для TLS/SNI и проверки сертификата.
 * Перенаправления обрабатываются вручную и проходят полную проверку заново.
 */
internal fun isHttpsDowngradeRedirect(oldUri: URI, newUri: URI): Boolean =
    oldUri.scheme.equals("https", ignoreCase = true) &&
        newUri.scheme.equals("http", ignoreCase = true)

internal fun isCrossOriginRedirect(oldUri: URI, newUri: URI): Boolean {
    fun port(uri: URI): Int =
        if (uri.port >= 0) uri.port else if (uri.scheme.equals("https", true)) 443 else 80
    return !oldUri.host.equals(newUri.host, ignoreCase = true) ||
        port(oldUri) != port(newUri) ||
        !oldUri.scheme.equals(newUri.scheme, ignoreCase = true)
}

internal fun shouldBlockCrossOriginBodyRedirect(
    oldUri: URI,
    newUri: URI,
    statusCode: Int,
    method: String,
    hasBody: Boolean
): Boolean {
    if (!hasBody || !isCrossOriginRedirect(oldUri, newUri)) return false
    val normalizedMethod = method.uppercase()
    val redirectDropsBody = statusCode == 303 && normalizedMethod != "HEAD" ||
        statusCode in 301..302 && normalizedMethod == "POST"
    return !redirectDropsBody
}

private fun isSensitiveRedirectHeader(rawName: String): Boolean {
    val camelSeparated = rawName.trim().replace(Regex("([a-z0-9])([A-Z])")) { match ->
        "${match.groupValues[1]}_${match.groupValues[2]}"
    }
    val name = camelSeparated.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')
    if (name == "host" || name == "cookie" || name == "set_cookie" ||
        name == "authorization" || name == "proxy_authorization"
    ) return true
    val candidates = listOf(name, name.removePrefix("x_"), name.removePrefix("x"))
    return candidates.any { candidate ->
        Regex("""(?:^|_)(?:token|secret|password|passwd|api_key|access_key|authorization|cookie|session|credential|signature|auth)(?:$|_)""")
            .containsMatchIn(candidate)
    }
}

internal fun stripSensitiveHeadersOnCrossOriginRedirect(headers: MutableMap<String, String>) {
    headers.keys.filter(::isSensitiveRedirectHeader).toList().forEach(headers::remove)
}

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
        if (requiresHttpsForSensitiveHttpRequest(
                request.url, request.body, request.headers, request.query,
                containsSecretDerivedSubstitution = request.containsSecretDerivedSubstitution
            )
        ) {
            return HttpResult(false, 0, "", "Cleartext HTTP blocked for credential-bearing request")
        }
        var currentUrl = appendQuery(request.url, request.query)
        var currentMethod = request.method.uppercase()
        var currentBody = request.body
        var currentHeaders = request.headers.toMutableMap()
        var redirects = 0

        while (true) {
            if (isCancelled()) return HttpResult(false, 0, "", "Request cancelled")

            val syntax = UrlGuard.checkSyntax(currentUrl)
            if (!syntax.valid) return HttpResult(false, 0, "", syntax.error)

            val host = syntax.host!!
            val checkedAddresses: List<InetAddress>
            try {
                checkedAddresses = dnsResolver(host)
                addressChecker(host, checkedAddresses)?.let { error ->
                    return HttpResult(false, 0, "", error)
                }
                if (checkedAddresses.isEmpty()) {
                    return HttpResult(false, 0, "", "Host could not be resolved")
                }
            } catch (e: Exception) {
                return HttpResult(false, 0, "", sanitize("Host validation failed", currentUrl, e))
            }

            var redirectTo: String? = null
            var responseCode = 0
            var redirectStatus = 0
            var responseText = ""
            try {
                // Pin this hop to the exact validated addresses. Never allow a
                // second resolver lookup for the target host before connecting.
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
                    .connectTimeout(request.timeoutMs.coerceIn(1L, 300_000L), TimeUnit.MILLISECONDS)
                    .readTimeout(request.timeoutMs.coerceIn(1L, 300_000L), TimeUnit.MILLISECONDS)
                    .callTimeout(request.timeoutMs.coerceIn(1L, 300_000L), TimeUnit.MILLISECONDS)
                    .build()

                val builder = Request.Builder().url(currentUrl)
                currentHeaders.forEach { (key, value) -> builder.header(key, value) }
                val body: RequestBody? = currentBody?.toRequestBody(
                    (currentHeaders.entries.firstOrNull {
                        it.key.equals("Content-Type", ignoreCase = true)
                    }?.value ?: "application/json; charset=utf-8").toMediaTypeOrNull()
                )
                if (currentBody != null &&
                    currentHeaders.keys.none { it.equals("Content-Type", ignoreCase = true) }
                ) {
                    builder.header("Content-Type", "application/json; charset=utf-8")
                }
                val effectiveBody = body ?: if (currentMethod in setOf("POST", "PUT", "PATCH", "PROPPATCH", "REPORT")) {
                    ByteArray(0).toRequestBody(
                        (currentHeaders.entries.firstOrNull {
                            it.key.equals("Content-Type", ignoreCase = true)
                        }?.value ?: "application/octet-stream").toMediaTypeOrNull()
                    )
                } else null
                builder.method(currentMethod, effectiveBody)

                val call = client.newCall(builder.build())
                val requestFinished = AtomicBoolean(false)
                val cancellationWatcher = Thread {
                    while (!requestFinished.get()) {
                        if (isCancelled()) {
                            call.cancel()
                            break
                        }
                        try {
                            Thread.sleep(40)
                        } catch (_: InterruptedException) {
                            break
                        }
                    }
                }.apply {
                    name = "hub-http-cancel-watch"
                    isDaemon = true
                    start()
                }
                try {
                    call.execute().use { response ->
                    responseCode = response.code
                    val location = response.header("Location")
                    val isRedirect = responseCode in setOf(301, 302, 303, 307, 308) && location != null
                    if (isRedirect) {
                        redirectStatus = responseCode
                        if (++redirects > maxRedirects) {
                            return HttpResult(false, responseCode, "", "Too many redirects (max $maxRedirects)")
                        }
                        redirectTo = try {
                            URI(currentUrl).resolve(location).toString()
                        } catch (e: Exception) {
                            return HttpResult(false, responseCode, "", "Invalid redirect target")
                        }
                    } else {
                        responseText = response.body?.byteStream()?.use {
                            readLimited(it, maxResponseBytes, currentUrl)
                        } ?: ""
                    }
                    }
                } finally {
                    requestFinished.set(true)
                    cancellationWatcher.interrupt()
                }
            } catch (e: ResponseTooLargeException) {
                return HttpResult(false, 0, "", e.message ?: "Response too large")
            } catch (e: Exception) {
                if (isCancelled()) return HttpResult(false, 0, "", "Request cancelled")
                return HttpResult(false, 0, "", sanitize("Network error", currentUrl, e))
            }

            val nextUrl = redirectTo ?: return HttpResult(
                success = responseCode in 200..299,
                statusCode = responseCode,
                body = responseText,
                errorMessage = if (responseCode in 200..299) null else "HTTP status $responseCode"
            )

            val oldUri = try { URI(currentUrl) } catch (_: Exception) { null }
            val newUri = try { URI(nextUrl) } catch (_: Exception) { null }
            if (oldUri == null || newUri == null ||
                newUri.scheme?.lowercase() !in setOf("http", "https") ||
                newUri.host.isNullOrBlank() || newUri.userInfo != null
            ) {
                return HttpResult(false, responseCode, "", "Invalid redirect target")
            }

            // A downgrade can leak request bodies on 307/308 even after headers
            // are stripped. Never follow HTTPS redirects to cleartext HTTP.
            if (isHttpsDowngradeRedirect(oldUri, newUri)) {
                return HttpResult(false, responseCode, "", "HTTPS downgrade redirect blocked")
            }

            // A 307/308 preserves the body. Never send it to a different origin,
            // even over HTTPS, because it may contain passwords or secret-derived data.
            val originChanged = isCrossOriginRedirect(oldUri, newUri)
            if (shouldBlockCrossOriginBodyRedirect(oldUri, newUri, redirectStatus, currentMethod, currentBody != null)) {
                return HttpResult(false, responseCode, "", "Cross-origin redirect with request body blocked")
            }

            // Never forward credentials to a different origin/host. The target
            // is revalidated at the top of the next iteration before any request.
            if (originChanged) {
                stripSensitiveHeadersOnCrossOriginRedirect(currentHeaders)
            }

            // Browser-compatible redirect semantics: 303 always switches to GET
            // (except HEAD); 301/302 switch POST to GET. 307/308 preserve method.
            if (redirectStatus == 303 && currentMethod != "HEAD" ||
                redirectStatus in 301..302 && currentMethod == "POST"
            ) {
                currentMethod = "GET"
                currentBody = null
                currentHeaders.keys.filter {
                    it.equals("Content-Type", true) ||
                    it.equals("Content-Length", true) ||
                    it.equals("Transfer-Encoding", true)
                }.toList().forEach(currentHeaders::remove)
            }

            // Re-run cleartext credential policy for every redirect target. The
            // initial URL may be harmless while a Location header points to an
            // HTTP credential path, query, or a request that still carries secrets.
            if (requiresHttpsForSensitiveHttpRequest(
                    nextUrl, currentBody, currentHeaders, emptyMap(),
                    containsSecretDerivedSubstitution = false
                )
            ) {
                return HttpResult(false, responseCode, "", "Cleartext HTTP redirect blocked for credential-bearing target")
            }
            currentUrl = nextUrl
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
        val fragmentIndex = url.indexOf('#')
        val base = if (fragmentIndex >= 0) url.substring(0, fragmentIndex) else url
        val fragment = if (fragmentIndex >= 0) url.substring(fragmentIndex) else ""
        val sb = StringBuilder(base)
        sb.append(if (base.contains('?')) '&' else '?')
        query.entries.forEachIndexed { index, entry ->
            if (index > 0) sb.append('&')
            sb.append(URLEncoder.encode(entry.key, "UTF-8"))
            sb.append('=')
            sb.append(URLEncoder.encode(entry.value, "UTF-8"))
        }
        return sb.toString() + fragment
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
