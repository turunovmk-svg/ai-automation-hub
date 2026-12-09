package com.minis.aiautomationhub.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StepEditDialogSecurityTest {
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
    fun `secret and variable placeholders are accepted instead of inline credentials`() {
        assertTrue(HEADER_PLACEHOLDER.containsMatchIn("Bearer {{secret:BOT_TOKEN}}"))
        assertTrue(HEADER_PLACEHOLDER.containsMatchIn("Bearer {{accessToken}}"))
        assertFalse(HEADER_PLACEHOLDER.containsMatchIn("Bearer pasted-token-value"))
    }
}
