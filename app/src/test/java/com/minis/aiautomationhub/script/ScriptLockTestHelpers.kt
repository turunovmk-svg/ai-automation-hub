package com.minis.aiautomationhub.script

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * In-memory хранилище блокировок для JVM-тестов.
 * Имитирует ScriptRepository script_locks без Android Context.
 */
class InMemoryLockStore {
    private val owners = ConcurrentHashMap<String, String>()
    private val expiryTimes = ConcurrentHashMap<String, Long>()

    fun acquireLock(scriptId: String, ownerId: String, ttlMs: Long): Boolean {
        val now = System.currentTimeMillis()
        val existingExpiresAt = expiryTimes[scriptId]
        if (existingExpiresAt != null && existingExpiresAt >= now) {
            return false // Активная блокировка
        }
        owners[scriptId] = ownerId
        expiryTimes[scriptId] = now + ttlMs
        return true
    }

    fun releaseLock(scriptId: String, ownerId: String): Boolean {
        val currentOwner = owners[scriptId]
        if (currentOwner != null && currentOwner == ownerId) {
            owners.remove(scriptId)
            expiryTimes.remove(scriptId)
            return true
        }
        return false
    }

    fun isLocked(scriptId: String): Boolean {
        val expiresAt = expiryTimes[scriptId]
        return expiresAt != null && expiresAt >= System.currentTimeMillis()
    }

    fun forceExpire(scriptId: String) {
        expiryTimes[scriptId] = System.currentTimeMillis() - 1
    }

    fun clear() {
        owners.clear()
        expiryTimes.clear()
    }
}

/**
 * Запускает ScriptEngine.runAsync и ждёт callback.
 */
fun runAsyncAndWait(
    engine: ScriptEngine,
    script: ScriptDefinition,
    store: InMemoryLockStore,
    timeoutSeconds: Long = 5
): ScriptExecutionResult {
    val latch = CountDownLatch(1)
    var result: ScriptExecutionResult? = null
    engine.runAsync(script, object : UserConfirmationHandler {
        override fun requestConfirmation(prompt: String, callback: (Boolean) -> Unit) {}
    }) { r ->
        result = r
        latch.countDown()
    }
    if (!latch.await(timeoutSeconds, TimeUnit.SECONDS)) {
        throw AssertionError("runAsync callback not called within ${timeoutSeconds}s")
    }
    // Даём finally-блоку ScriptEngine.runAsync время освободить блокировку
    // (releaseLock вызывается после callback в finally).
    Thread.sleep(100)
    return result!!
}

/**
 * Создаёт ScriptEngine с in-memory блокировками.
 */
fun engineWithLocks(store: InMemoryLockStore): ScriptEngine {
    return ScriptEngine(
        stepExecutor = StepExecutor(ExecutionContext()),
        acquireLock = { sid, oid, ttl -> store.acquireLock(sid, oid, ttl) },
        releaseLock = { sid, oid -> store.releaseLock(sid, oid) }
    )
}

fun simpleScript(id: String): ScriptDefinition {
    return ScriptDefinition(
        id = id,
        name = "Test script",
        version = 1,
        steps = listOf(ScriptStep.SetVariable(key = "x", value = ScriptValue.Num(42.0)))
    )
}
