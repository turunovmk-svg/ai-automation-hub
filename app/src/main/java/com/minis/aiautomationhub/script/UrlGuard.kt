package com.minis.aiautomationhub.script

import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.URI

/**
 * Защита HTTP-шага от SSRF и доступа к локальным/служебным адресам.
 *
 * Проверка выполняется в два этапа:
 *  1) [checkSyntax] — чистая проверка схемы, длины, наличия хоста и
 *     отсутствия credentials в URL (без сети, тестируется в JVM);
 *  2) [checkResolvedAddresses] — проверка реальных IP-адресов после
 *     DNS-резолвинга (выполняется на устройстве перед соединением).
 */
object UrlGuard {

    const val MAX_URL_LENGTH = 2048

    /** Разрешённые схемы. */
    private val ALLOWED_SCHEMES = setOf("http", "https")

    /** Хосты, которые заведомо указывают на локальную машину. */
    private val BLOCKED_HOSTNAMES = setOf(
        "localhost",
        "localhost.localdomain",
        "ip6-localhost",
        "ip6-loopback"
    )

    /** Домены локальной сети / mDNS. */
    private val BLOCKED_HOST_SUFFIXES = listOf(".local", ".localhost", ".internal", ".home.arpa")

    data class UrlCheck(
        val valid: Boolean,
        val error: String? = null,
        val scheme: String? = null,
        val host: String? = null,
        val port: Int = -1
    )

    /**
     * Синтаксическая проверка URL без сетевых обращений.
     */
    fun checkSyntax(url: String): UrlCheck {
        if (url.isBlank()) {
            return UrlCheck(false, "URL cannot be blank")
        }
        if (url.length > MAX_URL_LENGTH) {
            return UrlCheck(false, "URL exceeds maximum length of $MAX_URL_LENGTH")
        }
        val uri = try {
            URI(url)
        } catch (_: Exception) {
            // URI parser messages can include the original input, including embedded
            // API keys or secret-derived query values. Never echo parser details.
            return UrlCheck(false, "Invalid URL syntax")
        }
        val scheme = uri.scheme?.lowercase()
        if (scheme == null) {
            return UrlCheck(false, "URL must contain a scheme (http or https)")
        }
        if (!ALLOWED_SCHEMES.contains(scheme)) {
            return UrlCheck(false, "Unsupported URL scheme '$scheme'. Only http and https are allowed")
        }
        if (uri.userInfo != null) {
            return UrlCheck(false, "URL must not contain embedded credentials")
        }
        if (uri.port != -1 && uri.port !in 1..65535) {
            return UrlCheck(false, "URL port must be between 1 and 65535")
        }
        val host = uri.host
        if (host.isNullOrBlank()) {
            return UrlCheck(false, "URL must contain a host")
        }
        // DNS root dots must not bypass local-host or numeric-IP checks.
        val lowerHost = host.lowercase().trimEnd('.')
        if (lowerHost.isBlank()) return UrlCheck(false, "URL must contain a host")
        val unbracketedHost = lowerHost.removePrefix("[").removeSuffix("]")
        // IPv6 literals beginning with :: are unspecified, loopback, mapped, or
        // deprecated IPv4-compatible forms; do not accept them as network targets.
        if (unbracketedHost.startsWith("::")) {
            return UrlCheck(false, "IPv4-compatible or mapped IPv6 destinations are blocked")
        }
        // ACTION_VIEW callers do not necessarily pass through HttpEngine's DNS guard.
        // Validate literal IPv6 addresses here so ULA, link-local, documentation,
        // mapped, and transition addresses cannot reach the system browser unchecked.
        if (unbracketedHost.contains(':')) {
            // Scoped IPv6 literals depend on local interface names and are not
            // portable/public automation destinations; reject them before resolution.
            if ('%' in unbracketedHost) return UrlCheck(false, "Scoped IPv6 addresses are blocked")
            val literalAddress = runCatching { InetAddress.getByName(unbracketedHost) }.getOrNull()
                ?: return UrlCheck(false, "Invalid IPv6 address")
            if (literalAddress !is Inet6Address || isBlockedAddress(literalAddress)) {
                return UrlCheck(false, "Access to private or reserved IP address is blocked")
            }
        }
        // Apply the reserved/private-address policy to IPv4 literals at the
        // syntax stage too. Callers such as ACTION_VIEW cannot rely on HttpEngine's
        // later DNS validation, so accepting 127.0.0.1 or RFC1918 literals here
        // would bypass the network-request guard.
        val numericIpLike = unbracketedHost.matches(
            Regex("""(?i)(?:[0-9]+|0x[0-9a-f]+)(?:\.(?:[0-9]+|0x[0-9a-f]+)){0,3}""")
        )
        if (numericIpLike) {
            // Browsers may interpret integer, octal, hexadecimal, or abbreviated
            // numeric hosts as IPv4. Accept only canonical four-part decimal IPv4.
            val octets = unbracketedHost.split('.')
            val canonicalIpv4 = octets.size == 4 && octets.all { part ->
                part.matches(Regex("[0-9]{1,3}")) &&
                    (part == "0" || !part.startsWith('0')) &&
                    part.toIntOrNull()?.let { it in 0..255 } == true
            }
            if (!canonicalIpv4) return UrlCheck(false, "Non-canonical numeric IP address is blocked")
            val literalAddress = runCatching { InetAddress.getByName(unbracketedHost) }.getOrNull()
                ?: return UrlCheck(false, "Invalid numeric IP address")
            if (literalAddress !is Inet4Address || isBlockedAddress(literalAddress)) {
                return UrlCheck(false, "Access to private or reserved IP address is blocked")
            }
        }
        if (lowerHost in BLOCKED_HOSTNAMES) {
            return UrlCheck(false, "Access to local host '$host' is blocked")
        }
        for (suffix in BLOCKED_HOST_SUFFIXES) {
            if (lowerHost.endsWith(suffix)) {
                return UrlCheck(false, "Access to local network host '$host' is blocked")
            }
        }
        val port = if (uri.port > 0) uri.port else if (scheme == "https") 443 else 80
        // InetAddress expects an unbracketed IPv6 literal; URI may preserve brackets
        // in getHost(). Return a canonical host for the DNS/resolved-address guard.
        val normalizedHost = if (unbracketedHost.contains(':')) unbracketedHost else lowerHost
        return UrlCheck(true, null, scheme, normalizedHost, port)
    }

    /**
     * open-url launches an external browser and cannot safely substitute or conceal
     * credentials. Reject secret placeholders and recognizable literal credentials
     * in query/path before handing the URL to ACTION_VIEW.
     */
    fun checkOpenUrlCredentialSafety(url: String): String? {
        if (Regex("""\{\{\s*secret:[A-Za-z0-9_.-]+\s*}}""", RegexOption.IGNORE_CASE).containsMatchIn(url)) {
            return "open-url cannot contain secret placeholders"
        }
        val uri = runCatching { URI(url) }.getOrNull()
            ?: return "Invalid URL syntax"
        val sensitiveNames = setOf(
            "authorization", "proxy_authorization", "cookie", "set_cookie", "token",
            "access_token", "refresh_token", "api_key", "apikey", "client_secret",
            "secret", "password", "session", "sessionid", "sid", "access_key",
            "x_api_key", "x_auth_token", "id_token", "jwt", "bearer", "signature",
            "sig", "credential", "private_key", "privatekey", "secret_key", "secretkey",
            "client_key", "clientkey", "consumer_key", "consumerkey", "signing_key", "signingkey",
            "auth_token", "security_token", "oauth_token", "oauth_verifier", "oauth_signature",
            "code_verifier", "x_amz_credential", "x_amz_signature", "x_amz_security_token", "code"
        )
        fun normalizeCredentialName(raw: String): String =
            raw.trim().lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')
        fun isCredentialName(raw: String): Boolean {
            val name = normalizeCredentialName(raw)
            return name in sensitiveNames || listOf(
                "authorization", "token", "secret", "password", "credential",
                "signature", "session", "bearer", "jwt", "oauth", "api_key",
                "client_key", "clientkey", "consumer_key", "consumerkey", "secret_key",
                "secretkey", "private_key", "privatekey", "signing_key", "signingkey",
                "auth_token", "security_token", "code_verifier"
            ).any { name.contains(it) }
        }
        // OAuth implicit-flow and SPA tokens commonly live in the fragment
        // (e.g. #access_token=...). Browsers keep fragments in history and page
        // scripts can read them, so treat them as credentials just like query data.
        for ((rawParams, location) in listOf(
            uri.rawQuery.orEmpty() to "query",
            uri.rawFragment.orEmpty() to "fragment"
        )) {
            for (part in rawParams.split('&')) {
                if (part.isBlank()) continue
                val pieces = part.split('=', limit = 2)
                val name = runCatching {
                    java.net.URLDecoder.decode(pieces[0].replace("+", "%2B"), "UTF-8")
                }.getOrDefault(pieces[0])
                val value = pieces.getOrElse(1) { "" }.trim()
                if (isCredentialName(name) && value.isNotBlank()) {
                    return "open-url must not contain credentials in URL $location parameters"
                }
            }
        }
        val decodedPath = runCatching {
            java.net.URLDecoder.decode(uri.rawPath.orEmpty().replace("+", "%2B"), "UTF-8")
        }.getOrDefault(uri.rawPath.orEmpty())
        if (Regex("""/bot[0-9]{6,}:[A-Za-z0-9_-]{20,}""", RegexOption.IGNORE_CASE)
                .containsMatchIn(decodedPath)) {
            return "open-url must not contain credentials in the path"
        }
        val segments = decodedPath.split('/').filter(String::isNotBlank)
        for ((name, value) in segments.zipWithNext()) {
            if (isCredentialName(name) && value.isNotBlank()) {
                return "open-url must not contain credentials in the path"
            }
        }
        return null
    }

    /**
     * Validates a page URL before its context is sent to a remote AI provider.
     * Query strings and fragments are deliberately omitted; credential-bearing
     * query/path values and non-public URL targets are rejected instead.
     */
    fun sanitizePageUrlForAi(url: String): String {
        val normalized = url.trim()
        require(normalized.length <= MAX_URL_LENGTH) { "Page URL is too long" }
        val syntax = checkSyntax(normalized)
        require(syntax.valid && syntax.scheme == "https") {
            "A safe public HTTPS page URL is required"
        }
        require(checkOpenUrlCredentialSafety(normalized) == null) {
            "Page URL contains credentials and cannot be sent to an AI provider"
        }
        return normalized.substringBefore('#').substringBefore('?')
    }

    /**
     * Проверяет реальные адреса хоста после DNS-резолвинга.
     * Возвращает текст ошибки или null, если все адреса допустимы.
     */
    fun checkResolvedAddresses(host: String, addresses: List<InetAddress>): String? {
        if (addresses.isEmpty()) {
            return "Host '$host' could not be resolved"
        }
        for (address in addresses) {
            if (isBlockedAddress(address)) {
                return "Access to private or reserved address ${address.hostAddress} is blocked"
            }
        }
        return null
    }

    /**
     * Определяет, что адрес принадлежит к приватным/служебным диапазонам.
     */
    fun isBlockedAddress(address: InetAddress): Boolean {
        if (address.isAnyLocalAddress) return true
        if (address.isLoopbackAddress) return true
        if (address.isLinkLocalAddress) return true
        if (address.isSiteLocalAddress) return true
        if (address.isMulticastAddress) return true

        val bytes = address.address
        if (address is Inet4Address) {
            return isBlockedIpv4(bytes)
        }
        if (address is Inet6Address) {
            // IPv4-mapped (::ffff:a.b.c.d) разворачиваем в IPv4
            if (bytes.size == 16) {
                val isMapped = bytes[10] == 0xFF.toByte() && bytes[11] == 0xFF.toByte()
                if (isMapped) {
                    val v4 = ByteArray(4) { bytes[12 + it] }
                    return isBlockedIpv4(v4)
                }
                // Deprecated IPv4-compatible IPv6 (::/96) is not a public target.
                if ((0..11).all { bytes[it] == 0.toByte() }) return true
                // NAT64 well-known prefix (64:ff9b::/96): validate the embedded IPv4 destination.
                val isWellKnownNat64 = bytes[0] == 0x00.toByte() &&
                    bytes[1] == 0x64.toByte() && bytes[2] == 0xFF.toByte() &&
                    bytes[3] == 0x9B.toByte() && (4..11).all { bytes[it] == 0.toByte() }
                if (isWellKnownNat64) return isBlockedIpv4(ByteArray(4) { bytes[12 + it] })
                // Local-use NAT64 (64:ff9b:1::/48) is never a public target.
                val isLocalUseNat64 = bytes[0] == 0x00.toByte() &&
                    bytes[1] == 0x64.toByte() && bytes[2] == 0xFF.toByte() &&
                    bytes[3] == 0x9B.toByte() && bytes[4] == 0x00.toByte() &&
                    bytes[5] == 0x01.toByte()
                if (isLocalUseNat64) return true
                // IANA reserves 2001:0000::/23 for protocol assignments, transition,
                // benchmarking and other special-purpose uses. Reject the whole range
                // rather than maintaining a brittle list of individual sub-prefixes.
                val isIetfProtocolAssignment = bytes[0] == 0x20.toByte() &&
                    bytes[1] == 0x01.toByte() &&
                    (bytes[2].toInt() and 0xFF) == 0x00 &&
                    (bytes[3].toInt() and 0xFE) == 0x00
                // 6to4 (2002::/16) can tunnel to embedded IPv4 destinations.
                val isSixToFour = bytes[0] == 0x20.toByte() && bytes[1] == 0x02.toByte()
                if (isIetfProtocolAssignment || isSixToFour) return true
                // Unique-local (fc00::/7).
                if ((bytes[0].toInt() and 0xFE) == 0xFC) return true
                // IPv6 documentation (2001:db8::/32), benchmarking (2001:2::/48),
                // and deprecated/current ORCHID ranges are not public targets.
                if ((bytes[0].toInt() and 0xFF) == 0x20 &&
                    (bytes[1].toInt() and 0xFF) == 0x01 &&
                    (bytes[2].toInt() and 0xFF) == 0x0D &&
                    (bytes[3].toInt() and 0xFF) == 0xB8) return true
                if ((bytes[0].toInt() and 0xFF) == 0x20 &&
                    (bytes[1].toInt() and 0xFF) == 0x01 &&
                    (bytes[2].toInt() and 0xFF) == 0x00 &&
                    (bytes[3].toInt() and 0xFF) == 0x02 &&
                    bytes[4] == 0.toByte() && bytes[5] == 0.toByte()) return true
                if ((bytes[0].toInt() and 0xFF) == 0x20 &&
                    (bytes[1].toInt() and 0xFF) == 0x01 &&
                    (bytes[2].toInt() and 0xFF) == 0x00 &&
                    (bytes[3].toInt() and 0xF0) == 0x10) return true
                // ORCHIDv2: 2001:20::/28.
                if ((bytes[0].toInt() and 0xFF) == 0x20 &&
                    (bytes[1].toInt() and 0xFF) == 0x01 &&
                    (bytes[2].toInt() and 0xFF) == 0x00 &&
                    (bytes[3].toInt() and 0xF0) == 0x20) return true
                // Неуказанный адрес :: 
                var allZero = true
                for (b in bytes) if (b.toInt() != 0) { allZero = false; break }
                if (allZero) return true
            }
        }
        return false
    }

    private fun isBlockedIpv4(b: ByteArray): Boolean {
        if (b.size != 4) return true
        val v = b.map { it.toInt() and 0xFF }
        val first = v[0]
        val second = v[1]
        // 0.0.0.0/8 — "this network"
        if (first == 0) return true
        // 10.0.0.0/8, 172.16.0.0/12, 192.168.0.0/16 — private
        if (first == 10) return true
        if (first == 172 && second in 16..31) return true
        if (first == 192 && second == 168) return true
        // 100.64.0.0/10 — carrier-grade NAT
        if (first == 100 && second in 64..127) return true
        // 192.0.0.0/24 — IETF protocol assignments; 192.0.2.0/24 — documentation
        if (first == 192 && second == 0 && v[2] == 0) return true
        if (first == 192 && second == 0 && v[2] == 2) return true
        // 198.18.0.0/15 — benchmarking
        if (first == 198 && (second == 18 || second == 19)) return true
        // 192.88.99.0/24 — deprecated 6to4 relay anycast
        if (first == 192 && second == 88 && v[2] == 99) return true
        // Globally routable but special-purpose anycast ranges are not valid automation targets.
        if (first == 192 && second == 31 && v[2] == 196) return true
        if (first == 192 && second == 52 && v[2] == 193) return true
        if (first == 192 && second == 175 && v[2] == 48) return true
        // 198.51.100.0/24, 203.0.113.0/24 — documentation
        if (first == 198 && second == 51 && v[2] == 100) return true
        if (first == 203 && second == 0 && v[2] == 113) return true
        // 224.0.0.0/4 — multicast (перекрывается isMulticastAddress)
        if (first >= 224) return true
        return false
    }
}
