package com.minis.aiautomationhub.script

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import java.net.InetAddress
import org.junit.Test

class PinnedWebViewProxyTest {
    @Test
    fun acceptsOnlyHttpsDefaultPortAuthorities() {
        assertEquals("example.com" to 443, parsePinnedProxyAuthority("example.com:443"))
        assertEquals("example.com" to 443, parsePinnedProxyAuthority("example.com"))
        assertEquals("2606:4700:4700::1111" to 443, parsePinnedProxyAuthority("[2606:4700:4700::1111]:443"))
    }

    @Test
    fun rejectsProxyAuthoritiesThatCouldEscapeThePinnedHttpsTunnel() {
        listOf(
            "example.com:444",
            "example.com:443,evil.example:443",
            "example.com\t:443",
            "example.com:443\r\nHost: evil.example"
        ).forEach { assertNull("must reject $it", parsePinnedProxyAuthority(it)) }
    }

    @Test
    fun parsesPrivateAddressesSyntacticallyButNetworkPolicyMustRejectThem() {
        // Authority parsing is syntax-only; UrlGuard and the proxy's resolved-address
        // check enforce the private/reserved-address policy before socket connection.
        assertEquals("127.0.0.1" to 443, parsePinnedProxyAuthority("127.0.0.1:443"))
        assertEquals("::1" to 443, parsePinnedProxyAuthority("[::1]:443"))
        assertNotNull(UrlGuard.checkResolvedAddresses("127.0.0.1", listOf(InetAddress.getByName("127.0.0.1"))))
    }

    @Test
    fun tunnelProofRequiresRecentOrActiveConnectionRatherThanHistoricalConnection() {
        val navigationStartedAt = 1_000L
        assertEquals(false, isTunnelProofValid(navigationStartedAt, 999L, 0))
        assertEquals(true, isTunnelProofValid(navigationStartedAt, 1_001L, 0))
        assertEquals(true, isTunnelProofValid(navigationStartedAt, 500L, 1))
    }

    @Test
    fun rejectsMalformedOrAmbiguousAuthorities() {
        listOf(
            "",
            "user@example.com:443",
            "example.com:443/path",
            "example.com:443?x=y",
            "example.com:0",
            "example.com:65536",
            "example.com:8443",
            "example.com :443",
            "example.com:443#fragment"
        ).forEach { assertNull("must reject $it", parsePinnedProxyAuthority(it)) }
    }

    @Test
    fun `tunnel proof is registered only after CONNECT response write succeeds`() {
        val events = mutableListOf<String>()
        publishTunnelProofAfterConnectResponse(
            writeConnectResponse = { events += "response" },
            registerProof = { events += "proof" }
        )
        assertEquals(listOf("response", "proof"), events)
    }

    @Test
    fun `failed CONNECT response write cannot register tunnel proof`() {
        val events = mutableListOf<String>()
        val failure = runCatching {
            publishTunnelProofAfterConnectResponse(
                writeConnectResponse = {
                    events += "response"
                    throw IllegalStateException("socket write failed")
                },
                registerProof = { events += "proof" }
            )
        }.exceptionOrNull()

        assertTrue(failure is IllegalStateException)
        assertEquals(listOf("response"), events)
    }


    @Test
    fun `tunnel history remains bounded and evicts oldest hosts`() {
        val history = BoundedTunnelHistory(maxEntries = 2)
        history.record("one.example", 1L)
        history.record("two.example", 2L)
        history.record("three.example", 3L)

        assertEquals(2, history.size())
        assertNull(history.lastAt("one.example"))
        assertEquals(2L, history.lastAt("two.example"))
        assertEquals(3L, history.lastAt("three.example"))
        history.clear()
        assertEquals(0, history.size())
    }

}
