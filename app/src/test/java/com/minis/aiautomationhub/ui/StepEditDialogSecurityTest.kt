package com.minis.aiautomationhub.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StepEditDialogSecurityTest {
    @Test
    fun `HTTP URL must have a valid host and allowed scheme`() {
        assertTrue(validateHttpEditorUrl("https://example.com/api") == null)
        assertTrue(validateHttpEditorUrl("ftp://example.com/api") != null)
        assertTrue(validateHttpEditorUrl("https:///missing-host") != null)
        assertTrue(validateHttpEditorUrl("https://user:password@example.com/api") != null)
    }

    @Test
    fun `literal credential query parameters are rejected but placeholders are accepted`() {
        assertTrue(validateHttpEditorUrl("https://example.com/api?access_token=hardcoded") != null)
        assertTrue(validateHttpEditorUrl("https://example.com/api?access_token={{secret:API_TOKEN}}") == null)
        assertTrue(validateHttpEditorUrl("https://example.com/api?page=2") == null)
    }

    @Test
    fun `credential headers are recognized case insensitively`() {
        assertTrue(isSensitiveHeader("Authorization"))
        assertTrue(isSensitiveHeader("x-api-key"))
        assertTrue(isSensitiveHeader("X-Session-Token"))
        assertTrue(isSensitiveHeader("Cookie"))
        assertFalse(isSensitiveHeader("Content-Type"))
        assertFalse(isSensitiveHeader("Accept"))
    }

    @Test
    fun `only secret placeholders are accepted for sensitive credentials`() {
        assertTrue(HEADER_PLACEHOLDER.containsMatchIn("{{secret:BOT_TOKEN}}"))
        assertFalse(HEADER_PLACEHOLDER.containsMatchIn("{{accessToken}}"))
        assertFalse(HEADER_PLACEHOLDER.containsMatchIn("Bearer {{accessToken}}"))
        assertFalse(HEADER_PLACEHOLDER.containsMatchIn("Bearer pasted-token-value"))
    }
    @Test
    fun `credential templates cannot hide appended literal values`() {
        assertTrue(validateHttpEditorUrl("https://example.com/api?access_token=hardcoded{{secret:API_TOKEN}}") != null)
        assertFalse(isSafeSensitiveHeaderValue("Authorization", "Bearer {{secret:API_TOKEN}} pasted"))
        assertTrue(isSafeSensitiveHeaderValue("Authorization", "Bearer {{secret:API_TOKEN}}"))
        assertTrue(isSafeSensitiveHeaderValue("X-API-Key", "{{secret:API_TOKEN}}"))
        assertFalse(isSafeSensitiveHeaderValue("X-API-Key", "{{tokenVar}}"))
    }

    @Test
    fun `literal credential fields in request body are rejected but placeholders are accepted`() {
        assertTrue(hasInlineSensitiveBodyCredential("""{"access_token":"hardcoded-value"}"""))
        assertTrue(hasInlineSensitiveBodyCredential("""{"password":"plain-text"}"""))
        assertFalse(hasInlineSensitiveBodyCredential("""{"access_token":"{{secret:API_TOKEN}}"}"""))
        assertFalse(hasInlineSensitiveBodyCredential("""{"authorization":"Bearer {{secret:API_TOKEN}}"}"""))
        assertFalse(hasInlineSensitiveBodyCredential("""{"message":"ordinary content"}"""))
    }

    @Test
    fun `query parameter credential names are recognized case insensitively`() {
        assertTrue(isSensitiveHeader("access_token"))
        assertTrue(isSensitiveHeader("Client-Secret"))
        assertTrue(isSensitiveHeader("X-Access-Key"))
        assertTrue(validateHttpEditorUrl("https://example.com/api?refresh_token={{secret:REFRESH}}") == null)
        assertTrue(validateHttpEditorUrl("https://example.com/api?refresh_token=hardcoded") != null)
        assertFalse(isSensitiveHeader("page"))
    }

}
