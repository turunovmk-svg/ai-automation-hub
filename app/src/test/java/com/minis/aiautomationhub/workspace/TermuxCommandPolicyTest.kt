package com.minis.aiautomationhub.workspace

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TermuxCommandPolicyTest {
    private fun request(
        executable: String = "\$PREFIX/bin/python",
        arguments: List<String> = listOf("--version"),
        workingDirectory: String = "~/project",
        timeoutMs: Long = 30_000,
        maxOutputChars: Int = 4_000,
        label: String = "Проверка Python"
    ) = TermuxCommandRequest(executable, arguments, workingDirectory, timeoutMs, maxOutputChars, label)

    @Test fun acceptsArgumentVectorWithinTermuxHome() {
        assertTrue(TermuxCommandPolicy.validate(request()) is TermuxCommandPolicyResult.Allowed)
    }

    @Test fun expandsSymbolicTermuxPathsBeforeDispatch() {
        val request = request(executable = "\$PREFIX/bin/python", workingDirectory = "~/project")
        assertEquals("/data/data/com.termux/files/usr/bin/python", TermuxCommandPolicy.resolveExecutable(request))
        assertEquals("/data/data/com.termux/files/home/project", TermuxCommandPolicy.resolveWorkingDirectory(request))
        assertEquals("/data/data/com.termux/files/home",
            TermuxCommandPolicy.resolveWorkingDirectory(request(workingDirectory = "~")))
    }

    @Test fun rejectsExecutableOutsideTermuxPrefix() {
        assertEquals("INVALID_EXECUTABLE",
            (TermuxCommandPolicy.validate(request(executable = "/system/bin/sh")) as TermuxCommandPolicyResult.Rejected).code)
    }

    @Test fun rejectsWorkingDirectoryTraversalAndExternalPaths() {
        assertEquals("WORKDIR_TRAVERSAL",
            (TermuxCommandPolicy.validate(request(workingDirectory = "~/project/../secrets")) as TermuxCommandPolicyResult.Rejected).code)
        assertEquals("INVALID_WORKDIR",
            (TermuxCommandPolicy.validate(request(workingDirectory = "/sdcard")) as TermuxCommandPolicyResult.Rejected).code)
    }

    @Test fun rejectsNulAndOversizedArgumentVectors() {
        assertEquals("INVALID_ARGUMENT",
            (TermuxCommandPolicy.validate(request(arguments = listOf("bad\u0000arg"))) as TermuxCommandPolicyResult.Rejected).code)
        assertEquals("ARGUMENT_LIMIT",
            (TermuxCommandPolicy.validate(request(arguments = List(65) { "x" })) as TermuxCommandPolicyResult.Rejected).code)
        assertEquals("ARGUMENT_SIZE_LIMIT",
            (TermuxCommandPolicy.validate(request(arguments = listOf("x".repeat(16_385)))) as TermuxCommandPolicyResult.Rejected).code)
    }

    @Test fun rejectsUnboundedTimeoutAndOutput() {
        assertEquals("INVALID_TIMEOUT",
            (TermuxCommandPolicy.validate(request(timeoutMs = 120_001)) as TermuxCommandPolicyResult.Rejected).code)
        assertEquals("INVALID_OUTPUT_LIMIT",
            (TermuxCommandPolicy.validate(request(maxOutputChars = 12_001)) as TermuxCommandPolicyResult.Rejected).code)
    }

    @Test fun rejectsInvalidLabels() {
        assertEquals("INVALID_LABEL",
            (TermuxCommandPolicy.validate(request(label = "run\nsecret")) as TermuxCommandPolicyResult.Rejected).code)
    }
}
