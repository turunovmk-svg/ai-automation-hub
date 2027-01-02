package com.minis.aiautomationhub.workspace

import java.io.ByteArrayInputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkspaceTransferPolicyTest {
    @Test
    fun readsValidUtf8WithinLimit() {
        val result = WorkspaceTransferPolicy.readText(ByteArrayInputStream("Привет\nTermux".toByteArray(Charsets.UTF_8)))
        assertTrue(result is WorkspaceResult.Success)
        assertEquals("Привет\nTermux", (result as WorkspaceResult.Success).value)
    }

    @Test
    fun rejectsOversizedImportAndExport() {
        val oversized = ByteArray(11) { 65 }
        val imported = WorkspaceTransferPolicy.readText(ByteArrayInputStream(oversized), maxBytes = 10)
        val exported = WorkspaceTransferPolicy.encodeText("A".repeat(11), maxBytes = 10)
        assertTrue(imported is WorkspaceResult.Failure)
        assertEquals("FILE_TOO_LARGE", (imported as WorkspaceResult.Failure).code)
        assertTrue(exported is WorkspaceResult.Failure)
        assertEquals("FILE_TOO_LARGE", (exported as WorkspaceResult.Failure).code)
    }

    @Test
    fun rejectsMalformedUtf8RatherThanSilentlyReplacingBytes() {
        val result = WorkspaceTransferPolicy.readText(ByteArrayInputStream(byteArrayOf(0xC3.toByte(), 0x28)))
        assertTrue(result is WorkspaceResult.Failure)
        assertEquals("INVALID_TEXT_ENCODING", (result as WorkspaceResult.Failure).code)
    }
}
