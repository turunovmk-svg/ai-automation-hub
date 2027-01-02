package com.minis.aiautomationhub.persistent

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertTrue
import org.junit.Test

class PersistentExecutionScopeTest {
    @Test
    fun cancellingTheWaitingUiCoroutineDoesNotCancelAcceptedWork() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val finished = CompletableDeferred<Boolean>()
        try {
            val waiter = launch {
                awaitPersistentExecution(scope) {
                    delay(80L)
                    finished.complete(true)
                }
            }
            delay(10L)
            waiter.cancelAndJoin()
            assertTrue(withTimeout(2_000L) { finished.await() })
        } finally {
            scope.cancel()
        }
    }
}
