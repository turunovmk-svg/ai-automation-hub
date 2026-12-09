package com.minis.aiautomationhub.integration

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IntegrationCheckerTest {
    @Test
    fun `failure detail never echoes transport error or URL credentials`() {
        val detail = sanitizedIntegrationFailure("Telegram API", 0)
        assertTrue(detail.contains("Telegram API"))
        assertFalse(detail.contains("bot123456:super-secret"))
        assertFalse(detail.contains("https://api.telegram.org/bot"))
        assertFalse(detail.contains("sensitive diagnostic detail"))
    }

    @Test
    fun `HTTP failures expose status without request details`() {
        val detail = sanitizedIntegrationFailure("AI endpoint", 403)
        assertTrue(detail.contains("HTTP 403"))
        assertFalse(detail.contains("api_key"))
        assertFalse(detail.contains("Authorization"))
    }
}


test("sanitizes social provider failures without echoing token-bearing request details", () => {
    const xDetail = sanitizedIntegrationFailure("X API", 401);
    const tiktokDetail = sanitizedIntegrationFailure("TikTok API", 403);
    assert.equal(xDetail, "X API request failed (HTTP 401)");
    assert.equal(tiktokDetail, "TikTok API request failed (HTTP 403)");
    assert.equal(xDetail.includes("Bearer"), false);
    assert.equal(tiktokDetail.includes("access_token"), false);
});
