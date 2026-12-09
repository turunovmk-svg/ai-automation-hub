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



    @Test
    fun `social provider failures are sanitized without echoing token details`() {
        val xDetail = sanitizedIntegrationFailure("X API", 401)
        val tikTokDetail = sanitizedIntegrationFailure("TikTok API", 403)
        assertTrue(xDetail.contains("X API"))
        assertTrue(xDetail.contains("HTTP 401"))
        assertTrue(tikTokDetail.contains("TikTok API"))
        assertTrue(tikTokDetail.contains("HTTP 403"))
        assertFalse(xDetail.contains("Bearer"))
        assertFalse(tikTokDetail.contains("access_token"))
    }
}
