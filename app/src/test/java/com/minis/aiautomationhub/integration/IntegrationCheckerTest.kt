package com.minis.aiautomationhub.integration

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IntegrationCheckerTest {

    @Test
    fun `Telegram is connected only when top-level ok is true`() {
        assertTrue(telegramTokenResponseConfirmsOk(200, """{"ok":true,"result":{"id":1}}"""))
        assertFalse(telegramTokenResponseConfirmsOk(200, """{"ok":false,"message":"error","nested":{"ok":true}}"""))
        assertFalse(telegramTokenResponseConfirmsOk(200, """{"message":"ok true"}"""))
        assertFalse(telegramTokenResponseConfirmsOk(401, """{"ok":true}"""))
        assertFalse(telegramTokenResponseConfirmsOk(200, "not json"))
    }

    @Test
    fun `unauthenticated AI endpoint probe never claims provider is connected`() {
        assertTrue(aiEndpointProbeState(200) == IntegrationChecker.State.NOT_VERIFIED)
        assertTrue(aiEndpointProbeState(401) == IntegrationChecker.State.NOT_VERIFIED)
        assertTrue(aiEndpointProbeState(404) == IntegrationChecker.State.NOT_VERIFIED)
        assertTrue(aiEndpointProbeState(0) == IntegrationChecker.State.FAILED)
        assertTrue(aiEndpointProbeState(500) == IntegrationChecker.State.FAILED)
    }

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
    @Test
    fun `X is connected only when users me returns a user id`() {
        assertTrue(xTokenResponseConfirmsUser(200, """{"data":{"id":"123"}}"""))
        assertFalse(xTokenResponseConfirmsUser(200, """{"data":{}}"""))
        assertFalse(xTokenResponseConfirmsUser(401, """{"data":{"id":"123"}}"""))
        assertFalse(xTokenResponseConfirmsUser(200, "not json"))
    }

    @Test
    fun `TikTok is connected only when user info and success code are present`() {
        assertTrue(tikTokTokenResponseConfirmsUser(
            200,
            """{"data":{"user":{"open_id":"abc"}},"error":{"code":"ok"}}"""
        ))
        assertFalse(tikTokTokenResponseConfirmsUser(
            200,
            """{"data":{"user":{"open_id":"abc"}},"error":{"code":"invalid_token"}}"""
        ))
        assertFalse(tikTokTokenResponseConfirmsUser(200, """{"data":{}}"""))
        assertFalse(tikTokTokenResponseConfirmsUser(403, """{"error":{"code":"ok"}}"""))
    }

}
