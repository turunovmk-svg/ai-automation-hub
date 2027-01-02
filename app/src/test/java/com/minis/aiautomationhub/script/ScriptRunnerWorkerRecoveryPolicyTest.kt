package com.minis.aiautomationhub.script

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScriptRunnerWorkerRecoveryPolicyTest {
    @Test
    fun freshWorkflowWithoutCheckpointMayStartNormally() {
        assertFalse(shouldRequireExplicitResume(hasCheckpoint = false, resumeRequested = false))
    }

    @Test
    fun workManagerRetryWithCheckpointMustNotReplayAsFreshExecution() {
        assertTrue(shouldRequireExplicitResume(hasCheckpoint = true, resumeRequested = false))
    }

    @Test
    fun checkpointMayOnlyBeReenteredAfterExplicitResumeRequest() {
        assertFalse(shouldRequireExplicitResume(hasCheckpoint = true, resumeRequested = true))
    }

    @Test
    fun resumeFlagWithoutCheckpointDoesNotCreateAnImplicitCheckpoint() {
        assertFalse(shouldRequireExplicitResume(hasCheckpoint = false, resumeRequested = true))
    }
}
