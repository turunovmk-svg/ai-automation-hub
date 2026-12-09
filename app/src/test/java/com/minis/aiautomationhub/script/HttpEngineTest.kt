package com.minis.aiautomationhub.script

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress

class HttpEngineTest {
    private fun request(url: String) = HttpRequestSpec(
        method = "GET",
        url = url,
        headers = emptyMap(),
        body = null,
        timeoutMs = 1000
    )

    @Test fun cancellationStopsBeforeDnsLookup() {
        var lookups = 0
        val engine = HttpEngine(dnsResolver = {
            lookups++
            listOf(InetAddress.getByName("8.8.8.8"))
        })
        val result = engine.execute(request("https://example.com"), isCancelled = { true })
        assertFalse(result.success)
        assertEquals("Request cancelled", result.errorMessage)
        assertEquals(0, lookups)
    }

    @Test fun rejectsLocalHostBeforeDnsLookup() {
        var lookups = 0
        val engine = HttpEngine(dnsResolver = {
            lookups++
            listOf(InetAddress.getByName("8.8.8.8"))
        })
        val result = engine.execute(request("http://localhost/"))
        assertFalse(result.success)
        assertEquals(0, lookups)
        assertTrue(result.errorMessage?.contains("blocked") == true)
    }

    @Test fun rejectsResolvedPrivateAddressBeforeConnecting() {
        val engine = HttpEngine(dnsResolver = {
            listOf(InetAddress.getByName("127.0.0.1"))
        })
        val result = engine.execute(request("https://public.example/"))
        assertFalse(result.success)
        assertEquals(0, result.statusCode)
        assertTrue(result.errorMessage?.contains("blocked") == true)
    }

    @Test fun rejectsEmptyDnsResultBeforeConnecting() {
        val engine = HttpEngine(dnsResolver = { emptyList() })
        val result = engine.execute(request("https://public.example/"))
        assertFalse(result.success)
        assertEquals(0, result.statusCode)
        assertTrue(result.errorMessage?.contains("could not be resolved") == true)
    }

    @Test fun convertsAddressCheckerExceptionsIntoSafeFailure() {
        val engine = HttpEngine(
            addressChecker = { _, _ -> throw IllegalStateException("sensitive diagnostic detail") },
            dnsResolver = { listOf(InetAddress.getByName("8.8.8.8")) }
        )
        val result = engine.execute(request("https://public.example/"))
        assertFalse(result.success)
        assertTrue(result.errorMessage?.contains("sensitive diagnostic detail") != true)
        assertTrue(result.errorMessage?.contains("Host validation failed") == true)
    }
}
