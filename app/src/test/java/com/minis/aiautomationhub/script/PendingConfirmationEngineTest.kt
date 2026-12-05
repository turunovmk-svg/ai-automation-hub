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
