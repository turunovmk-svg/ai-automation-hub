package com.minis.aiautomationhub.script

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress
import java.net.ServerSocket
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStream
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import javax.net.ssl.SSLHandshakeException
import java.util.concurrent.atomic.AtomicReference

class HttpEngineTest {
    private fun request(url: String) = HttpRequestSpec(
        method = "GET",
        url = url,
        headers = emptyMap(),
        body = null,
        timeoutMs = 1000
    )

    @Test fun retryableTransportClassificationExcludesTlsAndProtocolFailures() {
        assertTrue(isRetryableTransportFailure(SocketTimeoutException("timed out")))
        assertTrue(isRetryableTransportFailure(ConnectException("connection refused")))
        assertFalse(isRetryableTransportFailure(SSLHandshakeException("certificate rejected")))
        assertFalse(isRetryableTransportFailure(IOException("malformed HTTP protocol")))
    }

    @Test fun httpsDowngradeRedirectsAreRejected() {
        assertTrue(isHttpsDowngradeRedirect(
            java.net.URI("https://api.example.com/start"),
            java.net.URI("http://api.example.com/target")
        ))
        assertFalse(isHttpsDowngradeRedirect(
            java.net.URI("https://api.example.com/start"),
            java.net.URI("https://api.example.com/target")
        ))
        assertFalse(isHttpsDowngradeRedirect(
            java.net.URI("http://api.example.com/start"),
            java.net.URI("https://api.example.com/target")
        ))
    }

    @Test fun crossOriginRedirectsCannotPreserveRequestBodies() {
        val origin = java.net.URI("https://api.example.com/start")
        assertTrue(shouldBlockCrossOriginBodyRedirect(
            origin, java.net.URI("https://other.example/target"), 307, "POST", true
        ))
        assertTrue(shouldBlockCrossOriginBodyRedirect(
            origin, java.net.URI("http://api.example.com/target"), 308, "POST", true
        ))
        assertFalse(shouldBlockCrossOriginBodyRedirect(
            origin, java.net.URI("https://api.example.com/target"), 307, "POST", true
        ))
        assertFalse(shouldBlockCrossOriginBodyRedirect(
            origin, java.net.URI("https://other.example/target"), 302, "POST", true
        ))
        assertTrue(shouldBlockCrossOriginBodyRedirect(
            origin, java.net.URI("https://other.example/target"), 302, "PUT", true
        ))
        assertFalse(shouldBlockCrossOriginBodyRedirect(
            origin, java.net.URI("https://other.example/target"), 303, "PUT", true
        ))
        assertFalse(shouldBlockCrossOriginBodyRedirect(
            origin, java.net.URI("https://other.example/target"), 307, "POST", false
        ))
    }

    @Test fun blocksCredentialBearingHttpBeforeDnsLookup() {
        var lookups = 0
        val engine = HttpEngine(dnsResolver = {
            lookups++
            listOf(InetAddress.getByName("8.8.8.8"))
        })
        val result = engine.execute(
            request("http://public.example/v1").copy(
                headers = mapOf("Authorization" to "Bearer secret")
            )
        )
        assertFalse(result.success)
        assertEquals(0, lookups)
        assertTrue(result.errorMessage?.contains("Cleartext HTTP blocked") == true)
    }

    @Test fun blocksSensitiveQueryEmbeddedInCleartextUrlBeforeDnsLookup() {
        var lookups = 0
        val engine = HttpEngine(dnsResolver = {
            lookups++
            listOf(InetAddress.getByName("8.8.8.8"))
        })
        listOf(
            "http://public.example/v1?api_key=secret-value",
            "http://public.example/v1?key=secret-value",
            "http://public.example/v1?%61pi%5Fkey=secret-value"
        ).forEach { url ->
            val result = engine.execute(request(url))
            assertFalse(result.success)
            assertEquals(0, lookups)
            assertTrue(result.errorMessage?.contains("Cleartext HTTP blocked") == true)
        }
    }

    @Test fun blocksSensitiveJsonBodyOverCleartextHttpBeforeDnsLookup() {
        var lookups = 0
        val engine = HttpEngine(dnsResolver = {
            lookups++
            listOf(InetAddress.getByName("8.8.8.8"))
        })
        val result = engine.execute(
            request("http://public.example/v1").copy(
                method = "POST",
                body = """{"api_key":"secret-value"}"""
            )
        )
        assertFalse(result.success)
        assertEquals(0, lookups)
        assertTrue(result.errorMessage?.contains("Cleartext HTTP blocked") == true)
    }

    @Test fun blocksSecretDerivedHttpRequestsAtTheTransportBoundary() {
        var lookups = 0
        val engine = HttpEngine(dnsResolver = {
            lookups++
            listOf(InetAddress.getByName("8.8.8.8"))
        })
        val result = engine.execute(
            request("http://public.example/v1").copy(
                containsSecretDerivedSubstitution = true
            )
        )
        assertFalse(result.success)
        assertEquals(0, lookups)
        assertTrue(result.errorMessage?.contains("Cleartext HTTP blocked") == true)
    }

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

    @Test fun stripsSensitiveHeadersWhenOriginChanges() {
        val headers = linkedMapOf(
            "Authorization" to "Bearer top-secret",
            "X-Api-Key" to "private",
            "Cookie" to "session=secret",
            "Accept" to "application/json",
            "Content-Type" to "application/json"
        )
        stripSensitiveHeadersOnCrossOriginRedirect(headers)
        assertFalse(headers.containsKey("Authorization"))
        assertFalse(headers.containsKey("X-Api-Key"))
        assertFalse(headers.containsKey("Cookie"))
        assertTrue(headers.containsKey("Accept"))
        assertTrue(headers.containsKey("Content-Type"))
    }

    @Test fun responseBodyIsRejectedWhenItExceedsConfiguredLimit() {
        ServerSocket(0).use { server ->
            val serverThread = Thread {
                try {
                    server.accept().use { socket ->
                        val reader = BufferedReader(InputStreamReader(socket.getInputStream()))
                        while (reader.readLine()?.isNotEmpty() == true) { }
                        val body = "0123456789abcdef"
                        val response = "HTTP/1.1 200 OK\r\nContent-Length: ${body.length}\r\nConnection: close\r\n\r\n$body"
                        socket.getOutputStream().write(response.toByteArray(Charsets.UTF_8))
                        socket.getOutputStream().flush()
                    }
                } catch (_: Exception) { }
            }.apply { isDaemon = true; start() }
            val engine = HttpEngine(
                addressChecker = { _, _ -> null },
                dnsResolver = { listOf(InetAddress.getByName("127.0.0.1")) },
                maxResponseBytes = 8
            )
            val result = engine.execute(request("http://public.example:${server.localPort}/bounded"))
            assertFalse(result.success)
            assertEquals("Response body exceeds size limit", result.errorMessage)
            serverThread.join(1000)
        }
    }

    @Test fun cancellationInterruptsAnInFlightHttpCall() {
        ServerSocket(0).use { server ->
            server.soTimeout = 3000
            val cancelled = java.util.concurrent.atomic.AtomicBoolean(false)
            val serverThread = Thread {
                try {
                    server.accept().use { socket ->
                        Thread.sleep(2500)
                    }
                } catch (_: Exception) { }
            }.apply { isDaemon = true; start() }
            val engine = HttpEngine(
                addressChecker = { _, _ -> null },
                dnsResolver = { listOf(InetAddress.getByName("127.0.0.1")) }
            )
            val cancelThread = Thread {
                try { Thread.sleep(150) } catch (_: InterruptedException) { }
                cancelled.set(true)
            }.apply { isDaemon = true; start() }
            val started = System.currentTimeMillis()
            val result = engine.execute(
                request("http://public.example:${server.localPort}/slow").copy(timeoutMs = 5000),
                isCancelled = { cancelled.get() }
            )
            val elapsed = System.currentTimeMillis() - started
            assertFalse(result.success)
            assertEquals("Request cancelled", result.errorMessage)
            assertTrue("Cancellation should abort the active call quickly; elapsed=$elapsed ms", elapsed < 1800)
            cancelThread.join(1000)
            serverThread.join(1000)
        }
    }

    @Test fun queryParametersAreInsertedBeforeUrlFragments() {
        assertEquals(
            "https://example.test/path?token=a+b#section",
            appendQuery("https://example.test/path#section", mapOf("token" to "a b"))
        )
        assertEquals(
            "https://example.test/path?existing=1&next=two#part?client-only",
            appendQuery(
                "https://example.test/path?existing=1#part?client-only",
                mapOf("next" to "two")
            )
        )
        assertEquals(
            "https://example.test/path?next=two",
            appendQuery("https://example.test/path#client-only?ignored", mapOf("next" to "two"))
                .substringBefore('#')
        )
    }

}
