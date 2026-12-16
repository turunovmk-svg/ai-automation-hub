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
            checkpoint = ExecutionCheckpoint("s1", idx, vars, completed, workflowFingerprint = workflowFingerprint(script))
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
    fun `execution start listener fires once before first active step`() = runTest {
        val script = ScriptDefinition(
            id = "start-marker", name = "Старт",
            steps = listOf(
                ScriptStep.Notification("Первое", "одно", id = "first"),
                ScriptStep.Notification("Второе", "два", id = "second")
            )
        )
        val host = CountingHost()
        var notifications = 0
        var sentBeforeFirstStep = -1
        val result = ScriptEngine(
            host,
            executionStartListener = {
                notifications++
                sentBeforeFirstStep = host.sent.size
            }
        ).execute(script)

        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertEquals("Listener вызывается один раз", 1, notifications)
        assertEquals("Маркер срабатывает до первого внешнего эффекта", 0, sentBeforeFirstStep)
        assertEquals(2, host.sent.size)
    }

    @Test
    fun `resume start marker fires before first incomplete step only`() = runTest {
        val script = ScriptDefinition(
            id = "resume-start-marker", name = "Возобновление",
            steps = listOf(
                ScriptStep.Notification("Уже выполнено", "не повторять", id = "done"),
                ScriptStep.Notification("Нужно выполнить", "один раз", id = "pending")
            )
        )
        val checkpoint = ExecutionCheckpoint(
            scriptId = script.id,
            stepIndex = 1,
            variables = emptyMap(),
            completedStepIds = setOf("done"),
            workflowFingerprint = workflowFingerprint(script),
            resumeSafe = true
        )
        val host = CountingHost()
        var notifications = 0
        var sentAtStart = -1
        val result = ScriptEngine(
            host,
            executionStartListener = {
                notifications++
                sentAtStart = host.sent.size
            }
        ).execute(script, resumeFrom = checkpoint)

        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertEquals(1, notifications)
        assertEquals("Маркер до первого незавершённого действия", 0, sentAtStart)
        assertEquals(1, host.sent.size)
        assertTrue(host.sent.single().contains("один раз"))
        assertFalse(host.sent.any { it.contains("не повторять") })
    }

    @Test
    fun `invalid resume checkpoint fails before execution start`() = runTest {
        val script = ScriptDefinition(
            id = "invalid-resume-marker", name = "Неверная контрольная точка",
            steps = listOf(
                ScriptStep.Notification("Не отправлять", "контрольная точка неверна", id = "only")
            )
        )
        val checkpoint = ExecutionCheckpoint(
            scriptId = script.id,
            stepIndex = 0,
            variables = emptyMap(),
            completedStepIds = emptySet(),
            workflowFingerprint = "not-the-current-workflow",
            resumeSafe = true
        )
        val host = CountingHost()
        var notifications = 0
        val result = ScriptEngine(
            host,
            executionStartListener = { notifications++ }
        ).execute(script, resumeFrom = checkpoint)

        assertEquals(ScriptStatus.FAILED, result.status)
        assertEquals("Проверка контрольной точки не должна начинать выполнение", 0, notifications)
        assertTrue("Никакие внешние действия не должны запускаться", host.sent.isEmpty())
    }

    @Test
    fun `cancelled before first step does not signal execution start`() = runTest {
        val script = ScriptDefinition(
            id = "cancel-before-start", name = "Отмена до старта",
            steps = listOf(ScriptStep.Notification("Тест", "не отправлять", id = "only"))
        )
        val host = CountingHost()
        var notifications = 0
        val result = ScriptEngine(
            host,
            isCancelled = { true },
            executionStartListener = { notifications++ }
        ).execute(script)

        assertEquals(ScriptStatus.CANCELLED, result.status)
        assertEquals("Маркер не должен срабатывать до проверки отмены", 0, notifications)
        assertTrue("Внешнее действие не запускалось", host.sent.isEmpty())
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

        // 1) Запуск доставляет v1 + t1, затем падает (имитация через отмену после 2уведомлений)
        val host1 = CountingHost()
        var checkpoint: ExecutionCheckpoint? = null
        ScriptEngine(host1, checkpointListener = { idx, vars, completed ->
            checkpoint = ExecutionCheckpoint("s2", idx, vars, completed, workflowFingerprint = workflowFingerprint(script))
        }, isCancelled = { host1.sent.size >= 2 }).execute(script)
        assertEquals("Оба уведомления уже были доставлены до отмены", 2, host1.sent.size)
        assertTrue("t1 в чекпоинте", checkpoint!!.completedStepIds.contains("t1"))
        assertTrue("Уже выполненный t2 тоже должен быть в чекпоинте", checkpoint!!.completedStepIds.contains("t2"))

        // 2) Resume: оба успешно выполненных вложенных шага пропускаются.
        // Нельзя повторно отправлять t2 только потому, что отмена пришла после его эффекта.
        val host2 = CountingHost()
        val result = ScriptEngine(host2).execute(script, resumeFrom = checkpoint)
        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertTrue("Продолжение не должно повторять ни t1, ни t2", host2.sent.isEmpty())
    }

    @Test
    fun `foreach checkpoint fails closed rather than replaying completed side effects`() = runTest {
        val script = ScriptDefinition(
            id = "s3", name = "Перебор",
            steps = listOf(
                ScriptStep.SetVariable("items", ScriptValue.Str("a,b,c"), id = "v1"),
                ScriptStep.Foreach(
                    collectionVariable = "items",
                    itemVariable = "item",
                    body = listOf(ScriptStep.Notification("Элемент", "{{item}}", id = "b1")),
                    id = "fe1"
                )
            )
        )
        val host1 = CountingHost()
        var checkpoint: ExecutionCheckpoint? = null
        ScriptEngine(
            host1,
            checkpointStateListener = { idx, vars, completed, secretDerived, resumeSafe ->
                checkpoint = ExecutionCheckpoint(
                    "s3", idx, vars, completed, secretDerived,
                    workflowFingerprint(script), resumeSafe
                )
            },
            isCancelled = { host1.sent.size >= 2 }
        ).execute(script)

        assertEquals("Два внешних действия уже произошли до отмены", 2, host1.sent.size)
        assertEquals("Контрольная точка внутри цикла не должна считаться безопасной", false, checkpoint!!.resumeSafe)

        val host2 = CountingHost()
        val result = ScriptEngine(host2).execute(script, resumeFrom = checkpoint)
        assertEquals(ScriptStatus.FAILED, result.status)
        assertEquals("INVALID_RESUME_CHECKPOINT", result.error)
        assertTrue("Повторный запуск остановлен до внешних действий", host2.sent.isEmpty())
    }

    @Test
    fun `checkpoint serialization round trip preserves completed ids and variables`() {
        val original = ExecutionCheckpoint(
            scriptId = "s4",
            stepIndex = 2,
            variables = mapOf("score" to ScriptValue.Num(42.0), "name" to ScriptValue.Str("abc")),
            completedStepIds = setOf("a", "b", "t1"),
            secretDerivedVariables = setOf("token"),
            workflowFingerprint = "test-hash"
        )
        val json = ModelGson.gson.toJson(original)
        val back = ModelGson.gson.fromJson(json, ExecutionCheckpoint::class.java)
        assertEquals("s4", back.scriptId)
        assertEquals(2, back.stepIndex)
        assertEquals(setOf("a", "b", "t1"), back.completedStepIds)
        assertEquals(setOf("token"), back.secretDerivedVariables)
        assertEquals("test-hash", back.workflowFingerprint)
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
            workflowFingerprint = workflowFingerprint(script)
        )

        val json = ModelGson.gson.toJson(checkpoint)
        val restored = ModelGson.gson.fromJson(json, ExecutionCheckpoint::class.java)
        val result = ScriptEngine(CountingHost()).execute(script, resumeFrom = restored)

        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertFalse(result.log.any { it.contains(secretValue) })
        assertTrue(result.log.any { it.contains("token=***") })
    }
    @Test
    fun `workflow fingerprint changes when saved workflow identity or version changes`() {
        val base = ScriptDefinition(
            id = "fingerprint-id",
            name = "Original name",
            version = 1,
            steps = listOf(ScriptStep.Log("same steps", id = "log-1"))
        )
        assertTrue(workflowFingerprint(base) != workflowFingerprint(base.copy(name = "Renamed")))
        assertTrue(workflowFingerprint(base) != workflowFingerprint(base.copy(version = 2)))
        assertTrue(workflowFingerprint(base) != workflowFingerprint(base.copy(id = "different-id")))
        assertTrue(workflowFingerprint(base) != workflowFingerprint(
            base.copy(connections = mapOf("log-1" to listOf("next-step")))
        ))
    }

    @Test
    fun `resume rejects checkpoint that would skip an unfinished top-level step`() = runTest {
        val script = ScriptDefinition(
            id = "inconsistent-progress",
            name = "Inconsistent checkpoint cursor",
            steps = listOf(
                ScriptStep.Log("must not be skipped", id = "first"),
                ScriptStep.Notification("title", "side effect", id = "second")
            )
        )
        // Cursor points at step 2, but the checkpoint does not prove step 1 completed.
        // Old logic would skip step 1 because its index is below startIndex.
        val checkpoint = ExecutionCheckpoint(
            scriptId = script.id,
            stepIndex = 1,
            completedStepIds = emptySet(),
            workflowFingerprint = workflowFingerprint(script),
            resumeSafe = true
        )

        val host = CountingHost()
        val result = ScriptEngine(host).execute(script, resumeFrom = checkpoint)

        assertEquals(ScriptStatus.FAILED, result.status)
        assertEquals("INVALID_RESUME_CHECKPOINT", result.error)
        assertTrue("No side effect may run from an inconsistent cursor", host.sent.isEmpty())
        assertFalse("An earlier unfinished step must not be silently skipped", result.log.contains("must not be skipped"))
    }

    @Test
    fun `resume rejects checkpoint claiming a future top-level or nested step completed`() = runTest {
        val script = ScriptDefinition(
            id = "future-progress",
            name = "Future progress",
            steps = listOf(
                ScriptStep.Log("first", id = "first"),
                ScriptStep.Condition(
                    left = ScriptValue.Num(1.0),
                    operator = ">=",
                    right = ScriptValue.Num(1.0),
                    onTrue = listOf(ScriptStep.Notification("title", "must run", id = "future-nested")),
                    id = "future-parent"
                )
            )
        )
        val checkpoint = ExecutionCheckpoint(
            scriptId = script.id,
            stepIndex = 0,
            completedStepIds = setOf("future-nested"),
            workflowFingerprint = workflowFingerprint(script),
            resumeSafe = true
        )

        val host = CountingHost()
        val result = ScriptEngine(host).execute(script, resumeFrom = checkpoint)

        assertEquals(ScriptStatus.FAILED, result.status)
        assertEquals("INVALID_RESUME_CHECKPOINT", result.error)
        assertTrue("A future nested action must not be silently skipped", host.sent.isEmpty())
    }

    @Test
    fun `resume rejects nested checkpoint that skips an unfinished earlier sibling`() = runTest {
        val script = ScriptDefinition(
            id = "nested-order",
            name = "Nested checkpoint ordering",
            steps = listOf(
                ScriptStep.Condition(
                    left = ScriptValue.Num(1.0),
                    operator = ">=",
                    right = ScriptValue.Num(1.0),
                    onTrue = listOf(
                        ScriptStep.Notification("title", "first must run", id = "nested-first"),
                        ScriptStep.Notification("title", "second claimed done", id = "nested-second")
                    ),
                    onFalse = emptyList(),
                    id = "condition"
                )
            )
        )
        val checkpoint = ExecutionCheckpoint(
            scriptId = script.id,
            stepIndex = 0,
            completedStepIds = setOf("nested-second"),
            workflowFingerprint = workflowFingerprint(script),
            resumeSafe = true
        )

        val host = CountingHost()
        val result = ScriptEngine(host).execute(script, resumeFrom = checkpoint)

        assertEquals(ScriptStatus.FAILED, result.status)
        assertEquals("INVALID_RESUME_CHECKPOINT", result.error)
        assertTrue("An out-of-order nested checkpoint must not skip the earlier action", host.sent.isEmpty())
    }

    @Test
    fun `resume rejects checkpoint claiming both mutually exclusive branches completed`() = runTest {
        val script = ScriptDefinition(
            id = "conflicting-branches",
            name = "Conflicting branch progress",
            steps = listOf(
                ScriptStep.Condition(
                    left = ScriptValue.Num(1.0),
                    operator = ">=",
                    right = ScriptValue.Num(1.0),
                    onTrue = listOf(ScriptStep.Notification("title", "true branch", id = "true-child")),
                    onFalse = listOf(ScriptStep.Notification("title", "false branch", id = "false-child")),
                    id = "condition"
                )
            )
        )
        val checkpoint = ExecutionCheckpoint(
            scriptId = script.id,
            stepIndex = 0,
            completedStepIds = setOf("true-child", "false-child"),
            workflowFingerprint = workflowFingerprint(script),
            resumeSafe = true
        )

        val host = CountingHost()
        val result = ScriptEngine(host).execute(script, resumeFrom = checkpoint)

        assertEquals(ScriptStatus.FAILED, result.status)
        assertEquals("INVALID_RESUME_CHECKPOINT", result.error)
        assertTrue("Conflicting branch state must not skip the selected side", host.sent.isEmpty())
    }

    @Test
    fun `resume rejects checkpoint claiming both confirmation outcomes completed`() = runTest {
        val script = ScriptDefinition(
            id = "conflicting-confirmation",
            name = "Conflicting confirmation progress",
            steps = listOf(
                ScriptStep.UserConfirmation(
                    prompt = "Continue?",
                    onConfirm = listOf(ScriptStep.Notification("title", "confirmed", id = "confirmed-child")),
                    onCancel = listOf(ScriptStep.Notification("title", "cancelled", id = "cancelled-child")),
                    id = "confirmation"
                )
            )
        )
        val checkpoint = ExecutionCheckpoint(
            scriptId = script.id,
            stepIndex = 0,
            completedStepIds = setOf("confirmed-child", "cancelled-child"),
            workflowFingerprint = workflowFingerprint(script),
            resumeSafe = true
        )

        val host = CountingHost()
        val result = ScriptEngine(host).execute(script, resumeFrom = checkpoint)

        assertEquals(ScriptStatus.FAILED, result.status)
        assertEquals("INVALID_RESUME_CHECKPOINT", result.error)
        assertTrue("Conflicting confirmation state must not run either outcome", host.sent.isEmpty())
    }

    @Test
    fun `resume rejects workflows with duplicate stable step IDs`() = runTest {
        val script = ScriptDefinition(
            id = "duplicate-resume",
            name = "Ambiguous IDs",
            steps = listOf(
                ScriptStep.Log("first", id = "duplicate"),
                ScriptStep.Notification("title", "second", id = "duplicate")
            )
        )
        val checkpoint = ExecutionCheckpoint(
            scriptId = script.id,
            stepIndex = 0,
            variables = emptyMap(),
            completedStepIds = setOf("duplicate"),
            workflowFingerprint = workflowFingerprint(script)
        )

        val result = ScriptEngine(CountingHost()).execute(script, resumeFrom = checkpoint)

        assertEquals(ScriptStatus.FAILED, result.status)
        assertEquals("INVALID_RESUME_CHECKPOINT", result.error)
    }

    @Test
    fun `resume rejects checkpoint after workflow metadata changes`() = runTest {
        val original = ScriptDefinition(
            id = "versioned",
            name = "Workflow",
            version = 1,
            steps = listOf(ScriptStep.Log("do not replay", id = "step-1"))
        )
        val checkpoint = ExecutionCheckpoint(
            scriptId = original.id,
            stepIndex = 0,
            variables = emptyMap(),
            completedStepIds = emptySet(),
            workflowFingerprint = workflowFingerprint(original)
        )
        val changed = original.copy(version = 2)
        val result = ScriptEngine(CountingHost()).execute(changed, resumeFrom = checkpoint)
        assertEquals(ScriptStatus.FAILED, result.status)
        assertEquals("INVALID_RESUME_CHECKPOINT", result.error)
        assertFalse(result.log.contains("do not replay"))
    }

    @Test
    fun `checkpoint serialization round trip preserves unsafe resume flag`() {
        val original = ExecutionCheckpoint(
            scriptId = "unsafe-loop",
            stepIndex = 0,
            workflowFingerprint = "valid-hash",
            resumeSafe = false
        )
        val restored = ModelGson.gson.fromJson(
            ModelGson.gson.toJson(original),
            ExecutionCheckpoint::class.java
        )
        assertFalse("Unsafe state must survive persistence", restored.resumeSafe)
    }

    @Test
    fun `checkpoint missing resumeSafe is treated as unsafe`() = runTest {
        val script = ScriptDefinition(
            id = "legacy-loop",
            name = "Old checkpoint format",
            steps = listOf(ScriptStep.Log("must not execute", id = "step-1"))
        )
        // This represents a checkpoint written by a serializer that did not know
        // the resumeSafe field. The fingerprint is valid, isolating this validation.
        val json = """{"scriptId":"legacy-loop","stepIndex":0,"variables":{},"completedStepIds":[],"secretDerivedVariables":[],"workflowFingerprint":"${workflowFingerprint(script)}"}"""
        val checkpoint = ModelGson.gson.fromJson(json, ExecutionCheckpoint::class.java)
        assertFalse("Missing safety metadata must fail closed", checkpoint.resumeSafe)

        val result = ScriptEngine(CountingHost()).execute(script, resumeFrom = checkpoint)
        assertEquals(ScriptStatus.FAILED, result.status)
        assertEquals("INVALID_RESUME_CHECKPOINT", result.error)
        assertFalse(result.log.contains("must not execute"))
    }

    @Test
    fun `legacy checkpoint without workflow fingerprint cannot resume`() = runTest {
        // Старый формат не связывает контрольную точку с точным содержимым сценария.
        val json = """{"scriptId":"s5","stepIndex":0,"variables":{},"completedStepIds":[]}"""
        val checkpoint = ModelGson.gson.fromJson(json, ExecutionCheckpoint::class.java)
        val script = ScriptDefinition(
            id = "s5",
            name = "Legacy checkpoint",
            steps = listOf(ScriptStep.Log("must not execute", id = "s5-step"))
        )

        val result = ScriptEngine(CountingHost()).execute(script, resumeFrom = checkpoint)

        assertEquals(ScriptStatus.FAILED, result.status)
        assertEquals("INVALID_RESUME_CHECKPOINT", result.error)
        assertFalse(result.log.contains("must not execute"))
    }

    @Test
    fun `pending approval restores for failed preflight before any step starts`() {
        assertTrue(shouldRestorePendingConfirmation(false, ScriptStatus.FAILED))
        assertTrue(shouldRestorePendingConfirmation(false, ScriptStatus.CANCELLED))
    }

    @Test
    fun `pending approval is not restored after execution has started`() {
        assertFalse(shouldRestorePendingConfirmation(true, ScriptStatus.FAILED))
        assertFalse(shouldRestorePendingConfirmation(true, ScriptStatus.CANCELLED))
    }

    @Test
    fun `pending approval is not restored for nonterminal results`() {
        assertFalse(shouldRestorePendingConfirmation(false, ScriptStatus.WAITING_CONFIRMATION))
        assertFalse(shouldRestorePendingConfirmation(false, ScriptStatus.COMPLETED))
    }

    @Test
    fun `pending approval restoration policy is exhaustive across every status`() {
        ScriptStatus.values().forEach { status ->
            val expected = status == ScriptStatus.FAILED || status == ScriptStatus.CANCELLED
            assertEquals(
                "Before any step starts, restoration policy for $status",
                expected,
                shouldRestorePendingConfirmation(false, status)
            )
            assertFalse(
                "After execution starts, restoration must be forbidden for $status",
                shouldRestorePendingConfirmation(true, status)
            )
        }
    }

    private fun <T> checkNotNull(v: T?): T {
        assertTrue("Значение не должно быть null", v != null)
        return v!!
    }
}