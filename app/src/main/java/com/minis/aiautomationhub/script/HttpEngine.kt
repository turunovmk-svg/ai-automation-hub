package com.minis.aiautomationhub.script

import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.InetAddress
import java.net.URI
import java.net.URLEncoder
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

/**
 * HTTP engine with SSRF checks bound to the addresses actually used for the
 * connection. Each redirect is validated independently and OkHttp receives a
 * request-scoped DNS implementation containing only the already-validated IPs.
 *
 * OkHttp retains the original hostname for HTTP Host, TLS SNI and certificate
 * verification while connecting to the pinned IP. TLS verification is never
 * disabled. This closes the check-then-resolve-again gap present in
 * URL.openConnection().
 */
class HttpEngine(
    private val addressChecker: (host: String, addresses: List<InetAddress>) -> String? =
        { host, addresses -> UrlGuard.checkResolvedAddresses(host, addresses) },
    private val dnsResolver: (String) -> List<InetAddress> = { host ->
        InetAddress.getAllByName(host).toList()
    },
    private val maxResponseBytes: Int = 2 * 1024 * 1024,
    private val maxRedirects: Int = 3,
    private val syntaxChecker: (String) -> UrlGuard.UrlCheck = { url -> UrlGuard.checkSyntax(url) },
    /** Explicit opt-in for local tests only; disabled for all app/default callers. */
    private val allowInsecureLoopbackCredentials: Boolean = false
) {

    fun execute(request: HttpRequestSpec, isCancelled: () -> Boolean = { false }): HttpResult {
        var currentUrl = appendQuery(request.url, request.query)
        val activeHeaders = request.headers.toMutableMap()
        var previousOrigin: String? = null
        var redirects = 0

        while (true) {
            if (isCancelled()) return HttpResult(false, 0, "", "Request cancelled")

            val syntax = syntaxChecker(currentUrl)
            if (!syntax.valid) return HttpResult(false, 0, "", syntax.error)

            val host = syntax.host!!
            val parsedOrigin = try {
                val uri = URI(currentUrl)
                val scheme = uri.scheme?.lowercase().orEmpty()
                val normalizedPort = if (uri.port == -1) if (scheme == "https") 443 else 80 else uri.port
                require(scheme == "http" || scheme == "https")
                "$scheme://${uri.host.lowercase()}:$normalizedPort"
            } catch (_: Exception) {
                return HttpResult(false, 0, "", "Invalid URL origin")
            }
            if (previousOrigin != null && previousOrigin != parsedOrigin) {
                activeHeaders.keys.toList().filter {
                    it.equals("Authorization", true) ||
                    it.equals("Proxy-Authorization", true) ||
                    it.equals("Cookie", true) ||
                    it.equals("Cookie2", true)
                }.forEach { activeHeaders.remove(it) }
            }

            previousOrigin = parsedOrigin
            val addresses = try {
                dnsResolver(host)
            } catch (e: Exception) {
                return HttpResult(false, 0, "", sanitize("DNS resolution failed for host", currentUrl, e))
            }
            addressChecker(host, addresses)?.let { error ->
                return HttpResult(false, 0, "", error)
            }
            if (!currentUrl.startsWith("https://", ignoreCase = true) &&
                activeHeaders.keys.any { it.equals("Authorization", true) || it.equals("Cookie", true) || it.equals("Proxy-Authorization", true) } &&
                !(allowInsecureLoopbackCredentials && addresses.isNotEmpty() && addresses.all { it.isLoopbackAddress })) {
                return HttpResult(false, 0, "", "Refusing to send credentials over non-HTTPS")
            }

            var client: OkHttpClient? = null
            try {
                // The resolver is scoped to this request/redirect and returns exactly
                // the addresses inspected above. OkHttp still uses the URL hostname
                // for Host and TLS identity verification.
                val pinnedDns = object : Dns {
                    override fun lookup(requestedHost: String): List<InetAddress> {
                        if (!requestedHost.equals(host, ignoreCase = true)) {
                            throw UnknownHostException("Unexpected hostname requested")
                        }
                        return addresses
                    }
                }
                val activeClient = OkHttpClient.Builder()
                    .dns(pinnedDns)
                    .followRedirects(false)
                    .followSslRedirects(false)
                    .connectTimeout(request.timeoutMs.toLong(), TimeUnit.MILLISECONDS)
                    .readTimeout(request.timeoutMs.toLong(), TimeUnit.MILLISECONDS)
                    .writeTimeout(request.timeoutMs.toLong(), TimeUnit.MILLISECONDS)
                    .callTimeout(request.timeoutMs.toLong(), TimeUnit.MILLISECONDS)
                    .build()
                client = activeClient

                val builder = Request.Builder().url(currentUrl)
                activeHeaders.forEach { (key, value) -> builder.header(key, value) }
                val method = request.method.uppercase()
                // Preserve the exact caller-supplied Content-Type header. OkHttp's
                // RequestBody media type is also set, but should not silently change
                // the wire-level header expected by API contracts.
                val contentTypeHeader = request.headers.entries.firstOrNull {
                    it.key.equals("Content-Type", ignoreCase = true)
                }?.value ?: "application/json"
                // OkHttp's BridgeInterceptor replaces Content-Type with the
                // RequestBody's media type. Use a body with no declared media type
                // so the explicit contract header above remains byte-for-byte intact.
                val body = request.body?.toRequestBody(null as okhttp3.MediaType?)
                    ?: if (method in METHODS_REQUIRING_BODY) {
                        ByteArray(0).toRequestBody(null as okhttp3.MediaType?)
                    } else null
                val builtRequest = builder.method(method, body)
                    .header("Content-Type", contentTypeHeader)
                    .build()
                val response = activeClient.newCall(builtRequest).execute()
                val code = response.code
                val location = response.header("Location")
                val responseBody = try {
                    response.body?.byteStream()?.use { readLimited(it, maxResponseBytes) } ?: ""
                } finally {
                    response.close()
                }

                if (code in 301..303 || code == 307 || code == 308) {
                    if (location == null) return HttpResult(true, code, responseBody)
                    if (++redirects > maxRedirects) {
                        return HttpResult(false, code, responseBody, "Too many redirects (max $maxRedirects)")
                    }
                    val nextUrl = try { URI(currentUrl).resolve(location).toString() } catch (_: Exception) {
                        return HttpResult(false, code, responseBody, "Invalid redirect URL")
                    }
                    val currentScheme = URI(currentUrl).scheme?.lowercase()
                    val nextScheme = URI(nextUrl).scheme?.lowercase()
                    if (currentScheme == "https" && nextScheme != "https") {
                        return HttpResult(false, code, responseBody, "Refusing HTTPS-to-HTTP redirect")
                    }
                    currentUrl = nextUrl
                    continue
                }

                // HTTP 4xx/5xx are valid HTTP responses, not transport failures.
                return HttpResult(success = true, statusCode = code, body = responseBody)
            } catch (e: ResponseTooLargeException) {
                return HttpResult(false, 0, "", e.message ?: "Response too large")
            } catch (e: Exception) {
                return HttpResult(false, 0, "", sanitize("Network request failed", currentUrl, e))
            } finally {
                // Release resources even when execute() fails before a Response exists.
                client?.connectionPool?.evictAll()
                client?.dispatcher?.executorService?.shutdown()
            }
        }
    }

    private fun sanitize(prefix: String, url: String, cause: Throwable?): String {
        var message = prefix.replace(url, "<url>")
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

    private fun readLimited(stream: java.io.InputStream, maxBytes: Int): String {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0
        while (true) {
            val read = stream.read(buffer)
            if (read == -1) break
            total += read
            if (total > maxBytes) throw ResponseTooLargeException(maxBytes)
            out.write(buffer, 0, read)
        }
        return out.toString("UTF-8")
    }


    private class ResponseTooLargeException(maxBytes: Int) :
        IOException("Response exceeds maximum size of $maxBytes bytes")

    private companion object {
        val METHODS_REQUIRING_BODY = setOf("POST", "PUT", "PATCH", "PROPPATCH", "REPORT")
    }
}
