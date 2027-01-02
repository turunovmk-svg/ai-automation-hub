package com.minis.aiautomationhub.script

import kotlinx.coroutines.Job
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicBoolean

class ScriptRunnerCancellationTest {

    @Test
    fun unavailableSecureStorageNeverLooksLikeMissingCheckpoint() {
        assertTrue(checkpointExistsOrStorageUnavailable(storageAvailable = false, checkpointPresent = false))
    }

    @Test
    fun availableStorageWithoutCheckpointAllowsFreshRun() {
        assertFalse(checkpointExistsOrStorageUnavailable(storageAvailable = true, checkpointPresent = false))
    }

    @Test
    fun availableStorageWithCheckpointBlocksFreshRun() {
        assertTrue(checkpointExistsOrStorageUnavailable(storageAvailable = true, checkpointPresent = true))
    }

    @Test
    fun explicitCancellationFlagStopsExecution() {
        assertTrue(isExecutionCancellationRequested(AtomicBoolean(true), Job()))
    }

    @Test
    fun inactiveExecutionJobStopsExecutionEvenWithoutExplicitFlag() {
        val executionJob = Job()
        executionJob.cancel()

        assertTrue(isExecutionCancellationRequested(AtomicBoolean(false), executionJob))
    }

    @Test
    fun activeExecutionJobContinuesWhenExplicitFlagIsClear() {
        val executionJob = Job()
        try {
            assertFalse(isExecutionCancellationRequested(AtomicBoolean(false), executionJob))
        } finally {
            executionJob.cancel()
        }
    }

    @Test
    fun missingExecutionJobDoesNotImplyCancellation() {
        assertFalse(isExecutionCancellationRequested(AtomicBoolean(false), null))
    }

    @Test
    fun existingCheckpointBlocksImplicitFreshWorkManagerRetry() {
        assertTrue(shouldRequireExplicitResume(hasCheckpoint = true, resumeRequested = false))
    }

    @Test
    fun explicitResumeMayValidateAndRestoreExistingCheckpoint() {
        assertFalse(shouldRequireExplicitResume(hasCheckpoint = true, resumeRequested = true))
    }

    @Test
    fun freshRunWithoutCheckpointIsAllowed() {
        assertFalse(shouldRequireExplicitResume(hasCheckpoint = false, resumeRequested = false))
    }
}
