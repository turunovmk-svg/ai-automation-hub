package com.minis.aiautomationhub.script

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PinnedWebViewProxyTest {
    @Test
    fun acceptsOnlyHttpsDefaultPortAuthorities() {
        assertEquals("example.com" to 443, parsePinnedProxyAuthority("example.com:443"))
        assertEquals("example.com" to 443, parsePinnedProxyAuthority("example.com"))
        assertEquals("2606:4700:4700::1111" to 443, parsePinnedProxyAuthority("[2606:4700:4700::1111]:443"))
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
}
