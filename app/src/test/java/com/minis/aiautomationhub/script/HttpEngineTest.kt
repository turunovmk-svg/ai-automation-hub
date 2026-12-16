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
import java.util.concurrent.atomic.AtomicReference

class HttpEngineTest {
    private fun request(url: String) = HttpRequestSpec(
        method = "GET",
        url = url,
        headers = emptyMap(),
        body = null,
        timeoutMs = 1000
    )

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
            "X-Access-Key" to "access-secret",
            "access-key" to "access-secret-2",
            "X_Access_Key" to "underscore-access-secret",
            "X_Api_Key" to "underscore-secret",
            "XApiKey" to "camelcase-api-secret",
            "XAccessKey" to "camelcase-access-secret",
            "clientSecret" to "camelcase-client-secret",
            "proxyAuthorization" to "camelcase-proxy-secret",
            "X-Auth-Token" to "token-secret",
            "X-Session-Id" to "session-secret",
            "X-Credential" to "credential-secret",
            "X-Signature" to "signature-secret",
            "X-Refresh-Token" to "refresh-secret",
            "Cookie" to "session=secret",
            "Accept" to "application/json",
            "Content-Type" to "application/json"
        )
        stripSensitiveHeadersOnCrossOriginRedirect(headers)
        assertFalse(headers.containsKey("Authorization"))
        assertFalse(headers.containsKey("X-Api-Key"))
        assertFalse(headers.containsKey("X-Access-Key"))
        assertFalse(headers.containsKey("access-key"))
        assertFalse(headers.containsKey("X_Access_Key"))
        assertFalse(headers.containsKey("X_Api_Key"))
        assertFalse(headers.containsKey("XApiKey"))
        assertFalse(headers.containsKey("XAccessKey"))
        assertFalse(headers.containsKey("clientSecret"))
        assertFalse(headers.containsKey("proxyAuthorization"))
        assertFalse(headers.containsKey("X-Auth-Token"))
        assertFalse(headers.containsKey("X-Session-Id"))
        assertFalse(headers.containsKey("X-Credential"))
        assertFalse(headers.containsKey("X-Signature"))
        assertFalse(headers.containsKey("X-Refresh-Token"))
        assertFalse(headers.containsKey("Cookie"))
        assertTrue(headers.containsKey("Accept"))
        assertTrue(headers.containsKey("Content-Type"))
    }

    @Test fun rejectsMixedPublicAndPrivateDnsAnswersAsAWhole() {
        val engine = HttpEngine(dnsResolver = {
            listOf(
                InetAddress.getByName("8.8.8.8"),
                InetAddress.getByName("127.0.0.1")
            )
        })
        val result = engine.execute(request("https://public.example/"))
        assertFalse(result.success)
        assertEquals(0, result.statusCode)
        assertTrue(result.errorMessage?.contains("blocked") == true)
    }

    @Test fun customResolverFailureDoesNotFallBackToUncheckedSystemDns() {
        val engine = HttpEngine(
            addressChecker = { _, _ -> null },
            dnsResolver = { host ->
                if (host == "public.example") {
                    throw java.net.UnknownHostException("custom resolver unavailable")
                }
                listOf(InetAddress.getByName("127.0.0.1"))
            }
        )
        val result = engine.execute(request("https://public.example/"))
        assertFalse(result.success)
        assertEquals(0, result.statusCode)
        assertTrue(result.errorMessage?.contains("Host validation failed") == true)
    }

    @Test fun redirectToCredentialBearingHttpPathStopsBeforeSecondConnection() {
        ServerSocket(0).use { server ->
            server.soTimeout = 3000
            val connections = java.util.concurrent.atomic.AtomicInteger(0)
            val serverThread = Thread {
                try {
                    server.accept().use { socket ->
                        connections.incrementAndGet()
                        val reader = BufferedReader(InputStreamReader(socket.getInputStream()))
                        while (true) {
                            val line = reader.readLine() ?: break
                            if (line.isEmpty()) break
                        }
                        val response = "HTTP/1.1 302 Found\r\n" +
                            "Location: http://public.example:${server.localPort}/api/session/session-id\r\n" +
                            "Content-Length: 0\r\nConnection: close\r\n\r\n"
                        socket.getOutputStream().write(response.toByteArray(Charsets.UTF_8))
                        socket.getOutputStream().flush()
                    }
                } catch (_: Exception) { }
            }.apply { isDaemon = true; start() }
            try {
                val engine = HttpEngine(
                    addressChecker = { _, _ -> null },
                    dnsResolver = { listOf(InetAddress.getByName("127.0.0.1")) }
                )
                val result = engine.execute(request("http://public.example:${server.localPort}/start"))
                assertFalse(result.success)
                assertTrue(result.errorMessage?.contains("Cleartext HTTP blocked") == true)
                assertEquals("sensitive redirect target must not be contacted", 1, connections.get())
            } finally {
                server.close()
                serverThread.join(1000)
            }
        }
    }

    @Test fun redirectToBlockedHostStopsBeforeConnectingToTarget() {
        ServerSocket(0).use { server ->
            server.soTimeout = 3000
            val connections = java.util.concurrent.atomic.AtomicInteger(0)
            val serverThread = Thread {
                try {
                    while (true) {
                        server.accept().use { socket ->
                            connections.incrementAndGet()
                            val reader = BufferedReader(InputStreamReader(socket.getInputStream()))
                            while (true) {
                                val line = reader.readLine() ?: break
                                if (line.isEmpty()) break
                            }
                            val response = "HTTP/1.1 302 Found\r\n" +
                                "Location: http://evil.example:${server.localPort}/private\r\n" +
                                "Content-Length: 0\r\nConnection: close\r\n\r\n"
                            socket.getOutputStream().write(response.toByteArray(Charsets.UTF_8))
                            socket.getOutputStream().flush()
                        }
                    }
                } catch (_: Exception) { }
            }.apply { isDaemon = true; start() }
            try {
                val engine = HttpEngine(
                    addressChecker = { host, _ ->
                        if (host == "evil.example") "Host blocked by SSRF guard" else null
                    },
                    dnsResolver = { listOf(InetAddress.getByName("127.0.0.1")) }
                )
                val result = engine.execute(
                    request("http://public.example:${server.localPort}/start")
                )
                Thread.sleep(200)
                assertFalse(result.success)
                assertTrue(result.errorMessage?.contains("blocked") == true)
                assertEquals("redirect target must not be contacted", 1, connections.get())
            } finally {
                server.close()
                serverThread.join(1000)
            }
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

}
