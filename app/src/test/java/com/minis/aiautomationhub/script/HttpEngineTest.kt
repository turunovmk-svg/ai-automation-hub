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
            "Cookie" to "session=secret",
            "X-Client-Key" to "custom-key-secret",
            "X-Auth-Mode" to "custom-auth-secret",
            "X-Session-Id" to "custom-session-secret",
            "X-Client-Credential" to "custom-credential-secret",
            "Idempotency-Key" to "request-123",
            "Accept" to "application/json",
            "Content-Type" to "application/json"
        )
        stripSensitiveHeadersOnCrossOriginRedirect(headers)
        assertFalse(headers.containsKey("Authorization"))
        assertFalse(headers.containsKey("X-Api-Key"))
        assertFalse(headers.containsKey("Cookie"))
        assertFalse(headers.containsKey("X-Client-Key"))
        assertFalse(headers.containsKey("X-Auth-Mode"))
        assertFalse(headers.containsKey("X-Session-Id"))
        assertFalse(headers.containsKey("X-Client-Credential"))
        assertTrue(headers.containsKey("Idempotency-Key"))
        assertEquals("request-123", headers["Idempotency-Key"])
        assertTrue(headers.containsKey("Accept"))
        assertTrue(headers.containsKey("Content-Type"))
    }


    @Test fun redirectToLocalHostIsBlockedBeforeSecondDnsLookup() {
        ServerSocket(0).use { server ->
            server.soTimeout = 3000
            val lookups = java.util.concurrent.atomic.AtomicInteger()
            val serverThread = Thread {
                try {
                    server.accept().use { socket ->
                        socket.soTimeout = 3000
                        val reader = BufferedReader(InputStreamReader(socket.getInputStream()))
                        while (reader.readLine()?.isNotEmpty() == true) { }
                        val response = "HTTP/1.1 302 Found\r\n" +
                            "Location: http://localhost:${server.localPort}/private\r\n" +
                            "Content-Length: 0\r\nConnection: close\r\n\r\n"
                        socket.getOutputStream().write(response.toByteArray(Charsets.US_ASCII))
                        socket.getOutputStream().flush()
                    }
                } catch (_: Exception) { }
            }.apply { isDaemon = true; start() }

            val engine = HttpEngine(
                addressChecker = { _, _ -> null },
                dnsResolver = {
                    lookups.incrementAndGet()
                    listOf(InetAddress.getByName("127.0.0.1"))
                }
            )
            val result = engine.execute(request("http://public.example:${server.localPort}/start"))
            serverThread.join(1000)

            assertFalse(result.success)
            assertTrue(result.errorMessage.orEmpty().contains("blocked"))
            assertEquals(1, lookups.get())
        }
    }

    @Test fun crossOriginRedirectUsesValidatedDnsForEachHop() {
        ServerSocket(0).use { server ->
            server.soTimeout = 3000
            val secondRequestHeaders = AtomicReference("")
            val serverThread = Thread {
                try {
                    repeat(2) { index ->
                        server.accept().use { socket ->
                            socket.soTimeout = 3000
                            val reader = BufferedReader(InputStreamReader(socket.getInputStream()))
                            val lines = mutableListOf<String>()
                            while (true) {
                                val line = reader.readLine() ?: break
                                if (line.isEmpty()) break
                                lines += line
                            }
                            val response = if (index == 0) {
                                "HTTP/1.1 302 Found\r\n" +
                                    "Location: http://other.example:${server.localPort}/target\r\n" +
                                    "Content-Length: 0\r\nConnection: close\r\n\r\n"
                            } else {
                                secondRequestHeaders.set(lines.joinToString("\n"))
                                "HTTP/1.1 200 OK\r\nContent-Length: 2\r\n" +
                                    "Connection: close\r\n\r\nok"
                            }
                            socket.getOutputStream().write(response.toByteArray(Charsets.US_ASCII))
                            socket.getOutputStream().flush()
                        }
                    }
                } catch (_: Exception) { }
            }.apply { isDaemon = true; start() }

            val lookups = mutableListOf<String>()
            val engine = HttpEngine(
                addressChecker = { _, _ -> null },
                dnsResolver = { host ->
                    lookups += host
                    listOf(InetAddress.getByName("127.0.0.1"))
                }
            )
            val result = engine.execute(
                request("http://public.example:${server.localPort}/start").copy(
                    headers = mapOf("Accept" to "application/json")
                )
            )
            serverThread.join(1000)
            val redirectedHeaders = secondRequestHeaders.get()

            assertTrue(result.success)
            assertEquals("ok", result.body)
            assertTrue(redirectedHeaders.contains("Accept: application/json"))
            assertEquals(listOf("public.example", "other.example"), lookups)
        }
    }

    @Test fun crossOriginRedirectDoesNotForwardCredentialHeaders() {
        ServerSocket(0).use { server ->
            server.soTimeout = 3000
            val redirectedHeaders = AtomicReference("")
            val serverThread = Thread {
                try {
                    repeat(2) { index ->
                        server.accept().use { socket ->
                            socket.soTimeout = 3000
                            val reader = BufferedReader(InputStreamReader(socket.getInputStream()))
                            val lines = mutableListOf<String>()
                            while (true) {
                                val line = reader.readLine() ?: break
                                if (line.isEmpty()) break
                                lines += line
                            }
                            val response = if (index == 0) {
                                "HTTP/1.1 302 Found\r\n" +
                                    "Location: http://other.example:${server.localPort}/target\r\n" +
                                    "Content-Length: 0\r\nConnection: close\r\n\r\n"
                            } else {
                                redirectedHeaders.set(lines.joinToString("\n"))
                                "HTTP/1.1 200 OK\r\nContent-Length: 2\r\n" +
                                    "Connection: close\r\n\r\nok"
                            }
                            socket.getOutputStream().write(response.toByteArray(Charsets.US_ASCII))
                            socket.getOutputStream().flush()
                        }
                    }
                } catch (_: Exception) { }
            }.apply { isDaemon = true; start() }

            val engine = HttpEngine(
                addressChecker = { _, _ -> null },
                dnsResolver = { listOf(InetAddress.getByName("127.0.0.1")) }
            )
            val result = engine.execute(
                request("http://public.example:${server.localPort}/start").copy(
                    headers = mapOf(
                        "Authorization" to "Bearer private-auth-value",
                        "X-Api-Key" to "private-api-key-value",
                        "Cookie" to "session=private-cookie-value",
                        "Idempotency-Key" to "request-123",
                        "Accept" to "application/json"
                    )
                )
            )
            serverThread.join(1000)
            val headers = redirectedHeaders.get()

            assertTrue(result.success)
            assertTrue(headers.contains("Accept: application/json"))
            assertTrue(headers.contains("Idempotency-Key: request-123"))
            assertFalse(headers.contains("Authorization:"))
            assertFalse(headers.contains("X-Api-Key:"))
            assertFalse(headers.contains("Cookie:"))
            assertFalse(headers.contains("private-auth-value"))
            assertFalse(headers.contains("private-api-key-value"))
            assertFalse(headers.contains("private-cookie-value"))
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
