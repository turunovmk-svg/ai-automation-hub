package com.minis.aiautomationhub.script

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Регрессионные тесты P1-B (PC-11): resume не должен повторять
 * уже завершённые шаги, включая шаги внутри веток Condition.
 *
 * Ограничение архитектуры (документированный остаточный риск):
 * between выполнением побочного действия и записью checkpoint существует
 * окно неопределённости. При падении в этом окне внешнее действие МОЖЕТ
 * повториться. Exactly-once без идемпотентности внешнего API не гарантируется.
 */
class ScriptResumeRegressionTest {

    /** Счётчик внешних побочных эффектов («отправленных сообщений»). */
    private class CountingHost : ScriptHost {
        val sent = mutableListOf<String>()
        override fun postNotification(title: String, message: String) =
            HostResult(true, "ok").also { sent.add("$title|$message") }
        override fun launchApp(packageName: String) = HostResult(true, "ok")
        override fun openUrl(url: String) = HostResult(true, "ok")
        override fun executeHttp(request: HttpRequestSpec) = HttpResult(true, 200, "{}")
        override fun resolveSecret(name: String) = null
    }

    @Test
    fun `resume does not repeat completed top-level steps`() = runTest {
        val script = ScriptDefinition(
            id = "s1", name = "Последовательность",
            steps = listOf(
                ScriptStep.Notification("Ш1", "увед1", id = "a"),
                ScriptStep.Notification("Ш2", "увед2", id = "b"),
                ScriptStep.Notification("Ш3", "увед3", id = "c")
            )
        )
        // 1) Первый запуск доставляет первое уведомление и «падает»
        val host1 = CountingHost()
        var checkpoint: ExecutionCheckpoint? = null
        ScriptEngine(host1, confirmationHandler = { _, _ -> true }, checkpointListener = { idx, vars, completed ->
            checkpoint = ExecutionCheckpoint("s1", idx, vars, completed, workflowFingerprint = executionFingerprint(script))
        }, isCancelled = { host1.sent.size >= 1 }).execute(script)
        assertEquals(1, host1.sent.size)
        checkNotNull(checkpoint)

        // 2) Resume с этого чекпоинта: шаг A пропущен, B и C выполнены
        val host2 = CountingHost()
        val result = ScriptEngine(host2, confirmationHandler = { _, _ -> true }).execute(script, resumeFrom = checkpoint)
        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertEquals(2, host2.sent.size)
        assertTrue("Шаг B выполнен", host2.sent.any { it.contains("увед2") })
        assertTrue("Шаг C выполнен", host2.sent.any { it.contains("увед3") })
        assertFalse("Шаг A НЕ повторён", host2.sent.any { it.contains("увед1") })
    }

    @Test
    fun `resume inside condition branch does not repeat side effects`() = runTest {
        // Сценарий: Condition → onTrue содержит ДВА уведомления
        val script = ScriptDefinition(
            id = "s2", name = "Ветка с эффектами",
            steps = listOf(
                ScriptStep.SetVariable("score", ScriptValue.Num(50.0), id = "v1"),
                ScriptStep.Condition(
                    left = ScriptValue.Str("{{score}}"),
                    operator = ">=",
                    right = ScriptValue.Num(30.0),
                    onTrue = listOf(
                        ScriptStep.Notification("Доклад", "часть1", id = "t1"),
                        ScriptStep.Notification("Доклад", "часть2", id = "t2")
                    ),
                    onFalse = listOf(ScriptStep.Notification("Доклад", "мимо", id = "f1")),
                    id = "c1"
                )
            )
        )

        // 1) Запуск доставляет t1, затем отменяется сразу после его фиксации в checkpoint.
        val host1 = CountingHost()
        var checkpoint: ExecutionCheckpoint? = null
        ScriptEngine(host1, confirmationHandler = { _, _ -> true }, checkpointStateListener = { idx, vars, completed, secretDerived, inFlight ->
            checkpoint = ExecutionCheckpoint(
                "s2", idx, vars, completed,
                secretDerivedVariables = secretDerived,
                workflowFingerprint = executionFingerprint(script),
                inFlightStepIds = inFlight
            )
        }, isCancelled = { host1.sent.size >= 1 }).execute(script)
        assertEquals("Первое уведомление должно быть доставлено", 1, host1.sent.size)
        assertTrue("Родительская ветка остаётся в полёте до фиксации результата", checkpoint!!.inFlightStepIds.contains("c1"))
        assertTrue("Неоднозначный checkpoint не объявляет ветку завершённой", "c1" !in checkpoint!!.completedStepIds)

        // 2) Вложенный checkpoint неоднозначен: безопаснее остановиться, чем повторить эффект.
        val host2 = CountingHost()
        val result = ScriptEngine(host2).execute(script, resumeFrom = checkpoint)
        assertEquals(ScriptStatus.FAILED, result.status)
        assertEquals("AMBIGUOUS_IN_FLIGHT_STEP", result.error)
        assertTrue("При небезопасном resume новые эффекты не запускаются", host2.sent.isEmpty())
    }

    @Test
    fun `resume inside foreach fails closed instead of replaying side effects`() = runTest {
        // Цикл по 3 элементам: body — Notification. Падение после 2-й итерации.
        val script = ScriptDefinition(
            id = "s3", name = "Перебор",
            steps = listOf(
                ScriptStep.SetVariable(
                    "items",
                    ScriptValue.Str("a,b,c"),
                    id = "v1"
                ),
                ScriptStep.Foreach(
                    collectionVariable = "items",
                    itemVariable = "item",
                    body = listOf(
                        ScriptStep.Notification("Элемент", "{{item}}", id = "b1")
                    ),
                    id = "fe1"
                )
            )
        )
        val host1 = CountingHost()
        var checkpoint: ExecutionCheckpoint? = null
        // Падаем после 2-го уведомления (1-е — SetVariable, 2-е — body)
        ScriptEngine(host1, confirmationHandler = { _, _ -> true }, checkpointStateListener = { idx, vars, completed, secretDerived, inFlight ->
            checkpoint = ExecutionCheckpoint(
                "s3", idx, vars, completed,
                secretDerivedVariables = secretDerived,
                workflowFingerprint = executionFingerprint(script),
                inFlightStepIds = inFlight
            )
        }, isCancelled = { host1.sent.size >= 2 }).execute(script)

        assertEquals("Две первые итерации выполнены до отмены", 2, host1.sent.size)
        assertTrue("Незавершённый цикл помечен как выполняющийся", checkpoint!!.inFlightStepIds.contains("fe1"))
        val host2 = CountingHost()
        val result = ScriptEngine(host2).execute(script, resumeFrom = checkpoint)
        // Checkpoint не содержит номер итерации. Fail closed безопаснее,
        // чем повторно отправлять уже выполненные уведомления из тела цикла.
        assertEquals(ScriptStatus.FAILED, result.status)
        assertEquals("UNSAFE_CONTROL_FLOW_RESUME", result.error)
        assertTrue("При небезопасном resume новые эффекты не запускаются", host2.sent.isEmpty())
    }

    @Test
    fun `resume inside fixed loop fails closed instead of replaying side effects`() = runTest {
        val script = ScriptDefinition(
            id = "s-loop", name = "Fixed loop",
            steps = listOf(
                ScriptStep.Loop(
                    count = 3,
                    body = listOf(ScriptStep.Notification("Loop", "effect", id = "loop-effect")),
                    id = "loop-control"
                )
            )
        )
        val firstHost = CountingHost()
        var checkpoint: ExecutionCheckpoint? = null
        ScriptEngine(
            firstHost,
            confirmationHandler = { _, _ -> true },
            checkpointStateListener = { idx, vars, completed, secretDerived, inFlight ->
                checkpoint = ExecutionCheckpoint(
                    scriptId = script.id,
                    stepIndex = idx,
                    variables = vars,
                    completedStepIds = completed,
                    secretDerivedVariables = secretDerived,
                    workflowFingerprint = executionFingerprint(script),
                    inFlightStepIds = inFlight
                )
            },
            isCancelled = { firstHost.sent.isNotEmpty() }
        ).execute(script)

        assertEquals("The first iteration crossed the side-effect boundary", 1, firstHost.sent.size)
        assertTrue("The loop control remains ambiguous", checkpoint!!.inFlightStepIds.contains("loop-control"))
        assertFalse("The loop must not be marked complete", "loop-control" in checkpoint!!.completedStepIds)

        val resumedHost = CountingHost()
        val result = ScriptEngine(resumedHost).execute(script, resumeFrom = checkpoint)
        assertEquals(ScriptStatus.FAILED, result.status)
        assertEquals("UNSAFE_CONTROL_FLOW_RESUME", result.error)
        assertTrue("Resume must not replay any loop effect", resumedHost.sent.isEmpty())
    }

    @Test
    fun `resume rejects a checkpoint that marks a later top-level step complete`() = runTest {
        val script = ScriptDefinition(
            id = "gap-resume",
            name = "No skipped prefix",
            steps = listOf(
                ScriptStep.Notification("first", "must-run", id = "first"),
                ScriptStep.Notification("second", "must-not-be-skipped", id = "second")
            )
        )
        val host = CountingHost()
        val checkpoint = ExecutionCheckpoint(
            scriptId = script.id,
            stepIndex = 0,
            completedStepIds = setOf("second"),
            workflowFingerprint = executionFingerprint(script)
        )

        val result = ScriptEngine(host).execute(script, resumeFrom = checkpoint)

        assertEquals(ScriptStatus.FAILED, result.status)
        assertEquals("INVALID_RESUME_CHECKPOINT", result.error)
        assertTrue("Invalid progress must not trigger side effects", host.sent.isEmpty())
    }

    @Test
    fun `duplicate nested step IDs are rejected before checkpoint progress can alias actions`() {
        val duplicate = ScriptDefinition(
            id = "duplicate-ids",
            name = "Duplicate nested IDs",
            steps = listOf(
                ScriptStep.Condition(
                    left = ScriptValue.Num(1.0),
                    operator = "==",
                    right = ScriptValue.Num(1.0),
                    onTrue = listOf(ScriptStep.Log("first", id = "shared-id")),
                    onFalse = listOf(ScriptStep.Notification("title", "message", id = "shared-id")),
                    id = "condition"
                )
            )
        )
        // Exercise the public execution path: malformed IDs must be rejected before
        // any host-visible side effect, not merely caught by a standalone validator.
        val host = CountingHost()
        val result = ScriptEngine(host).execute(duplicate)
        assertEquals(ScriptStatus.FAILED, result.status)
        assertEquals("DUPLICATE_STEP_IDS", result.error)
        assertTrue("Duplicate IDs must be rejected before external actions", host.sent.isEmpty())
        assertFalse(hasUniqueStepIdsIterative(duplicate.steps))
        assertTrue(hasUniqueStepIdsIterative(listOf(ScriptStep.Log("valid", id = "unique"))))
    }

    @Test
    fun `completed nested steps require completed control parents`() {
        val branch = ScriptStep.Condition(
            left = ScriptValue.Num(1.0),
            operator = "==",
            right = ScriptValue.Num(1.0),
            onTrue = listOf(ScriptStep.Log("nested", id = "nested")),
            onFalse = emptyList(),
            id = "condition"
        )

        assertFalse(isCompletedProgressConsistent(listOf(branch), setOf("nested"), false))
        assertTrue(isCompletedProgressConsistent(listOf(branch), setOf("condition", "nested"), false))
    }

    @Test
    fun `repeated loop body steps cannot be marked as durable completions`() {
        val loop = ScriptStep.Loop(
            count = 2,
            body = listOf(ScriptStep.Log("iteration", id = "iteration-step")),
            id = "loop"
        )

        assertFalse(isCompletedProgressConsistent(listOf(loop), setOf("loop", "iteration-step"), false))
        assertTrue(isCompletedProgressConsistent(listOf(loop), setOf("loop"), false))
    }

    @Test
    fun `sequential checkpoints cannot skip an incomplete earlier step`() {
        val steps = listOf(
            ScriptStep.Log("first", id = "first"),
            ScriptStep.Log("second", id = "second")
        )
        assertFalse(isCompletedProgressConsistent(steps, setOf("second"), false))
        assertTrue(isCompletedProgressConsistent(steps, setOf("first"), false))
        assertTrue(isCompletedProgressConsistent(steps, setOf("second"), true))
    }

    @Test
    fun `checkpoint serialization round trip preserves completed ids and variables`() {
        val original = ExecutionCheckpoint(
            scriptId = "s4",
            stepIndex = 2,
            variables = mapOf("score" to ScriptValue.Num(42.0), "name" to ScriptValue.Str("abc")),
            completedStepIds = setOf("a", "b", "t1"),
            secretDerivedVariables = setOf("token"),
            workflowFingerprint = "test-fingerprint"
        )
        val json = ModelGson.gson.toJson(original)
        val back = ModelGson.gson.fromJson(json, ExecutionCheckpoint::class.java)
        assertEquals("s4", back.scriptId)
        assertEquals(2, back.stepIndex)
        assertEquals(setOf("a", "b", "t1"), back.completedStepIds)
        assertEquals(setOf("token"), back.secretDerivedVariables)
        assertEquals(42.0, (back.variables["score"] as ScriptValue.Num).value, 0.0001)
        assertEquals("abc", (back.variables["name"] as ScriptValue.Str).value)
    }

    @Test
    fun resumePreservesSecretTaintAndMasksRestoredValuesInLogs() = runTest {
        val secretValue = "server-issued-token-987"
        val script = ScriptDefinition(
            id = "secret-resume",
            name = "Secret resume",
            steps = listOf(ScriptStep.Log("token={{token}}", id = "log-token"))
        )
        val checkpoint = ExecutionCheckpoint(
            scriptId = "secret-resume",
            stepIndex = 0,
            variables = mapOf("token" to ScriptValue.Str(secretValue)),
            completedStepIds = emptySet(),
            secretDerivedVariables = setOf("token"),
            workflowFingerprint = executionFingerprint(script)
        )

        val json = ModelGson.gson.toJson(checkpoint)
        val restored = ModelGson.gson.fromJson(json, ExecutionCheckpoint::class.java)
        val result = ScriptEngine(CountingHost()).execute(script, resumeFrom = restored)

        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertFalse(result.log.any { it.contains(secretValue) })
        assertTrue(result.log.any { it.contains("token=***") })
    }
    @Test
    fun `old checkpoint format without completed ids resumes safely`() {
        // Старый формат: только scriptId/stepIndex/variables (без completedStepIds)
        val json = """{"scriptId":"s5","stepIndex":1,"variables":{"score":{"type":"num","value":5}}}"""
        val back = ModelGson.gson.fromJson(json, ExecutionCheckpoint::class.java)
        assertEquals("s5", back.scriptId)
        assertEquals(1, back.stepIndex)
        assertTrue("Пустой набор завершённых шагов — безопасное поведение",
            back.completedStepIds.isEmpty())
    }

    private fun <T> checkNotNull(v: T?): T {
        assertTrue("Значение не должно быть null", v != null)
        return v!!
    }
}