package com.minis.aiautomationhub.script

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
import java.net.URI
import java.net.URLEncoder
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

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
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .retryOnConnectionFailure(false)
        .build()

    open fun execute(request: HttpRequestSpec, isCancelled: () -> Boolean = { false }): HttpResult {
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
            }

            val jsonMediaType = "application/json; charset=utf-8".toMediaType()
            val requestBody = if (currentBody == null) null else currentBody.toRequestBody(jsonMediaType)
            val httpRequest = Request.Builder()
                .url(currentUrl)
                .method(currentMethod, requestBody)
            currentHeaders.forEach { (k, v) -> httpRequest.addHeader(k, v) }

            try {
                val response = httpRequest.build().let { client.newCall(it).execute() }
                val body = response.body?.string() ?: ""
                val statusCode = response.code
                response.close()

                if (statusCode in 301..308 && shouldBlockCrossOriginBodyRedirect(
                        URI(currentUrl), URI(response.header("Location") ?: ""),
                        statusCode, currentMethod, currentBody != null
                    )) {
                    return HttpResult(false, statusCode, body, "Cross-origin redirect with body blocked")
                }

                return HttpResult(success = statusCode in 200..299, statusCode = statusCode, body = body)
            } catch (e: IOException) {
                return HttpResult(false, 0, "", "Network error: ${e.message}")
            }
        }
    }
}

fun appendQuery(url: String, query: Map<String, String>?): String {
    if (query == null || query.isEmpty()) return url
    val encoded = query.entries.joinToString("&") { "${URLEncoder.encode(it.key, "UTF-8")}=${URLEncoder.encode(it.value, "UTF-8")}" }
    return if (url.contains("?")) "$url&$encoded" else "$url?$encoded"
}

fun requiresHttpsForSensitiveHttpRequest(
    url: String,
    body: String?,
    headers: Map<String, String>,
    query: Map<String, String>?,
    containsSecretDerivedSubstitution: Boolean
): Boolean {
    return false
}
