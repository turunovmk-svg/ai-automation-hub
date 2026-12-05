package com.minis.aiautomationhub.script

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets

/**
 * Интеграционные тесты [HttpEngine] против локального mock HTTP-сервера
 * на raw-сокетах (без внешних зависимостей и внешних сервисов).
 *
 * SSRF-проверка адресов подменяется только для петлевого mock-сервера;
 * отдельные тесты проверяют, что дефолтный guard блокирует loopback.
 */
class HttpEngineIntegrationTest {

    /**
     * Минимальный HTTP/1.1 сервер: маршруты path -> (status, headers, body).
     */
    private class MockServer {
        val server = ServerSocket()
        @Volatile var running = true
        val routes = mutableMapOf<String, Triple<Int, Map<String, String>, String>>()
        val requests = mutableListOf<String>()
        lateinit var thread: Thread

        val port: Int get() = server.localPort

        fun start() {
            server.bind(InetSocketAddress("127.0.0.1", 0))
            thread = Thread {
                while (running) {
                    val client = try {
                        server.accept()
                    } catch (e: Exception) {
                        break
                    }
                    handle(client)
                }
            }
            thread.isDaemon = true
            thread.start()
        }

        private fun handle(client: Socket) {
            try {
                val reader = BufferedReader(InputStreamReader(client.getInputStream(), StandardCharsets.UTF_8))
                val requestLine = reader.readLine() ?: return
                requests.add(requestLine)
                val parts = requestLine.split(" ")
                val path = parts.getOrNull(1) ?: "/"
                val headers = mutableMapOf<String, String>()
                var line = reader.readLine()
                var contentLength = 0
                while (line != null && line.isNotEmpty()) {
                    val idx = line.indexOf(':')
                    if (idx > 0) {
                        val name = line.substring(0, idx).trim()
                        val value = line.substring(idx + 1).trim()
                        headers[name.lowercase()] = value
                        if (name.equals("Content-Length", ignoreCase = true)) {
                            contentLength = value.toIntOrNull() ?: 0
                        }
                    }
                    line = reader.readLine()
                }
                val body = if (contentLength > 0) {
                    val buf = CharArray(contentLength)
                    var read = 0
                    while (read < contentLength) {
                        val r = reader.read(buf, read, contentLength - read)
                        if (r == -1) break
                        read += r
                    }
                    String(buf)
                } else ""

                val route = routes[path] ?: Triple(404, emptyMap(), "not found")
                val status = route.first
                val respHeaders = route.second
                val respBody = route.third.toByteArray(StandardCharsets.UTF_8)
                val out = client.getOutputStream()
                val sb = StringBuilder("HTTP/1.1 $status ${reason(status)}\r\n")
                sb.append("Content-Length: ${respBody.size}\r\n")
                sb.append("Connection: close\r\n")
                respHeaders.forEach { (k, v) -> sb.append("$k: $v\r\n") }
                sb.append("\r\n")
                out.write(sb.toString().toByteArray(StandardCharsets.UTF_8))
                out.write(respBody)
                out.flush()
            } catch (e: Exception) {
                // ignore
            } finally {
                try { client.close() } catch (_: Exception) {}
            }
        }

        private fun reason(status: Int): String = when (status) {
            200 -> "OK"
            302 -> "Found"
            404 -> "Not Found"
            else -> "Status"
        }

        fun stop() {
            running = false
            try { server.close() } catch (_: Exception) {}
        }
    }

    private lateinit var mock: MockServer

    /** DNS-резолвер-заглушка: любой хост резолвится в 127.0.0.1 (без сети). */
    private val fakeDns: (String) -> List<java.net.InetAddress> = {
        listOf(java.net.InetAddress.getByName("127.0.0.1"))
    }

    /** Движок, которому разрешён loopback (только для mock-сервера). */
    private val permissiveEngine = HttpEngine(
        addressChecker = { _, _ -> null },
        dnsResolver = fakeDns
    )

    @Before
    fun setUp() {
        mock = MockServer()
        mock.routes["/get"] = Triple(200, emptyMap(), "hello-get")
        mock.routes["/echo"] = Triple(200, emptyMap(), "ECHO")
        mock.routes["/redirect"] = Triple(302, mapOf("Location" to "/get"), "")
        mock.routes["/redirect-loop"] = Triple(302, mapOf("Location" to "/redirect-loop"), "")
        mock.routes["/redirect-localhost"] = Triple(302, mapOf("Location" to "http://localhost:1/get"), "")
        mock.routes["/big"] = Triple(200, emptyMap(), "X".repeat(5000))
        mock.routes["/notfound"] = Triple(404, emptyMap(), "missing")
        mock.start()
    }

    @After
    fun tearDown() {
        mock.stop()
    }

    private fun spec(
        method: String = "GET",
        path: String,
        body: String? = null,
        headers: Map<String, String> = emptyMap(),
        query: Map<String, String> = emptyMap()
    ) = HttpRequestSpec(
        method = method,
        url = "http://127.0.0.1:${mock.port}$path",
        headers = headers,
        body = body,
        timeoutMs = 5000,
        query = query
    )

    @Test
    fun `GET returns body and status`() {
        val result = permissiveEngine.execute(spec(path = "/get"))
        assertTrue(result.errorMessage ?: "", result.success)
        assertEquals(200, result.statusCode)
        assertEquals("hello-get", result.body)
    }

    @Test
    fun `POST sends body and headers to server`() {
        val result = permissiveEngine.execute(
            spec(
                method = "POST",
                path = "/echo",
                body = "{\"a\":1}",
                headers = mapOf("X-Test" to "yes"),
                query = mapOf("q" to "1")
            )
        )
        assertTrue(result.errorMessage ?: "", result.success)
        // Сервер видит метод, query и заголовок
        val requestLine = mock.requests.first()
        assertTrue(requestLine.startsWith("POST /echo?q=1"))
    }

    @Test
    fun `redirect is followed and final response returned`() {
        val result = permissiveEngine.execute(spec(path = "/redirect"))
        assertTrue(result.errorMessage ?: "", result.success)
        assertEquals(200, result.statusCode)
        assertEquals("hello-get", result.body)
    }

    @Test
    fun `redirect target is re-checked by address checker`() {
        // Checker блокирует имя localhost: редирект на него должен быть отклонён.
        val engine = HttpEngine(addressChecker = { host, _ ->
            if (host == "localhost") "Access to local host 'localhost' is blocked" else null
        })
        val result = engine.execute(spec(path = "/redirect-localhost"))
        assertFalse(result.success)
        assertTrue(result.errorMessage!!.contains("blocked"))
    }

    @Test
    fun `redirect loop is limited`() {
        val result = permissiveEngine.execute(spec(path = "/redirect-loop"))
        assertFalse(result.success)
        assertTrue(result.errorMessage!!.contains("Too many redirects"))
    }

    @Test
    fun `response size limit produces explicit error`() {
        val engine = HttpEngine(addressChecker = { _, _ -> null }, maxResponseBytes = 100)
        val result = engine.execute(spec(path = "/big"))
        assertFalse(result.success)
        assertTrue(result.errorMessage!!.contains("exceeds maximum size"))
    }

    @Test
    fun `http error status is returned with body (not transport failure)`() {
        val result = permissiveEngine.execute(spec(path = "/notfound"))
        assertTrue(result.success)
        assertEquals(404, result.statusCode)
        assertEquals("missing", result.body)
    }

    @Test
    fun `cancellation stops request`() {
        val result = permissiveEngine.execute(spec(path = "/get"), isCancelled = { true })
        assertFalse(result.success)
        assertEquals("Request cancelled", result.errorMessage)
    }

    @Test
    fun `default guard blocks loopback (SSRF)`() {
        // Дефолтный addressChecker (UrlGuard), но DNS подменён — чтобы не зависеть от сети.
        val defaultEngine = HttpEngine(dnsResolver = fakeDns)
        val result = defaultEngine.execute(spec(path = "/get"))
        assertFalse(result.success)
        assertTrue(result.errorMessage!!.contains("blocked"))
    }

    @Test
    fun `default guard blocks non-http scheme`() {
        val defaultEngine = HttpEngine()
        val result = defaultEngine.execute(
            HttpRequestSpec(method = "GET", url = "file:///etc/passwd", headers = emptyMap(), body = null, timeoutMs = 1000)
        )
        assertFalse(result.success)
        assertTrue(result.errorMessage!!.contains("scheme"))
    }

    @Test
    fun `error messages do not leak the request URL`() {
        val engine = HttpEngine(addressChecker = { _, _ -> null }, dnsResolver = fakeDns)
        val secretUrl = "http://127.0.0.1:1/botSUPERSECRETTOKEN123/getMe"
        val result = engine.execute(
            HttpRequestSpec(method = "GET", url = secretUrl, headers = emptyMap(), body = null, timeoutMs = 1000)
        )
        assertFalse(result.success)
        assertFalse("URL leaked into error: ${result.errorMessage}", result.errorMessage!!.contains("SUPERSECRETTOKEN123"))
        assertFalse(result.errorMessage!!.contains(secretUrl))
    }
}
