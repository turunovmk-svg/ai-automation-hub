package com.minis.aiautomationhub.ui

import com.minis.aiautomationhub.script.ScriptDefinition
import com.minis.aiautomationhub.script.ScriptStep
import com.minis.aiautomationhub.script.ScriptValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Тесты контракта фонового запуска через WorkManager.
 *
 * Проверяют чистые, не зависящие от Android, части интеграции:
 *  - формирование уникального имени работы;
 *  - формат ключа входных данных Worker;
 *  - различие уникальных имён для разных сценариев;
 *  - атомарную debounce-защиту от повторных нажатий кнопки фонового запуска.
 *
 * Сам Worker (androidx.work.Worker) проверяется инструментальными тестами,
 * которые требуют Android-окружения.
 */
class ScriptBackgroundRunContractTest {

    @Test
    fun `unique work name is derived from script id`() {
        assertEquals("script-background-demo-morning", uniqueWorkName("demo-morning"))
    }

    @Test
    fun `unique work names differ for different scripts`() {
        assertNotEquals(uniqueWorkName("script-a"), uniqueWorkName("script-b"))
    }

    @Test
    fun `unique work name is stable for same script`() {
        assertEquals(uniqueWorkName("script-a"), uniqueWorkName("script-a"))
    }

    @Test
    fun `unique work name keeps script id suffix`() {
        val name = uniqueWorkName("my-script-id")
        assertTrue(name.endsWith("my-script-id"))
        assertTrue(name.startsWith("script-background-"))
    }

    @Test
    fun `worker input key is scriptId`() {
        assertEquals("scriptId", com.minis.aiautomationhub.script.ScriptRunnerWorker.KEY_SCRIPT_ID)
    }

    @Test
    fun `worker failure reason key is failureReason`() {
        assertEquals(
            "failureReason",
            com.minis.aiautomationhub.script.ScriptRunnerWorker.KEY_FAILURE_REASON
        )
    }

    // --- Тесты защиты от повторных срабатываний (debounce) ---

    @Test
    fun `debounce first launch is allowed when no prior record exists`() {
        val lastEnqueueTimes = mutableMapOf<String, Long>()
        val now = System.currentTimeMillis()

        val recorded = attemptDebounce("script-1", lastEnqueueTimes, now)

        assertNotNull(recorded)
        assertEquals(now, recorded)
    }

    @Test
    fun `debounce rejects repeat within 5000 ms window`() {
        val lastEnqueueTimes = mutableMapOf<String, Long>()
        val now = System.currentTimeMillis()

        // Первый запуск принимается и фиксирует время
        assertNotNull(attemptDebounce("script-1", lastEnqueueTimes, now))

        // Повтор в том же миллисекунде — внутри окна, должен быть отклонён
        assertNull(attemptDebounce("script-1", lastEnqueueTimes, now))
    }

    @Test
    fun `debounce allows repeat after 5000 ms window expires`() {
        val lastEnqueueTimes = mutableMapOf<String, Long>()
        val now = System.currentTimeMillis()

        // Первый запуск
        assertNotNull(attemptDebounce("script-1", lastEnqueueTimes, now))

        // Повтор через 5001 мс — за окном, должен быть разрешён
        val afterWindow = now + DEBOUNCE_MS + 1
        assertNotNull(attemptDebounce("script-1", lastEnqueueTimes, afterWindow))
    }

    @Test
    fun `debounce different scripts have independent windows`() {
        val lastEnqueueTimes = mutableMapOf<String, Long>()
        val now = System.currentTimeMillis()

        // script-1 запущен
        assertNotNull(attemptDebounce("script-1", lastEnqueueTimes, now))

        // script-2 не имеет своей записи — должен быть разрешён независимо
        assertNotNull(attemptDebounce("script-2", lastEnqueueTimes, now))
    }

    @Test
    fun `debounce concurrent calls for same script cannot both pass`() {
        val lastEnqueueTimes = mutableMapOf<String, Long>()
        val now = System.currentTimeMillis()

        val results = mutableListOf<Long?>()
        val latch = java.util.concurrent.CountDownLatch(2)
        val exception = mutableListOf<Throwable>()

        // Первый поток
        val t1 = Thread {
            try {
                results.add(attemptDebounce("script-shared", lastEnqueueTimes, now))
            } catch (e: Throwable) {
                exception.add(e)
            } finally {
                latch.countDown()
            }
        }

        // Второй поток — практически одновременно
        val t2 = Thread {
            try {
                results.add(attemptDebounce("script-shared", lastEnqueueTimes, now))
            } catch (e: Throwable) {
                exception.add(e)
            } finally {
                latch.countDown()
            }
        }

        t1.start()
        t2.start()
        latch.await()

        assertTrue(exception.isEmpty())
        // Только один из двух вызовов должен пройти debounce
        val successes = results.count { it != null }
        assertEquals(1, successes)
    }

    @Test
    fun `debounce window is 5000 milliseconds`() {
        assertEquals(5000L, DEBOUNCE_MS)
    }

    // --- Тесты firstUnsupportedBackgroundStep ---

    @Test
    fun `first unsupported background step returns null for supported steps`() {
        val script = ScriptDefinition(
            id = "test",
            name = "Test",
            version = 1,
            steps = listOf(
                ScriptStep.SetVariable(key = "x", value = ScriptValue.Num(42.0)),
                ScriptStep.Delay(ms = 1000),
                ScriptStep.Notification(title = "t", message = "m"),
            ),
        )
        assertNull(firstUnsupportedBackgroundStep(script))
    }

    @Test
    fun `top-level user-confirmation is rejected in background until resume is safe`() {
        val script = ScriptDefinition(
            id = "test",
            name = "Test",
            version = 1,
            steps = listOf(
                ScriptStep.SetVariable(key = "x", value = ScriptValue.Num(42.0)),
                ScriptStep.UserConfirmation(prompt = "proceed?", onConfirm = emptyList(), onCancel = emptyList()),
            ),
        )
        // Checkpoint хранит только индекс top-level шага; autoConfirm может одобрить
        // и будущие запросы. До безопасного resume этот шаг должен быть отклонён.
        assertNotNull(firstUnsupportedBackgroundStep(script))
    }

    @Test
    fun `launch-app is rejected in background because it requires foreground`() {
        val script = ScriptDefinition(
            id = "test",
            name = "Test",
            version = 1,
            steps = listOf(
                ScriptStep.LaunchApp(packageName = "com.example.app"),
            ),
        )
        assertNotNull(firstUnsupportedBackgroundStep(script))
    }

    @Test
    fun `nested user-confirmation inside condition branch is rejected in background`() {
        val script = ScriptDefinition(
            id = "test",
            name = "Test",
            version = 1,
            steps = listOf(
                ScriptStep.Condition(
                    left = ScriptValue.Str("{{x}}"),
                    operator = "==",
                    right = ScriptValue.Num(1.0),
                    onTrue = listOf(ScriptStep.UserConfirmation(prompt = "proceed?", onConfirm = emptyList(), onCancel = emptyList())),
                    onFalse = emptyList()
                ),
            ),
        )
        // Рекурсивная проверка не позволяет вложенному подтверждению обойти Worker guard.
        assertNotNull(firstUnsupportedBackgroundStep(script))
    }

    @Test
    fun `nested launch-app inside loop is rejected in background`() {
        val script = ScriptDefinition(
            id = "nested-launch",
            name = "Nested launch",
            version = 1,
            steps = listOf(
                ScriptStep.Loop(
                    count = 2,
                    body = listOf(ScriptStep.LaunchApp(packageName = "com.example.app"))
                )
            )
        )
        assertNotNull(firstUnsupportedBackgroundStep(script))
    }

    @Test
    fun `first unsupported background step returns null for empty steps`() {
        val script = ScriptDefinition(
            id = "test",
            name = "Test",
            version = 1,
            steps = emptyList(),
        )
        assertNull(firstUnsupportedBackgroundStep(script))
    }

    // --- Тесты renderStep ---

    @Test
    fun `render step SetVariable`() {
        val step = ScriptStep.SetVariable(key = "x", value = ScriptValue.Num(42.0))
        assertEquals("x = 42.0", renderStep(step))
    }

    @Test
    fun `render step SetVariable string`() {
        val step = ScriptStep.SetVariable(key = "name", value = ScriptValue.Str(value = "test"))
        assertEquals("name = test", renderStep(step))
    }

    @Test
    fun `render step Delay`() {
        val step = ScriptStep.Delay(ms = 5000)
        assertEquals("Delay 5000ms", renderStep(step))
    }

    @Test
    fun `render step Condition`() {
        val step = ScriptStep.Condition(
            left = ScriptValue.Num(10.0),
            operator = ">",
            right = ScriptValue.Num(5.0),
            onTrue = emptyList(),
            onFalse = emptyList(),
        )
        assertEquals("10.0 > 5.0", renderStep(step))
    }

    @Test
    fun `render step Notification`() {
        val step = ScriptStep.Notification(title = "Alert", message = "Hello")
        assertEquals("Notification: Alert: Hello", renderStep(step))
    }

    @Test
    fun `render step UserConfirmation`() {
        val step = ScriptStep.UserConfirmation(
            prompt = "Confirm?",
            onConfirm = emptyList(),
            onCancel = emptyList(),
        )
        assertEquals("Confirmation: Confirm?", renderStep(step))
    }

    @Test
    fun `render step LaunchApp`() {
        val step = ScriptStep.LaunchApp(packageName = "com.example.app")
        assertEquals("Launch app: com.example.app", renderStep(step))
    }

    // --- Тесты renderValue через renderStep ---

    @Test
    fun `render step SetVariable with Num value`() {
        val step = ScriptStep.SetVariable(key = "x", value = ScriptValue.Num(42.0))
        assertEquals("x = 42.0", renderStep(step))
    }

    @Test
    fun `render step SetVariable with Num negative value`() {
        val step = ScriptStep.SetVariable(key = "temp", value = ScriptValue.Num(-5.5))
        assertEquals("temp = -5.5", renderStep(step))
    }

    @Test
    fun `render step SetVariable with String value`() {
        val step = ScriptStep.SetVariable(key = "name", value = ScriptValue.Str(value = "test"))
        assertEquals("name = test", renderStep(step))
    }

    @Test
    fun `render step SetVariable with Null value`() {
        val step = ScriptStep.SetVariable(key = "empty", value = ScriptValue.Null)
        assertEquals("empty = null", renderStep(step))
    }

    @Test
    fun `render step SetVariable with Bool true value`() {
        val step = ScriptStep.SetVariable(key = "flag", value = ScriptValue.Bool(value = true))
        assertEquals("flag = true", renderStep(step))
    }

    @Test
    fun `render step SetVariable with Bool false value`() {
        val step = ScriptStep.SetVariable(key = "flag", value = ScriptValue.Bool(value = false))
        assertEquals("flag = false", renderStep(step))
    }

    @Test
    fun `render step Condition with Num values`() {
        val step = ScriptStep.Condition(
            left = ScriptValue.Num(10.0),
            operator = ">",
            right = ScriptValue.Num(5.0),
            onTrue = emptyList(),
            onFalse = emptyList(),
        )
        assertEquals("10.0 > 5.0", renderStep(step))
    }

    @Test
    fun `render step Condition with String values`() {
        val step = ScriptStep.Condition(
            left = ScriptValue.Str("hello"),
            operator = "==",
            right = ScriptValue.Str("world"),
            onTrue = emptyList(),
            onFalse = emptyList(),
        )
        assertEquals("hello == world", renderStep(step))
    }

    @Test
    fun `render step Condition with Null values`() {
        val step = ScriptStep.Condition(
            left = ScriptValue.Null,
            operator = "==",
            right = ScriptValue.Null,
            onTrue = emptyList(),
            onFalse = emptyList(),
        )
        assertEquals("null == null", renderStep(step))
    }
}
