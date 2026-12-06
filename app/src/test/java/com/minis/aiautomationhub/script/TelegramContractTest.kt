package com.minis.aiautomationhub.script

import com.minis.aiautomationhub.template.BuiltinTemplates
import com.minis.aiautomationhub.template.TemplateRenderer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.InetAddress

/**
 * Контракт интеграции Telegram: шаблон telegram-notification рендерится в
 * http-request к /bot<token>/sendMessage, запрос уходит с правильным телом,
 * ответ парсится (message_id извлекается), ошибки API обрабатываются.
 *
 * Тестовый токен — вымышленный, реальные секреты не используются.
 */
class TelegramContractTest {

    private lateinit var server: MockHttpServer
    private val testToken = "TESTTOKEN123"

    private val fakeDns: (String) -> List<InetAddress> = { listOf(InetAddress.getByName("127.0.0.1")) }

    /** Хост, направляющий HTTP в локальный mock-сервер (SSRF-checker снят только для теста). */
    private fun hostWith(secrets: Map<String, String>): ScriptHost {
        val engine = HttpEngine(addressChecker = { _, _ -> null }, dnsResolver = fakeDns, syntaxChecker = { url ->
            val uri = java.net.URI(url)
            if (uri.host == "127.0.0.1") UrlGuard.UrlCheck(true, null, uri.scheme, uri.host, if (uri.port > 0) uri.port else 80)
            else UrlGuard.checkSyntax(url)
        })
        val store = InMemorySecretStore(secrets)
        return object : ScriptHost {
            override fun postNotification(title: String, message: String): HostResult = HostResult(true, "ok")
            override fun launchApp(packageName: String): HostResult = HostResult(false, "no")
            override fun executeHttp(request: HttpRequestSpec): HttpResult = engine.execute(request)
            override fun resolveSecret(name: String): String? = store.get(name)
        }
    }

    private fun renderTelegramScript(chatId: String, message: String): ScriptDefinition {
        val template = BuiltinTemplates.findById("telegram-notification")!!
        val params = mapOf(
            "chatId" to ScriptValue.Str(chatId),
            "message" to ScriptValue.Str(message)
        )
        TemplateRenderer.validateParameters(template, params.mapValues { it.value.toString() })
        return TemplateRenderer.render(template, params, "TG test")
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

    @Test
    fun `telegram sendMessage request contract and response parsing`() {
        server.routes["/bot$testToken/sendMessage"] = Triple(
            200,
            emptyMap(),
            """{"ok":true,"result":{"message_id":555,"chat":{"id":123}}}"""
        )

        val script = renderTelegramScript("123", "Привет из теста")
        // Подменяем реальный хост api.telegram.org на mock: резолвим любой хост в 127.0.0.1,
        // а порт подставляем в URL через переменную.
        val host = hostWith(mapOf("telegramBotToken" to testToken))
        // URL в шаблоне захардкожен на api.telegram.org — для теста рендерим с подменой хоста:
        val testScript = script.copy(
            steps = script.steps.map { step ->
                if (step is ScriptStep.HttpRequest) {
                    step.copy(url = step.url.replace("https://api.telegram.org", "http://127.0.0.1:${server.port}"))
                } else step
            }
        )

        val result = ScriptEngine(stepExecutor = StepExecutor(ExecutionContext(), host = host)).runSync(testScript)

        assertEquals(ScriptStatus.COMPLETED, result.status)
        // Запрос ушёл на правильный путь с токеном из секрета
        val req = server.requests.first()
        assertEquals("POST", req.method)
        assertEquals("/bot$testToken/sendMessage", req.path)
        assertTrue(req.body.contains("\"chat_id\":\"123\""))
        assertTrue(req.body.contains("Привет из теста"))
        assertEquals("application/json", req.headers["content-type"])
        // Ответ распарсен: message_id извлечён, статус сохранён
        assertEquals(ScriptValue.Num(555.0), result.finalVariables["messageId"])
        assertEquals(ScriptValue.Num(200.0), result.finalVariables["telegramStatus"])
        // Секрет не попал в лог выполнения
        val log = result.executionLog.joinToString()
        assertTrue(!log.contains(testToken))
    }

    @Test
    fun `telegram api error fails the step with clear message`() {
        server.routes["/bot$testToken/sendMessage"] = Triple(
            400,
            emptyMap(),
            """{"ok":false,"error_code":400,"description":"Bad Request: chat not found"}"""
        )
        val script = renderTelegramScript("999", "hi")
        val host = hostWith(mapOf("telegramBotToken" to testToken))
        val testScript = script.copy(
            steps = script.steps.map { step ->
                if (step is ScriptStep.HttpRequest) {
                    step.copy(url = step.url.replace("https://api.telegram.org", "http://127.0.0.1:${server.port}"))
                } else step
            }
        )

        val result = ScriptEngine(stepExecutor = StepExecutor(ExecutionContext(), host = host)).runSync(testScript)
        assertEquals(ScriptStatus.FAILED, result.status)
        assertTrue(result.errorMessage!!.contains("400"))
    }
}
