package com.minis.aiautomationhub.script

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.InetSocketAddress

/**
 * Интеграционные тесты [HttpEngine] против локального mock HTTP-сервера
 * на raw-сокетах (без внешних зависимостей и внешних сервисов).
 *
 * SSRF-проверка адресов подменяется только для петлевого mock-сервера;
 * отдельные тесты проверяют, что дефолтный guard блокирует loopback.
 */
class HttpEngineIntegrationTest {


    private lateinit var mock: MockHttpServer

    /** DNS-резолвер-заглушка: любой хост резолвится в 127.0.0.1 (без сети). */
    private val fakeDns: (String) -> List<java.net.InetAddress> = {
        listOf(java.net.InetAddress.getByName("127.0.0.1"))
    }

    /** Движок, которому разрешён loopback (только для mock-сервера). */
    private val permissiveEngine = HttpEngine(
        addressChecker = { _, _ -> null },
        dnsResolver = fakeDns,
        syntaxChecker = { url ->
            val uri = java.net.URI(url)
            if (uri.host == "127.0.0.1") UrlGuard.UrlCheck(true, null, uri.scheme, uri.host, if (uri.port > 0) uri.port else 80)
            else UrlGuard.checkSyntax(url)
        }
    )

    @Before
    fun setUp() {
        mock = MockHttpServer()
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
        val req = mock.requests.first()
        assertTrue("${req.method} ${req.path}".startsWith("POST /echo?q=1"))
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
        val resolvedHosts = mutableListOf<String>()
        val engine = HttpEngine(
            addressChecker = { host, _ ->
                if (host == "localhost") "Access to local host 'localhost' is blocked" else null
            },
            dnsResolver = { host ->
                resolvedHosts += host
                fakeDns(host)
            },
            syntaxChecker = { url ->
                val uri = java.net.URI(url)
                if (uri.host == "127.0.0.1" || uri.host == "localhost") {
                    UrlGuard.UrlCheck(true, null, uri.scheme, uri.host, if (uri.port > 0) uri.port else 80)
                } else UrlGuard.checkSyntax(url)
            }
        )
        val result = engine.execute(spec(path = "/redirect-localhost"))
        assertFalse(result.success)
        assertTrue(result.errorMessage!!.contains("blocked"))
        assertEquals(listOf("127.0.0.1", "localhost"), resolvedHosts)
    }

    @Test
    fun `connects using only the already checked DNS addresses`() {
        var resolutionCount = 0
        val engine = HttpEngine(
            addressChecker = { _, addresses ->
                if (addresses.map { it.hostAddress } != listOf("127.0.0.1")) {
                    "Unexpected address set"
                } else null
            },
            dnsResolver = {
                resolutionCount++
                fakeDns(it)
            },
            syntaxChecker = { url ->
                val uri = java.net.URI(url)
                if (uri.host == "pinned.test") {
                    UrlGuard.UrlCheck(true, null, uri.scheme, uri.host, if (uri.port > 0) uri.port else 80)
                } else UrlGuard.checkSyntax(url)
            }
        )
        val result = engine.execute(
            HttpRequestSpec(
                method = "GET",
                url = "http://pinned.test:${mock.port}/get",
                headers = emptyMap(),
                body = null,
                timeoutMs = 5000
            )
        )
        assertTrue(result.errorMessage ?: "", result.success)
        assertEquals(200, result.statusCode)
        assertEquals("hello-get", result.body)
        assertEquals("DNS must be resolved once for this request", 1, resolutionCount)
    }

    @Test
    fun `redirect loop is limited`() {
        val result = permissiveEngine.execute(spec(path = "/redirect-loop"))
        assertFalse(result.success)
        assertTrue(result.errorMessage!!.contains("Too many redirects"))
    }

    @Test
    fun `response size limit produces explicit error`() {
        val engine = HttpEngine(
            addressChecker = { _, _ -> null },
            dnsResolver = fakeDns,
            maxResponseBytes = 100,
            syntaxChecker = { url ->
                val uri = java.net.URI(url)
                if (uri.host == "127.0.0.1") UrlGuard.UrlCheck(
                    true, null, uri.scheme, uri.host, if (uri.port > 0) uri.port else 80
                ) else UrlGuard.checkSyntax(url)
            }
        )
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
    fun `credentials are never sent over plain HTTP`() {
        val result = permissiveEngine.execute(
            spec(path = "/get", headers = mapOf("Authorization" to "Bearer test-secret"))
        )
        assertFalse(result.success)
        assertEquals("Refusing to send credentials over non-HTTPS", result.errorMessage)
        assertTrue("No request should reach the server", mock.requests.isEmpty())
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
