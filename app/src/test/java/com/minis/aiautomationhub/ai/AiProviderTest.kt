package com.minis.aiautomationhub.ai

import com.minis.aiautomationhub.script.HttpEngine
import com.minis.aiautomationhub.script.InMemorySecretStore
import com.minis.aiautomationhub.script.MockHttpServer
import com.minis.aiautomationhub.script.ScriptStatus
import com.minis.aiautomationhub.script.ScriptStep
import com.minis.aiautomationhub.script.UrlGuard
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.InetAddress

/**
 * Тесты AI-генерации сценариев: HttpAiProvider против локального mock-сервера,
 * валидация ответов, отказ провайдера, защита секретов.
 */
class AiProviderTest {

    private lateinit var server: MockHttpServer

    private val fakeDns: (String) -> List<InetAddress> = { listOf(InetAddress.getByName("127.0.0.1")) }
    private val permissiveEngine = HttpEngine(addressChecker = { _, _ -> null }, dnsResolver = fakeDns, syntaxChecker = { url ->
            val uri = java.net.URI(url)
            if (uri.host == "127.0.0.1") UrlGuard.UrlCheck(true, null, uri.scheme, uri.host, if (uri.port > 0) uri.port else 80)
            else UrlGuard.checkSyntax(url)
        }, allowInsecureLoopbackCredentials = true)

    private val workflowJson = """
        {"id":"ai-draft","name":"Уведомление","version":1,"steps":[
          {"type":"notification","title":"Привет","message":"Готово"}
        ]}
    """.trimIndent()

    private fun chatResponse(content: String): String {
        return JSONObject().apply {
            put("choices", org.json.JSONArray().apply {
                put(JSONObject().apply {
                    put("message", JSONObject().apply {
                        put("role", "assistant")
                        put("content", content)
                    })
                })
            })
        }.toString()
    }

    @Before
    fun setUp() {
        server = MockHttpServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.stop()
    }

    private fun provider(secrets: Map<String, String> = mapOf("aiKey" to "PROVIDER_KEY_123")): HttpAiProvider {
        return HttpAiProvider(
            baseUrl = "http://127.0.0.1:${server.port}/v1",
            model = "test-model",
            apiKeySecretName = "aiKey",
            secretStore = InMemorySecretStore(secrets),
            httpEngine = permissiveEngine
        )
    }

    @Test
    fun `successful generation returns validated script`() {
        server.routes["/v1/chat/completions"] = Triple(200, emptyMap(), chatResponse(workflowJson))
        val result = provider().generate("сделай уведомление", emptySet())
        assertTrue(result is AiResult.Success)
        val script = (result as AiResult.Success).script
        assertEquals("Уведомление", script.name)
        assertEquals(1, script.steps.size)
        assertTrue(script.steps[0] is ScriptStep.Notification)
    }

    @Test
    fun `provider request carries api key only in auth header and description in body, no other secrets`() {
        server.routes["/v1/chat/completions"] = Triple(200, emptyMap(), chatResponse(workflowJson))
        val secrets = mapOf("aiKey" to "PROVIDER_KEY_123", "telegramBotToken" to "USER_TELEGRAM_SECRET")
        provider(secrets).generate("уведоми меня в 9 утра", emptySet())

        val request = server.requests.first()
        assertEquals("Bearer PROVIDER_KEY_123", request.headers["authorization"])
        assertTrue(request.body.contains("уведоми меня в 9 утра"))
        assertTrue(request.body.contains("test-model"))
        // Секреты пользователя не должны уходить в промпт/тело
        assertFalse(request.body.contains("USER_TELEGRAM_SECRET"))
        assertFalse(request.body.contains("telegramBotToken"))
    }

    @Test
    fun `http error from provider becomes AiResult Error`() {
        server.routes["/v1/chat/completions"] = Triple(500, emptyMap(), "boom")
        val result = provider().generate("тест", emptySet())
        assertTrue(result is AiResult.Error)
        assertTrue((result as AiResult.Error).message.contains("500"))
    }

    @Test
    fun `invalid json from provider becomes Error, not a fake script`() {
        server.routes["/v1/chat/completions"] = Triple(200, emptyMap(), chatResponse("это не json"))
        val result = provider().generate("тест", emptySet())
        assertTrue(result is AiResult.Error)
    }

    @Test
    fun `invalid workflow structure from provider becomes Error`() {
        server.routes["/v1/chat/completions"] = Triple(
            200, emptyMap(),
            chatResponse("""{"id":"x","name":"n","version":1,"steps":[{"type":"magic-step"}]}""")
        )
        val result = provider().generate("тест", emptySet())
        assertTrue(result is AiResult.Error)
        assertTrue((result as AiResult.Error).message.contains("некоррект"))
    }

    @Test
    fun `missing api key secret is a clear error`() {
        server.routes["/v1/chat/completions"] = Triple(200, emptyMap(), chatResponse(workflowJson))
        val result = provider(secrets = emptyMap()).generate("тест", emptySet())
        assertTrue(result is AiResult.Error)
        assertTrue((result as AiResult.Error).message.contains("aiKey"))
        // Запрос на сервер вообще не уходил
        assertTrue(server.requests.isEmpty())
    }

    @Test
    fun `empty description is rejected without any request`() {
        val result = provider().generate("   ", emptySet())
        assertTrue(result is AiResult.Error)
        assertTrue(server.requests.isEmpty())
    }

    @Test
    fun `no provider configured gives honest limitation message`() {
        val result = NoAiProvider().generate("сделай что-нибудь", emptySet())
        assertTrue(result is AiResult.Error)
        assertTrue((result as AiResult.Error).message.contains("не настроен"))
    }

    @Test
    fun `validator extracts json from markdown fences`() {
        val text = "Вот сценарий:\n```json\n$workflowJson\n```\nНадеюсь, поможет!"
        val extracted = WorkflowValidator.extractJsonObject(text)
        val script = WorkflowValidator.validate(extracted, emptySet())
        assertEquals("Уведомление", script.name)
    }

    @Test
    fun `validator assigns fresh id on conflict with existing script`() {
        val script = WorkflowValidator.validate(workflowJson, setOf("ai-draft"))
        assertFalse(script.id == "ai-draft")
        assertTrue(script.id.startsWith("ai-"))
    }

    @Test
    fun `validator rejects empty steps`() {
        try {
            WorkflowValidator.validate("""{"id":"x","name":"n","version":1,"steps":[]}""", emptySet())
            org.junit.Assert.fail("expected exception")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("at least one step"))
        }
    }
}
