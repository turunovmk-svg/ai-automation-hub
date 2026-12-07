package com.minis.aiautomationhub.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BrowserUrlPolicyTest {
    @Test
    fun addsHttpsToBareHost() {
        assertEquals("https://example.com/path", normalizeBrowserUrl("example.com/path"))
    }

    @Test
    fun acceptsHttpAndHttpsUrls() {
        assertEquals("https://example.com", normalizeBrowserUrl("https://example.com"))
        assertEquals("http://example.com/status", normalizeBrowserUrl("http://example.com/status"))
    }

    @Test
    fun rejectsNonWebSchemesAndMissingHosts() {
        assertNull(normalizeBrowserUrl("file:///etc/passwd"))
        assertNull(normalizeBrowserUrl("javascript://alert(1)"))
        assertNull(normalizeBrowserUrl("https:///missing-host"))
        assertNull(normalizeBrowserUrl(""))
    }

    @Test
    fun rejectsEmbeddedCredentialsAndMalformedUrls() {
        assertNull(normalizeBrowserUrl("https://user:password@example.com"))
        assertNull(normalizeBrowserUrl("https://example.com/white space"))
    }

    @Test
    fun preservesQueryAndFragment() {
        assertEquals("https://example.com/path?q=1#section", normalizeBrowserUrl("https://example.com/path?q=1#section"))
    }
}
