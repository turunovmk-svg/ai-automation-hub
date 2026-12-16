package com.minis.aiautomationhub.script

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress

class UrlGuardTest {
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

    @Test fun blocksPrivateIpv4LiteralsAtSyntaxStageButAllowsPublicIpv4() {
        listOf(
            "http://127.0.0.1/",
            "http://127.0.0.1./",
            "http://10.0.0.1/",
            "http://172.16.0.1/",
            "http://192.168.1.1/",
            "http://169.254.169.254/",
            "http://2130706433/",
            "http://0x7f000001/",
            "http://0177.0.0.1/",
            "http://127.1/"
        ).forEach { url ->
            assertFalse("Should block $url", UrlGuard.checkSyntax(url).valid)
        }
        assertTrue(UrlGuard.checkSyntax("https://8.8.8.8/").valid)
    }

    @Test fun blocksPrivateAndReservedIpv6LiteralsAtSyntaxStageButAllowsPublicIpv6() {
        listOf(
            "https://[fc00::1]/",
            "https://[fe80::1]/",
            "https://[2606:4700:4700::1111%25eth0]/",
            "https://[2001:db8::1]/",
            "https://[::ffff:192.168.1.2]/",
            "https://[2002:7f00:1::]/"
        ).forEach { url ->
            assertFalse("Should block $url", UrlGuard.checkSyntax(url).valid)
        }
        val publicIpv6 = UrlGuard.checkSyntax("https://[2606:4700:4700::1111]/")
        assertTrue(publicIpv6.valid)
        assertEquals("2606:4700:4700::1111", publicIpv6.host)
    }

    @Test fun rejectsCredentialsAndSecretPlaceholdersForExternalOpenUrl() {
        listOf(
            "https://example.com/?access_token=abc123",
            "https://example.com/?api%5Fkey=abc123",
            "https://example.com/?X_API_KEY=abc123",
            "https://example.com/?id-token=abc123",
            "https://example.com/api_key/abc123",
            "https://example.com/access-token/abc123",
            "https://api.telegram.org/bot123456:abcdefghijklmnopqrstuvwxyz1234567890/sendMessage",
            "https://example.com/?key={{secret:API_KEY}}",
            "https://example.com/download?X-Amz-Signature=deadbeef",
            "https://example.com/callback?oauth_verifier=private-value",
            "https://example.com/callback?clientKey=private-value",
            "https://example.com/callback?X-Amz-Security-Token=private-value",
            "https://example.com/callback?code_verifier=private-value",
            "https://example.com/callback?signature=private-value",
            "https://example.com/callback#access_token=private-value",
            "https://example.com/callback#id_token=private-value",
            "https://example.com/callback#state=ok&refresh_token=private-value",
            "https://example.com/path/private-key/secret-value",
            "https://example.com/path/{{ secret:API_KEY }}"
        ).forEach { url ->
            assertNotNull("Should reject credential-bearing open-url: $url", UrlGuard.checkOpenUrlCredentialSafety(url))
        }
        assertNull(UrlGuard.checkOpenUrlCredentialSafety("https://example.com/path?lang=en"))
    }

    @Test fun sanitizesPageUrlsBeforeSendingContextToRemoteAi() {
        assertEquals(
            "https://example.com/account",
            UrlGuard.sanitizePageUrlForAi("https://example.com/account?search=private#section")
        )
        listOf(
            "http://example.com/",
            "https://user:pass@example.com/",
            "https://127.0.0.1/",
            "https://example.com/?access_token=secret",
            "https://example.com/path/{{secret:API_KEY}}"
        ).forEach { url ->
            try {
                UrlGuard.sanitizePageUrlForAi(url)
                throw AssertionError("Should reject unsafe AI page URL: $url")
            } catch (_: IllegalArgumentException) {
                // Expected: sensitive or non-public URLs must never be sent to remote AI.
            }
        }
    }

    @Test fun rejectsInvalidPorts() {
        assertFalse(UrlGuard.checkSyntax("https://example.com:0/").valid)
        assertFalse(UrlGuard.checkSyntax("https://example.com:65536/").valid)
        assertTrue(UrlGuard.checkSyntax("https://example.com:65535/").valid)
    }

    @Test fun blocksLocalAndInternalHostnames() {
        listOf(
            "http://localhost/",
            "http://localhost./",
            "http://localhost.localdomain/",
            "http://router.local/",
            "http://router.local./",
            "http://service.internal/",
            "http://metadata.google.internal./",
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

    @Test fun blocksIpv6LoopbackUniqueLocalMappedPrivateAndTransitionAddresses() {
        listOf(
            "::1",
            "fc00::1",
            "::ffff:192.168.1.2",
            "2001:db8::1",
            "2001:1::1",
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
    @Test
    fun `URL log masking strips fragments and query values`() {
        assertEquals("https://example.com/path", maskUrlForLog("https://example.com/path#access_token=private"))
        assertEquals("https://example.com/path?***", maskUrlForLog("https://example.com/path?token=private#id_token=also-private"))
        assertEquals("https://example.com/path", maskUrlForLog("https://example.com/path"))
    }

}
