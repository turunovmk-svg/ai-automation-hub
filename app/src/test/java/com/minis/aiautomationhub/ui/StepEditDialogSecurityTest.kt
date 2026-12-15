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
        // Variables are accepted in non-auth sensitive headers per AH-HEADER-RULES-CONSISTENCY-02.
        assertTrue(isSafeSensitiveHeaderValue("X-API-Key", "{{tokenVar}}"))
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

    // --- Strict sensitive header validation (AH-STRICT-HEADER-VALIDATION-01) ---

    @Test
    fun `authorization accepts exact Bearer secret placeholder`() {
        assertTrue(isSafeSensitiveHeaderValue("Authorization", "Bearer {{secret:API_TOKEN}}"))
    }

    @Test
    fun `authorization rejects Bearer secret placeholder with trailing text`() {
        assertFalse(isSafeSensitiveHeaderValue("Authorization", "Bearer {{secret:API_TOKEN}} extra"))
    }

    @Test
    fun `authorization rejects prefix before Bearer secret placeholder`() {
        assertFalse(isSafeSensitiveHeaderValue("Authorization", "prefix Bearer {{secret:API_TOKEN}}"))
    }

    @Test
    fun `authorization rejects literal pasted before secret placeholder`() {
        assertFalse(isSafeSensitiveHeaderValue("Authorization", "Bearer pasted{{secret:API_TOKEN}}"))
    }

    @Test
    fun `authorization rejects variable placeholder without Bearer`() {
        assertFalse(isSafeSensitiveHeaderValue("Authorization", "{{tokenVar}}"))
    }

    @Test
    fun `authorization rejects empty secret name`() {
        assertFalse(isSafeSensitiveHeaderValue("Authorization", "Bearer {{secret:}}"))
    }

    @Test
    fun `authorization rejects two placeholders in one value`() {
        assertFalse(isSafeSensitiveHeaderValue("Authorization", "Bearer {{secret:API_TOKEN}} {{other}}"))
    }

    @Test
    fun `other sensitive header accepts exact full-string placeholder`() {
        assertTrue(isSafeSensitiveHeaderValue("X-API-Key", "{{secret:API_KEY}}"))
    }

    @Test
    fun `other sensitive header rejects prefix before placeholder`() {
        assertFalse(isSafeSensitiveHeaderValue("X-API-Key", "prefix {{secret:API_TOKEN}}"))
    }

    @Test
    fun `other sensitive header rejects suffix after placeholder`() {
        assertFalse(isSafeSensitiveHeaderValue("X-API-Key", "{{secret:API_TOKEN}} suffix"))
    }

    @Test
    fun `other sensitive header rejects two placeholders in one value`() {
        assertFalse(isSafeSensitiveHeaderValue("X-API-Key", "{{secret:KEY1}}{{secret:KEY2}}"))
    }

    @Test
    fun `other sensitive header rejects unclosed or extra braces`() {
        assertFalse(isSafeSensitiveHeaderValue("X-API-Key", "{{secret:API_TOKEN"))
        assertFalse(isSafeSensitiveHeaderValue("X-API-Key", "{{secret:API_TOKEN}}}"))
    }

    @Test
    fun `proxy-authorization follows same strict rules as authorization`() {
        assertTrue(isSafeSensitiveHeaderValue("Proxy-Authorization", "Bearer {{secret:PROXY_TOKEN}}"))
        assertFalse(isSafeSensitiveHeaderValue("Proxy-Authorization", "Bearer {{secret:PROXY_TOKEN}} extra"))
        assertFalse(isSafeSensitiveHeaderValue("Proxy-Authorization", "Bearer pasted{{secret:PROXY_TOKEN}}"))
    }

    // --- Cross-component consistency (AH-HEADER-RULES-CONSISTENCY-02) ---

    @Test
    fun `other sensitive header accepts valid variable placeholder`() {
        // Variables (not just secrets) are accepted in non-auth sensitive headers.
        assertTrue(isSafeSensitiveHeaderValue("X-Session-Token", "{{sessionToken}}"))
    }

    @Test
    fun `other sensitive header rejects invalid variable name`() {
        // Variable names must start with a letter or underscore and contain
        // only letters, digits, and underscores.
        assertFalse(isSafeSensitiveHeaderValue("X-API-Key", "{{123invalid}}"))
    }

    @Test
    fun `other sensitive header rejects variable with special characters`() {
        assertFalse(isSafeSensitiveHeaderValue("X-Custom-Token", "{{my-var!}}"))
    }

    @Test
    fun `cookie header accepts secret placeholder`() {
        assertTrue(isSafeSensitiveHeaderValue("Cookie", "{{secret:SESSION_ID}}"))
    }

    @Test
    fun `cookie header accepts variable placeholder`() {
        assertTrue(isSafeSensitiveHeaderValue("Cookie", "{{sessionId}}"))
    }

    @Test
    fun `empty variable placeholder is not rejected at template level`() {
        // An empty variable value resolved at runtime is a runtime concern,
        // not a template validation failure. The template {{emptyVar}} has
        // a valid non-empty variable name and correct syntax.
        assertTrue(isSafeSensitiveHeaderValue("X-Custom-Token", "{{emptyVar}}"))
    }

    // --- Sensitive body fields with variables (AH-HEADER-RULES-CONSISTENCY-04) ---

    @Test
    fun `body accepts secret placeholder in sensitive field`() {
        assertFalse(hasInlineSensitiveBodyCredential("""{"password":"{{secret:API_KEY}}"}"""))
    }

    @Test
    fun `body accepts variable placeholder in sensitive field`() {
        assertFalse(hasInlineSensitiveBodyCredential("""{"api_key":"{{apiToken}}"}"""))
    }

    @Test
    fun `body rejects literal token in sensitive field`() {
        assertTrue(hasInlineSensitiveBodyCredential("""{"password":"hardcoded-secret"}"""))
    }

    @Test
    fun `body rejects variable prefix in sensitive field`() {
        assertTrue(hasInlineSensitiveBodyCredential("""{"password":"prefix {{secret:API_KEY}}"}"""))
    }

    @Test
    fun `body rejects variable suffix in sensitive field`() {
        assertTrue(hasInlineSensitiveBodyCredential("""{"api_key":"{{secret:API_KEY}} suffix"}"""))
    }

    @Test
    fun `body rejects authorization with variable placeholder`() {
        assertTrue(hasInlineSensitiveBodyCredential("""{"authorization":"{{apiToken}}","password":"{{apiToken}}"}"""))
    }

    @Test
    fun `body accepts non-sensitive field without credentials`() {
        assertFalse(hasInlineSensitiveBodyCredential("""{"message":"hello world"}"""))
    }

}
