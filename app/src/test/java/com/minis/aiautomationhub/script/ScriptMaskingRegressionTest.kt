package com.minis.aiautomationhub.script

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Регрессионные тесты P1-A (PC-09) и P1-A+ (PC-10).
 *
 * Требование: значение секрета НЕ должно попадать в текст исключения
 * (уведомление | диагностика | история), но подтверждение остаётся
 * функциональным (различие состояний «задан»/«не задан»).
 */
class ScriptMaskingRegressionTest {

    /** Фиктивное контрольное значение: «секрет после разрешения». */
    private val controlSecretValue = "SUPER_SECRET_CONTROL_42"

    @Before
    fun setup() {
        AppSecrets.names().forEach { AppSecrets.delete(it) }
    }

    private class FakeHost(
        val secretValues: Map<String, String>
    ) : ScriptHost {
        val notifications = mutableListOf<String>()
        override fun postNotification(title: String, message: String) =
            HostResult(true, "ok").also { notifications.add("$title|$message") }
        override fun launchApp(packageName: String) = HostResult(true, "ok")
        override fun openUrl(url: String) = HostResult(true, "ok")
        override fun executeHttp(request: HttpRequestSpec) = HttpResult(true, 200, "{}")
        override fun resolveSecret(name: String) = secretValues[name]
    }

    @Test
    fun `confirmation prompt masks secret in exception`() = runTest {
        AppSecrets.put("TEST_TOKEN", controlSecretValue)
        val host = FakeHost(mapOf("TEST_TOKEN" to controlSecretValue))

        val script = ScriptDefinition(
            id = "s1", name = "Подтверждение с секретом",
            steps = listOf(
                ScriptStep.UserConfirmation(
                    prompt = "Отправить токен {{secret:TEST_TOKEN}}?",
                    onConfirm = listOf(ScriptStep.Log("ok", id = "l1")),
                    onCancel = emptyList(),
                    id = "u1"
                )
            )
        )
        val result = ScriptEngine(host).execute(script)

        assertEquals(ScriptStatus.WAITING_CONFIRMATION, result.status)
        // Контрольное значение отсутствует в тексте ошибки (prompt)
        assertFalse(
            "Контрольное значение утекло в prompt: ${result.error}",
            result.error?.contains(controlSecretValue) == true
        )
        // Маска присутствует, функциональность подтверждения сохранена
        assertTrue(
            "prompt должен содержать маску *** для заданного секрета",
            result.error?.contains("***") == true
        )
    }

    @Test
    fun `unset secret distinguishable from set secret`() = runTest {
        val host = FakeHost(emptyMap())
        val script = ScriptDefinition(
            id = "s2", name = "Подтверждение без секрета",
            steps = listOf(
                ScriptStep.UserConfirmation("Ключ {{secret:MISSING}}?", emptyList(), emptyList(), id = "u1")
            )
        )
        val result = ScriptEngine(host).execute(script)
        assertEquals(ScriptStatus.WAITING_CONFIRMATION, result.status)
        assertTrue(
            "Незаданный секрет должен помечаться явно, а не как ***",
            result.error?.contains("не задан") == true
        )
    }

    @Test
    fun `notification title with secret is masked in execution log`() = runTest {
        AppSecrets.put("TEST_TOKEN", controlSecretValue)
        val host = FakeHost(mapOf("TEST_TOKEN" to controlSecretValue))
        val script = ScriptDefinition(
            id = "s3", name = "Уведомление с секретом",
            steps = listOf(
                ScriptStep.Notification("Ключ {{secret:TEST_TOKEN}}", "тело", id = "n1")
            )
        )
        val result = ScriptEngine(host).execute(script)
        assertEquals(ScriptStatus.COMPLETED, result.status)

        // Лог не должен содержать контрольное значение
        val logJoined = result.log.joinToString("\n")
        assertFalse(
            "Контрольное значение утеко в лог выполнения",
            logJoined.contains(controlSecretValue)
        )
        assertTrue("Лог должен содержать маску ***", logJoined.contains("***"))

        // При этом реальное уведомление получает полное значение (секрет нужен для работы)
        assertEquals("Ключ $controlSecretValue", host.notifications.first().substringBefore("|"))
    }

    @Test
    fun `variables still resolve in confirmation prompt`() = runTest {
        val host = FakeHost(emptyMap())
        val script = ScriptDefinition(
            id = "s4", name = "Переменные в prompt",
            steps = listOf(
                ScriptStep.SetVariable("score", ScriptValue.Num(42.0), id = "v1"),
                ScriptStep.UserConfirmation(
                    prompt = "Результат {{score}}?",
                    onConfirm = listOf(ScriptStep.Log("ok", id = "l2")),
                    onCancel = emptyList(),
                    id = "u2"
                )
            )
        )
        val result = ScriptEngine(host).execute(script)
        assertEquals(ScriptStatus.WAITING_CONFIRMATION, result.status)
        // Переменная разрешена (пользователь видит конкретику), секретов нет
        assertTrue(result.error?.contains("42") == true)
    }
    @Test
    fun `non-string reassignment clears stale secret taint in simple context`() {
        val context = SimpleToolContext(FakeHost(emptyMap()))
        context.markSecretDerived("value")
        context.variables["value"] = ScriptValue.Num(42.0)

        context.trackSecretDerivation("value", ScriptValue.Num(42.0))

        assertFalse(context.isSecretDerived("value"))
        assertEquals("42", context.resolveMasked("{{value}}"))
    }

}