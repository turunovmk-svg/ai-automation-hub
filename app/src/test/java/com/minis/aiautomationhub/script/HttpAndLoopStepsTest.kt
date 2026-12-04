package com.minis.aiautomationhub.script

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress

/**
 * Тесты новых шагов: HTTP-запросы, циклы, перебор списков, безопасность URL.
 */
class HttpAndLoopStepsTest {

    /**
     * Хост-заглушка: записывает запросы, отдаёт заранее заданные ответы.
     */
    private class FakeHost(
        private val secrets: SecretStore = InMemorySecretStore()
    ) : ScriptHost {
        val requests = mutableListOf<HttpRequestSpec>()
        val httpResponses = ArrayDeque<HttpResult>()
        val notifications = mutableListOf<Pair<String, String>>()
        val launched = mutableListOf<String>()
        var defaultResponse = HttpResult(true, 200, "{}")

        override fun postNotification(title: String, message: String): HostResult {
            notifications.add(title to message)
            return HostResult(true, "ok")
        }

        override fun launchApp(packageName: String): HostResult {
            launched.add(packageName)
            return HostResult(true, "ok")
        }

        override fun executeHttp(request: HttpRequestSpec): HttpResult {
            requests.add(request)
            return if (httpResponses.isEmpty()) defaultResponse else httpResponses.removeFirst()
        }

        override fun resolveSecret(name: String): String? = secrets.get(name)
    }

    private fun script(vararg steps: ScriptStep): ScriptDefinition {
        return ScriptDefinition(
            id = "test-script",
            name = "Test",
            version = 1,
            steps = steps.toList()
        )
    }

    private fun run(
        definition: ScriptDefinition,
        host: ScriptHost = UnsupportedScriptHost
    ): ScriptExecutionResult {
        return ScriptEngine(stepExecutor = StepExecutor(ExecutionContext(), host = host)).runSync(definition)
    }

    // ---------- HTTP ----------

    @Test
    fun `http request stores response status and extracted fields`() {
        val host = FakeHost()
        host.defaultResponse = HttpResult(true, 200, """{"result":{"id":42,"name":"ok"}}""")

        val result = run(
            script(
                ScriptStep.HttpRequest(
                    method = "GET",
                    url = "https://api.example.com/items",
                    storeResponseAs = "raw",
                    storeStatusAs = "code",
                    extract = mapOf("itemId" to "result.id", "itemName" to "result.name")
                )
            ),
            host
        )

        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertEquals(ScriptValue.Num(200.0), result.finalVariables["code"])
        assertEquals(ScriptValue.Num(42.0), result.finalVariables["itemId"])
        assertEquals(ScriptValue.Str("ok"), result.finalVariables["itemName"])
        assertTrue((result.finalVariables["raw"] as ScriptValue.Str).value.contains("result"))
    }

    @Test
    fun `http request resolves variable and secret placeholders`() {
        val secrets = InMemorySecretStore(mapOf("apiKey" to "s3cr3t"))
        val host = FakeHost(secrets)

        val result = run(
            script(
                ScriptStep.SetVariable("path", ScriptValue.Str("v1/items")),
                ScriptStep.HttpRequest(
                    method = "GET",
                    url = "https://api.example.com/{{path}}",
                    headers = mapOf("Authorization" to "Bearer {{secret:apiKey}}"),
                    query = mapOf("q" to "{{path}}")
                )
            ),
            host
        )

        assertEquals(ScriptStatus.COMPLETED, result.status)
        val request = host.requests.first()
        assertEquals("https://api.example.com/v1/items", request.url)
        assertEquals("Bearer s3cr3t", request.headers["Authorization"])
        assertEquals("v1/items", request.query["q"])
    }

    @Test
    fun `http request fails when variable is unknown`() {
        val host = FakeHost()
        val result = run(
            script(ScriptStep.HttpRequest(method = "GET", url = "https://api.example.com/{{missing}}")),
            host
        )
        assertEquals(ScriptStatus.FAILED, result.status)
        assertTrue(result.errorMessage!!.contains("Unknown variable"))
        assertTrue(host.requests.isEmpty())
    }

    @Test
    fun `http request fails when secret is unknown`() {
        val host = FakeHost()
        val result = run(
            script(ScriptStep.HttpRequest(method = "GET", url = "https://x.example.com", headers = mapOf("H" to "{{secret:nope}}"))),
            host
        )
        assertEquals(ScriptStatus.FAILED, result.status)
        assertTrue(result.errorMessage!!.contains("Unknown secret"))
    }

    @Test
    fun `transport failure is retried up to max retries`() {
        val host = FakeHost()
        host.httpResponses.add(HttpResult(false, 0, "", "Network error: timeout"))
        host.httpResponses.add(HttpResult(false, 0, "", "Network error: timeout"))
        host.httpResponses.add(HttpResult(true, 200, "{}"))

        val result = run(
            script(
                ScriptStep.HttpRequest(
                    method = "GET",
                    url = "https://api.example.com/",
                    maxRetries = 2,
                    retryDelayMs = 500
                )
            ),
            host
        )

        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertEquals(3, host.requests.size)
    }

    @Test
    fun `unsafe method is not retried on server error by default`() {
        val host = FakeHost()
        host.defaultResponse = HttpResult(true, 503, "unavailable")

        val result = run(
            script(
                ScriptStep.HttpRequest(
                    method = "POST",
                    url = "https://api.example.com/",
                    maxRetries = 3,
                    retryDelayMs = 500
                )
            ),
            host
        )

        assertEquals(ScriptStatus.FAILED, result.status)
        assertEquals(1, host.requests.size)
    }

    @Test
    fun `http error status fails step by default`() {
        val host = FakeHost()
        host.defaultResponse = HttpResult(true, 404, "not found")

        val result = run(
            script(ScriptStep.HttpRequest(method = "GET", url = "https://api.example.com/x")),
            host
        )

        assertEquals(ScriptStatus.FAILED, result.status)
        assertTrue(result.errorMessage!!.contains("404"))
    }

    @Test
    fun `http error status can be tolerated with failOnHttpError false`() {
        val host = FakeHost()
        host.defaultResponse = HttpResult(true, 404, "not found")

        val result = run(
            script(
                ScriptStep.HttpRequest(
                    method = "GET",
                    url = "https://api.example.com/x",
                    storeStatusAs = "code",
                    failOnHttpError = false
                )
            ),
            host
        )

        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertEquals(ScriptValue.Num(404.0), result.finalVariables["code"])
    }

    // ---------- Notification / LaunchApp через host ----------

    @Test
    fun `notification is delegated to host`() {
        val host = FakeHost()
        val result = run(
            script(ScriptStep.Notification(title = "T", message = "M")),
            host
        )
        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertEquals(1, host.notifications.size)
        assertEquals("T" to "M", host.notifications.first())
    }

    @Test
    fun `launch app is delegated to host`() {
        val host = FakeHost()
        val result = run(
            script(ScriptStep.LaunchApp(packageName = "com.android.settings")),
            host
        )
        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertEquals(listOf("com.android.settings"), host.launched)
    }

    // ---------- Loop / ForEach ----------

    @Test
    fun `loop executes body the requested number of times`() {
        val host = FakeHost()
        val result = run(
            script(
                ScriptStep.Loop(
                    count = 3,
                    body = listOf(ScriptStep.Notification(title = "tick", message = ""))
                )
            ),
            host
        )
        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertEquals(3, host.notifications.size)
    }

    @Test
    fun `loop failure stops execution`() {
        val host = FakeHost()
        val result = run(
            script(
                ScriptStep.Loop(
                    count = 3,
                    body = listOf(ScriptStep.HttpRequest(method = "GET", url = "https://x.example.com/{{missing}}"))
                )
            ),
            host
        )
        assertEquals(ScriptStatus.FAILED, result.status)
    }

    @Test
    fun `foreach iterates over json array and exposes item variable`() {
        val host = FakeHost()
        val result = run(
            script(
                ScriptStep.SetVariable("items", ScriptValue.Str("""[{"n":1},{"n":2},{"n":3}]""")),
                ScriptStep.ForEach(
                    listVariable = "items",
                    itemVariable = "item",
                    body = listOf(ScriptStep.Notification(title = "item", message = ""))
                )
            ),
            host
        )
        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertEquals(3, host.notifications.size)
        assertNotNull(result.finalVariables["item"])
    }

    @Test
    fun `foreach fails when list variable is not a json array`() {
        val host = FakeHost()
        val result = run(
            script(
                ScriptStep.SetVariable("items", ScriptValue.Str("not-json")),
                ScriptStep.ForEach("items", "item", listOf(ScriptStep.Notification("x", "")))
            ),
            host
        )
        assertEquals(ScriptStatus.FAILED, result.status)
        assertTrue(result.errorMessage!!.contains("JSON array"))
    }

    @Test
    fun `foreach fails when list variable is unknown`() {
        val host = FakeHost()
        val result = run(
            script(ScriptStep.ForEach("missing", "item", listOf(ScriptStep.Notification("x", ""))))
            ,
            host
        )
        assertEquals(ScriptStatus.FAILED, result.status)
        assertTrue(result.errorMessage!!.contains("Unknown variable"))
    }

    // ---------- SSRF protection ----------

    @Test
    fun `url guard rejects non http schemes`() {
        assertFalse(UrlGuard.checkSyntax("file:///etc/passwd").valid)
        assertFalse(UrlGuard.checkSyntax("ftp://example.com").valid)
        assertFalse(UrlGuard.checkSyntax("content://media/external").valid)
        assertTrue(UrlGuard.checkSyntax("https://example.com/path").valid)
    }

    @Test
    fun `url guard rejects local hosts and embedded credentials`() {
        assertFalse(UrlGuard.checkSyntax("http://localhost:8080/").valid)
        // IP-литерал проходит синтаксическую проверку и блокируется на этапе DNS-резолвинга
        assertTrue(UrlGuard.checkSyntax("http://127.0.0.1/").valid)
        assertFalse(UrlGuard.checkSyntax("http://user:pass@example.com/").valid)
        assertFalse(UrlGuard.checkSyntax("http://printer.local/").valid)
        assertFalse(UrlGuard.checkSyntax("").valid)
    }

    @Test
    fun `url guard blocks private and reserved addresses`() {
        val blocked = listOf(
            "127.0.0.1",
            "10.0.0.5",
            "172.16.3.9",
            "192.168.1.10",
            "169.254.169.254",
            "100.64.0.1",
            "0.0.0.0",
            "::1"
        )
        for (address in blocked) {
            val resolved = InetAddress.getByName(address)
            assertTrue("address $address must be blocked", UrlGuard.isBlockedAddress(resolved))
        }
        val publicAddress = InetAddress.getByName("93.184.216.34")
        assertFalse(UrlGuard.isBlockedAddress(publicAddress))
    }

    @Test
    fun `url guard reports unresolved host`() {
        val error = UrlGuard.checkResolvedAddresses("nowhere.invalid", emptyList())
        assertNotNull(error)
    }

    // ---------- Placeholder / JSON path ----------

    @Test
    fun `placeholder resolver reports referenced secrets without values`() {
        val text = "Bearer {{secret:token}} and {{user}}"
        assertEquals(listOf("token"), PlaceholderResolver.referencedSecrets(text))
    }

    @Test
    fun `json path extracts nested values and array items`() {
        val json = """{"a":{"b":[{"c":"first"},{"c":"second"}]}}"""
        assertEquals(ScriptValue.Str("first"), JsonPath.extract(json, "a.b.0.c"))
        assertEquals(ScriptValue.Str("second"), JsonPath.extract(json, "a.b.1.c"))
        assertNull(JsonPath.extractOrNull(json, "a.missing.c"))
    }
}
