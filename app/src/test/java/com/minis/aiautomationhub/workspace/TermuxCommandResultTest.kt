package com.minis.aiautomationhub.workspace

import android.os.Bundle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TermuxCommandResultTest {
    @Test
    fun pendingResultRegistryHasHardCapacityAndReleasesSlots() {
        val ids = (0 until TermuxCommandResultRegistry.MAX_PENDING_RESULTS).map { "capacity-test-$it" }
        val registered = ids.map { id -> TermuxCommandResultRegistry.register(id) }
        assertTrue(registered.all { it != null })
        assertEquals(TermuxCommandResultRegistry.MAX_PENDING_RESULTS, TermuxCommandResultRegistry.pendingCountForTest())
        assertEquals(null, TermuxCommandResultRegistry.register("capacity-test-overflow"))
        assertEquals(null, TermuxCommandResultRegistry.register(ids.first()))

        TermuxCommandResultRegistry.forget(ids.first())
        val replacement = TermuxCommandResultRegistry.register("capacity-test-replacement")
        assertTrue(replacement != null)
        assertEquals(TermuxCommandResultRegistry.MAX_PENDING_RESULTS, TermuxCommandResultRegistry.pendingCountForTest())

        ids.drop(1).forEach(TermuxCommandResultRegistry::forget)
        TermuxCommandResultRegistry.forget("capacity-test-replacement")
        assertEquals(0, TermuxCommandResultRegistry.pendingCountForTest())
    }

    @Test
    fun missingResultFieldsFailClosed() {
        val result = termuxOutcomeFromBundle(Bundle()) as TermuxCommandOutcome.Failed
        assertEquals("TERMUX_RESULT_MALFORMED", result.code)
    }

    @Test
    fun preservesNonZeroExitCodeAsCompletedCommandResult() {
        val bundle = Bundle().apply {
            putInt(TermuxExternalBackend.RESULT_ERROR, -1)
            putInt(TermuxExternalBackend.RESULT_EXIT_CODE, 7)
            putString(TermuxExternalBackend.RESULT_STDOUT, "partial")
            putString(TermuxExternalBackend.RESULT_STDERR, "failed")
        }

        val result = termuxOutcomeFromBundle(bundle) as TermuxCommandOutcome.Completed

        assertEquals(7, result.exitCode)
        assertEquals("partial", result.stdout)
        assertEquals("failed", result.stderr)
        assertFalse(result.outputTruncated)
    }

    @Test
    fun reportsTermuxTransportTruncationFromOriginalLengths() {
        val bundle = Bundle().apply {
            putInt(TermuxExternalBackend.RESULT_ERROR, -1)
            putInt(TermuxExternalBackend.RESULT_EXIT_CODE, 0)
            putString(TermuxExternalBackend.RESULT_STDOUT, "short")
            putString(TermuxExternalBackend.RESULT_STDOUT_ORIGINAL_LENGTH, "50000")
            putString(TermuxExternalBackend.RESULT_STDERR, "")
            putString(TermuxExternalBackend.RESULT_STDERR_ORIGINAL_LENGTH, "0")
        }

        val result = termuxOutcomeFromBundle(bundle) as TermuxCommandOutcome.Completed

        assertTrue(result.outputTruncated)
    }

    @Test
    fun boundsUntrustedCallbackOutputToGlobalLimit() {
        val bundle = Bundle().apply {
            putInt(TermuxExternalBackend.RESULT_ERROR, -1)
            putInt(TermuxExternalBackend.RESULT_EXIT_CODE, 0)
            putString(TermuxExternalBackend.RESULT_STDOUT, "o".repeat(TermuxCommandPolicy.MAX_OUTPUT_CHARS))
            putString(TermuxExternalBackend.RESULT_STDERR, "e".repeat(10_000))
        }

        val result = termuxOutcomeFromBundle(bundle) as TermuxCommandOutcome.Completed

        assertEquals(TermuxCommandPolicy.MAX_OUTPUT_CHARS, result.stdout.length + result.stderr.length)
        assertTrue(result.outputTruncated)
        assertEquals("", result.stderr)
    }

    @Test
    fun termuxInternalFailureIsNotReportedAsCompleted() {
        val bundle = Bundle().apply {
            putInt(TermuxExternalBackend.RESULT_ERROR, 1)
            putInt(TermuxExternalBackend.RESULT_EXIT_CODE, -1)
        }

        val result = termuxOutcomeFromBundle(bundle) as TermuxCommandOutcome.Failed

        assertEquals("TERMUX_EXECUTION_ERROR", result.code)
    }
}
