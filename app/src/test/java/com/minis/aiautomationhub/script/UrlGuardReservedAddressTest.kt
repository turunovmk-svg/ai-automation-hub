package com.minis.aiautomationhub.script

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.Inet6Address
import java.net.InetAddress

class UrlGuardReservedAddressTest {

    @Test
    fun `blocks IPv4 documentation and deprecated relay ranges`() {
        listOf("192.0.2.1", "192.88.99.1").forEach { address ->
            assertFalse("$address must be blocked", UrlGuard.checkSyntax("http://$address/").valid)
        }
    }

    @Test
    fun `blocks IPv6 documentation prefix`() {
        assertFalse(
            "2001:db8::1 must be blocked",
            UrlGuard.checkSyntax("https://[2001:db8::1]/").valid
        )
    }

    @Test
    fun `blocks IPv4 compatible IPv6 address when embedded IPv4 is private`() {
        val bytes = ByteArray(16)
        bytes[10] = 0xFF.toByte()
        bytes[11] = 0xFF.toByte()
        bytes[12] = 192.toByte()
        bytes[13] = 168.toByte()
        bytes[14] = 1
        bytes[15] = 10
        val address = Inet6Address.getByAddress(null, bytes, -1)
        assertTrue(UrlGuard.isBlockedAddress(address))
    }

    @Test
    fun `continues to allow ordinary public IPv4 address`() {
        assertTrue(UrlGuard.checkSyntax("https://8.8.8.8/").valid)
        assertFalse(UrlGuard.isBlockedAddress(InetAddress.getByName("8.8.8.8")))
    }
}
