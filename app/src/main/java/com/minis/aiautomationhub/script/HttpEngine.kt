package com.minis.aiautomationhub.script

import okhttp3.Dns
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.Response
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.InetAddress
import java.net.ConnectException
import java.net.SocketException
import java.net.SocketTimeoutException
import javax.net.ssl.SSLException
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

internal fun isRetryableTransportFailure(error: IOException): Boolean =
    error !is SSLException && (
        error is SocketTimeoutException || error is ConnectException ||
            error is SocketException
        )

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

internal fun stripSensitiveHeadersOnCrossOriginRedirect(headers: MutableMap<String, String>) {
    headers.keys.filter { key ->
        val name = key.lowercase()
        name == "host" || (name != "idempotency-key" && (
            name.contains("cookie") || name.contains("authorization") ||
                name.contains("token") || name.contains("secret") || name.contains("key") ||
                name.contains("auth") || name.contains("credential") || name.contains("password") ||
                name.contains("session")
            ))
    }.toList().forEach(headers::remove)
}

open class HttpEngine(
    private val addressChecker: (host: String, addresses: List<InetAddress>) -> String? =
        { host, addresses -> UrlGuard.checkResolvedAddresses(host, addresses) },
    private val dnsResolver: (String) -> List<InetAddress> = { host ->
        InetAddress.getAllByName(host).toList()
    },
    private val maxResponseBytes: Int = 2 * 1024 * 1024,
    private val maxRedirects: Int = 3
) {
    private val client = OkHttpClient.Builder()
        // Redirects must not be followed by OkHttp behind the URL/SSRF guard.
        // This engine currently fails closed on redirects instead of bypassing revalidation.
        .followRedirects(false)
        .followSslRedirects(false)
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .retryOnConnectionFailure(false)
        .build()

    open fun execute(request: HttpRequestSpec, isCancelled: () -> Boolean = { false }): HttpResult {
        // Apply the cleartext credential policy to the exact URL that will be sent,
        // including query parameters supplied separately by the caller. This avoids
        // policy drift between structured query parameters and a URL-embedded query.
        val preflightUrl = appendQuery(request.url, request.query)
        if (requiresHttpsForSensitiveHttpRequest(
                preflightUrl, request.body, request.headers, null,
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

            val host = syntax.host ?: return HttpResult(false, 0, "", "No host in URL")
            val checkedAddresses: List<InetAddress>
            try {
                checkedAddresses = dnsResolver(host)
                addressChecker(host, checkedAddresses)?.let { error ->
                    return HttpResult(false, 0, "", error)
                }
                if (checkedAddresses.isEmpty()) {
                    return HttpResult(false, 0, "", "No addresses resolved for $host")
                }
            } catch (e: UnknownHostException) {
                return HttpResult(false, 0, "", "DNS resolution failed for $host")
            } catch (_: Exception) {
                // Do not expose internal address-checker details in diagnostics.
                return HttpResult(false, 0, "", "Host validation failed")
            }

            val jsonMediaType = "application/json; charset=utf-8".toMediaType()
            val requestBody = if (currentBody == null) null else currentBody.toRequestBody(jsonMediaType)
            val httpRequest = Request.Builder()
                .url(currentUrl)
                .method(currentMethod, requestBody)
            currentHeaders.forEach { (k, v) -> httpRequest.addHeader(k, v) }

            // Pin the socket connection to the exact addresses that passed UrlGuard.
            // A second, independent DNS lookup here would reopen a DNS-rebinding SSRF gap.
            val pinnedClient = client.newBuilder()
                .dns(object : Dns {
                    override fun lookup(requestedHost: String): List<InetAddress> {
                        if (!requestedHost.equals(host, ignoreCase = true)) {
                            throw UnknownHostException("Unexpected host lookup blocked")
                        }
                        return checkedAddresses
                    }
                })
                .connectTimeout(request.timeoutMs.coerceIn(1L, 300_000L), TimeUnit.MILLISECONDS)
                .readTimeout(request.timeoutMs.coerceIn(1L, 300_000L), TimeUnit.MILLISECONDS)
                .callTimeout(request.timeoutMs.coerceIn(1L, 300_000L), TimeUnit.MILLISECONDS)
                .build()
            val call = pinnedClient.newCall(httpRequest.build())
            val finished = AtomicBoolean(false)
            val cancellationWatcher = Thread {
                while (!finished.get()) {
                    if (isCancelled()) {
                        call.cancel()
                        return@Thread
                    }
                    try {
                        Thread.sleep(25)
                    } catch (_: InterruptedException) {
                        return@Thread
                    }
                }
            }.apply { isDaemon = true; name = "http-cancellation-watch"; start() }

            try {
                val response = call.execute()
                response.use {
                    val statusCode = it.code
                    val responseBody = it.body
                    val output = ByteArrayOutputStream(minOf(maxResponseBytes.coerceAtLeast(0), 8192))
                    val buffer = ByteArray(8192)
                    var totalBytes = 0
                    responseBody?.byteStream()?.use { input ->
                        while (true) {
                            // Read at most one byte beyond the configured limit to detect overflow
                            // without buffering an attacker-controlled response in memory.
                            val remainingWithSentinel = maxResponseBytes.coerceAtLeast(0) - totalBytes + 1
                            val count = input.read(buffer, 0, minOf(buffer.size, remainingWithSentinel))
                            if (count < 0) break
                            totalBytes += count
                            if (totalBytes > maxResponseBytes.coerceAtLeast(0)) {
                                return HttpResult(false, statusCode, "", "Response body exceeds size limit")
                            }
                            output.write(buffer, 0, count)
                        }
                    }
                    val charset = responseBody?.contentType()?.charset(Charsets.UTF_8) ?: Charsets.UTF_8
                    val body = String(output.toByteArray(), charset)
                    if (statusCode in 301..308 && shouldBlockCrossOriginBodyRedirect(
                            URI(currentUrl), URI(it.header("Location") ?: ""),
                            statusCode, currentMethod, currentBody != null
                        )) {
                        return HttpResult(false, statusCode, body, "Cross-origin redirect with body blocked")
                    }
                    return HttpResult(success = statusCode in 200..299, statusCode = statusCode, body = body)
                }
            } catch (e: IOException) {
                if (isCancelled()) return HttpResult(false, 0, "", "Request cancelled")
                // Retry only known transient transport failures. TLS/certificate,
                // protocol and other IO failures must not be inferred retryable from text.
                val retryableNetworkError = isRetryableTransportFailure(e)
                return HttpResult(
                    false, 0, "", "Network error: ${e.message}",
                    retryableNetworkError = retryableNetworkError
                )
            } finally {
                finished.set(true)
                cancellationWatcher.interrupt()
            }
        }
    }
}

fun appendQuery(url: String, query: Map<String, String>?): String {
    if (query == null || query.isEmpty()) return url
    val encoded = query.entries.joinToString("&") {
        "${URLEncoder.encode(it.key, "UTF-8")}=${URLEncoder.encode(it.value, "UTF-8")}"
    }
    // A fragment is client-side only; query parameters must be inserted before it.
    // Check for an existing query only in the URL portion before the fragment.
    val fragmentIndex = url.indexOf('#')
    val baseUrl = if (fragmentIndex >= 0) url.substring(0, fragmentIndex) else url
    val fragment = if (fragmentIndex >= 0) url.substring(fragmentIndex) else ""
    val separator = when {
        !baseUrl.contains('?') -> "?"
        baseUrl.endsWith('?') || baseUrl.endsWith('&') -> ""
        else -> "&"
    }
    return "$baseUrl$separator$encoded$fragment"
}

fun requiresHttpsForSensitiveHttpRequest(
    url: String,
    body: String?,
    headers: Map<String, String>,
    query: Map<String, String>?,
    containsSecretDerivedSubstitution: Boolean
): Boolean {
    val scheme = try {
        URI(url).scheme
    } catch (_: Exception) {
        return false // Syntax validation reports malformed URLs separately.
    }
    if (!scheme.equals("http", ignoreCase = true)) return false

    fun sensitiveName(name: String): Boolean {
        val normalized = name.lowercase().replace("-", "").replace("_", "")
        return normalized.contains("authorization") ||
            (normalized == "key" || normalized.contains("apikey") || normalized.contains("privatekey") ||
                normalized.contains("clientkey") || normalized.contains("subscriptionkey") || normalized.contains("accesskey")) ||
            normalized.contains("token") ||
            normalized.contains("secret") ||
            normalized.contains("password") ||
            normalized.contains("credential") ||
            normalized.contains("cookie") ||
            normalized.contains("session")
    }

    val sensitiveHeader = headers.keys.any(::sensitiveName)
    val sensitiveQuery = query?.keys?.any(::sensitiveName) == true
    // Callers may supply query parameters directly in the URL instead of the
    // structured query map. Decode parameter names before applying the same policy.
    val sensitiveUrlQuery = try {
        URI(url).rawQuery?.split('&')?.any { component ->
            val rawName = component.substringBefore('=')
            val decodedName = runCatching { URLDecoder.decode(rawName, "UTF-8") }.getOrDefault(rawName)
            sensitiveName(decodedName)
        } == true
    } catch (_: Exception) {
        false // URL syntax validation reports malformed URLs separately.
    }
    val sensitiveBody = body?.contains(Regex(
        """(?i)(\{\{\s*secret:|["']?(?:api[_-]?key|access[_-]?token|refresh[_-]?token|password|secret|credential)["']?\s*:)"""
    )) == true
    return containsSecretDerivedSubstitution || sensitiveHeader || sensitiveQuery || sensitiveUrlQuery || sensitiveBody
}
