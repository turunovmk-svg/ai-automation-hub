package com.minis.aiautomationhub.android

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AccessibilitySensitiveFieldPolicyTest {
    @Test
    fun `blocks password otp payment and credential field metadata`() {
        listOf(
            "login_password",
            "one_time_code",
            "otp_input",
            "verification code",
            "security-code",
            "cvv",
            "credit_card_number",
            "bank_account",
            "api_key",
            "refresh_token",
            "creditCardNumber",
            "apiKey",
            "accessToken",
            "securityCode"
        ).forEach { descriptor ->
            assertTrue("Should block $descriptor", isSensitiveAccessibilityField(descriptor))
        }
    }

    @Test
    fun `allows ordinary non-sensitive fields`() {
        listOf("email_address", "search_query", "display_name", "message_body").forEach { descriptor ->
            assertFalse("Should allow $descriptor", isSensitiveAccessibilityField(descriptor))
        }
    }
}
