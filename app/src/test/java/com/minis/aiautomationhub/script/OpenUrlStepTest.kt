package com.minis.aiautomationhub.script

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Тесты шага open-url: парсер round-trip, делегирование хосту с резолвом URL,
 * блокировка небезопасных схем.
 */
class OpenUrlStepTest {

    private class FakeHost : ScriptHost {
        val opened = mutableListOf<String>()
        override fun postNotification(title: String, message: String): HostResult = HostResult(true, "ok")
        override fun launchApp(packageName: String): HostResult = HostResult(false, "no")
        override fun openUrl(url: String): HostResult {
            opened.add(url)
            return HostResult(true, "ok")
        }
        override fun executeHttp(request: HttpRequestSpec): HttpResult = HttpResult(true, 200, "{}")
        override fun resolveSecret(name: String): String? = null
    }

    @Test
    fun `open-url round trips through json`() {
        val script = ScriptDefinition(
            id = "s", name = "n", version = 1,
            steps = listOf(ScriptStep.OpenUrl(url = "https://example.com/{{page}}"))
        )
        val parsed = ScriptJsonParser.parse(ScriptJsonParser.serialize(script))
        val step = parsed.steps[0] as ScriptStep.OpenUrl
        assertEquals("https://example.com/{{page}}", step.url)
    }

    @Test
    fun `open-url resolves variables and delegates to host`() {
        val host = FakeHost()
        val script = ScriptDefinition(
            id = "s", name = "n", version = 1,
            steps = listOf(
                ScriptStep.SetVariable("page", ScriptValue.Str("docs")),
                ScriptStep.OpenUrl(url = "https://example.com/{{page}}")
            )
        )
        val result = ScriptEngine(stepExecutor = StepExecutor(ExecutionContext(), host = host)).runSync(script)
        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertEquals(listOf("https://example.com/docs"), host.opened)
    }

    @Test
    fun `open-url blocks non-http schemes`() {
        val host = FakeHost()
        val script = ScriptDefinition(
            id = "s", name = "n", version = 1,
            steps = listOf(ScriptStep.OpenUrl(url = "file:///etc/passwd"))
        )
        val result = ScriptEngine(stepExecutor = StepExecutor(ExecutionContext(), host = host)).runSync(script)
        assertEquals(ScriptStatus.FAILED, result.status)
        assertTrue(result.errorMessage!!.contains("scheme"))
        assertTrue(host.opened.isEmpty())
    }
}
