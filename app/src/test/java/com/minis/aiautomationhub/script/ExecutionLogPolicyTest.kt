package com.minis.aiautomationhub.script

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExecutionLogPolicyTest {
    @Test
    fun `redacts bearer query and key value credentials`() {
        val raw = "Authorization: Bearer abcdefghijklmnop https://example.test/?access_token=query-secret api_key=key-secret"
        val safe = ExecutionLogPolicy.redactSensitiveText(raw)
        listOf("abcdefghijklmnop", "query-secret", "key-secret").forEach { secret ->
            assertFalse("secret leaked: $secret", safe.contains(secret))
        }
        assertTrue(safe.contains("Bearer ***"))
    }

    @Test
    fun `redacts compact X prefixed credentials in diagnostic text`() {
        val safe = ExecutionLogPolicy.redactSensitiveText("XApiKey=private-api-key XAccessKey=private-access-key")
        assertFalse(safe.contains("private-api-key"))
        assertFalse(safe.contains("private-access-key"))
    }

    @Test
    fun `redacts camelCase proxy authorization and SetCookie values`() {
        val safe = ExecutionLogPolicy.redactSensitiveText(
            "proxyAuthorization=proxy-private-secret SetCookie=cookie-private-secret"
        )
        assertFalse(safe.contains("proxy-private-secret"))
        assertFalse(safe.contains("cookie-private-secret"))
        assertTrue(safe.contains("proxyAuthorization=***"))
        assertTrue(safe.contains("SetCookie=***"))
    }

    @Test
    fun `redacts credential-bearing URL path segments and bot tokens`() {
        val raw = "GET https://api.example.test/api/accessToken/path-private-secret " +
            "https://api.telegram.test/bot123456:abcdefghijklmnopqrstuvwxyzABCDE/sendMessage"
        val safe = ExecutionLogPolicy.redactSensitiveText(raw)
        assertFalse(safe.contains("path-private-secret"))
        assertFalse(safe.contains("abcdefghijklmnopqrstuvwxyzABCDE"))
        assertTrue(safe.contains("/accessToken/***"))
        assertTrue(safe.contains("/bot123456:***"))
    }

    @Test
    fun `redacts entire compound cookie header`() {
        val raw = "Cookie: session=first-secret; auth=second-secret; preferences=third-value"
        val safe = ExecutionLogPolicy.redactSensitiveText(raw)
        listOf("first-secret", "second-secret", "third-value").forEach { secret ->
            assertFalse("cookie leaked: $secret", safe.contains(secret))
        }
        assertTrue(safe.contains("Cookie: ***"))
    }

    @Test
    fun `redacts set cookie header and cookie query values`() {
        val raw = "Set-Cookie: session=header-secret; HttpOnly URL https://example.test/?cookie=query-secret&ok=1"
        val safe = ExecutionLogPolicy.redactSensitiveText(raw)
        assertFalse(safe.contains("header-secret"))
        assertFalse(safe.contains("query-secret"))
    }

    @Test
    fun `bounds line length count and total characters`() {
        val lines = (1..(ExecutionLogPolicy.MAX_LINES + 20)).map { "line-$it " + "x".repeat(2_500) }
        val safe = ExecutionLogPolicy.boundLines(lines)
        assertTrue(safe.size <= ExecutionLogPolicy.MAX_LINES)
        assertTrue(safe.all { it.length <= ExecutionLogPolicy.MAX_LINE_CHARS })
        assertTrue(safe.sumOf { it.length.toLong() } <= ExecutionLogPolicy.MAX_TOTAL_CHARS)
        assertTrue(safe.first() == "[часть журнала сокращена]")
    }

    @Test
    fun `append bounds logs and redacts secrets immediately`() {
        val target = mutableListOf<String>()
        ExecutionLogPolicy.appendBounded(target, "cookie=private-cookie")
        assertEquals(1, target.size)
        assertFalse(target.single().contains("private-cookie"))
        repeat(ExecutionLogPolicy.MAX_LINES + 5) { ExecutionLogPolicy.appendBounded(target, "line-$it") }
        assertEquals(ExecutionLogPolicy.MAX_LINES, target.size)
    }
}
