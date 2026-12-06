package com.minis.aiautomationhub.script

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Тесты браузерных шагов: JS-генераторы (экранирование), парсер round-trip,
 * выполнение через фейковую сессию (open/wait/click/type/extract/exists/close),
 * SSRF-блокировка URL, передача результатов в переменные.
 */
class BrowserStepsTest {

    private class FakeSession : BrowserSession {
        val opened = mutableListOf<String>()
        val evals = mutableListOf<String>()
        var evalResult: String? = "ok"
        val evalQueue = ArrayDeque<String?>()
        var closed = false
        override fun open(url: String, timeoutMs: Long): HostResult {
            opened.add(url)
            return HostResult(true, "loaded")
        }
        override fun eval(js: String, timeoutMs: Long): String? {
            evals.add(js)
            return if (evalQueue.isNotEmpty()) evalQueue.removeFirst() else evalResult
        }
        override fun close() { closed = true }
    }

    private class FakeBrowserHost(val session: FakeSession) : BrowserHost {
        override fun openSession(): BrowserSession = session
    }

    private fun engine(session: FakeSession) = ScriptEngine(
        stepExecutor = StepExecutor(ExecutionContext(), browserHost = FakeBrowserHost(session))
    )

    @Test
    fun `js strings are escaped`() {
        assertTrue(BrowserJs.escapeJsString("a'b\"c\\d\ne").contains("\\'"))
        assertTrue(BrowserJs.escapeJsString("x</script>").contains("<\\/script>"))
        assertTrue(BrowserJs.jsClick("button").contains("querySelector('button')"))
    }

    @Test
    fun `browser steps round trip through json`() {
        val script = ScriptDefinition(
            id = "s", name = "n", version = 1,
            steps = listOf(
                ScriptStep.BrowserOpen("https://example.com"),
                ScriptStep.BrowserWait("h1", 5000),
                ScriptStep.BrowserClick("button.go"),
                ScriptStep.BrowserType("input#q", "hello"),
                ScriptStep.BrowserExtractText("h1", "title"),
                ScriptStep.BrowserExists("h1", "hasTitle"),
                ScriptStep.BrowserClose
            )
        )
        val parsed = ScriptJsonParser.parse(ScriptJsonParser.serialize(script))
        assertEquals(7, parsed.steps.size)
        assertEquals(ScriptStep.BrowserOpen::class, parsed.steps[0]::class)
        assertEquals("h1", (parsed.steps[1] as ScriptStep.BrowserWait).selector)
        assertEquals("title", (parsed.steps[4] as ScriptStep.BrowserExtractText).storeAs)
    }

    @Test
    fun `full browser flow stores variables and closes session`() {
        val session = FakeSession()
        session.evalResult = "ok"
        val script = ScriptDefinition(
            id = "s", name = "n", version = 1,
            steps = listOf(
                ScriptStep.BrowserOpen("https://example.com/{{page}}"),
                ScriptStep.SetVariable("page", ScriptValue.Str("docs")),
                ScriptStep.BrowserOpen("https://example.com/{{page}}"),
                ScriptStep.BrowserExists("h1", "hasTitle"),
                ScriptStep.BrowserExtractText("h1", "title"),
                ScriptStep.BrowserClose
            )
        )
        // первый open до set-variable упадёт (unknown var) — переставим порядок в тесте
        val script2 = script.copy(steps = listOf(script.steps[1]) + script.steps.drop(1).take(1) + script.steps.drop(2))
        session.evalResult = "true"
        val r1 = engine(session).runSync(script2)
        assertEquals(ScriptStatus.COMPLETED, r1.status)
        assertEquals(listOf("https://example.com/docs"), session.opened)
        assertEquals(ScriptValue.Bool(true), r1.finalVariables["hasTitle"])
        session.evalResult = "Hello Title"
        val r2 = engine(session).runSync(script2.copy(steps = listOf(script2.steps[0], script2.steps[2], script2.steps[4], script2.steps[5])))
        assertEquals(ScriptStatus.COMPLETED, r2.status)
        assertEquals(ScriptValue.Str("Hello Title"), r2.finalVariables["title"])
        assertTrue(session.closed)
    }

    @Test
    fun `browser open blocks non-http scheme (SSRF)`() {
        val session = FakeSession()
        val script = ScriptDefinition(
            id = "s", name = "n", version = 1,
            steps = listOf(ScriptStep.BrowserOpen("file:///etc/passwd"))
        )
        val result = engine(session).runSync(script)
        assertEquals(ScriptStatus.FAILED, result.status)
        assertTrue(result.errorMessage!!.contains("scheme"))
        assertTrue(session.opened.isEmpty())
    }

    @Test
    fun `browser wait timeout is a clear error`() {
        val session = FakeSession()
        session.evalQueue.add("timeout")  // первый eval — это wait по селектору (open не вызывает eval)
        val script = ScriptDefinition(
            id = "s", name = "n", version = 1,
            steps = listOf(
                ScriptStep.BrowserOpen("https://example.com"),
                ScriptStep.BrowserWait(".never", 100)
            )
        )
        val result = engine(session).runSync(script)
        assertEquals(ScriptStatus.FAILED, result.status)
        assertTrue(result.errorMessage!!.contains("timed out"))
    }

    @Test
    fun `browser wait polls selector until it appears`() {
        val session = FakeSession()
        session.evalQueue.add("false")
        session.evalQueue.add("false")
        session.evalQueue.add("true")
        val script = ScriptDefinition(
            id = "s", name = "n", version = 1,
            steps = listOf(
                ScriptStep.BrowserOpen("https://example.com"),
                ScriptStep.BrowserWait("#ready", 2_000)
            )
        )

        val result = engine(session).runSync(script)

        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertEquals(3, session.evals.size)
        assertTrue(session.evals.all { it.contains("querySelector") })
        assertTrue(session.evals.none { it.contains("Promise") })
    }

    @Test
    fun `URL guard blocks private and loopback IP literals`() {
        assertEquals(false, UrlGuard.checkSyntax("http://127.0.0.1/").valid)
        assertEquals(false, UrlGuard.checkSyntax("http://192.168.1.10/").valid)
        assertEquals(false, UrlGuard.checkSyntax("http://[::1]/").valid)
        assertEquals(true, UrlGuard.checkSyntax("https://example.com/").valid)
    }

    @Test
    fun `click on missing element fails with selector in message`() {
        val session = FakeSession()
        session.evalResult = "not-found"
        val script = ScriptDefinition(
            id = "s", name = "n", version = 1,
            steps = listOf(
                ScriptStep.BrowserOpen("https://example.com"),
                ScriptStep.BrowserClick(".missing")
            )
        )
        val result = engine(session).runSync(script)
        assertEquals(ScriptStatus.FAILED, result.status)
        assertTrue(result.errorMessage!!.contains(".missing"))
    }
}
