package com.minis.aiautomationhub.persistent

import org.junit.Assert.assertEquals
import org.junit.Test

class PersistentCancellationTargetTest {
    @Test
    fun explicitStopWinsIfStopAndPauseAreBothPending() {
        assertEquals(PersistentTaskState.STOPPED, persistentCancellationTarget(true, true, true))
    }

    @Test
    fun pauseRequiresVerifiedCheckpoint() {
        assertEquals(PersistentTaskState.PAUSED, persistentCancellationTarget(false, true, true))
        assertEquals(PersistentTaskState.RECOVERY_REQUIRED, persistentCancellationTarget(false, true, false))
    }

    @Test
    fun unrequestedOrAmbiguousCancellationFailsClosed() {
        assertEquals(PersistentTaskState.RECOVERY_REQUIRED, persistentCancellationTarget(false, false, true))
        assertEquals(PersistentTaskState.RECOVERY_REQUIRED, persistentCancellationTarget(false, false, false))
    }
}
