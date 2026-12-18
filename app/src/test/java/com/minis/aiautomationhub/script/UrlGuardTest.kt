package com.minis.aiautomationhub.script

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress

class UrlGuardTest {
    @Test fun confirmationOriginNeverEchoesCredentialsPathOrQuery() {
        val label = safeOriginForConfirmation(
            "https://user:private-password@example.com/private/token-path?api_key=secret#fragment"
        )
        assertEquals("https://example.com", label)
        assertFalse(label.contains("private-password"))
        assertFalse(label.contains("token-path"))
        assertFalse(label.contains("api_key"))
    }

    @Test fun malformedConfirmationUrlUsesGenericLabel() {
        assertEquals("адрес (детали скрыты)", safeOriginForConfirmation("https:///broken"))
    }

    @Test fun acceptsOrdinaryHttpsUrlAndNormalizesHost() {
        val result = UrlGuard.checkSyntax("https://Example.COM/path?q=1")
        assertTrue(result.valid)
        assertEquals("https", result.scheme)
        assertEquals("example.com", result.host)
        assertEquals(443, result.port)
    }

    @Test fun rejectsBlankUnsupportedMalformedAndCredentialUrls() {
        assertFalse(UrlGuard.checkSyntax(" ").valid)
        assertFalse(UrlGuard.checkSyntax("file:///etc/passwd").valid)
        assertFalse(UrlGuard.checkSyntax("https://user:pass@example.com/").valid)
        assertFalse(UrlGuard.checkSyntax("https:///missing-host").valid)
        val sensitiveMalformed = "https://example.com/\"private-api-token"
        val malformedResult = UrlGuard.checkSyntax(sensitiveMalformed)
        assertFalse(malformedResult.valid)
        assertEquals("Invalid URL syntax", malformedResult.error)
        assertFalse(malformedResult.error.orEmpty().contains("private-api-token"))
        assertFalse(UrlGuard.checkSyntax("https://example.com/" + "x".repeat(UrlGuard.MAX_URL_LENGTH)).valid)
    }

    @Test fun blocksIpv6MappedAndCompatibleLiteralHostsAtSyntaxStage() {
        assertFalse(UrlGuard.checkSyntax("https://[::0808:0808]/").valid)
        assertFalse(UrlGuard.checkSyntax("https://[::ffff:8.8.8.8]/").valid)
        assertFalse(UrlGuard.checkSyntax("https://[::1]/").valid)
    }

    @Test fun rejectsInvalidPorts() {
        assertFalse(UrlGuard.checkSyntax("https://example.com:0/").valid)
        assertFalse(UrlGuard.checkSyntax("https://example.com:65536/").valid)
        assertTrue(UrlGuard.checkSyntax("https://example.com:65535/").valid)
    }

    @Test fun blocksLocalAndInternalHostnames() {
        listOf(
            "http://localhost/",
            "http://localhost.localdomain/",
            "http://router.local/",
            "http://service.internal/",
            "http://host.home.arpa/"
        ).forEach { assertFalse("Should block $it", UrlGuard.checkSyntax(it).valid) }
    }

    @Test fun blocksPrivateAndReservedIpv4Addresses() {
        listOf(
            "127.0.0.1", "10.1.2.3", "172.16.0.1", "172.31.255.254",
            "192.168.1.1", "100.64.0.1", "198.18.0.1", "203.0.113.10",
            "224.0.0.1", "0.0.0.0", "192.88.99.1", "192.0.2.1",
            "192.31.196.1", "192.52.193.1", "192.175.48.1"
        ).forEach { ip ->
            assertTrue("Should block $ip", UrlGuard.isBlockedAddress(InetAddress.getByName(ip)))
        }
    }

    @Test fun permitsPublicIpv4AndRejectsEmptyDnsResults() {
        assertFalse(UrlGuard.isBlockedAddress(InetAddress.getByName("8.8.8.8")))
        assertNotNull(UrlGuard.checkResolvedAddresses("example.com", emptyList()))
        assertNull(UrlGuard.checkResolvedAddresses("example.com", listOf(InetAddress.getByName("8.8.8.8"))))
    }

    @Test fun rejectsMixedPublicAndPrivateDnsAnswersAsAWhole() {
        val mixed = listOf(
            InetAddress.getByName("8.8.8.8"),
            InetAddress.getByName("192.168.1.1")
        )
        assertNotNull(UrlGuard.checkResolvedAddresses("rebind.example", mixed))
        assertNull(UrlGuard.checkResolvedAddresses("public.example", listOf(InetAddress.getByName("8.8.8.8"))))
    }

    @Test fun blocksDeprecatedIpv4CompatibleIpv6Addresses() {
        assertTrue(UrlGuard.isBlockedAddress(InetAddress.getByName("::7f00:1")))
    }

    @Test fun blocksLoopbackAndLinkLocalInIpv4RangeHelperUsedForMappedIpv6() {
        assertTrue(UrlGuard.isBlockedIpv4(byteArrayOf(127, 0, 0, 1)))
        assertTrue(UrlGuard.isBlockedIpv4(byteArrayOf(169.toByte(), 254.toByte(), 1, 1)))
        assertTrue(UrlGuard.isBlockedIpv4(byteArrayOf(10, 0, 0, 1)))
        assertFalse(UrlGuard.isBlockedIpv4(byteArrayOf(8, 8, 8, 8)))
    }

    @Test fun blocksIpv6LoopbackUniqueLocalMappedPrivateAndTransitionAddresses() {
        listOf(
            "::1",
            "fc00::1",
            "::ffff:192.168.1.2",
            "2001:db8::1",
            "2001:2::1",
            "2001:0::1",
            "2002:7f00:1::",
            "2001:20::1",
            "64:ff9b::a00:1",
            "64:ff9b:1::a00:1"
        ).forEach { ip ->
            assertTrue("Should block $ip", UrlGuard.isBlockedAddress(InetAddress.getByName(ip)))
        }
    }
}
