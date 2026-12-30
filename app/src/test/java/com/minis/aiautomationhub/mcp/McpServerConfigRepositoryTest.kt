package com.minis.aiautomationhub.mcp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class McpServerConfigRepositoryTest {
    private class Store(var raw: String? = null, var readable: Boolean = true, var failWrite: Boolean = false) {
        fun repo() = McpServerConfigRepository(
            read = { readable to raw },
            write = { value -> if (failWrite) false else { raw = value; true } }
        )
    }

    private fun config(id: String = "mcp-test") = McpServerConfig(
        id = id, name = "Test server", url = "https://example.com/mcp",
        bearerToken = "private-token", extraHeaders = mapOf("X-Workspace" to "private-header")
    )

    @Test fun savesReadsAndUpdatesConfig() {
        val store = Store()
        val repository = store.repo()
        assertTrue(repository.save(config()) is McpConfigStoreResult.Success)
        val read = repository.list() as McpConfigStoreResult.Success
        assertEquals("private-token", read.configs.single().bearerToken)
        assertEquals("private-header", read.configs.single().extraHeaders["X-Workspace"])
        assertTrue(store.raw!!.contains("private-token"))
        assertTrue(repository.save(config().copy(name = "Updated")) is McpConfigStoreResult.Success)
        assertEquals("Updated", (repository.list() as McpConfigStoreResult.Success).configs.single().name)
    }

    @Test fun deleteAndStorageFailuresAreExplicit() {
        val repository = Store().repo()
        repository.save(config())
        assertEquals(0, (repository.delete("mcp-test") as McpConfigStoreResult.Success).configs.size)
        assertTrue(Store(readable = false).repo().list() is McpConfigStoreResult.Failure)
        assertTrue(Store(failWrite = true).repo().save(config()) is McpConfigStoreResult.Failure)
    }

    @Test fun rejectsCredentialUrlsReservedHeadersAndUnsupportedTransport() {
        val repository = Store().repo()
        assertTrue(repository.save(config().copy(url = "https://user:pass@example.com")) is McpConfigStoreResult.Failure)
        assertTrue(repository.save(config().copy(extraHeaders = mapOf("Authorization" to "secret"))) is McpConfigStoreResult.Failure)
        assertTrue(repository.save(config().copy(transport = McpTransportType.STDIO_UNSUPPORTED)) is McpConfigStoreResult.Failure)
    }

    @Test fun corruptDocumentFailsClosed() {
        val repository = Store(raw = """{"schemaVersion":7,"servers":[]}""").repo()
        assertTrue(repository.list() is McpConfigStoreResult.Failure)
    }
}
