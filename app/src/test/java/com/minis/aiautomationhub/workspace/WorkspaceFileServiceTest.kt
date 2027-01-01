package com.minis.aiautomationhub.workspace

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class WorkspaceFileServiceTest {
    private val temp = Files.createTempDirectory("workspace-test").toFile()
    private val root = File(temp, "root").apply { mkdirs() }
    private val service = WorkspaceFileService(root, maxFileBytes = 32, maxTotalBytes = 64, maxEntriesPerDirectory = 10)

    @After fun cleanup() { temp.deleteRecursively() }

    @Test fun rejectsTraversalAndAbsolutePaths() {
        val outside = File(temp, "outside.txt").apply { writeText("outside") }
        val traversal = service.read("../outside.txt") as WorkspaceResult.Failure
        val absolute = service.write(outside.absolutePath, "overwrite") as WorkspaceResult.Failure
        assertEquals("PATH_TRAVERSAL", traversal.code)
        assertEquals("ABSOLUTE_PATH_FORBIDDEN", absolute.code)
        assertEquals("outside", outside.readText())
    }

    @Test fun rejectsSymlinkEscape() {
        val outside = File(temp, "secret.txt").apply { writeText("secret") }
        Files.createSymbolicLink(File(root, "escape").toPath(), outside.toPath())
        val result = service.read("escape") as WorkspaceResult.Failure
        assertEquals("SYMLINK_FORBIDDEN", result.code)
        assertEquals("secret", outside.readText())
    }

    @Test fun requiresExplicitApprovalToOverwriteOrDelete() {
        assertTrue(service.write("note.txt", "first") is WorkspaceResult.Success)
        assertEquals("OVERWRITE_CONFIRMATION_REQUIRED", (service.write("note.txt", "second") as WorkspaceResult.Failure).code)
        assertEquals("DELETE_CONFIRMATION_REQUIRED", (service.delete("note.txt") as WorkspaceResult.Failure).code)
        val replaced = service.write("note.txt", "second", overwriteApproved = true) as WorkspaceResult.Success<WorkspaceWriteReceipt>
        assertTrue(replaced.value.replacedExistingFile)
        assertEquals("second", (service.read("note.txt") as WorkspaceResult.Success<String>).value)
        assertTrue(service.delete("note.txt", deletionApproved = true) is WorkspaceResult.Success)
    }

    @Test fun enforcesPerFileAndAggregateQuotas() {
        assertEquals("FILE_TOO_LARGE", (service.write("big.txt", "x".repeat(33)) as WorkspaceResult.Failure).code)
        assertTrue(service.write("one.txt", "x".repeat(32)) is WorkspaceResult.Success)
        assertTrue(service.write("two.txt", "y".repeat(32)) is WorkspaceResult.Success)
        assertEquals("WORKSPACE_QUOTA_EXCEEDED", (service.write("three.txt", "z") as WorkspaceResult.Failure).code)
    }

    @Test fun refusesDeletingWorkspaceRootAndNonEmptyDirectories() {
        assertEquals("ROOT_OPERATION_FORBIDDEN", (service.delete("", deletionApproved = true) as WorkspaceResult.Failure).code)
        assertTrue(service.write("nested/file.txt", "data") is WorkspaceResult.Success)
        assertEquals("DIRECTORY_NOT_EMPTY", (service.delete("nested", deletionApproved = true) as WorkspaceResult.Failure).code)
    }
}
