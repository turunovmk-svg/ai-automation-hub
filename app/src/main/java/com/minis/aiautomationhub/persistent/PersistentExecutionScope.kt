package com.minis.aiautomationhub.persistent

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async

/**
 * Execute durable work in the runtime's own scope, not as a child of the UI coroutine
 * waiting for it. Cancelling the waiter must not cancel accepted work.
 *
 * The owning scope remains process-bound; this helper does not promise survival after process death.
 */
internal suspend fun <T> awaitPersistentExecution(
    scope: CoroutineScope,
    block: suspend () -> T
): T = scope.async { block() }.await()
