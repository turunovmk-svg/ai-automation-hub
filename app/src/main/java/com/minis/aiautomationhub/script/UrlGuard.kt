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
        } catch (e: Exception) {
            return UrlCheck(false, "Invalid URL: ${e.message}")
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
        val host = uri.host
        if (host.isNullOrBlank()) {
            return UrlCheck(false, "URL must contain a host")
        }
        val lowerHost = host.lowercase()
        // Reject private/reserved IP literals before a client (including WebView)
        // can connect. DNS names still require connection-time address pinning;
        // this check alone is not a complete DNS-rebinding defence.
        val literalHost = lowerHost.removePrefix("[").removeSuffix("]")
        val looksLikeIpLiteral = literalHost.contains(":") ||
            literalHost.matches(Regex("""[0-9]{1,3}(\.[0-9]{1,3}){3}"""))
        if (looksLikeIpLiteral) {
            val literalAddress = try {
                InetAddress.getByName(literalHost)
            } catch (_: Exception) {
                return UrlCheck(false, "Invalid IP address literal", scheme, lowerHost)
            }
            if (isBlockedAddress(literalAddress)) {
                return UrlCheck(false, "Access to private or reserved address is blocked", scheme, lowerHost)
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
        return UrlCheck(true, null, scheme, lowerHost, port)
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
                // Unique local (fc00::/7).
                if ((bytes[0].toInt() and 0xFE) == 0xFC) return true
                // Documentation prefix 2001:db8::/32 must never be a public target.
                if (bytes[0] == 0x20.toByte() && bytes[1] == 0x01.toByte() &&
                    bytes[2] == 0x0D.toByte() && bytes[3] == 0xB8.toByte()
                ) return true
                // IPv4-compatible IPv6 literals (::a.b.c.d), except the unspecified
                // and loopback forms handled above, must inherit the IPv4 policy.
                val firstTwelveZero = (0 until 12).all { bytes[it].toInt() == 0 }
                if (firstTwelveZero) {
                    val v4 = ByteArray(4) { bytes[12 + it] }
                    return isBlockedIpv4(v4)
                }
                // Unspecified address ::.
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
        // 192.0.0.0/24 — IETF protocol assignments
        // 192.0.2.0/24 — documentation (TEST-NET-1)
        if (first == 192 && second == 0 && (v[2] == 0 || v[2] == 2)) return true
        // 192.88.99.0/24 — deprecated 6to4 relay anycast
        if (first == 192 && second == 88 && v[2] == 99) return true
        // 198.18.0.0/15 — benchmarking
        if (first == 198 && (second == 18 || second == 19)) return true
        // 198.51.100.0/24, 203.0.113.0/24 — documentation
        if (first == 198 && second == 51 && v[2] == 100) return true
        if (first == 203 && second == 0 && v[2] == 113) return true
        // 224.0.0.0/4 — multicast (перекрывается isMulticastAddress)
        if (first >= 224) return true
        return false
    }
}
