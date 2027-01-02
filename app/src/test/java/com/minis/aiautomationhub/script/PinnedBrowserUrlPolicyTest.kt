package com.minis.aiautomationhub.script

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PinnedBrowserUrlPolicyTest {
    @Test
    fun acceptsPublicHttpsOnPinnedPort() {
        assertTrue(isSecureBrowserUrl("https://example.com/"))
        assertTrue(isSecureBrowserUrl("https://example.com:443/path"))
    }

    @Test
    fun rejectsPlainHttpBecauseProxyOnlySupportsHttpsConnect() {
        assertFalse(isSecureBrowserUrl("http://example.com/"))
    }

    @Test
    fun rejectsHttpsOnPortsNotSupportedByPinnedProxy() {
        assertFalse(isSecureBrowserUrl("https://example.com:8443/"))
        assertFalse(isSecureBrowserUrl("https://example.com:80/"))
    }

    @Test
    fun rejectsCredentialsAndNonWebSchemes() {
        assertFalse(isSecureBrowserUrl("https://user:pass@example.com/"))
        assertFalse(isSecureBrowserUrl("file:///etc/passwd"))
        assertFalse(isSecureBrowserUrl("javascript:alert(1)"))
    }

    @Test
    fun rejectsPrivateAddressTargets() {
        assertFalse(isSecureBrowserUrl("https://127.0.0.1/"))
        assertFalse(isSecureBrowserUrl("https://192.168.1.1/"))
    }
}
