package com.minis.aiautomationhub.script

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Тесты чекпоинтов и resume: выполнение продолжается с нужного шага,
 * завершённые шаги не повторяются, чекпоинт удаляется после завершения.
 */
class CheckpointResumeTest {

    private class CountingHost : ScriptHost {
        val notifications = mutableListOf<String>()
        override fun postNotification(title: String, message: String): HostResult {
            notifications.add("$title:$message")
            return HostResult(true, "ok")
        }
        override fun launchApp(packageName: String): HostResult = HostResult(false, "no")
        override fun executeHttp(request: HttpRequestSpec): HttpResult = HttpResult(true, 200, "{}")
        override fun resolveSecret(name: String): String? = null
    }

    private fun script() = ScriptDefinition(
        id = "cp",
        name = "CP",
        version = 1,
        steps = listOf(
            ScriptStep.SetVariable("x", ScriptValue.Num(41.0)),
            ScriptStep.Notification("before", "x={{x}}"),
            ScriptStep.UserConfirmation("Продолжить?", listOf(ScriptStep.Notification("after", "ok")), emptyList()),
            ScriptStep.Notification("tail", "done")
        )
    )

    @Test
    fun `run pauses at confirmation and leaves checkpoint with variables`() {
        val store = InMemoryCheckpointStore()
        val host = CountingHost()
        val prompts = mutableListOf<String>()

        val result = ScriptEngine(stepExecutor = StepExecutor(ExecutionContext(), host = host))
            .runSync(script(), onConfirmationRequired = { prompts.add(it) }, checkpointStore = store, runId = "run-1")

        assertEquals(ScriptStatus.WAITING_CONFIRMATION, result.status)
        assertEquals(listOf("Продолжить?"), prompts)
        assertEquals(listOf("before:x=41"), host.notifications) // выполненные шаги не повторялись

        val cp = store.load("run-1")
        assertNotNull(cp)
        assertEquals(2, cp!!.nextStepIndex) // шаг подтверждения — следующий
        assertEquals(ScriptValue.Num(41.0), cp.variables["x"])
    }

    @Test
    fun `resume from checkpoint completes without re-running completed steps`() {
        val store = InMemoryCheckpointStore()
        val host = CountingHost()

        // "Процесс упал" после сохранения чекпоинта: первый движок просто брошен
        ScriptEngine(stepExecutor = StepExecutor(ExecutionContext(), host = host))
            .runSync(script(), onConfirmationRequired = {}, checkpointStore = store, runId = "run-2")
        val cp = store.load("run-2")!!

        // Новый движок (новый "процесс") продолжает с чекпоинта, подтверждение автоодобрено
        val host2 = CountingHost()
        val result = ScriptEngine(stepExecutor = StepExecutor(ExecutionContext(), host = host2))
            .runSync(
                script = script(),
                checkpointStore = store,
                runId = "run-2",
                startIndex = cp.nextStepIndex,
                initialVariables = cp.variables,
                autoConfirm = true
            )

        assertEquals(ScriptStatus.COMPLETED, result.status)
        // "before" выполнился ровно один раз (в первом run), "after" и "tail" — при resume
        assertEquals(listOf("after:ok", "tail:done"), host2.notifications)
        assertEquals(ScriptValue.Num(41.0), result.finalVariables["x"]) // переменная восстановлена
        // Чекпоинт удалён после завершения
        assertNull(store.load("run-2"))
    }

    @Test
    fun `checkpoint survives engine abandonment (process death simulation)`() {
        val store = InMemoryCheckpointStore()
        val host = CountingHost()
        ScriptEngine(stepExecutor = StepExecutor(ExecutionContext(), host = host))
            .runSync(script(), onConfirmationRequired = {}, checkpointStore = store, runId = "run-3")
        // движок не завершил run (брошен) — чекпоинт на месте
        assertNotNull(store.load("run-3"))
        assertEquals(1, store.listForScript("cp").size)
        store.deleteForScript("cp")
        assertTrue(store.listForScript("cp").isEmpty())
    }

    @Test
    fun `variables survive json round trip`() {
        val vars = mapOf(
            "num" to ScriptValue.Num(3.5),
            "int" to ScriptValue.Num(7.0),
            "flag" to ScriptValue.Bool(true),
            "text" to ScriptValue.Str("{{x}}"),
            "nothing" to ScriptValue.Null
        )
        val json = ScriptJsonParser.serializeVariables(vars)
        assertEquals(vars, ScriptJsonParser.parseVariables(json))
    }

    @Test
    fun `safe parse returns null for corrupted json and parses valid`() {
        assertNull(ScriptJsonParser.parseScriptRowSafe("{broken json"))
        assertNull(ScriptJsonParser.parseScriptRowSafe(""))
        val ok = ScriptJsonParser.parseScriptRowSafe(
            """{"id":"a","name":"n","version":1,"steps":[{"type":"delay","ms":1}]}"""
        )
        assertNotNull(ok)
        assertEquals("a", ok!!.id)
    }
}
