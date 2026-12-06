package com.minis.aiautomationhub.script

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Тесты: значения секретов никогда не попадают в логи выполнения и ошибки.
 */
class SecretMaskingTest {

    private class RecordingHost(private val secrets: SecretStore) : ScriptHost {
        val requests = mutableListOf<HttpRequestSpec>()
        var response: HttpResult = HttpResult(true, 200, "{}")

        override fun postNotification(title: String, message: String): HostResult = HostResult(true, "ok")
        override fun launchApp(packageName: String): HostResult = HostResult(false, "no")
        override fun executeHttp(request: HttpRequestSpec): HttpResult {
            requests.add(request)
            return response
        }
        override fun resolveSecret(name: String): String? = secrets.get(name)
    }

    private val secretValue = "SUPERSECRETVALUE123"

    @Test
    fun `execution log contains secret placeholder but never the secret value`() {
        val host = RecordingHost(InMemorySecretStore(mapOf("tok" to secretValue)))
        val script = ScriptDefinition(
            id = "s",
            name = "n",
            version = 1,
            steps = listOf(
                ScriptStep.HttpRequest(
                    method = "GET",
                    url = "https://api.telegram.org/bot{{secret:tok}}/getMe",
                    storeResponseAs = "resp"
                )
            )
        )
        val result = ScriptEngine(stepExecutor = StepExecutor(ExecutionContext(), host = host)).runSync(script)

        // Сам запрос ушёл с резолвнутым секретом (это нормально — он нужен серверу)...
        assertTrue(host.requests.first().url.contains(secretValue))
        // ...но в логе выполнения секрета быть не должно.
        val log = result.executionLog.joinToString("\n")
        assertFalse("secret leaked into execution log", log.contains(secretValue))
        assertTrue(log.contains("{{secret:tok}}"))
    }

    @Test
    fun `unknown secret error contains only the secret name, not values`() {
        val host = RecordingHost(InMemorySecretStore(mapOf("realSecret" to "AAAABBBBCCCC")))
        val script = ScriptDefinition(
            id = "s",
            name = "n",
            version = 1,
            steps = listOf(
                ScriptStep.HttpRequest(
                    method = "GET",
                    url = "https://x.example.com/",
                    headers = mapOf("Authorization" to "Bearer {{secret:missing}}")
                )
            )
        )
        val result = ScriptEngine(stepExecutor = StepExecutor(ExecutionContext(), host = host)).runSync(script)
        assertEquals(ScriptStatus.FAILED, result.status)
        assertTrue(result.errorMessage!!.contains("missing"))
        assertFalse(result.errorMessage!!.contains("AAAABBBBCCCC"))
        // Запрос не выполнялся вовсе
        assertTrue(host.requests.isEmpty())
    }

    @Test
    fun `serialized script keeps secret placeholder, not the value`() {
        val step = ScriptStep.HttpRequest(
            method = "GET",
            url = "https://api.telegram.org/bot{{secret:tok}}/sendMessage"
        )
        val json = ScriptJsonParser.serialize(
            ScriptDefinition(id = "s", name = "n", version = 1, steps = listOf(step))
        )
        assertTrue(json.contains("{{secret:tok}}"))
        assertFalse(json.contains(secretValue))
    }
}
