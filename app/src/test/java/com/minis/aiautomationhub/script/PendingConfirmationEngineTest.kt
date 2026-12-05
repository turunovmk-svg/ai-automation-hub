package com.minis.aiautomationhub.script

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Тесты поведения user-confirmation в runSync:
 * с обработчиком — WAITING_CONFIRMATION, без — ошибка (обратная совместимость).
 */
class PendingConfirmationEngineTest {

    private fun scriptWithConfirmation() = ScriptDefinition(
        id = "conf",
        name = "Conf",
        version = 1,
        steps = listOf(
            ScriptStep.SetVariable("x", ScriptValue.Num(1.0)),
            ScriptStep.UserConfirmation("Продолжить?", emptyList(), emptyList()),
            ScriptStep.Notification("done", "ok")
        )
    )

    @Test
    fun `runSync with confirmation handler pauses with WAITING_CONFIRMATION`() {
        val prompts = mutableListOf<String>()
        val result = ScriptEngine(stepExecutor = StepExecutor(ExecutionContext()))
            .runSync(scriptWithConfirmation(), onConfirmationRequired = { prompt -> prompts.add(prompt) })

        assertEquals(ScriptStatus.WAITING_CONFIRMATION, result.status)
        assertEquals(listOf("Продолжить?"), prompts)
        assertNull(result.errorMessage)
        // Выполнился один шаг до подтверждения
        assertEquals(0, result.completedStepIndex)
        assertEquals(ScriptValue.Num(1.0), result.finalVariables["x"])
    }

    @Test
    fun `runSync without handler fails confirmation step (backward compatible)`() {
        val result = ScriptEngine(stepExecutor = StepExecutor(ExecutionContext()))
            .runSync(scriptWithConfirmation())
        assertEquals(ScriptStatus.FAILED, result.status)
        assertTrue(result.errorMessage!!.contains("requires UI"))
    }

    @Test
    fun `trigger spec validation and matching`() {
        val boot = EventTrigger("t1", "s1", EventTriggerType.BOOT_COMPLETED, null)
        assertTrue(boot.matches(TriggerEvent(EventTriggerType.BOOT_COMPLETED)))
        assertTrue(!boot.matches(TriggerEvent(EventTriggerType.PACKAGE_ADDED, "com.x")))

        val pkg = EventTrigger("t2", "s1", EventTriggerType.PACKAGE_ADDED, "com.example.app")
        assertTrue(pkg.matches(TriggerEvent(EventTriggerType.PACKAGE_ADDED, "com.example.app")))
        assertTrue(!pkg.matches(TriggerEvent(EventTriggerType.PACKAGE_ADDED, "com.other")))
        assertTrue(!pkg.matches(TriggerEvent(EventTriggerType.PACKAGE_REMOVED, "com.example.app")))

        val disabled = pkg.copy(enabled = false)
        assertTrue(!disabled.matches(TriggerEvent(EventTriggerType.PACKAGE_ADDED, "com.example.app")))

        // packageFilter обязателен для событий пакетов
        try {
            EventTrigger("t3", "s1", EventTriggerType.PACKAGE_ADDED, null)
            org.junit.Assert.fail("expected exception")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("packageFilter"))
        }
        // и валиден как имя пакета
        EventTrigger.validatePackageFilter("com.example.app")
        try {
            EventTrigger.validatePackageFilter("bad package!")
            org.junit.Assert.fail("expected exception")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("Некорректное имя пакета"))
        }
    }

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

    @Test
    fun `nested confirmation in condition branch pauses in background and resumes with autoConfirm`() {
        val store = InMemoryCheckpointStore()
        val script = ScriptDefinition(
            id = "nested-conf",
            name = "Nested",
            version = 1,
            steps = listOf(
                ScriptStep.SetVariable("x", ScriptValue.Num(1.0)),
                ScriptStep.Condition(
                    left = ScriptValue.Str("{{x}}"),
                    operator = "==",
                    right = ScriptValue.Num(1.0),
                    onTrue = listOf(
                        ScriptStep.UserConfirmation(
                            "ok?",
                            onConfirm = listOf(ScriptStep.Notification("nested-ok", "done")),
                            onCancel = emptyList()
                        )
                    ),
                    onFalse = emptyList()
                ),
                ScriptStep.Notification("tail", "end")
            )
        )

        // Фоновый запуск: пауза на вложенном подтверждении
        val prompts = mutableListOf<String>()
        val host1 = CountingHost()
        val r1 = ScriptEngine(stepExecutor = StepExecutor(ExecutionContext(), host = host1))
            .runSync(script, onConfirmationRequired = { prompts.add(it) }, checkpointStore = store, runId = "run-n1")
        assertEquals(ScriptStatus.WAITING_CONFIRMATION, r1.status)
        assertEquals(listOf("ok?"), prompts)
        assertTrue(host1.notifications.isEmpty()) // ветка onTrue ещё не выполнялась

        // Resume с чекпоинта: вложенное подтверждение одобрено автоматически
        val cp = store.load("run-n1")!!
        assertEquals(1, cp.nextStepIndex)
        val host2 = CountingHost()
        val r2 = ScriptEngine(stepExecutor = StepExecutor(ExecutionContext(), host = host2))
            .runSync(
                script = script,
                checkpointStore = store,
                runId = "run-n1",
                startIndex = cp.nextStepIndex,
                initialVariables = cp.variables,
                autoConfirm = true
            )
        assertEquals(ScriptStatus.COMPLETED, r2.status)
        assertEquals(listOf("nested-ok:done", "tail:end"), host2.notifications)
        assertNull(store.load("run-n1"))
    }

    @Test
    fun `nested confirmation inside loop pauses and resumes for every iteration`() {
        val store = InMemoryCheckpointStore()
        val script = ScriptDefinition(
            id = "loop-conf",
            name = "LoopConf",
            version = 1,
            steps = listOf(
                ScriptStep.SetVariable("items", ScriptValue.Str("[1,2]")),
                ScriptStep.ForEach(
                    "items", "item",
                    listOf(
                        ScriptStep.UserConfirmation(
                            "item {{item}}?",
                            onConfirm = listOf(ScriptStep.Notification("approved", "{{item}}")),
                            onCancel = emptyList()
                        )
                    )
                )
            )
        )

        val prompts = mutableListOf<String>()
        val r1 = ScriptEngine(stepExecutor = StepExecutor(ExecutionContext(), host = CountingHost()))
            .runSync(script, onConfirmationRequired = { prompts.add(it) }, checkpointStore = store, runId = "run-n2")
        assertEquals(ScriptStatus.WAITING_CONFIRMATION, r1.status)
        assertEquals(listOf("item 1?"), prompts)

        val cp = store.load("run-n2")!!
        val host2 = CountingHost()
        val r2 = ScriptEngine(stepExecutor = StepExecutor(ExecutionContext(), host = host2))
            .runSync(
                script = script,
                checkpointStore = store,
                runId = "run-n2",
                startIndex = cp.nextStepIndex,
                initialVariables = cp.variables,
                autoConfirm = true
            )
        assertEquals(ScriptStatus.COMPLETED, r2.status)
        // Обе итерации подтверждены автоматически
        assertEquals(listOf("approved:1", "approved:2"), host2.notifications)
    }

    @Test
    fun `runSync with confirmationHandler blocks and runs onConfirm branch on approve`() {
        val host = CountingHost()
        val script = ScriptDefinition(
            id = "fg",
            name = "FG",
            version = 1,
            steps = listOf(
                ScriptStep.UserConfirmation(
                    "ok?",
                    onConfirm = listOf(ScriptStep.Notification("yes", "approved")),
                    onCancel = listOf(ScriptStep.Notification("no", "rejected"))
                ),
                ScriptStep.Notification("tail", "end")
            )
        )
        val engine = ScriptEngine(
            stepExecutor = StepExecutor(ExecutionContext(), host = host),
            confirmationHandler = object : UserConfirmationHandler {
                override fun requestConfirmation(prompt: String, callback: (Boolean) -> Unit) {
                    callback(true) // пользователь нажал «Подтвердить»
                }
            }
        )
        val result = engine.runSync(script)
        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertEquals(listOf("yes:approved", "tail:end"), host.notifications)
    }

    @Test
    fun `runSync with confirmationHandler runs onCancel branch on reject`() {
        val host = CountingHost()
        val script = ScriptDefinition(
            id = "fg2",
            name = "FG2",
            version = 1,
            steps = listOf(
                ScriptStep.UserConfirmation(
                    "ok?",
                    onConfirm = listOf(ScriptStep.Notification("yes", "approved")),
                    onCancel = listOf(ScriptStep.Notification("no", "rejected"))
                )
            )
        )
        val engine = ScriptEngine(
            stepExecutor = StepExecutor(ExecutionContext(), host = host),
            confirmationHandler = object : UserConfirmationHandler {
                override fun requestConfirmation(prompt: String, callback: (Boolean) -> Unit) {
                    callback(false) // пользователь нажал «Отклонить»
                }
            }
        )
        val result = engine.runSync(script)
        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertEquals(listOf("no:rejected"), host.notifications)
    }

    @Test
    fun `nested confirmation in foreground blocks via handler too`() {
        val host = CountingHost()
        val script = ScriptDefinition(
            id = "fg3",
            name = "FG3",
            version = 1,
            steps = listOf(
                ScriptStep.Condition(
                    left = ScriptValue.Str("{{x}}"),
                    operator = "==",
                    right = ScriptValue.Num(1.0),
                    onTrue = listOf(
                        ScriptStep.UserConfirmation(
                            "nested?",
                            onConfirm = listOf(ScriptStep.Notification("nested-yes", "ok")),
                            onCancel = emptyList()
                        )
                    ),
                    onFalse = emptyList()
                ),
                ScriptStep.SetVariable("x", ScriptValue.Num(1.0))
            )
        )
        // x ещё не задан на момент условия — положим до условия
        val script2 = script.copy(steps = listOf(ScriptStep.SetVariable("x", ScriptValue.Num(1.0))) + script.steps)
        val engine = ScriptEngine(
            stepExecutor = StepExecutor(ExecutionContext(), host = host),
            confirmationHandler = object : UserConfirmationHandler {
                override fun requestConfirmation(prompt: String, callback: (Boolean) -> Unit) {
                    callback(true)
                }
            }
        )
        val result = engine.runSync(script2)
        assertEquals(ScriptStatus.COMPLETED, result.status)
        assertEquals(listOf("nested-yes:ok"), host.notifications)
    }

    @Test
    fun `pending confirmation model validation`() {
        val pc = PendingConfirmation("id1", "s1", "owner1", "Точно?", 123L)
        assertEquals(PendingConfirmation.STATUS_PENDING, pc.status)
        try {
            PendingConfirmation("id2", "s1", "o", "", 1L)
            org.junit.Assert.fail("expected exception")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("prompt"))
        }
        try {
            PendingConfirmation("id3", "s1", "o", "p", 1L, status = "weird")
            org.junit.Assert.fail("expected exception")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("Unknown status"))
        }
    }
}
