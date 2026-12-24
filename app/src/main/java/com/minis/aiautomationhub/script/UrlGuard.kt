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
        val lowerHost = host.lowercase()
        val unbracketedHost = lowerHost.removePrefix("[").removeSuffix("]")
        // Scoped IPv6 literals depend on a local interface identifier and are not
        // valid remote destinations for this engine. Reject them before DNS/socket use.
        if (unbracketedHost.contains('%')) {
            return UrlCheck(false, "IPv6 zone identifiers are blocked")
        }
        // IPv6 literals beginning with :: are unspecified, loopback, mapped, or
        // deprecated IPv4-compatible forms; do not accept them as network targets.
        if (unbracketedHost.startsWith("::")) {
            return UrlCheck(false, "IPv4-compatible or mapped IPv6 destinations are blocked")
        }
        // ACTION_VIEW and other syntax-only callers cannot rely on HttpEngine's
        // later DNS validation. Browsers may interpret integer, octal, hexadecimal,
        // or abbreviated numeric hosts as IPv4, so reject non-canonical forms here.
        // WHATWG URL parsers can treat a trailing-dot numeric host as an IPv4
        // literal too (for example, 127.0.0.1.). Reject that non-canonical spelling
        // before ACTION_VIEW can hand it to a browser.
        val numericHost = unbracketedHost.trimEnd('.')
        val numericIpLike = numericHost.matches(
            Regex("""(?i)(?:[0-9]+|0x[0-9a-f]+)(?:[.](?:[0-9]+|0x[0-9a-f]+)){0,3}""")
        )
        if (numericIpLike) {
            if (numericHost != unbracketedHost) {
                return UrlCheck(false, "Non-canonical numeric IP address is blocked")
            }
            val octets = numericHost.split('.')
            val canonicalIpv4 = octets.size == 4 && octets.all { part ->
                part.matches(Regex("[0-9]{1,3}")) &&
                    (part == "0" || !part.startsWith('0')) &&
                    part.toIntOrNull()?.let { it in 0..255 } == true
            }
            if (!canonicalIpv4) return UrlCheck(false, "Non-canonical numeric IP address is blocked")
            val literalAddress = runCatching { InetAddress.getByName(numericHost) }.getOrNull()
                ?: return UrlCheck(false, "Invalid numeric IP address")
            if (literalAddress !is Inet4Address || isBlockedAddress(literalAddress)) {
                return UrlCheck(false, "Access to private or reserved IP address is blocked")
            }
        }

        // Syntax-only callers (notably ACTION_VIEW) must also reject private
        // IPv6 literals because they bypass HttpEngine's resolved-address check.
        if (unbracketedHost.contains(':')) {
            val literalAddress = runCatching { InetAddress.getByName(unbracketedHost) }.getOrNull()
                ?: return UrlCheck(false, "Invalid IPv6 address")
            if (literalAddress !is Inet6Address || isBlockedAddress(literalAddress)) {
                return UrlCheck(false, "Access to private or reserved IPv6 address is blocked")
            }
        }
        // DNS treats a trailing dot as the absolute form of the same hostname.
        // Normalize it for local-name policy checks so "router.local." cannot bypass
        // the syntax-stage block applied to "router.local".
        val canonicalHost = lowerHost.trimEnd('.')
        if (canonicalHost in BLOCKED_HOSTNAMES) {
            return UrlCheck(false, "Access to local host '$host' is blocked")
        }
        for (suffix in BLOCKED_HOST_SUFFIXES) {
            if (canonicalHost.endsWith(suffix)) {
                return UrlCheck(false, "Access to local network host '$host' is blocked")
            }
        }
        val port = if (uri.port > 0) uri.port else if (scheme == "https") 443 else 80
        return UrlCheck(true, null, scheme, lowerHost, port)
    }


    /**
     * Defense-in-depth preflight for URLs handed to an external browser.
     * Unlike HttpEngine, ACTION_VIEW cannot pin the browser's eventual DNS result,
     * so this rejects known private/reserved answers but is not a substitute for pinning.
     */
    fun checkExternalUrlTarget(
        url: String,
        dnsResolver: (String) -> List<InetAddress> = { host -> InetAddress.getAllByName(host).toList() }
    ): UrlCheck {
        val syntax = checkSyntax(url)
        if (!syntax.valid) return syntax
        val host = syntax.host?.removePrefix("[")?.removeSuffix("]")
            ?.takeIf { it.isNotBlank() } ?: return UrlCheck(false, "URL must contain a host")
        val addresses = try {
            dnsResolver(host)
        } catch (_: Exception) {
            return UrlCheck(false, "Host could not be resolved")
        }
        val addressError = checkResolvedAddresses(host, addresses)
        return if (addressError != null) UrlCheck(false, addressError) else syntax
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
                // IPv6 discard-only (100::/64), IETF protocol assignments (2001::/23),
                // and the documentation prefix (3fff::/20) are not automation targets.
                val isDiscardOnly = bytes[0] == 0x01.toByte() && bytes[1] == 0x00.toByte() &&
                    (2..7).all { bytes[it] == 0.toByte() }
                if (isDiscardOnly) return true
                val isIetfProtocolAssignments = bytes[0] == 0x20.toByte() &&
                    bytes[1] == 0x01.toByte() && bytes[2] == 0.toByte() &&
                    (bytes[3].toInt() and 0xFE) == 0
                if (isIetfProtocolAssignments) return true
                val isDocumentationPrefix = bytes[0] == 0x3F.toByte() &&
                    bytes[1] == 0xFF.toByte() && (bytes[2].toInt() and 0xF0) == 0
                if (isDocumentationPrefix) return true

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
                // Teredo (2001:0000::/32) and 6to4 (2002::/16) can tunnel to
                // embedded IPv4 destinations, so reject them instead of trying to
                // infer the tunneled destination from the outer IPv6 address.
                val isTeredo = bytes[0] == 0x20.toByte() &&
                    bytes[1] == 0x01.toByte() &&
                    bytes[2] == 0x00.toByte() &&
                    bytes[3] == 0x00.toByte()
                val isSixToFour = bytes[0] == 0x20.toByte() && bytes[1] == 0x02.toByte()
                if (isTeredo || isSixToFour) return true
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
