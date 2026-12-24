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
        ScriptEngine(host1, checkpointListener = { idx, vars, completed ->
            checkpoint = ExecutionCheckpoint("s1", idx, vars, completed, workflowFingerprint = executionFingerprint(script))
        }, isCancelled = { host1.sent.size >= 1 }).execute(script)
        assertEquals(1, host1.sent.size)
        checkNotNull(checkpoint)

        // 2) Resume с этого чекпоинта: шаг A пропущен, B и C выполнены
        val host2 = CountingHost()
        val result = ScriptEngine(host2).execute(script, resumeFrom = checkpoint)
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

        // 1) SetVariable не создаёт внешнего уведомления. После t1 фиксируем checkpoint
        // и отменяем выполнение до t2, чтобы проверить восстановление внутри Condition.
        val host1 = CountingHost()
        var checkpoint: ExecutionCheckpoint? = null
        ScriptEngine(host1, checkpointListener = { idx, vars, completed ->
            checkpoint = ExecutionCheckpoint("s2", idx, vars, completed, workflowFingerprint = executionFingerprint(script))
        }, isCancelled = { host1.sent.size >= 1 }).execute(script)
        assertEquals("Должно быть доставлено только первое уведомление t1", 1, host1.sent.size)
        assertTrue("t1 в чекпоинте", checkpoint!!.completedStepIds.contains("t1"))
        assertFalse("t2 НЕ в чекпоинте", checkpoint!!.completedStepIds.contains("t2"))

        // 2) Resume: t1 НЕ повторяется, t2 выполняется ровно один раз
        val host2 = CountingHost()
        val result = ScriptEngine(host2).execute(script, resumeFrom = checkpoint)
        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertEquals(1, host2.sent.size)
        assertEquals("Доклад|часть2", host2.sent.first())
    }

    @Test
    fun `foreach body progress survives resume`() = runTest {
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
        // После двух итераций checkpoint не содержит индекс итерации Foreach.
        // Resume обязан отказать безопасно, иначе уведомления для a и b будут отправлены повторно.
        ScriptEngine(host1, checkpointListener = { idx, vars, completed ->
            checkpoint = ExecutionCheckpoint("s3", idx, vars, completed, workflowFingerprint = executionFingerprint(script))
        }, isCancelled = { host1.sent.size >= 2 }).execute(script)
        assertEquals(listOf("Элемент|a", "Элемент|b"), host1.sent)

        val host2 = CountingHost()
        val result = ScriptEngine(host2).execute(script, resumeFrom = checkpoint)
        assertEquals(ScriptStatus.FAILED, result.status)
        assertEquals("UNSAFE_CONTROL_FLOW_RESUME", result.error)
        assertTrue("Небезопасное возобновление не должно повторять внешние действия", host2.sent.isEmpty())
    }

    @Test
    fun `checkpoint serialization round trip preserves completed ids and variables`() {
        val original = ExecutionCheckpoint(
            scriptId = "s4",
            stepIndex = 2,
            variables = mapOf("score" to ScriptValue.Num(42.0), "name" to ScriptValue.Str("abc")),
            completedStepIds = setOf("a", "b", "t1"),
            secretDerivedVariables = setOf("token"),
            workflowFingerprint = "round-trip-fingerprint"
        )
        val json = ModelGson.gson.toJson(original)
        val back = ModelGson.gson.fromJson(json, ExecutionCheckpoint::class.java)
        assertEquals("s4", back.scriptId)
        assertEquals(2, back.stepIndex)
        assertEquals(setOf("a", "b", "t1"), back.completedStepIds)
        assertEquals(setOf("token"), back.secretDerivedVariables)
        assertEquals("round-trip-fingerprint", back.workflowFingerprint)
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
    fun `presentation-only edits keep a checkpoint compatible`() = runTest {
        val original = ScriptDefinition(
            id = "presentation-resume",
            name = "Original name",
            steps = listOf(ScriptStep.Notification("title", "message", id = "notify")),
            layout = mapOf("notify" to NodePosition(24f, 40f))
        )
        val checkpoint = ExecutionCheckpoint(
            scriptId = original.id,
            stepIndex = 0,
            completedStepIds = setOf("notify"),
            workflowFingerprint = executionFingerprint(original)
        )
        val editedPresentation = original.copy(
            name = "Renamed workflow",
            status = ScriptStatus.COMPLETED,
            layout = mapOf("notify" to NodePosition(900f, 700f))
        )

        assertEquals(executionFingerprint(original), executionFingerprint(editedPresentation))
        val host = CountingHost()
        val result = ScriptEngine(host).execute(editedPresentation, resumeFrom = checkpoint)

        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertTrue("Completed side effect must remain skipped", host.sent.isEmpty())
    }

    @Test
    fun `executable edits invalidate a checkpoint before side effects`() = runTest {
        val original = ScriptDefinition(
            id = "changed-resume",
            name = "Workflow",
            steps = listOf(ScriptStep.Notification("title", "original", id = "notify"))
        )
        val checkpoint = ExecutionCheckpoint(
            scriptId = original.id,
            stepIndex = 0,
            completedStepIds = setOf("notify"),
            workflowFingerprint = executionFingerprint(original)
        )
        val editedExecution = original.copy(
            steps = listOf(ScriptStep.Notification("title", "changed", id = "notify"))
        )
        val host = CountingHost()

        val result = ScriptEngine(host).execute(editedExecution, resumeFrom = checkpoint)

        assertEquals(ScriptStatus.FAILED, result.status)
        assertEquals("INVALID_RESUME_CHECKPOINT", result.error)
        assertTrue("No external action may run with a stale checkpoint", host.sent.isEmpty())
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

    @Test
    fun terminalConditionalCheckpointRequiresCompletedLeafNode() = runTest {
        val script = ScriptDefinition(
            id = "invalid-terminal-graph-checkpoint",
            name = "Invalid terminal graph checkpoint",
            steps = listOf(
                ScriptStep.Condition(
                    left = ScriptValue.Num(1.0),
                    operator = "==",
                    right = ScriptValue.Num(1.0),
                    onTrue = emptyList(),
                    onFalse = emptyList(),
                    id = "condition"
                ),
                ScriptStep.Notification("TRUE", "must not run", id = "true-node"),
                ScriptStep.Notification("FALSE", "must not run", id = "false-node")
            ),
            connectionPorts = mapOf(
                "condition" to mapOf("true" to listOf("true-node"), "false" to listOf("false-node"))
            )
        )
        val checkpoint = ExecutionCheckpoint(
            scriptId = script.id,
            stepIndex = script.steps.size,
            completedStepIds = emptySet(),
            workflowFingerprint = executionFingerprint(script)
        )
        val host = CountingHost()
        val result = ScriptEngine(host).execute(script, resumeFrom = checkpoint)
        assertEquals(ScriptStatus.FAILED, result.status)
        assertEquals("INVALID_RESUME_CHECKPOINT", result.error)
        assertTrue("Invalid terminal checkpoint must not report false completion", host.sent.isEmpty())
    }

    @Test
    fun malformedTerminalGraphCheckpointWithNullCompletedIdsFailsClosed() = runTest {
        val script = ScriptDefinition(
            id = "null-terminal-graph-checkpoint",
            name = "Null terminal graph checkpoint",
            steps = listOf(
                ScriptStep.Condition(
                    left = ScriptValue.Num(1.0),
                    operator = "==",
                    right = ScriptValue.Num(1.0),
                    onTrue = emptyList(),
                    onFalse = emptyList(),
                    id = "condition"
                ),
                ScriptStep.Notification("TRUE", "must not run", id = "true-node"),
                ScriptStep.Notification("FALSE", "must not run", id = "false-node")
            ),
            connectionPorts = mapOf(
                "condition" to mapOf("true" to listOf("true-node"), "false" to listOf("false-node"))
            )
        )
        val json = """{"scriptId":"null-terminal-graph-checkpoint","stepIndex":3,"completedStepIds":null,"workflowFingerprint":"${executionFingerprint(script)}"}"""
        val malformed = ModelGson.gson.fromJson(json, ExecutionCheckpoint::class.java)
        val host = CountingHost()
        val result = ScriptEngine(host).execute(script, resumeFrom = malformed)
        assertEquals(ScriptStatus.FAILED, result.status)
        assertEquals("INVALID_RESUME_CHECKPOINT", result.error)
        assertTrue(host.sent.isEmpty())
    }

    @Test
    fun `malformed checkpoints are rejected before any external side effect`() = runTest {
        val script = ScriptDefinition(
            id = "invalid-checkpoint",
            name = "Checkpoint validation",
            steps = listOf(
                ScriptStep.Notification("first", "must-not-run", id = "notify-1"),
                ScriptStep.Notification("second", "must-not-run-either", id = "notify-2")
            )
        )
        val valid = ExecutionCheckpoint(
            scriptId = script.id,
            stepIndex = 0,
            variables = mapOf("safe" to ScriptValue.Str("value")),
            completedStepIds = emptySet(),
            workflowFingerprint = executionFingerprint(script)
        )
        val invalidCheckpoints = listOf(
            valid.copy(scriptId = "another-workflow"),
            valid.copy(workflowFingerprint = null),
            valid.copy(workflowFingerprint = "stale-fingerprint"),
            valid.copy(stepIndex = script.steps.size),
            valid.copy(completedStepIds = setOf("unknown-step")),
            valid.copy(secretDerivedVariables = setOf("missing-variable"))
        )

        invalidCheckpoints.forEachIndexed { index, checkpoint ->
            val host = CountingHost()
            val result = ScriptEngine(host).execute(script, resumeFrom = checkpoint)

            assertEquals("Invalid checkpoint #$index must fail closed", ScriptStatus.FAILED, result.status)
            assertEquals("Invalid checkpoint #$index must report a stable error",
                "INVALID_RESUME_CHECKPOINT", result.error)
            assertTrue("Invalid checkpoint #$index must not trigger external effects", host.sent.isEmpty())
        }
    }

    private fun <T> checkNotNull(v: T?): T {
        assertTrue("Значение не должно быть null", v != null)
        return v!!
    }

    @Test
    fun approvalIsRestoredOnlyForKnownPreExecutionFailures() {
        val preflightErrors = listOf(
            "ALREADY_RUNNING",
            "MISSING_SECRETS",
            "SECRET_PREFLIGHT_FAILED",
            "VALIDATION_FAILED",
            "RESUME_CHECKPOINT_MISSING_OR_INVALID"
        )
        preflightErrors.forEach { error ->
            assertTrue(
                "A known pre-execution failure must preserve the pending approval: $error",
                shouldRestorePendingConfirmationAfterApproval(
                    ExecutionResult(ScriptStatus.FAILED, error = error)
                )
            )
        }
        listOf(
            null,
            "CHECKPOINT_PERSISTENCE_FAILED",
            "CHECKPOINT_INVALIDATION_FAILED",
            "PENDING_CONFIRMATION_PERSISTENCE_FAILED",
            "NETWORK_ERROR",
            "ACTION_FAILED"
        ).forEach { error ->
            assertFalse(
                "Ambiguous post-start outcomes must not restore approval: $error",
                shouldRestorePendingConfirmationAfterApproval(
                    ExecutionResult(ScriptStatus.FAILED, error = error)
                )
            )
        }
    }

    @Test
    fun invalidatedCheckpointCannotResumeAndReplayASideEffect() = runTest {
        val script = ScriptDefinition(
            id = "invalidated-resume",
            name = "Must not replay",
            steps = listOf(ScriptStep.Notification("danger", "do not repeat", id = "send"))
        )
        val host = CountingHost()
        val checkpoint = ExecutionCheckpoint(
            scriptId = script.id,
            stepIndex = 0,
            completedStepIds = emptySet(),
            workflowFingerprint = executionFingerprint(script),
            invalidated = true
        )

        val result = ScriptEngine(host).execute(script, resumeFrom = checkpoint)

        assertEquals(ScriptStatus.FAILED, result.status)
        assertEquals("INVALID_RESUME_CHECKPOINT", result.error)
        assertTrue("Invalidated state must not execute side effects", host.sent.isEmpty())
    }

}